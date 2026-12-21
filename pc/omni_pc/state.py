"""Runtime state + tiny event bus."""
from __future__ import annotations

import copy
import json
import pathlib
import queue
import threading
import time
from collections import deque

VISUAL_STATES = ("SLEEP", "WAKE", "LISTENING", "THINKING", "EXECUTING", "SPEAKING")
MODES = {
    "ASSISTANT": "Voice & Smart PC Control",
    "AGENT": "9-Agent Autonomous Team",
}

SQUAD_DEFAULT = [
    {"id": "NEXUS_PLANNER", "name": "NEXUS-PLANNER", "role": "Goal & Step Planner", "status": "STANDBY"},
    {"id": "SPECTRA_VISION", "name": "SPECTRA-VISION", "role": "Screen & Window Scanner", "status": "STANDBY"},
    {"id": "EXECUTOR_BOT", "name": "EXECUTOR-BOT", "role": "Mouse / Keyboard Actor", "status": "STANDBY"},
    {"id": "GUARDIAN_CORE", "name": "GUARDIAN-CORE", "role": "Safety & Approval", "status": "ACTIVE"},
]


class RuntimeState:
    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._subs: list[queue.Queue] = []
        self.visual = "WAKE"
        self.mode = "ASSISTANT"
        self.note = "Standby"
        self.busy = False
        self.heard = ""
        self.reply = ""
        self.has_key = False
        self.squad = [dict(a) for a in SQUAD_DEFAULT]
        self.logs: deque = deque(maxlen=200)
        self.chat: deque = deque(maxlen=60)
        self.approvals: dict[str, dict] = {}
        # Agent-mode blueprint (নকশা): goal broken into specialist-assigned steps.
        self.blueprint: dict = {"goal": "", "mode": "", "status": "idle", "steps": [], "current": 0}
        # Goals Sir added mid-task ("এটাও করো") — run after the current one.
        self.work_queue: list[str] = []
        # What OMNI is doing right now — shown in the mini/float window.
        self.live_activity: dict = {"text": "Standby", "window": "", "step": 0, "action": ""}
        # A clarifying question OMNI asked mid-task and is waiting on.
        self.ask_pending: dict | None = None
        # Phase 2 multi-agent activity: role id -> {status, task} for the
        # 9-agent team (PLANNER/TASK_DIVIDER/workers/CHECKER/MEMORY_AGENT).
        self.agent_activity: dict = {}
        # Phase 7 startup brief: reminder + top headlines, built once at
        # launch by the server and pushed to the HUD over SSE/snapshot.
        self.startup_brief: dict = {}

    def snapshot(self) -> dict:
        with self._lock:
            return {
                "visual": self.visual,
                "mode": self.mode,
                "modes": MODES,
                "note": self.note,
                "busy": self.busy,
                "heard": self.heard,
                "reply": self.reply,
                "has_key": self.has_key,
                "squad": self.squad,
                "chat": list(self.chat),
                "logs": list(self.logs)[-60:],
                "approvals": list(self.approvals.values()),
                "blueprint": copy.deepcopy(self.blueprint),
                "work_queue": list(self.work_queue),
                "live_activity": dict(self.live_activity),
                "ask_pending": copy.deepcopy(self.ask_pending),
                "agent_activity": copy.deepcopy(self.agent_activity),
                "startup_brief": copy.deepcopy(self.startup_brief),
            }

    def subscribe(self) -> queue.Queue:
        q: queue.Queue = queue.Queue(maxsize=200)
        with self._lock:
            self._subs.append(q)
        return q

    def unsubscribe(self, q: queue.Queue) -> None:
        with self._lock:
            if q in self._subs:
                self._subs.remove(q)

    def publish(self, event: str, data: dict | None = None) -> None:
        payload = json.dumps({"event": event, "data": data or {}}, ensure_ascii=False)
        with self._lock:
            subs = list(self._subs)
        for q in subs:
            try:
                q.put_nowait(payload)
            except queue.Full:
                pass

    def set_visual(self, visual: str, note: str | None = None) -> None:
        with self._lock:
            self.visual = visual
            if note is not None:
                self.note = note
        self.publish("state", {"visual": visual, "note": self.note})

    def set_busy(self, busy: bool) -> None:
        with self._lock:
            self.busy = busy
        self.publish("busy", {"busy": busy})

    def set_mode(self, mode: str) -> None:
        if mode in MODES:
            with self._lock:
                self.mode = mode
            self.publish("mode", {"mode": mode})

    def set_squad(self, agent_id: str, status: str) -> None:
        with self._lock:
            for a in self.squad:
                if a["id"] == agent_id:
                    a["status"] = status
        self.publish("squad", {"squad": self.squad})

    def reset_squad(self) -> None:
        with self._lock:
            for a in self.squad:
                a["status"] = "ACTIVE" if a["id"] == "GUARDIAN_CORE" else "STANDBY"
            self.agent_activity = {}
        self.publish("squad", {"squad": self.squad})
        self.publish("agent_activity", {"agent_activity": {}})

    def set_agent_activity(self, role: str, status: str, task: str = "") -> None:
        """Phase 2: one multi-agent role's live status (PLANNING/RUNNING/DONE/
        FAILED...) for the architecture view; also kept in the snapshot."""
        role = str(role or "").strip().upper()
        if not role:
            return
        with self._lock:
            self.agent_activity[role] = {"status": str(status or ""), "task": str(task or "")[:80]}
            current = dict(self.agent_activity[role])
        self.publish("agent_activity", {"role": role, "status": current["status"], "task": current["task"]})

    def set_blueprint(self, blueprint: dict) -> None:
        with self._lock:
            self.blueprint = copy.deepcopy(blueprint or {})
        self.publish("blueprint", {"blueprint": self.blueprint, "queue": list(self.work_queue)})

    def set_work_queue(self, items: list) -> None:
        with self._lock:
            self.work_queue = list(items or [])
        self.publish("queue", {"queue": list(self.work_queue)})
        self._write_live_status_file()

    def set_live_activity(self, text: str, window: str = "", step: int = 0, action: str = "") -> None:
        with self._lock:
            self.live_activity = {
                "text": str(text or "")[:160],
                "window": str(window or "")[:80],
                "step": int(step or 0),
                "action": str(action or "")[:40],
            }
        self.publish("live", dict(self.live_activity))
        self._write_live_status_file()

    def set_startup_brief(self, payload: dict | None) -> None:
        with self._lock:
            self.startup_brief = copy.deepcopy(payload or {})
        self.publish("startup_brief", copy.deepcopy(self.startup_brief))

    def set_ask_pending(self, payload: dict | None) -> None:
        with self._lock:
            self.ask_pending = copy.deepcopy(payload)
        if payload:
            self.publish("ask_user", dict(payload))
        else:
            self.publish("ask_done", {})

    def _write_live_status_file(self) -> None:
        """Tiny status file the standalone mini screen-float window polls, so it can
        show 'what OMNI is doing right now' next to the live screen picture."""
        try:
            path = pathlib.Path(__file__).resolve().parent.parent / "omni_live_status.json"
            with self._lock:
                data = {
                    "text": self.live_activity.get("text", ""),
                    "window": self.live_activity.get("window", ""),
                    "step": self.live_activity.get("step", 0),
                    "action": self.live_activity.get("action", ""),
                    "goal": (self.blueprint or {}).get("goal", ""),
                    "queue": list(self.work_queue),
                }
            path.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
        except Exception:
            pass

    def log(self, tag: str, text: str) -> None:
        entry = {"t": time.strftime("%H:%M:%S"), "tag": tag, "text": text}
        with self._lock:
            self.logs.append(entry)
        self.publish("log", entry)

    def add_chat(self, role: str, text: str) -> None:
        entry = {"role": role, "text": text, "t": time.strftime("%H:%M")}
        with self._lock:
            self.chat.append(entry)
            if role == "user":
                self.heard = text
            else:
                self.reply = text
        self.publish("chat", entry)


STATE = RuntimeState()