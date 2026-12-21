"""OMNI Task Memory (Phase 4): what Sir asked, how far it got, what went
wrong and how it was fixed — persisted on the PC beside .env
(pc/omni_task_memory.json) so OMNI learns across restarts instead of
repeating the same mistake.

Stores three things:
- tasks: recent goals with status (done/failed/stopped), result and error.
- lessons: checker/worker failures + the fix that worked, matched back to
  future goals by keyword overlap and injected into the agent loop.
- entities: named things Sir corrected/taught (names, places, apps) —
  written by later phases, read by the brain-understanding phase.

Everything here is fail-safe: a missing/corrupt file means an empty memory,
and memory problems must never break the agent loop (callers also wrap).
"""
from __future__ import annotations

import json
import os
import re
import threading
import time

_TOKEN_RE = re.compile(r"[a-z0-9]+|[\u0980-\u09FF]{3,}")


def _tokens(text: str) -> set[str]:
    return set(_TOKEN_RE.findall(str(text or "").lower()))


def _default_path() -> str:
    override = os.environ.get("OMNI_TASK_MEMORY_FILE")
    if override:
        return override
    from . import config  # lazy: config never imports this module

    return os.path.join(config.PC_DIR, "omni_task_memory.json")


class TaskMemory:
    def __init__(self, path: str | None = None) -> None:
        self.path = path or _default_path()
        self._lock = threading.RLock()
        self._data: dict = {"tasks": [], "lessons": [], "entities": {}, "spoken": []}
        self._load()

    # -- persistence -------------------------------------------------------
    def _load(self) -> None:
        try:
            with open(self.path, encoding="utf-8") as f:
                raw = json.load(f)
            if isinstance(raw, dict):
                if isinstance(raw.get("tasks"), list):
                    self._data["tasks"] = raw["tasks"][-100:]
                if isinstance(raw.get("lessons"), list):
                    self._data["lessons"] = raw["lessons"][-50:]
                if isinstance(raw.get("entities"), dict):
                    self._data["entities"] = raw["entities"]
                if isinstance(raw.get("spoken"), list):
                    self._data["spoken"] = [str(s) for s in raw["spoken"]][-30:]
        except Exception:
            pass  # missing/corrupt memory file -> start empty, never crash

    def _save(self) -> bool:
        try:
            parent = os.path.dirname(os.path.abspath(self.path))
            os.makedirs(parent, exist_ok=True)
            tmp = self.path + ".tmp"
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump(self._data, f, ensure_ascii=False, indent=1)
            os.replace(tmp, self.path)
            return True
        except Exception:
            return False

    # -- tasks -------------------------------------------------------------
    def record_task(self, goal: str, mode: str, status: str, result: str = "", error: str = "") -> bool:
        with self._lock:
            self._data["tasks"].append({
                "ts": int(time.time()),
                "goal": str(goal or "")[:200],
                "mode": str(mode or ""),
                "status": str(status or ""),
                "result": str(result or "")[:300],
                "error": str(error or "")[:200],
            })
            self._data["tasks"] = self._data["tasks"][-100:]
            return self._save()

    def recent_tasks(self, limit: int = 5) -> list[dict]:
        with self._lock:
            return [dict(t) for t in self._data["tasks"][-max(1, limit):]]

    def last_unfinished(self) -> dict | None:
        """Most recent task that did not finish cleanly (failed/stopped) —
        the startup reminder in Phase 7 uses this."""
        with self._lock:
            for t in reversed(self._data["tasks"]):
                if t.get("status") != "done":
                    return dict(t)
            return None

    # -- lessons (checker/worker mistakes + fixes) --------------------------
    def record_lesson(self, goal: str, error: str, fix: str = "") -> bool:
        error = str(error or "").strip()
        if not error:
            return False
        with self._lock:
            goal_key = str(goal or "")[:60].lower()
            for old in self._data["lessons"][-10:]:
                if old.get("error", "").lower() == error.lower() and old.get("goal", "")[:60].lower() == goal_key:
                    return False  # identical lesson just recorded — don't spam
            self._data["lessons"].append({
                "ts": int(time.time()),
                "goal": str(goal or "")[:160],
                "error": error[:200],
                "fix": str(fix or "")[:200],
            })
            self._data["lessons"] = self._data["lessons"][-50:]
            return self._save()

    def lessons_for(self, goal: str, limit: int = 3) -> list[dict]:
        """Past mistakes relevant to this goal (keyword overlap), best first."""
        query = _tokens(goal)
        if not query:
            return []
        scored: list[tuple[int, dict]] = []
        with self._lock:
            lessons = [dict(x) for x in self._data["lessons"]]
        for lesson in lessons:
            hay = _tokens(f"{lesson.get('goal', '')} {lesson.get('error', '')}")
            score = len(query & hay)
            if score:
                scored.append((score, lesson))
        scored.sort(key=lambda item: item[0], reverse=True)
        return [lesson for _, lesson in scored[:max(1, limit)]]

    # -- entities (names/places/apps Sir taught — Phase 8 reads these) -----
    def remember_entity(self, kind: str, name: str, note: str) -> bool:
        kind = str(kind or "name").strip().lower()
        name = str(name or "").strip()
        if not name:
            return False
        with self._lock:
            bucket = self._data["entities"].setdefault(kind, {})
            bucket[name.lower()] = {"name": name, "note": str(note or "")[:200], "ts": int(time.time())}
            return self._save()

    def entity(self, kind: str, name: str) -> dict | None:
        with self._lock:
            bucket = self._data["entities"].get(str(kind or "").strip().lower()) or {}
            hit = bucket.get(str(name or "").strip().lower())
            return dict(hit) if hit else None

    # -- spoken lines (unique speech: never loop the same line) -------------
    def record_spoken(self, text: str) -> bool:
        clean = re.sub(r"\s+", " ", str(text or "")).strip()[:220]
        if not clean:
            return False
        with self._lock:
            self._data["spoken"].append(clean)
            self._data["spoken"] = self._data["spoken"][-30:]
            return self._save()

    def recent_spoken(self, limit: int = 5) -> list[str]:
        with self._lock:
            lines = list(self._data.get("spoken") or [])
        return lines[-max(1, limit):]

    def entities_text(self, limit: int = 12) -> str:
        """One-line summary of everything Sir taught (names/places/apps/
        notes) for injection into the brain's history."""
        flat: list[tuple[int, str, dict]] = []
        with self._lock:
            for kind, bucket in (self._data.get("entities") or {}).items():
                if isinstance(bucket, dict):
                    for entry in bucket.values():
                        if isinstance(entry, dict) and entry.get("name"):
                            flat.append((int(entry.get("ts", 0) or 0), str(kind), entry))
        flat.sort(key=lambda item: item[0], reverse=True)
        parts = []
        for _ts, kind, entry in flat[:max(1, limit)]:
            note = str(entry.get("note", "") or "").strip()[:60]
            parts.append(f"{entry['name']} ({kind})" + (f" — {note}" if note else ""))
        return "; ".join(parts)[:700]


MEMORY = TaskMemory()
