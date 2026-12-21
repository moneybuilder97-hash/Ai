"""Runtime state + tiny event bus."""
from __future__ import annotations

import json
import queue
import threading
import time
from collections import deque

VISUAL_STATES = ("SLEEP", "WAKE", "LISTENING", "THINKING", "EXECUTING", "SPEAKING")
MODES = {
    "ASSISTANT": "Voice & Smart PC Control",
    "AGENT": "4-Agent Autonomous Squad",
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
        self.publish("squad", {"squad": self.squad})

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