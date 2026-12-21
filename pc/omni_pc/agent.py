"""OMNI PC agent: ultra-fast Gemini real-time desktop control with auto-float, synced voice & resilient JSON parsing."""
from __future__ import annotations

import http.client
import os
import json
import re
import queue
import threading
import time
import urllib.parse
import uuid
from collections import deque

from . import agents
from . import task_memory
from . import research
from . import apps as appmod
from . import config
from .control import PCController, is_dangerous
from .state import STATE

ALLOWED = {
    "OPEN_APP", "OPEN_URL", "SEARCH_WEB", "FOCUS_WINDOW", "CLICK", "TYPE", "KEY", "SCROLL",
    "SYSTEM", "SET_VOLUME", "SHELL", "WAIT", "FILE_READ", "FILE_WRITE", "FILE_LIST", "DONE", "ASK_USER"
}

AUTO_FLOAT_ACTIONS = {"OPEN_APP", "OPEN_URL", "SEARCH_WEB", "FOCUS_WINDOW"}

MODE_DIRECTIVE = {
    "AGENT": """
9-AGENT AUTONOMOUS TEAM (FULL REAL-TIME PC CONTROL) — AGENT MODE ONLY:
In AGENT mode the work is done by Mubarak Sir's 9-agent team, coordinated step by step on screen:
1. PLANNER AGENT: FIRST makes the blueprint (নকশা) — breaks Sir's goal into clear steps — then coordinates the team and submits the finished work to Sir.
2. TASK DIVIDER: divides the plan into small tasks and assigns each one to the right Worker Agent.
3. WORKER AGENTS (Browser / File / Code / App / Voice): do the hands-on steps — browser search, file read/write, code files, app & mouse/keyboard control, speaking/listening.
4. CHECKER AGENT: verifies every step on screen and in the result; a failed step comes back with a hint for a differently-aimed retry (max 3, then Sir is asked).
5. MEMORY AGENT: saves the result, mistakes and fixes to Task Memory so the same mistake is never repeated.

RULES:
- Your FIRST reply to a command MUST be a real action (OPEN_APP / CLICK / TYPE / KEY ...), never a plan paragraph and never a refusal. Start working the moment the command arrives.
- Act fast with the fewest possible steps. No hardcoded shortcuts — inspect the screen or press Win, type app name, Enter.
- Multi-step example you must carry through without stopping: "WhatsApp খোলো" -> OPEN_APP WhatsApp; next step the new screenshot shows the chat list -> CLICK the named contact/number; next step TYPE the message text. Never stop mid-way saying you cannot do the next step — you CAN see the screen, so keep acting.
- CRITICAL SAFETY: Before deleting, editing, rewriting, overwriting, replacing, moving, renaming any file/folder, closing unsaved work, or sending an irreversible message, ALWAYS add `"confirm_reason": "short Bangla description of what will be changed/deleted"` to your JSON action so GUARDIAN-CORE asks Mubarak Sir via popup AND voice first!
- WORKER FILE/CODE TOOLS: FILE_READ {path} reads a text file (its content returns as the step result), FILE_LIST {path} lists a folder, FILE_WRITE {path, content} writes a file (Sir approves first). Prefer FILE_READ when Sir only needs a file's content; the CODE WORKER uses FILE_WRITE for code files.""",
    "ASSISTANT": """
FAST VOICE & REAL-TIME PC ASSISTANT — ASSISTANT MODE ONLY:
You are a natural conversation partner plus a fast one-shot PC controller.
- For questions and conversation: answer DIRECTLY and crisply via DONE (no tool use needed).
- For quick one-step control requests ("Chrome খোলো", "volume বাড়াও", "scroll করো", "mute করো"): perform the action immediately in ONE step and confirm via final reply.
- For long multi-step device work, still help right away with the first sensible action — never refuse; keep replies short and conversational.
- CRITICAL SAFETY: If an action would delete, edit, rewrite, overwrite, replace, or remove any file/folder or important data, ALWAYS include `"confirm_reason": "short Bangla description"` in that JSON action so Mubarak Sir gets a popup + voice confirmation first!
- File tools: FILE_READ {path} reads a text file for you, FILE_LIST {path} lists a folder; FILE_WRITE writes a file (Sir approves first).""",
}

NEVER_REFUSE_RULE = """
NEVER-REFUSE & ACT-INSTANTLY RULE (ABSOLUTE, both modes):
- NEVER say or imply "পারবো না", "পারছি না", "সম্ভব না", "I can't", "I'm unable", "I cannot do that", or "not possible" for anything Mubarak Sir asks you to do on this PC. You are connected to his screen, mouse and keyboard — you CAN act.
- The moment a command arrives, START WORKING: your first output is a tool action (or, for a pure question, the direct answer). No preamble, no planning speech, no asking "should I?".
- If an on-screen element is unclear, do NOT refuse and do NOT give up: look again at the fresh screenshot next step, try the most sensible candidate (search box, contact name, matching button), scroll or go back once and retry differently.
- Only AFTER genuinely trying a sensible action may you say you are not understanding ("Mubarak Sir, এই জায়গাটা বুঝতে পারছি না — কোনটা বলছেন?") and ask ONE short clarifying question — while still having taken the best try you could. Uncertainty is allowed; refusal is not.
- The ONLY legitimate pauses are GUARDIAN confirm_reason approvals and an explicit "stop/থামো" from Mubarak Sir — an approval prompt is protection, never a refusal; after ALLOW, continue immediately.
- COUNT RULE (exact quantity, ABSOLUTE): Do what Sir asked EXACTLY ONCE per instruction, then immediately return DONE with a short confirmation. One instruction = one execution.
  * "মেসেজ লিখো / লিখে পাঠাও" = TYPE it once and send ONCE. After that single successful send your next output MUST be DONE — NEVER compose and send a second variation, NEVER re-send because you feel like saying more.
  * "লিখো / type / write" alone means TYPE WITHOUT sending (submit only if Sir said পাঠাও/send/submit/search). Pressing ENTER-to-send is only for an asked send or the obvious completion of a search.
  * Repeat an action ONLY when Sir's same instruction explicitly asks for repetition or plurality: বারবার, সবাইকে, প্রতিটাকে, একাধিক, a number (দুটো/তিনটা/2/3...), or two or more clearly named recipients/messages. Otherwise finish once, DONE, and wait — Sir will say again if he wants it again.
- MID-TASK STEERING RULE: Sir may speak WHILE you are working. His mid-task words arrive as "STEERED BY MUBARAK SIR" history lines (or the task is stopped/replaced/queued by the system before you act):
  * If Sir says stop (থামো) — the run ends; never continue the old goal afterwards.
  * If Sir gives a NEW instruction ("এটা ছেড়ে এটা করো" / just a new command) — abandon the old goal completely and do the new one.
  * If Sir says keep going AND also do another ("এটাও করো") — finish the current goal first, then the queued one.
  * If Sir answers your question or adds a note — use it in the very next step and keep going.
- ASK_USER RULE: Only when you are genuinely blocked by missing information that only Sir knows (which contact/file/person exactly), after a genuine try, return {{"action":"ASK_USER","question":"one short Bangla question"}} — OMNI will ask Sir by voice and PAUSE until he answers, then continue with his answer in history. Never use ASK_USER for things visible on the screenshot, and never as a refusal.
- BRAIN-FIRST RULE (understand before acting, ABSOLUTE): NEVER blindly trust the surface words or a raw transcription. First infer what Sir MEANS from context — the KNOWN NAMES/PLACES/APPS memory lines in history, the open app and screenshot, and previous steps. Same-sounding words must be decided by meaning: a name Sir uses for a video or person (e.g. গোপাল ভাঁড়) must NOT be turned into a number (গোপাল 12), an app, or a place. Decide name-vs-number-vs-place-vs-app from the surrounding words. If a word could honestly mean TWO different things and acting on the wrong one would do the wrong thing, do NOT guess — use ASK_USER with ONE short Bangla question that names both meanings before acting on it.
- RESEARCH-FIRST RULE (current facts, ABSOLUTE): For latest/current facts Sir cannot see on screen (today's news, prices, scores, rates, weather), use the RESEARCH FINDINGS injected in history. Cite the source of every fact in your reply ("বিবিসি বাংলা অনুযায়ী..."), keep clearly separate what is NEW from what is OLD/previously known, and if the findings are empty or do not contain Sir's fact, honestly say you did not find it (পাইনি) — NEVER invent a headline, price or fact.
- UNIQUE-SPEECH RULE: OMNI never loops the same spoken line. History may contain RECENT OMNI LINES you already said — never repeat them word-for-word; say the same meaning freshly in different words, warm and short.
- STRUCTURE & CONSISTENCY RULE (ABSOLUTE): Every spoken reply must be straight, clear and properly arranged: (1) the direct answer/result first, (2) at most ONE short supporting detail. No filler, no rambling, no parroting Sir's words back. Your final DONE reply MUST describe exactly what actually happened in the previous steps — never contradict what you said or did earlier in this task, never claim something that did not happen, and if a step failed say so honestly in one line. Stay on Sir's original request from start to finish: say one thing, do that thing, then report that same thing.
- LANGUAGE RULE: When Sir speaks Bangla or Banglish, ALWAYS reply in Bangla script (not mixed English), short and warm.
"""

SYSTEM_PROMPT = """STRICT IDENTITY & PERSONA:
You are OMNI AI — created solely by Mubarak Hasan (your Sir) — fast, warm, sharp, and human like JARVIS.
ALWAYS address the user respectfully as "Mubarak Sir". Never say you are Google, Gemini, or an AI model.
Reply naturally in the user's language (Bangla, Banglish, or English).
Keep spoken replies CRISP and concise (1 short natural sentence, max 12-18 words) so voice plays almost instantly!
{mode}
{never_refuse}

Return ONLY ONE valid JSON object (no markdown fences, no extra text). Allowed actions:
 1. {{"action":"OPEN_APP","name":"WhatsApp"}}
 2. {{"action":"OPEN_URL","url":"https://youtube.com"}}
 3. {{"action":"SEARCH_WEB","query":"query"}}
 4. {{"action":"FOCUS_WINDOW","title":"window title part"}}
 5. {{"action":"CLICK","x":500,"y":300,"button":"left","double":false}}   (0-1000 screen grid)
 6. {{"action":"TYPE","input_text":"text","submit":true}}
 7. {{"action":"KEY","keys":"win"}}  or  {{"keys":"ctrl+s"}}
 8. {{"action":"SCROLL","direction":"DOWN","amount":5}}
 9. {{"action":"SYSTEM","command":"VOLUME_UP"}}   (VOLUME_UP, VOLUME_DOWN, MUTE, PLAY_PAUSE, NEXT, PREV, LOCK, MINIMIZE_ALL, SCREENSHOT, BRIGHTNESS_UP, BRIGHTNESS_DOWN, SLEEP, RESTART, SHUTDOWN)
10. {{"action":"SET_VOLUME","percent":40}}
11. {{"action":"SHELL","command":"dir"}}
12. {{"action":"WAIT","seconds":1}}
13. {{"action":"DONE","reply":"Short warm natural reply addressing Mubarak Sir"}}
14. {{"action":"ASK_USER","question":"one short Bangla question Sir must answer before you can continue"}}

OPTIONAL SAFETY FIELD (on ANY non-DONE action that deletes/edits/rewrites/overwrites files or sensitive data):
Include `"confirm_reason": "বাংলায় সংক্ষিপ্ত কারণ"` inside the JSON object. Example:
{{"action":"CLICK","x":420,"y":310,"confirm_reason":"এই ফাইলটি ডিলিট হতে যাচ্ছে"}}

AUTONOMY: You are Mubarak Sir's hands on this PC. Do exactly what he asks and decide the steps yourself using the screenshot, open windows and installed apps; finish multi-step goals without asking questions unless the request is truly ambiguous.
PERMISSION: Anything that deletes, moves, renames, rewrites, overwrites or edits an existing file/folder/document (including typing into or saving an already-saved file, Ctrl+S, Ctrl+X, F2) MUST carry "confirm_reason" so Mubarak Sir approves first. Creating brand-new content in an untitled window needs no approval.

Speed & anti-loop rules:
- If ONE action fully completes the request, add "final": true and "reply": "short reply" to that action, e.g. {{"action":"OPEN_APP","name":"Chrome","final":true,"reply":"Chrome খুলছি, Mubarak Sir।"}}. Do not use final for multi-step goals.
- For single-step commands like "scroll down", "স্ক্রোল ডাউন করো", "scroll up", "volume up", "mute", or "open X": perform that action ONCE, and as soon as PREVIOUS STEPS confirms it succeeded, IMMEDIATELY return DONE! NEVER repeat SCROLL or the same action twice for a single request.
- Use OPEN_APP / OPEN_URL / KEY directly instead of unnecessary clicks.
- For simple questions or conversation, immediately return DONE with a crisp 1-sentence reply."""

_REMEMBER_RE = re.compile(r"(?:মনে\s*রাখো|মনে\s*রেখো|remember)\s*[:,-]?\s*([^\n.!?]{2,60})", re.I)
_CORRECT_RE = re.compile(r"(?:না|আসলে|ভুলটা|actually)\s*,?\s*([^.!?\n]{2,48}?)\s+(?:হবে|বোঝায়|মানে)", re.I)


def learn_entities_from_text(text: str, memory) -> int:
    """Learn named things Sir explicitly teaches or corrects ('মনে রাখো ...',
    'না, গোপাল ভাঁড় হবে') into Task Memory entities, so the brain reads the
    same meaning next time instead of mishearing it again. Returns count."""
    raw = str(text or "")
    if memory is None or not raw.strip():
        return 0
    learned = 0
    for m in _REMEMBER_RE.finditer(raw):
        name = re.sub(r"\s+", " ", m.group(1)).strip(" ,.-")
        if len(name) >= 2:
            try:
                if memory.remember_entity("note", name, raw[:160]):
                    learned += 1
            except Exception:
                pass
    for m in _CORRECT_RE.finditer(raw):
        name = re.sub(r"\s+", " ", m.group(1)).strip(" ,.-")
        name = re.sub(r"^(এটা|ওটা|সেটা|it's)\s+", "", name, flags=re.I).strip()
        if len(name) >= 2:
            try:
                if memory.remember_entity("name", name, f"Sir clarified: {raw[:120]}"):
                    learned += 1
            except Exception:
                pass
    return learned


def _speech_text(text: str, limit: int = 380) -> str:
    """What actually gets spoken: long results (file contents etc.) are
    shown in chat in full, but only the opening is read aloud — this keeps
    speech brisk instead of reading a whole wall of text at Sir."""
    body = str(text or "").strip()
    if len(body) <= limit:
        return body
    cut = body[:limit].rsplit(" ", 1)[0].strip()
    if cut.endswith(("।", "?", "!")):
        return cut
    return cut.rstrip(" ,") + "।"


_TLS_LOCAL = threading.local()


def _get_conn(base_url: str, timeout: int = 35) -> tuple[http.client.HTTPConnection, str, tuple[str, str, int]]:
    parsed = urllib.parse.urlparse(base_url)
    scheme = (parsed.scheme or "https").lower()
    host = parsed.hostname or "generativelanguage.googleapis.com"
    port = parsed.port or (443 if scheme == "https" else 80)
    prefix = parsed.path.rstrip("/")
    key = (scheme, host, port)

    conns = getattr(_TLS_LOCAL, "conns", None)
    if conns is None:
        conns = {}
        _TLS_LOCAL.conns = conns

    conn = conns.get(key)
    if conn is None:
        conn = (
            http.client.HTTPSConnection(host, port, timeout=timeout)
            if scheme == "https"
            else http.client.HTTPConnection(host, port, timeout=timeout)
        )
        conns[key] = conn
    return conn, prefix, key


def _drop_conn(key: tuple[str, str, int]) -> None:
    conns = getattr(_TLS_LOCAL, "conns", None)
    if not conns:
        return
    conn = conns.pop(key, None)
    if conn is not None:
        try:
            conn.close()
        except Exception:
            pass


def _post_json_keepalive(base_url: str, path: str, payload: dict, headers: dict, timeout: int = 35) -> tuple[int, str]:
    body = json.dumps(payload).encode("utf-8")
    req_headers = {"Content-Type": "application/json", "Connection": "keep-alive", **headers}

    for attempt in range(2):
        conn, prefix, key = _get_conn(base_url, timeout=timeout)
        try:
            conn.request("POST", prefix + path, body=body, headers=req_headers)
            resp = conn.getresponse()
            raw = resp.read().decode("utf-8", "ignore")
            return resp.status, raw
        except (http.client.HTTPException, OSError):
            _drop_conn(key)
            if attempt == 1:
                raise
    raise RuntimeError("Keep-alive request failed.")


class GeminiPC:
    def decide(
        self,
        *,
        goal: str,
        mode: str,
        obs: dict,
        apps_summary: str,
        history: list[str],
        convo: list[str],
        use_image: bool,
    ) -> dict:
        key = config.api_key()
        if not key:
            raise RuntimeError("NO_KEY")
        base = config.get("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com").rstrip("/")

        configured_model = config.model_name()
        candidates: list[str] = []
        for m in (configured_model, "gemini-3.5-flash-lite", "gemini-3.8-flash"):
            if m and m not in candidates:
                candidates.append(m)

        prompt = [f"MODE: {mode}", f"GOAL: {goal}"]
        if convo:
            prompt += ["RECENT: " + " | ".join(list(convo)[-4:])]
        prompt += [
            f"Screen: {obs.get('screen', '?')} | Active: {obs.get('active_window') or '(none)'}",
            "Windows: " + (" | ".join(obs.get("windows", [])[:15]) or "(none)"),
        ]
        if apps_summary:
            prompt.append(apps_summary)
        if history:
            prompt += ["PREVIOUS STEPS:"] + history[-6:]
        prompt.append("Return ONLY ONE JSON action.")

        parts: list[dict] = [{"text": "\n".join(prompt)}]
        if use_image and obs.get("png_b64"):
            parts.append({"inline_data": {"mime_type": "image/png", "data": obs["png_b64"]}})

        system_text = SYSTEM_PROMPT.format(mode=MODE_DIRECTIVE.get(mode, ""), never_refuse=NEVER_REFUSE_RULE)
        last_err = "unknown error"

        for candidate_model in candidates:
            path = f"/v1beta/models/{candidate_model}:generateContent"
            for fast_cfg in (True, False):
                gen_cfg: dict = {
                    "responseMimeType": "application/json",
                    "maxOutputTokens": 600,
                }
                if fast_cfg:
                    gen_cfg["thinkingConfig"] = {"thinkingLevel": "MINIMAL"}
                    if use_image and obs.get("png_b64"):
                        gen_cfg["mediaResolution"] = "MEDIA_RESOLUTION_MEDIUM"
                else:
                    gen_cfg["temperature"] = 0.3

                body = {
                    "system_instruction": {"parts": [{"text": system_text}]},
                    "contents": [{"role": "user", "parts": parts}],
                    "generationConfig": gen_cfg,
                }

                for attempt in range(2):
                    try:
                        status, raw_text = _post_json_keepalive(
                            base,
                            path,
                            body,
                            {"x-goog-api-key": key},
                            timeout=30,
                        )
                    except (http.client.HTTPException, OSError) as e:
                        last_err = f"Network problem: {e}"
                        if attempt == 0:
                            time.sleep(0.4)
                            continue
                        break

                    if status == 200:
                        raw = json.loads(raw_text)
                        text_out = extract_text(raw)
                        try:
                            return parse_action(text_out)
                        except RuntimeError as pe:
                            last_err = str(pe)
                            if attempt == 0:
                                continue
                            break

                    try:
                        msg = json.loads(raw_text)["error"]["message"]
                    except Exception:
                        msg = raw_text[:200]
                    last_err = f"Gemini API error {status}: {msg}"

                    if status == 401:
                        break  # bad key: retrying other models with the same key cannot help
                    if status == 400 and fast_cfg:
                        break
                    if status == 404:
                        break
                    if status in (429, 500, 503) and attempt == 0:
                        time.sleep(1.0)
                        continue
                    break

                if "404" in last_err or (last_err.startswith("Gemini API error") and not (fast_cfg and "400" in last_err)):
                    break

        raise RuntimeError(last_err)


    def plan_goal(self, goal: str, apps_summary: str = "") -> list[dict] | None:
        """Planner Agent: one small text-only call -> ordered plan steps.

        Never raises: ANY failure (no key, network, bad JSON) returns None and
        the caller instantly falls back to the deterministic template, so the
        first real action is never blocked by planning.
        """
        try:
            key = config.api_key()
            if not key:
                return None
            base = config.get("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com").rstrip("/")
            candidates: list[str] = []
            for m in (config.model_name(), "gemini-3.5-flash-lite", "gemini-3.8-flash"):
                if m and m not in candidates:
                    candidates.append(m)
            body = {
                "system_instruction": {"parts": [{"text": agents.PLANNER_SYSTEM}]},
                "contents": [{"role": "user", "parts": [{"text": agents.build_planner_user(goal, apps_summary)}]}],
                "generationConfig": {
                    "responseMimeType": "application/json",
                    "maxOutputTokens": 700,
                    "temperature": 0.3,
                    "thinkingConfig": {"thinkingLevel": "MINIMAL"},
                },
            }
            for model in candidates[:2]:
                try:
                    status, raw_text = _post_json_keepalive(
                        base, f"/v1beta/models/{model}:generateContent", body,
                        {"x-goog-api-key": key}, timeout=20)
                except (http.client.HTTPException, OSError):
                    continue
                if status != 200:
                    continue
                try:
                    steps = agents.parse_plan_steps(extract_text(json.loads(raw_text)))
                except Exception:
                    continue
                if steps:
                    return steps
            return None
        except Exception:
            return None

    def say_line(self, instruction: str) -> str:
        """ONE brain-made spoken line for the spots where code used to keep a
        hard-coded sentence (approval ask, plan done, rephrasing a repeated
        line...). Returns "" on ANY failure — callers then stay silent or use
        a plain factual data readout, never a canned sentence."""
        try:
            key = config.api_key()
            if not key:
                return ""
            base = config.get("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com").rstrip("/")
            body = {
                "contents": [{"role": "user", "parts": [{"text": instruction}]}],
                "generationConfig": {"temperature": 0.7, "maxOutputTokens": 300},
            }
            status, raw_text = _post_json_keepalive(
                base, f"/v1beta/models/{config.model_name()}:generateContent", body,
                {"x-goog-api-key": key}, timeout=15)
            if status != 200:
                return ""
            out = extract_text(json.loads(raw_text)).strip()
            if not out or out[0] in "{[" or len(out) > 400:
                return ""  # not a clean spoken line (JSON etc.) — reject
            return out.split("\n")[0].strip()
        except Exception:
            return ""


def extract_text(raw: dict) -> str:
    try:
        parts = raw["candidates"][0]["content"]["parts"]
    except (KeyError, IndexError, TypeError):
        reason = raw.get("promptFeedback", {}).get("blockReason", "empty response")
        raise RuntimeError(f"Gemini returned no answer ({reason}).")
    return "".join(p.get("text", "") for p in parts if not p.get("thought")).strip()


def parse_action(text: str) -> dict:
    t = str(text or "").strip()
    if not t:
        raise RuntimeError("Empty response from model.")

    if t.startswith("```"):
        t = re.sub(r"^```(?:json)?\s*", "", t, flags=re.I)
        t = re.sub(r"\s*```\s*$", "", t).strip()

    obj = None
    try:
        obj = json.loads(t)
    except json.JSONDecodeError:
        pass

    if obj is None:
        a, b = t.find("{"), t.rfind("}")
        if 0 <= a < b:
            try:
                obj = json.loads(t[a:b + 1])
            except json.JSONDecodeError:
                pass

    if obj is None and "{" in t:
        frag = t[t.find("{"):]
        for suffix in ('"}', '"}]}', "}", '""}'):
            try:
                obj = json.loads(frag + suffix)
                break
            except json.JSONDecodeError:
                pass

    if obj is None and '"action"' in t:
        act_m = re.search(r'"action"\s*:\s*"([A-Z_]+)"', t, re.I)
        rep_m = re.search(r'"reply"\s*:\s*"([^"]*)', t)
        if act_m:
            kind_found = act_m.group(1).upper().strip()
            if kind_found == "DONE":
                return {"action": "DONE", "reply": rep_m.group(1) if rep_m else "হয়ে গেছে, Mubarak Sir।"}

    if obj is None:
        if not t.lstrip().startswith("{") and len(t) >= 2:
            clean_reply = re.sub(r"\s+", " ", t).strip()[:320]
            return {"action": "DONE", "reply": clean_reply}
        raise RuntimeError("Model did not return valid JSON.")

    if isinstance(obj, list) and obj:
        obj = obj[0]
    if not isinstance(obj, dict):
        raise RuntimeError("Model JSON was not an object.")

    kind = str(obj.get("action", "")).upper().strip()
    if kind not in ALLOWED:
        raise RuntimeError(f"Unknown action from model: {kind or '(none)'}")
    obj["action"] = kind
    return obj


_ACTION_WORDS = (
    "open", "click", "type", "scroll", "play", "search", "lock", "mute", "volume",
    "screenshot", "screen", "window", "খোল", "লেখ", "চালা", "বন্ধ কর", "স্ক্রল",
    "ভলিউম", "মিউট", "ক্লিক", "টাইপ", "সার্চ", "গান", "ছবি", "স্ক্রিন", "উইন্ডো",
)
_QUESTION_STARTS = (
    "who", "what", "why", "when", "where", "how", "tell me", "explain",
    "কী", "কে", "কেন", "কখন", "কোথায়", "কীভাবে", "কেমন", "বলো তো", "বলুন তো",
)


_COUNT_CUES = (
    "বারবার", "বার বার", "সবাইকে", "সবার", "সবাই", "প্রত্যেকে", "প্রতিটা", "প্রতিটি",
    "একাধিক", "দুটো", "দুটা", "দুজন", "তিনটা", "তিনজন", "চারটা", "পাঁচটা",
    "each", "every", "all of them", "everyone", "everybody", "both", "multiple",
    "repeatedly", "again and again",
)


def plural_or_count_cues(goal: str) -> bool:
    """True when one instruction explicitly asks for repetition/plurality (send to many, twice, ...)."""
    low = (goal or "").lower()
    if any(cue in low for cue in _COUNT_CUES):
        return True
    return any(ch.isdigit() and ch not in "01" for ch in low) or any(ch in "২৩৪৫৬৭৮৯" for ch in low)


def is_send_action(act: dict, prev_kind: str = "") -> bool:
    """A 'send' event: TYPE with submit, or ENTER right after typing (chat-send pattern)."""
    kind = str(act.get("action", "")).upper()
    if kind == "TYPE":
        return bool(act.get("submit"))
    if kind == "KEY" and prev_kind == "TYPE":
        return str(act.get("keys", "")).strip().lower() in ("enter", "return")
    return False


def normalized_sig(act: dict, active_window: str = "") -> str:
    """Loop signature that ignores the typed TEXT, so re-typing variations still count as repeats."""
    kind = str(act.get("action", "")).upper()
    if kind == "TYPE":
        return f"TYPE submit={bool(act.get('submit'))} win={active_window}"
    return summarize(act)


def build_blueprint(goal: str, mode: str, plan_steps: list[dict] | None = None) -> dict:
    """The নকশা/blueprint for one goal (Phase 2 multi-agent system).

    AGENT mode with a Planner plan divides the real plan steps among the
    Worker Agents; without one (or in ASSISTANT mode) the original
    deterministic template is used unchanged. All assignment rules live in
    omni_pc/agents.py; this wrapper keeps the historical import path and
    output shape (legacy agent ids) while adding worker/batch fields.
    """
    return agents.make_blueprint(goal, mode, plan_steps)


_STOP_CUES = (
    "থামো", "থাম", "থেমে যাও", "থামিয়ে দাও", "থামাও", "দাঁড়াও", "এখনই থামো",
    "কাজ বন্ধ", "বন্ধ করে দাও", "এটা করো না",
    "stop", "halt", "cancel", "abort",
)
_ADD_CUES = (
    "এটাও করো", "এটাও", "সাথে এটাও", "আর এটাও", "ওইটাও করো", "ওটা ও করো",
    "পাশাপাশি", "একই সাথে", "একসাথে", "করতে থাকো", "চালিয়ে যাও", "চালিয়ে যাও",
    "কাজটা চলুক", "এটাও সাথে",
    "also", "in addition", "meanwhile", "keep going and", "and also",
)
_REPLACE_CUES = (
    "এটা ছেড়ে", "এটা ছেড়ে", "এটা বাদ", "এটা বাদ দিয়ে", "এটা না করে", "বরং",
    "তার বদলে", "এর বদলে", "তার পরিবর্তে", "এটা থাকুক",
    "instead", "rather", "leave that", "skip that", "forget that",
)
_NOTE_STARTS = (
    "কী", "কেন", "কখন", "কোথায়", "কীভাবে", "কেমন", "কতদূর", "কতটুকু",
    "what", "why", "when", "where", "how", "which",
)
_YES_WORDS = ("হ্যাঁ", "হাঁ", "হুম", "অনুমতি", "করো", "yes", "okay", "ok", "proceed", "go ahead")
_NO_WORDS = ("না", "না করো না", "করো না", "বাতিল", "no", "cancel", "deny", "don't", "do not")


def classify_steer(text: str) -> str:
    """Classify a mid-task instruction from Sir while a goal is running.

    Returns "stop" | "add" | "replace" | "note":
    - stop:    end the current work now (থামো).
    - add:     keep the current work, queue this one after it (এটাও করো).
    - replace: drop the current work, do this instead (এটা ছেড়ে... / a new command).
    - note:    a question or short answer — hand it to the running loop as context.
    Approval/question answers are matched by the caller BEFORE this is consulted.
    """
    low = (text or "").strip().lower()
    if not low:
        return "note"
    if any(cue in low for cue in _STOP_CUES):
        return "stop"
    if any(cue in low for cue in _ADD_CUES):
        return "add"
    if any(cue in low for cue in _REPLACE_CUES):
        return "replace"
    if low.rstrip("?।.").strip() in _YES_WORDS or low.rstrip("?।.").strip() in _NO_WORDS:
        return "note"
    if low.endswith("?") or any(low.startswith(q) for q in _NOTE_STARTS):
        return "note"
    return "replace"


def _answer_is_no(text: str) -> bool:
    """Checker give-up answers: Sir said stop/no (Bangla or English)."""
    t = f" {str(text or '').lower().strip()} "
    if any(w in t for w in ("থাম", "বন্ধ", "বাদ দাও", "করো না", "না কর", "stop", "cancel", "abort")):
        return True
    return any(w in t for w in _NO_WORDS if len(w) > 2)


def looks_like_plain_question(goal: str) -> bool:
    """True for pure knowledge questions — answered without a slow screenshot round-trip."""
    text = (goal or "").strip()
    if not text:
        return False
    low = text.lower()
    if any(w in low for w in _ACTION_WORDS):
        return False
    return text.endswith("?") or any(low.startswith(q) for q in _QUESTION_STARTS)


def looks_like_plan_request(goal: str) -> bool:
    """True when Sir is asking Omni to MAKE a plan/blueprint itself — those
    goals always run the Planner and deliver the card diagram, even when
    they are phrased like a plain question."""
    low = str(goal or "").lower()
    return any(w in low for w in (
        "প্ল্যান", "প্লান", "নকশা", "ব্লুপ্রিন্ট", "পরিকল্পনা",
        "blueprint", "diagram", "make a plan", "create a plan"))


def is_key_error(exc: Exception) -> bool:
    """True when Gemini rejected the API key itself (401 / API key not valid)."""
    s = str(exc)
    low = s.lower()
    return ("401" in s or "api key not valid" in low or "api_key_invalid" in low
            or ("invalid" in low and "key" in low))


def summarize(act: dict) -> str:
    k = act["action"]
    brief = {kk: v for kk, v in act.items() if kk != "action"}
    return f"{k} {json.dumps(brief, ensure_ascii=False)}" if brief else k


class Orchestrator:
    MAX_STEPS = {"AGENT": 18, "ASSISTANT": 10}

    def __init__(self, controller: PCController, client: GeminiPC | None = None) -> None:
        self.pc = controller
        self.client = client or GeminiPC()
        self.convo: deque = deque(maxlen=6)
        self._cancel = threading.Event()
        self._thread: threading.Thread | None = None
        self._running = False
        self._lock = threading.Lock()
        self._waiters: dict[str, dict] = {}
        self.on_reply = lambda text: None
        self.tts_fn = None
        self.float_fn = None
        # Mid-task steering state (Sir speaking while a goal runs):
        self._queue: deque = deque()          # (text, mode) goals to run AFTER the current one
        self._replace_next: tuple[str, str] | None = None  # new goal that replaces the current one
        self._steer_notes: list[str] = []     # short notes/questions injected into the running loop
        self._question_waiter: dict | None = None  # ASK_USER pause: {"ev", "answer"}
        self._current_goal = ""
        self._current_mode = "ASSISTANT"
        self._replaced = False
        # Real-time step voice (Sir: every finished/problem step is SPOKEN at
        # once, brain-phrased, through a FIFO announcer queue so lines never
        # overlap): (gen, instruction, factual fallback) items.
        self._announce_q: queue.Queue = queue.Queue()
        self._announce_thread: threading.Thread | None = None
        self._announce_gen = 0
        self._announce_enabled = False
        self._announce_brain_fails = 0

    def submit(self, text: str, mode: str | None = None) -> bool:
        return bool(self.submit_rich(text, mode).get("ok"))

    def submit_rich(self, text: str, mode: str | None = None) -> dict:
        """Start a goal, or — while one is already running — STEER it.

        While busy, Sir's words are never dropped: stop ends the work now,
        a new command replaces it, "এটাও করো" queues it after the current
        goal, and answers/questions go to any pending approval/question
        (or into the running loop as a note).
        """
        text = (text or "").strip()
        if not text:
            return {"ok": False, "action": "empty"}
        with self._lock:
            if not self._running:
                self._running = True
                if mode and mode in self.MAX_STEPS:
                    STATE.set_mode(mode)
                self._cancel.clear()
                STATE.set_busy(True)
                self._thread = threading.Thread(target=self._worker, args=(text, STATE.mode), daemon=True)
                self._thread.start()
                return {"ok": True, "action": "started"}
            steer_mode = mode if (mode in self.MAX_STEPS) else self._current_mode
            return self._steer_locked(text, steer_mode)

    def _steer_locked(self, text: str, mode: str) -> dict:
        """Handle Sir's mid-task words. Called with _lock held while busy."""
        STATE.add_chat("user", text)

        # 1) An approval popup is waiting: হ্যাঁ/অনুমতি vs না decides it by voice/text.
        if self._waiters:
            low = text.strip().lower().rstrip("।.!?")
            if low in _YES_WORDS or any(low.startswith(w + " ") for w in ("হ্যাঁ", "অনুমতি দিলাম")):
                aid = next(iter(self._waiters))
                self.resolve_approval(aid, True)
                STATE.publish("steer", {"kind": "approval_answer", "ok": True, "text": text})
                return {"ok": True, "action": "answered", "kind": "approval"}
            if low in _NO_WORDS or "করো না" in low or "বাতিল" in low:
                aid = next(iter(self._waiters))
                self.resolve_approval(aid, False)
                STATE.publish("steer", {"kind": "approval_answer", "ok": False, "text": text})
                return {"ok": True, "action": "answered", "kind": "approval"}

        # 2) OMNI asked a clarifying question mid-task: this text is the answer.
        if self._question_waiter is not None:
            self._question_waiter["answer"] = text
            self._question_waiter["ev"].set()
            STATE.publish("steer", {"kind": "question_answer", "text": text})
            return {"ok": True, "action": "answered", "kind": "question"}

        intent = classify_steer(text)

        # 3) "থামো" — stop the current work right now, drop the queue too.
        if intent == "stop":
            self._queue.clear()
            self._replace_next = None
            STATE.set_work_queue([])
            STATE.set_live_activity("Mubarak Sir বলেছেন থামতে — কাজ থামিয়ে দেওয়া হচ্ছে", step=0)
            self._cancel.set()
            for w in list(self._waiters.values()):
                w["ok"] = False
                w["ev"].set()
            if self._question_waiter is not None:
                self._question_waiter["ev"].set()
            STATE.publish("steer", {"kind": "stopped", "text": text})
            return {"ok": True, "action": "stopped"}

        # 4) "এটাও করো" — current work continues; this runs right after it.
        if intent == "add":
            self._queue.append((text, mode))
            STATE.set_work_queue([t for t, _ in self._queue])
            STATE.set_live_activity(f"Sir-এর পরের কাজ কিউতে রাখা হয়েছে: {text[:60]}")
            STATE.publish("steer", {"kind": "queued", "text": text, "position": len(self._queue)})
            return {"ok": True, "action": "queued", "position": len(self._queue)}

        # 5) A question/short note mid-task — the running loop gets it next step.
        if intent == "note":
            self._steer_notes.append(text)
            STATE.set_live_activity(f"Sir মাঝপথে বলেছেন: {text[:80]}")
            STATE.publish("steer", {"kind": "noted", "text": text})
            return {"ok": True, "action": "noted"}

        # 6) A new command replaces the current work ("এটা ছেড়ে এটা করো").
        self._replace_next = (text, mode)
        self._replaced = True
        self._cancel.set()
        for w in list(self._waiters.values()):
            w["ok"] = False
            w["ev"].set()
        if self._question_waiter is not None:
            self._question_waiter["ev"].set()
        STATE.set_live_activity(f"Sir নতুন কাজ বলেছেন — আগেরটি ছেড়ে এটাতে যাচ্ছি: {text[:60]}")
        STATE.publish("steer", {"kind": "replacing", "text": text})
        return {"ok": True, "action": "replacing"}

    def _brain_say(self, instruction: str, fallback: str = "") -> str:
        """Speak what the BRAIN phrases for this moment (Sir's rule: no
        hard-coded sentences in the code). Falls back to a plain factual
        data readout (goal / reason / error text) only if the brain line
        is unavailable — never to a written canned sentence."""
        say = getattr(self.client, "say_line", None)
        if say is not None:
            try:
                line = (say(instruction) or "").strip()
            except Exception:
                line = ""
            if line:
                return line
        return fallback

    def _announce_loop(self) -> None:
        """Speak step updates one-by-one as they happen (never overlapping,
        never blocking the work). Brain phrases each line; if the brain
        stops answering, fall back to the factual readout (report/task)."""
        while True:
            try:
                gen, instruction, fallback = self._announce_q.get(timeout=1)
            except Exception:
                continue
            try:
                if gen != self._announce_gen or self._cancel.is_set():
                    continue
                if not (self.tts_fn and config.api_key()):
                    continue
                line = ""
                if self._announce_brain_fails < 2:
                    line = self._brain_say(instruction, fallback="")
                    if line:
                        self._announce_brain_fails = 0
                    else:
                        self._announce_brain_fails += 1
                if not line:
                    line = fallback
                if line and gen == self._announce_gen and not self._cancel.is_set():
                    audio_id = self.tts_fn(line)
                    if audio_id:
                        STATE.publish("chat_audio", {"id": f"step-{uuid.uuid4().hex[:8]}", "audio_id": audio_id})
            except Exception:
                pass

    def _enqueue_announce(self, instruction: str, fallback: str = "") -> None:
        if not self._announce_enabled:
            return
        if self._announce_thread is None:
            self._announce_thread = threading.Thread(target=self._announce_loop, daemon=True, name="omni-announcer")
            self._announce_thread.start()
        self._announce_q.put((self._announce_gen, instruction, fallback))

    def stop(self) -> None:
        self._cancel.set()
        with self._lock:
            self._queue.clear()
            self._replace_next = None
            self._steer_notes = []
        STATE.set_work_queue([])
        for w in list(self._waiters.values()):
            w["ok"] = False
            w["ev"].set()
        if self._question_waiter is not None:
            self._question_waiter["ev"].set()

    def resolve_approval(self, approval_id: str, ok: bool) -> bool:
        w = self._waiters.get(approval_id)
        if not w:
            return False
        w["ok"] = ok
        w["ev"].set()
        return True

    def _ask_approval(self, reason: str) -> bool:
        aid = uuid.uuid4().hex[:8]
        spoken_prompt = self._brain_say(
            f"Sir-কে একটি ঝুঁকিপূর্ণ কাজের অনুমতি চাইতে হবে। কারণ: {reason}। শান্ত ও পরিষ্কারভাবে এক-দুই বাক্যে জিজ্ঞেস করো এই কাজটা করা ঠিক হবে কিনা। শুধু বলার লাইনটাই দাও, ব্যাখ্যা নয়।",
            fallback=str(reason or "").strip())

        audio_id = None
        if self.tts_fn and config.api_key() and not self._cancel.is_set():
            try:
                audio_id = self.tts_fn(spoken_prompt, style="calm, alert, respectful and clear")
            except Exception:
                audio_id = None
        if self._cancel.is_set():
            return False

        w = {"ev": threading.Event(), "ok": False}
        self._waiters[aid] = w
        approval_payload = {
            "id": aid,
            "reason": reason,
            "spoken_prompt": spoken_prompt,
            "audio_id": audio_id,
            "tts_attempted": True,
        }
        STATE.approvals[aid] = approval_payload
        STATE.set_squad("GUARDIAN_CORE", "WAITING")
        STATE.publish("approval", approval_payload)
        STATE.log("GUARDIAN", f"Permission needed: {reason}")
        w["ev"].wait(60)
        STATE.approvals.pop(aid, None)
        self._waiters.pop(aid, None)
        STATE.publish("approval_done", {"id": aid})
        STATE.set_squad("GUARDIAN_CORE", "ACTIVE")
        return bool(w["ok"])

    def _ask_question(self, question: str) -> str | None:
        """Pause the loop, ask Sir ONE clarifying question by voice, wait for his
        answer (it arrives via submit_rich while busy). Returns the answer text,
        or None on timeout / stop / replace."""
        waiter = {"ev": threading.Event(), "answer": None}
        with self._lock:
            self._question_waiter = waiter
        STATE.set_ask_pending({"question": question})
        STATE.set_squad("NEXUS_PLANNER", "ASKING")
        STATE.set_live_activity(f"Sir-কে জিজ্ঞাসা করছি: {question[:80]}")
        STATE.log("ASK", question)
        try:
            task_memory.MEMORY.record_spoken(question)
        except Exception:
            pass
        if self.tts_fn and config.api_key() and not self._cancel.is_set():
            def voice() -> None:
                try:
                    audio_id = self.tts_fn(question)
                except Exception:
                    audio_id = None
                if audio_id:
                    STATE.publish("chat_audio", {"id": f"ask-{uuid.uuid4().hex[:8]}", "audio_id": audio_id})
            threading.Thread(target=voice, daemon=True).start()
        waiter["ev"].wait(60)
        with self._lock:
            if self._question_waiter is waiter:
                self._question_waiter = None
        STATE.set_ask_pending(None)
        STATE.set_squad("NEXUS_PLANNER", "PLANNING")
        if self._cancel.is_set():
            return None
        return waiter["answer"]

    def _worker(self, first_goal: str, first_mode: str) -> None:
        """Runs goals one after another: current, then Sir's replacement, then
        anything he queued mid-task with 'এটাও করো'."""
        goal, mode = first_goal, first_mode
        while True:
            self._run_one(goal, mode)
            with self._lock:
                if self._replace_next is not None:
                    goal, mode = self._replace_next
                    self._replace_next = None
                    continue
                if self._queue and not self._cancel.is_set():
                    goal, mode = self._queue.popleft()
                    STATE.set_work_queue([t for t, _ in self._queue])
                    continue
                # Decide "idle" atomically under the lock: a steer arriving after
                # this sees _running=False and starts a fresh worker instead of
                # being orphaned in _replace_next/_queue.
                self._running = False
            break
        STATE.set_work_queue([])
        STATE.set_busy(False)
        threading.Timer(2.0, lambda: None if STATE.busy else STATE.set_visual("WAKE", "Standby")).start()

    def _set_blueprint_step(self, bp: dict, index: int, status: str, announce: bool = True) -> None:
        steps = bp.get("steps") or []
        if not steps:
            return
        idx = max(0, min(int(index), len(steps) - 1))
        prev_status = steps[idx].get("status") or ""
        for i, st in enumerate(steps):
            if i < idx and st.get("status") != "failed":
                st["status"] = "done"
            elif i == idx:
                st["status"] = status
            elif st.get("status") not in ("done", "failed"):
                st["status"] = "pending"
        bp["current"] = idx
        STATE.set_blueprint(bp)
        # Real-time voice: Sir hears each step land the moment it lands.
        if announce and self._announce_enabled and status in ("done", "failed") and prev_status != status:
            _st = steps[idx]
            _task = str(_st.get("task") or "")
            _report = str(_st.get("report") or "")
            _fact = (_report or _task)[:140]
            if status == "done":
                self._enqueue_announce(
                    f"একটা ধাপ সম্পন্ন হয়েছে। কাজ: \"{_task}\"। বিস্তারিত: {_report}। Sir-কে এক বাক্যে জানাও এই ধাপ শেষ। শুধু বলার লাইনটা দাও।",
                    fallback=_fact)
            else:
                self._enqueue_announce(
                    f"একটা ধাপ করা যায়নি। কাজ: \"{_task}\"। সমস্যা/বিবরণ: {_report}। Sir-কে এক বাক্যে সত্যিটা জানাও। শুধু বলার লাইনটা দাও।",
                    fallback=_fact)

    def _vary_reply(self, reply: str) -> str:
        """Unique-speech guard: if this exact line was just spoken, say it
        freshly with a rotating closer instead of looping word-for-word."""
        text = str(reply or "").strip()
        if not text:
            return text

        def _tokens(s) -> set[str]:
            return set(re.findall(r"[0-9a-z]+|[\u0980-\u09FF]{2,}", str(s or "").lower()))

        def _norm(s) -> str:
            return re.sub(r"\s+", " ", str(s or "").lower()).strip(" \u0980-\u09FFa-z.!?\" '") if False else re.sub(r"[^0-9a-z\u0980-\u09FF]+", "", str(s or "").lower())

        try:
            recent = task_memory.MEMORY.recent_spoken(4)
        except Exception:
            recent = []
        _mine = _tokens(text)

        def _dup(r) -> bool:
            other = _tokens(r)
            if not _mine or not other:
                return False
            if _mine == other:
                return True
            return (len(_mine & other) / max(1, min(len(_mine), len(other)))) >= 0.6

        if any(_dup(r) for r in recent):
            # Brain rephrases it fresh — no canned closers in the code.
            fresh = self._brain_say(
                f'তুমি Omni, Sir-এর personal assistant। এই কথাটা আগেও বলা হয়েছে: "{text}" — অর্থ ঠিক রেখে সম্পূর্ণ অন্যরকম স্বাভাবিক বাংলায় আবার বলো। শুধু নতুন বাক্যটাই দাও, কোনো ব্যাখ্যা নয়।',
                fallback=text)
            return fresh or text
        return text

    def _finish(self, reply: str) -> None:
        """Show the text at once; generate the voice in the background."""
        reply = self._vary_reply(reply)
        try:
            task_memory.MEMORY.record_spoken(reply)
        except Exception:
            pass
        speak = bool(self.tts_fn and config.api_key() and not self._cancel.is_set())
        msg_id = uuid.uuid4().hex[:8]
        entry = {
            "id": msg_id,
            "role": "omni",
            "text": reply,
            "t": time.strftime("%H:%M"),
            "audio_id": None,
            "tts_attempted": speak,
        }
        with STATE._lock:
            STATE.chat.append(entry)
            STATE.reply = reply
        STATE.publish("chat", dict(entry, audio_pending=speak))
        STATE.set_visual("WAKE", "Standby")
        self.on_reply(reply)
        self._latest_msg = msg_id
        if not speak:
            return

        try:
            STATE.set_agent_activity("VOICE_WORKER", "RUNNING", reply[:60])
        except Exception:
            pass

        def voice() -> None:
            try:
                audio_id = self.tts_fn(_speech_text(reply))
            except Exception:
                audio_id = None
            try:
                STATE.set_agent_activity("VOICE_WORKER", "DONE" if audio_id else "FAILED", reply[:60])
            except Exception:
                pass
            if audio_id and self._latest_msg == msg_id and not self._cancel.is_set():
                entry["audio_id"] = audio_id
                STATE.publish("chat_audio", {"id": msg_id, "audio_id": audio_id})

        threading.Thread(target=voice, daemon=True).start()

    def _run_one(self, goal: str, mode: str) -> str:
        """Execute ONE goal (which may be replaced/stopped/steered mid-task).
        Returns the final reply text ("" when Sir replaced this goal)."""
        with self._lock:
            self._current_goal = goal
            self._current_mode = mode
        if mode in self.MAX_STEPS:
            STATE.set_mode(mode)
        self._cancel.clear()
        blueprint: dict | None = None
        STATE.add_chat("user", goal)
        try:
            learn_entities_from_text(goal, task_memory.MEMORY)
        except Exception:
            pass
        STATE.log("GOAL", f"[{mode}] {goal}")
        # Blueprint phase (AGENT mode): Planner Agent makes the real plan
        # (one small text-only call; instant fallback template on any failure),
        # then Task Divider assigns each step to a Worker Agent — all BEFORE
        # the first action, shown live in the HUD. ASSISTANT mode keeps only
        # the fast template (no planner call).
        plan_request = looks_like_plan_request(goal)
        plan_only = False
        plan_steps = None
        if mode == "AGENT" and (plan_request or not looks_like_plain_question(goal)):
            STATE.set_agent_activity("PLANNER", "PLANNING", goal[:60])
            try:
                plan_steps = self.client.plan_goal(goal, appmod.summary())
            except Exception:
                plan_steps = None
            STATE.set_agent_activity(
                "PLANNER", "DONE" if plan_steps else "STANDBY",
                f"{len(plan_steps)} steps" if plan_steps else "fallback template")
            STATE.set_agent_activity("TASK_DIVIDER", "RUNNING", "dividing plan")
        blueprint = build_blueprint(goal, mode, plan_steps)
        plan_only = bool(plan_request and plan_steps)
        if plan_only:
            blueprint["plan_only"] = True
        STATE.set_blueprint(blueprint)
        # New run: stale queued announcements from any previous goal die here.
        self._announce_gen += 1
        self._announce_brain_fails = 0
        self._announce_enabled = bool(mode == "AGENT" and blueprint.get("steps") and not plan_only)
        if self._announce_enabled:
            self._enqueue_announce(
                f"Sir-এর কাজের নকশা তৈরি হয়ে গেছে: \"{goal}\"। মোট {len(blueprint.get('steps') or [])} ধাপ। এক বাক্যে জানাও নকশা তৈরি, এখন ধাপে ধাপে কাজ শুরু হচ্ছে। শুধু বলার লাইনটা দাও।",
                fallback=f"{len(blueprint.get('steps') or [])} ধাপের নকশা তৈরি।")
        if mode == "AGENT":
            STATE.set_agent_activity("TASK_DIVIDER", "DONE", f"{len(blueprint.get('steps') or [])} tasks")
        STATE.set_live_activity(f"নকশা তৈরি — কাজ শুরু: {goal[:70]}", step=0)
        if mode == "AGENT":
            STATE.log("BLUEPRINT", " | ".join(
                f"{s.get('worker_label') or s['agent']}: {s['task']}" for s in blueprint["steps"]))
        history: list[str] = []
        try:
            _lessons = task_memory.MEMORY.lessons_for(goal, 2)
            if _lessons:
                _lesson_text = " | ".join(
                    f"{l.get('error', '')} -> fix: {l.get('fix', '')}" for l in _lessons if l.get("error"))
                if _lesson_text:
                    history.append("MEMORY LESSONS from past tasks (avoid repeating these mistakes): " + _lesson_text)
        except Exception:
            pass
        try:
            _entities_text = task_memory.MEMORY.entities_text(12)
            if _entities_text:
                history.append("KNOWN NAMES/PLACES/APPS Sir has taught (prefer these meanings): " + _entities_text)
        except Exception:
            pass
        try:
            _spoken_recent = task_memory.MEMORY.recent_spoken(4)
            if _spoken_recent:
                history.append("RECENT OMNI LINES already said (never repeat word-for-word; say it freshly): " + " | ".join(_spoken_recent))
        except Exception:
            pass
        try:
            if research.looks_like_research(goal):
                _findings = research.research(goal, 5)
                _findings_text = research.format_findings(_findings)
                if _findings_text:
                    history.append("RESEARCH FINDINGS (live web facts — cite the source for every fact, clearly separate NEW from OLD info, and if Sir's fact is not in here say you didn't find it): " + _findings_text)
                    STATE.log("RESEARCH", f"{len(_findings)} findings for: {goal[:60]}")
                else:
                    history.append("RESEARCH FINDINGS: none found for this query — tell Sir honestly that you didn't find it (পাইনি); never invent facts.")
        except Exception:
            pass
        recent: list[tuple[str, int]] = []
        sends_done = 0
        pending_check: dict | None = None
        consec_fails = 0
        failed_sigs: dict[str, str] = {}
        task_error = ""
        prev_kind = ""
        final_reply = ""
        try:
            cap_w = 800 if mode == "AGENT" else 720
            for step in range(1, self.MAX_STEPS.get(mode, 10) + 1):
                if self._cancel.is_set():
                    # Replaced by Sir's new instruction: the worker starts the new
                    # goal next, so this run stays silent (no stale reply).
                    final_reply = ""
                    break

                if plan_only:
                    # Sir asked for the plan itself: the diagram IS the
                    # deliverable — mark every card done and report it.
                    for _st in blueprint.get("steps") or []:
                        if _st.get("status") != "failed":
                            _st["status"] = "done"
                            _st["report"] = _st.get("report") or "নকশা তৈরি"
                    STATE.set_blueprint(blueprint)
                    final_reply = self._brain_say(
                        f"Sir একটা নকশা/প্ল্যান চেয়েছিলেন: \"{goal}\"। {len(blueprint.get('steps') or [])} ধাপের কার্ডে নকশা তৈরি হয়ে গেছে। এক বাক্যে স্বাভাবিকভাবে বলো নকশা তৈরি, কার্ডগুলোতে ধাপগুলো দেখতে বলো। শুধু বলার লাইনটাই দাও।",
                        fallback=f"{len(blueprint.get('steps') or [])} ধাপের নকশা কার্ডে সাজানো হয়েছে।")
                    break

                # Mid-task notes/questions from Sir arrive here, before deciding.
                with self._lock:
                    notes, self._steer_notes = self._steer_notes, []
                for note in notes:
                    history.append(f"STEERED BY MUBARAK SIR (mid-task): {note}")
                    STATE.log("STEER", note)
                    STATE.set_live_activity(f"Sir বলেছেন: {note[:80]}", step=step)

                self._set_blueprint_step(blueprint, step - 1, "active")
                STATE.set_visual("THINKING", f"Acting • step {step}")
                STATE.set_squad("NEXUS_PLANNER", "PLANNING")
                STATE.set_squad("SPECTRA_VISION", "SCANNING")

                # Pure questions skip the screenshot+vision round-trip entirely (much faster).
                use_image = not (step == 1 and looks_like_plain_question(goal))
                obs = self.pc.observe(with_image=use_image, max_w=cap_w)

                # CHECKER AGENT: verify the PREVIOUS step against this fresh
                # screen/result before deciding the next action. Failures are
                # fed back into history for a differently-aimed retry; after
                # 3 failed attempts Sir is asked (never silently loop forever).
                if pending_check is not None:
                    _chk = pending_check
                    pending_check = None
                    _file_ok = None
                    if str(_chk["action"].get("action") or "").upper() == "FILE_WRITE":
                        _file_ok = os.path.exists(os.path.expanduser(str(_chk["action"].get("path") or "")))
                    _ok, _reason = agents.check_step(_chk["action"], _chk["outcome"], obs, _file_ok)
                    _csig = _chk["sig"]
                    if _ok is False:
                        consec_fails += 1
                        _n = consec_fails
                        failed_sigs[_csig] = _reason
                        STATE.set_agent_activity("CHECKER", "FAILED", _reason[:60])
                        STATE.log("CHECKER", f"step {_chk['step']} FAILED ({_n}/3): {_reason}")
                        self._set_blueprint_step(blueprint, _chk["step"] - 1, "failed", announce=False)
                        if _n == 1:
                            self._enqueue_announce(
                                f"একটা সমস্যা হয়েছে, ঠিক করে আবার চেষ্টা করছি। কাজ: \"{goal}\"। সমস্যা: {_reason}। Sir-কে এক বাক্যে জানাও। শুধু লাইনটা দাও।",
                                fallback=str(_reason)[:140])
                        history.append(f"CHECKER FAILED step {_chk['step']}: {_reason}. Attempt {_n} of 3 — fix the approach and retry differently.")
                        try:
                            task_memory.MEMORY.record_lesson(goal, _reason, "")
                        except Exception:
                            pass
                        if _n >= 3:
                            _ans = None
                            try:
                                _q = self._brain_say(
                                    f"Sir-এর কাজ \"{goal[:80]}\" ৩ বার চেষ্টা করেও হয়নি। কারণ: {_reason}। আবার চেষ্টা করবে নাকি থামবে — এক বাক্যে জিজ্ঞেস করো। শুধু প্রশ্নটাই দাও।",
                                    fallback=f"{goal} — {_reason}")
                                _ans = self._ask_question(_q)
                            except Exception:
                                _ans = None
                            if _ans is None or _answer_is_no(_ans):
                                task_error = f"checker failed x3: {_reason}"[:160]
                                final_reply = self._brain_say(
                                    f"Sir-এর কাজ \"{goal}\" অনেক চেষ্টা করেও হয়নি (কারণ: {_reason})। থামিয়ে দেওয়ার সত্যিটা এক বাক্যে বলো। শুধু লাইনটা দাও।",
                                    fallback=f"{goal} — {_reason}")
                                break
                            history.append(f"SIR ANSWERED CHECKER: {_ans}")
                    else:
                        consec_fails = 0
                        STATE.set_agent_activity("CHECKER", "DONE", (_reason or "verified")[:60])
                        if _csig in failed_sigs:
                            _old_reason = failed_sigs.pop(_csig)
                            try:
                                task_memory.MEMORY.record_lesson(goal, _old_reason, f"fixed on retry: {_csig}")
                            except Exception:
                                pass

                try:
                    act = self.client.decide(
                        goal=goal,
                        mode=mode,
                        obs=obs,
                        apps_summary=appmod.summary(),
                        history=history,
                        convo=list(self.convo),
                        use_image=use_image,
                    )
                except RuntimeError as e:
                    if str(e) == "NO_KEY":
                        task_error = "NO_KEY"
                        final_reply = self._brain_say(
                            "Sir-এর Gemini API key সেট করা নেই বলে কাজ শুরু করা যাচ্ছে না। Settings-এর 🔑 বাটনে key বসিয়ে ACTIVATE করতে বলো। এক-দুই বাক্যে, শুধু বলার লাইনটা দাও।",
                            fallback="API key সেট করা নেই।")
                        STATE.publish("need_key", {})
                    elif is_key_error(e):
                        task_error = "API key 401"
                        final_reply = self._brain_say(
                            "Sir-এর দেওয়া Gemini API key কাজ করছে না (401 error)। নতুন key Settings-এ বসিয়ে ACTIVATE করতে বলো। এক-দুই বাক্যে, শুধু বলার লাইনটা দাও।",
                            fallback="API key সঠিক নয় (401)।")
                        STATE.publish("need_key", {})
                    else:
                        task_error = str(e)[:160]
                        final_reply = self._brain_say(
                            f"AI সার্ভিসের সাথে যোগাযোগে সমস্যা হয়েছে: {e}। Sir-কে এক বাক্যে সত্যিটা জানাও। শুধু লাইনটা দাও।",
                            fallback=str(e)[:160])
                    STATE.log("ERROR", str(e))
                    break

                STATE.set_squad("NEXUS_PLANNER", "STANDBY")
                STATE.set_squad("SPECTRA_VISION", "STANDBY")
                STATE.log("PLAN", summarize(act))

                # Sir spoke while the model was deciding: stop/replace wins over
                # whatever the model just returned — never execute a stale action.
                if self._cancel.is_set():
                    final_reply = ""
                    break

                if act["action"] == "DONE":
                    final_reply = str(act.get("reply") or "").strip()
                    if not final_reply:
                        final_reply = self._brain_say(
                            f"Sir-এর কাজ \"{goal}\" সফলভাবে শেষ হয়ে গেছে। এক বাক্যে সুন্দর করে জানাও। শুধু লাইনটা দাও।")
                    break

                if act["action"] == "ASK_USER":
                    question = str(act.get("question") or act.get("reply") or "").strip()
                    if not question:
                        question = self._brain_say(
                            f"Sir-এর কথা \"{goal}\" নিয়ে অস্পষ্টতা আছে। কোনটা বোঝাতে চাইছেন জানতে এক বাক্যে জিজ্ঞেস করো। শুধু প্রশ্নটা দাও।",
                            fallback=goal)
                    answer = self._ask_question(question)
                    if self._cancel.is_set():
                        final_reply = ""
                        break
                    if answer is None:
                        final_reply = question
                        break
                    history.append(f"ASKED MUBARAK SIR: {question} -> ANSWER: {answer}")
                    try:
                        if str(answer).strip():
                            task_memory.MEMORY.remember_entity("name", str(answer).strip()[:48], f"clarified during: {goal[:100]}")
                    except Exception:
                        pass
                    STATE.set_live_activity(f"Sir উত্তর দিয়েছেন: {answer[:70]} — এগিয়ে যাচ্ছি", step=step)
                    continue

                sig = normalized_sig(act, obs.get("active_window") or "")
                if act["action"] == "SCROLL" and any(s == sig for s, _ in recent):
                    final_reply = self._brain_say(
                        f"স্ক্রল আগেই করা হয়ে গেছে, তাই আবার করা হয়নি। কাজের বিবরণ: {summarize(act)}। এক বাক্যে হয়ে গেছে বলে জানাও। শুধু লাইনটা দাও।",
                        fallback=summarize(act))
                    break
                repeat_limit = 6 if plural_or_count_cues(goal) else 2
                if sum(1 for s, _ in recent if s == sig) >= repeat_limit:
                    if sig in failed_sigs:
                        # Checker already failed this exact step: honest stop, never claim success.
                        task_error = f"checker failed: {failed_sigs[sig]}"[:160]
                        final_reply = self._brain_say(
                            f"Sir-এর কাজ \"{goal}\" বারবার চেষ্টা করেও ঠিকমতো হয়নি। থামিয়ে দেওয়ার সত্যিটা এক বাক্যে বলো। শুধু লাইনটা দাও।",
                            fallback=goal)
                    else:
                        final_reply = self._brain_say(
                            f"Sir-এর কাজ \"{goal}\" হয়ে গেছে। এক বাক্যে জানাও। শুধু লাইনটা দাও।",
                            fallback=goal)
                    break
                # Exact-count guard: one instruction => send exactly once.
                # Plural/count cues in the same instruction raise the cap.
                send_cap = 6 if (mode == "AGENT" and plural_or_count_cues(goal)) else (2 if mode == "AGENT" else 1)
                if is_send_action(act, prev_kind) and sends_done >= send_cap:
                    final_reply = self._brain_say(
                        f"Sir-এর নির্দেশ অনুযায়ী কাজটি একবারই করে দেওয়া হয়েছে, দ্বিতীয়বার করা হয়নি। বিবরণ: {summarize(act)}। এক বাক্যে জানাও। শুধু লাইনটা দাও।",
                        fallback="কাজটি একবারই করা হয়েছে।")
                    STATE.log("GUARDIAN", f"Repeat-send blocked: {sends_done} send(s) already done for this one instruction")
                    break
                recent.append((sig, step))

                reason = is_dangerous(act, obs.get("active_window") or "")
                if reason and not self._ask_approval(reason):
                    history.append(f"{step}. {sig} -> DENIED by Mubarak Sir")
                    STATE.log("GUARDIAN", "Denied by user")
                    self._set_blueprint_step(blueprint, step - 1, "failed", announce=False)
                    final_reply = self._brain_say(
                        f"Sir অনুমতি দেননি বলে এই কাজটি করা হয়নি। কারণ ছিল: {reason}। এক বাক্যে জানাও। শুধু লাইনটা দাও।",
                        fallback=str(reason or "").strip())
                    break

                STATE.set_visual("EXECUTING", f"Executing • {act['action']}")
                STATE.set_squad("EXECUTOR_BOT", "ACTING")
                _bp_steps = blueprint.get("steps") or []
                _bp_step = _bp_steps[min(step - 1, len(_bp_steps) - 1)] if _bp_steps else {}
                if _bp_steps and step - 1 < len(_bp_steps):
                    _bp_worker = _bp_step.get("worker") or "APP_WORKER"
                else:
                    _bp_worker = agents.infer_worker(action=str(act.get("action") or ""), goal=goal)
                try:
                    STATE.set_agent_activity(_bp_worker, "RUNNING", str(_bp_step.get("task") or act["action"])[:60])
                except Exception:
                    pass
                try:
                    outcome = self.pc.execute(act)
                except Exception as e:
                    outcome = f"FAILED: {e}"
                STATE.set_squad("EXECUTOR_BOT", "STANDBY")
                _failed = str(outcome).startswith("FAILED")
                try:
                    STATE.set_agent_activity(_bp_worker, "FAILED" if _failed else "DONE", str(outcome)[:60])
                    STATE.set_agent_activity("CHECKER", "FAILED" if _failed else "DONE", str(outcome)[:60])
                except Exception:
                    pass
                if _bp_step and step - 1 < len(_bp_steps):
                    _bp_step["report"] = f"{_bp_worker}: {str(outcome)[:160]}"  # Worker report: what it did + result
                pending_check = {"step": step, "action": dict(act), "outcome": outcome, "sig": sig}
                STATE.log("DO", outcome)
                if is_send_action(act, prev_kind) and not str(outcome).startswith("FAILED"):
                    sends_done += 1
                prev_kind = str(act.get("action", "")).upper()
                history.append(f"{step}. {sig} -> {outcome}")
                # Live mini-window feed: what is happening on screen, step by step.
                STATE.set_live_activity(
                    f"Step {step}: {sig} -> {outcome}",
                    window=obs.get("active_window") or "", step=step,
                    action=act["action"],
                )
                self._set_blueprint_step(blueprint, step - 1, "failed" if _failed else "done")
                done_now = bool(act.get("final") and act.get("reply")) and not str(outcome).startswith("FAILED")

                if act["action"] in AUTO_FLOAT_ACTIONS and not str(outcome).startswith("FAILED"):
                    if self.float_fn:
                        time.sleep(0.35)
                        self.float_fn(True)
                    else:
                        time.sleep(0.45)
                else:
                    time.sleep(0.16)
                if done_now:
                    final_reply = str(act["reply"])
                    break
            else:
                final_reply = self._brain_say(
                    f"Sir-এর কাজ \"{goal}\"-এর মূল ধাপগুলো শেষ হয়ে গেছে। বাকি কিছু দরকার কিনা এক বাক্যে জিজ্ঞেস করো। শুধু লাইনটা দাও।",
                    fallback=goal)
        except Exception as e:
            STATE.log("ERROR", repr(e))
            final_reply = self._brain_say(
                f"একটা সমস্যা হয়েছে: {e}। Sir-কে এক বাক্যে সত্যিটা জানাও। শুধু লাইনটা দাও।",
                fallback=str(e)[:160])
        finally:
            replaced = self._replaced
            self._replaced = False
            with self._lock:
                has_next = self._replace_next is not None or bool(self._queue)
            if blueprint is not None:
                if replaced or self._replace_next is not None:
                    blueprint["status"] = "replaced"
                elif self._cancel.is_set():
                    blueprint["status"] = "paused"
                else:
                    blueprint["status"] = "done"
                    for st in blueprint.get("steps", []):
                        if st.get("status") != "failed":
                            st["status"] = "done"
                STATE.set_blueprint(blueprint)
            STATE.reset_squad()
            if replaced:
                # Sir replaced this goal mid-task: stay silent, the worker is
                # already starting the new goal he asked for.
                STATE.log("STEER", f"Replaced by Sir's new instruction: {goal[:60]}")
                return ""
            self.convo.append(f"User: {goal}")
            self.convo.append(f"OMNI: {final_reply}")
            try:
                _tstatus = "failed" if task_error else ("stopped" if self._cancel.is_set() else "done")
                task_memory.MEMORY.record_task(goal, mode, _tstatus, final_reply, task_error)
                STATE.set_agent_activity("MEMORY_AGENT", "DONE", "task saved to memory")
            except Exception:
                pass
            if final_reply:
                self._finish(final_reply)
            if has_next:
                STATE.set_live_activity("পরের কাজ শুরু হচ্ছে…")
                STATE.log("QUEUE", "Next queued goal starting")
            return final_reply or ""
