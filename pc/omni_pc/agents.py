"""OMNI multi-agent team: Planner -> Task Divider -> Workers -> Checker -> Memory.

Pure logic only (no network, no PC control) so every rule here is unit-testable:
- AGENTS: the 9 roles of the team, their duties (Bangla).
- PLANNER_SYSTEM / build_planner_user / parse_plan_steps: the Planner Agent's
  text-only plan call contract (the HTTP call itself lives in agent.GeminiPC).
- infer_worker / ACTION_WORKER: Task Divider assignment rules (which Worker
  Agent gets which step, from the step text + planned action + goal context).
- fallback_raw_steps: the original deterministic blueprint template, kept as
  the instant fallback whenever the Planner call fails or is skipped.
- make_blueprint: plan (or fallback) -> blueprint dict with legacy squad ids
  (UI/tests compatibility) PLUS worker role, parallel batching and statuses
  Pending/Running/Done/Failed for the 9-agent view.

Execution itself stays sequential in agent.Orchestrator (one mouse/keyboard at
a time is a hard safety rule); the divider only *marks* read-only steps as
parallel_ok within a batch so later phases can overlap them safely.
"""
from __future__ import annotations

import json
import re

# --------------------------------------------------------------------------
# The 9-agent team (single source of truth for ids, names and duties)
# --------------------------------------------------------------------------
AGENTS: list[dict] = [
    {"id": "PLANNER", "name": "Planner Agent", "label": "প্ল্যানার",
     "duty": "আদেশ বুঝে ধাপে ধাপে Plan বানানো"},
    {"id": "TASK_DIVIDER", "name": "Task Divider", "label": "টাস্ক ডিভাইডার",
     "duty": "Plan ছোট কাজে ভাগ করে Worker ঠিক করা"},
    {"id": "BROWSER_WORKER", "name": "Browser Worker", "label": "ব্রাউজার ওয়ার্কার",
     "duty": "PC-র Browser-এ খোঁজা ও ওয়েব কাজ করা"},
    {"id": "FILE_WORKER", "name": "File Worker", "label": "ফাইল ওয়ার্কার",
     "duty": "PC-র File পড়া, লেখা ও সাজানো"},
    {"id": "CODE_WORKER", "name": "Code Worker", "label": "কোড ওয়ার্কার",
     "duty": "Code লেখা ও ভুল ঠিক করা"},
    {"id": "APP_WORKER", "name": "App Worker", "label": "অ্যাপ ওয়ার্কার",
     "duty": "PC-র App খোলা ও Mouse/Keyboard দিয়ে চালানো"},
    {"id": "VOICE_WORKER", "name": "Voice Worker", "label": "ভয়েস ওয়ার্কার",
     "duty": "কথা বলা ও কথা শোনা"},
    {"id": "CHECKER", "name": "Checker Agent", "label": "চেকার",
     "duty": "Screen ও Result দেখে কাজ ঠিক হলো কিনা যাচাই"},
    {"id": "MEMORY_AGENT", "name": "Memory Agent", "label": "মেমোরি এজেন্ট",
     "duty": "শেষ Result, ভুল ও ঠিক করা মনে রাখা"},
]
AGENT_IDS: list[str] = [a["id"] for a in AGENTS]
_BY_ID = {a["id"]: a for a in AGENTS}


def agent_name(role_id: str) -> str:
    info = _BY_ID.get(role_id or "")
    return info["name"] if info else (role_id or "")


def agent_label(role_id: str) -> str:
    info = _BY_ID.get(role_id or "")
    return info["label"] if info else (role_id or "")


# --------------------------------------------------------------------------
# Task Divider: action -> Worker Agent (strong hints), then keyword rules
# --------------------------------------------------------------------------
ACTION_WORKER: dict[str, str] = {
    "OPEN_URL": "BROWSER_WORKER",
    "SEARCH_WEB": "BROWSER_WORKER",
    "OPEN_APP": "APP_WORKER",
    "FOCUS_WINDOW": "APP_WORKER",
    "CLICK": "APP_WORKER",
    "TYPE": "APP_WORKER",
    "KEY": "APP_WORKER",
    "SCROLL": "APP_WORKER",
    "SYSTEM": "APP_WORKER",
    "SET_VOLUME": "APP_WORKER",
    "WAIT": "APP_WORKER",
    "SHELL": "FILE_WORKER",   # refined by keywords below (code -> CODE_WORKER)
    "FILE_READ": "FILE_WORKER",
    "FILE_LIST": "FILE_WORKER",
    "FILE_WRITE": "FILE_WORKER",  # code wording -> CODE_WORKER (see infer_worker)
    "DONE": "VOICE_WORKER",
    "ASK_USER": "VOICE_WORKER",
}

_BROWSER_WORDS = (
    "browser", "ব্রাউজার", "website", "ওয়েবসাইট", "সাইটে যাও", "youtube", "ইউটিউব",
    "google", "গুগল", "facebook", "ফেসবুক", "internet", "ইন্টারনেট", "সার্চ", "search",
    "ওয়েব পেজ", "web page", "ওয়েবসাইটে",
)
_CODE_WORDS = (
    "code", "কোড", "script", "স্ক্রিপ্ট", "program", "প্রোগ্রাম", "bug", "বাগ",
    "python", "javascript", "html", "ওয়েবসাইট বানা", "website বানা",
)
_VOICE_WORDS = (
    "পড়ে শোনাও", "শোনাও", "কথা বল", "speak", "read aloud", "বলো শুনি", "আওয়াজ করে",
)
_FILE_WORDS = (
    "ফাইল", "file", "folder", "ফোল্ডার", "document", "ডকুমেন্ট", "সেভ কর", "save কর",
    "পড়ো", "read কর", "extension", "এক্সটেনশন",
)
_READ_WORDS = (
    "সার্চ", "search", "খোঁজ", "পড়", "read", "দেখ", "find", "তালিকা", "list", "দেখাও",
)


def infer_worker(task: str = "", action: str = "", goal: str = "") -> str:
    """Task Divider's assignment rule for one step.

    Strong action hints (OPEN_URL/SEARCH_WEB/OPEN_APP...) win; generic inputs
    (CLICK/TYPE/KEY/SCROLL) are refined by wording. The STEP's own wording is
    checked first (Browser > Code > Voice > File); the overall goal wording is
    only a tie-breaker when the step itself says nothing. SHELL goes to Code
    Worker for code wording, otherwise File Worker. Default: App Worker.
    """
    task_low = (task or "").lower()
    goal_low = (goal or "").lower()
    act = (action or "").upper().strip()
    if act in ("SHELL", "FILE_WRITE"):
        if any(w in task_low for w in _CODE_WORDS):
            return "CODE_WORKER"
        if any(w in goal_low for w in _CODE_WORDS) and not any(w in task_low for w in _FILE_WORDS):
            return "CODE_WORKER"
        return "FILE_WORKER"
    if act in ACTION_WORKER and act not in ("CLICK", "TYPE", "KEY", "SCROLL"):
        return ACTION_WORKER[act]
    for words, role in (
        (_BROWSER_WORDS, "BROWSER_WORKER"),
        (_CODE_WORDS, "CODE_WORKER"),
        (_VOICE_WORDS, "VOICE_WORKER"),
        (_FILE_WORDS, "FILE_WORKER"),
    ):
        if any(w in task_low for w in words):
            return role
    for words, role in (
        (_BROWSER_WORDS, "BROWSER_WORKER"),
        (_CODE_WORDS, "CODE_WORKER"),
        (_VOICE_WORDS, "VOICE_WORKER"),
        (_FILE_WORDS, "FILE_WORKER"),
    ):
        if any(w in goal_low for w in words):
            return role
    if act in ACTION_WORKER:
        return ACTION_WORKER[act]
    return "APP_WORKER"

def is_parallel_ok(task: str, worker: str) -> bool:
    """Read-only steps may safely overlap (Phase 3 executes them in parallel);
    anything touching mouse/keyboard/screen state stays strictly sequential.
    """
    if worker not in ("BROWSER_WORKER", "FILE_WORKER"):
        return False
    low = (task or "").lower()
    return any(w in low for w in _READ_WORDS)


# New role -> legacy squad id kept for the existing HUD/tests compatibility.
LEGACY_FOR_WORKER: dict[str, str] = {
    "PLANNER": "NEXUS_PLANNER",
    "TASK_DIVIDER": "NEXUS_PLANNER",
    "BROWSER_WORKER": "EXECUTOR_BOT",
    "FILE_WORKER": "EXECUTOR_BOT",
    "CODE_WORKER": "EXECUTOR_BOT",
    "APP_WORKER": "EXECUTOR_BOT",
    "VOICE_WORKER": "EXECUTOR_BOT",
    "CHECKER": "SPECTRA_VISION",
    "MEMORY_AGENT": "NEXUS_PLANNER",
}


# --------------------------------------------------------------------------
# Planner Agent: prompt + tolerant parsing (HTTP call lives in agent.py)
# --------------------------------------------------------------------------
PLANNER_SYSTEM = """You are OMNI-PLANNER, the Planner Agent of Mubarak Sir's multi-agent PC team.
Your ONLY job: read Sir's goal and break it into a short, ordered plan of concrete PC steps BEFORE any work starts.
Rules:
- 2 to 6 steps. Each step is ONE small concrete thing a Worker Agent can do (open a page, search, click, type, read a file...).
- Each step: {"task": "<short Bangla description>", "action": "<best-guess action or empty string>"}
- action must be one of: OPEN_APP, OPEN_URL, SEARCH_WEB, FOCUS_WINDOW, CLICK, TYPE, KEY, SCROLL, SHELL, WAIT — or "" when unsure.
- Steps in execution order. No explanations, no refusals, no extra text.
Return ONLY this JSON: {"steps": [{"task": "...", "action": "..."}]}"""


def build_planner_user(goal: str, apps_summary: str = "") -> str:
    parts = [f"GOAL: {goal or ''}"]
    if apps_summary:
        parts.append(apps_summary)
    parts.append("Return ONLY the plan JSON now. No other text.")
    return "\n".join(parts)


_PLAN_ACTIONS = {
    "OPEN_APP", "OPEN_URL", "SEARCH_WEB", "FOCUS_WINDOW", "CLICK", "TYPE",
    "KEY", "SCROLL", "SHELL", "WAIT",
}


def parse_plan_steps(text: str) -> list[dict] | None:
    """Tolerant plan parser: accepts fenced/raw JSON, {"steps":[...]} or a bare
    list, string items or {task,title,text,step} dicts. Returns up to 8 clean
    steps, or None when nothing usable is found (caller uses the fallback)."""
    t = str(text or "").strip()
    if not t:
        return None
    if t.startswith("```"):
        t = re.sub(r"^```(?:json)?\s*", "", t, flags=re.I)
        t = re.sub(r"\s*```\s*$", "", t).strip()
    obj = None
    try:
        obj = json.loads(t)
    except json.JSONDecodeError:
        a, b = t.find("{"), t.rfind("}")
        if 0 <= a < b:
            try:
                obj = json.loads(t[a:b + 1])
            except json.JSONDecodeError:
                obj = None
        if obj is None:
            a, b = t.find("["), t.rfind("]")
            if 0 <= a < b:
                try:
                    obj = json.loads(t[a:b + 1])
                except json.JSONDecodeError:
                    obj = None
    if isinstance(obj, dict):
        raw_steps = obj.get("steps") or obj.get("plan") or obj.get("tasks") or []
    elif isinstance(obj, list):
        raw_steps = obj
    else:
        return None
    steps: list[dict] = []
    last_task = ""
    for item in raw_steps:
        if isinstance(item, str):
            task, act = item.strip(), ""
        elif isinstance(item, dict):
            task = str(item.get("task") or item.get("title") or item.get("text") or item.get("step") or "").strip()
            act = str(item.get("action") or item.get("kind") or "").upper().strip()
        else:
            continue
        if not task or task.lower() == last_task:
            continue
        if act not in _PLAN_ACTIONS:
            act = ""
        steps.append({"task": task[:120], "action": act})
        last_task = task.lower()
        if len(steps) >= 8:
            break
    return steps or None


# --------------------------------------------------------------------------
# Fallback template (the original deterministic blueprint, kept verbatim)
# --------------------------------------------------------------------------
def fallback_raw_steps(goal: str, mode: str) -> list[tuple[str, str | None, str]]:
    """(legacy_agent, worker_or_None, task) — the pre-Phase-2 template, so any
    planner failure still shows the exact same familiar নকশা instantly."""
    low = (goal or "").lower()
    raw: list[tuple[str, str | None, str]] = [
        ("NEXUS_PLANNER", "PLANNER", f"নকশা তৈরি ও কাজ ভাগ: {(goal or '')[:60]}")
    ]
    if mode == "AGENT":
        raw.append(("GUARDIAN_CORE", "CHECKER", "নিরাপত্তা পরিকল্পনা (সব ধাপে নজর)"))
    wants_open = any(w in low for w in ("খোল", "open", "চালু", "launch", "visit", "ওয়েবসাইট", "সাইটে যাও"))
    wants_click = any(w in low for w in ("ক্লিক", "click", "ট্যাপ", "tap", "বোতাম"))
    wants_search = any(w in low for w in ("সার্চ", "search", "খোঁজ", "find", "দেখাও"))
    wants_type = any(w in low for w in ("লিখ", "type", "write", "পাঠা", "send", "মেসেজ", "message", "বার্তা"))
    if wants_open:
        raw.append(("EXECUTOR_BOT", None, "অ্যাপ/পেজ খোলা"))
    raw.append(("SPECTRA_VISION", "CHECKER", "স্ক্রিন দেখে সঠিক জায়গা চেনা"))
    did_something = wants_open
    if wants_click:
        raw.append(("EXECUTOR_BOT", "APP_WORKER", "নাম/বাটনে ক্লিক করে এগিয়ে যাওয়া"))
        did_something = True
    if wants_search:
        raw.append(("EXECUTOR_BOT", "BROWSER_WORKER", "সার্চ করে ফলাফল আনা"))
        did_something = True
    if wants_type:
        raw.append(("EXECUTOR_BOT", "APP_WORKER", "একবার লিখে পাঠানো (COUNT RULE)"))
        did_something = True
    if not did_something:
        raw.append(("EXECUTOR_BOT", "APP_WORKER", "কাজটি করা"))
    raw.append(("SPECTRA_VISION", "CHECKER", "ফলাফল যাচাই করা"))
    return raw


def _plan_raw_steps(goal: str, mode: str, plan_steps: list[dict]) -> list[tuple[str, str | None, str]]:
    raw: list[tuple[str, str | None, str]] = [
        ("NEXUS_PLANNER", "PLANNER", f"নকশা তৈরি ও কাজ ভাগ: {(goal or '')[:60]}")
    ]
    if mode == "AGENT":
        raw.append(("GUARDIAN_CORE", "CHECKER", "নিরাপত্তা পরিকল্পনা (সব ধাপে নজর)"))
    for item in (plan_steps or [])[:8]:
        task = str((item or {}).get("task") or "").strip()
        if not task:
            continue
        act = str((item or {}).get("action") or "").upper().strip()
        worker = infer_worker(task=task, action=act, goal=goal)
        raw.append((LEGACY_FOR_WORKER.get(worker, "EXECUTOR_BOT"), worker, task))
    raw.append(("SPECTRA_VISION", "CHECKER", "ফলাফল যাচাই করা"))
    return raw


# --------------------------------------------------------------------------
# Task Divider output: the blueprint dict (legacy fields + 9-agent fields)
# --------------------------------------------------------------------------
def make_blueprint(goal: str, mode: str, plan_steps: list[dict] | None = None) -> dict:
    """Planner plan (when given) or fallback template -> divided blueprint.

    Every step carries: agent (legacy squad id for the old HUD), worker
    (9-agent role id), worker_label (Bangla display name), task, status
    ("pending" -> "running" -> "done"/"failed"), parallel_ok and batch.
    """
    raw = _plan_raw_steps(goal, mode, plan_steps) if plan_steps else fallback_raw_steps(goal, mode)
    steps: list[dict] = []
    batch = 0
    prev_par = False
    for legacy, worker, task in raw:
        worker = worker or infer_worker(task=task, goal=goal)
        par = is_parallel_ok(task, worker)
        if not steps or not (par and prev_par):
            batch += 1
        steps.append({
            "agent": legacy,
            "worker": worker,
            "worker_label": agent_name(worker),
            "task": task,
            "status": "pending",
            "parallel_ok": par,
            "batch": batch,
        })
        prev_par = par
    return {
        "goal": goal or "",
        "mode": mode or "",
        "status": "planning",
        "current": 0,
        "planner": "PLANNER",
        "divider": "TASK_DIVIDER",
        "source": "planner" if plan_steps else "fallback",
        "steps": steps,
    }


# --------------------------------------------------------------------------
# Checker Agent: verify one executed step (pure rules, no extra API call)
# --------------------------------------------------------------------------
def check_step(action: dict, outcome: str, obs: dict, file_exists: bool | None = None) -> tuple[bool | None, str]:
    """Verify a step from its outcome + the NEXT observation (already fetched
    by the loop — zero extra model calls, so speed is unchanged).

    Returns (ok, reason): True = verified, False = clearly failed,
    None = not enough evidence (the caller treats it as a soft pass).
    """
    act = str((action or {}).get("action") or "").upper()
    out = str(outcome or "")
    if out.startswith("FAILED"):
        return False, out[:140]
    obs = obs or {}
    windows = [str(w) for w in (obs.get("windows") or [])]
    active = str(obs.get("active_window") or "")
    hay = " | ".join(windows + ([active] if active else [])).lower()

    def _tokens_of(text: str) -> list[str]:
        cleaned = re.sub(r"\.(exe|com|org|net)$", "", str(text or "").lower())
        cleaned = re.sub(r"[^a-z0-9 ]", " ", cleaned)
        return [tok for tok in cleaned.split() if len(tok) >= 4]

    def _visible(text: str) -> bool | None:
        toks = _tokens_of(text)
        if not toks or not hay:
            return None
        return any(tok in hay for tok in toks)

    if act == "FILE_WRITE":
        if file_exists is True:
            return True, "file verified on disk"
        if file_exists is False:
            return False, "file not found after write"
        return True, out[:80]
    if act == "OPEN_APP":
        m = _visible(str(action.get("name") or action.get("package_name") or ""))
        if m is True:
            return True, "app window visible"
        if m is False:
            return False, f"app window not visible: {action.get('name') or action.get('package_name')}"
        return None, "inconclusive"
    if act == "OPEN_URL":
        m = _visible(str(action.get("url") or ""))
        if m is True:
            return True, "page window visible"
        if m is False:
            return False, f"page window not visible: {action.get('url')}"
        return None, "inconclusive"
    if act == "SEARCH_WEB":
        m = _visible(str(action.get("query") or ""))
        if m is True:
            return True, "search results visible"
        if m is False:
            return False, f"search page not visible: {action.get('query')}"
        return None, "inconclusive"
    if act == "FOCUS_WINDOW":
        toks = _tokens_of(str(action.get("title") or ""))
        if toks and active:
            ok = any(tok in active.lower() for tok in toks)
            return (True, "window focused") if ok else (False, f"window not focused: {action.get('title')}")
        return None, "inconclusive"
    return True, "outcome ok"
