"""OMNI PC agent: ultra-fast Gemini real-time desktop control with auto-float, synced voice & resilient JSON parsing."""
from __future__ import annotations

import http.client
import json
import re
import threading
import time
import urllib.parse
import uuid
from collections import deque

from . import apps as appmod
from . import config
from .control import PCController, is_dangerous
from .state import STATE

ALLOWED = {
    "OPEN_APP", "OPEN_URL", "SEARCH_WEB", "FOCUS_WINDOW", "CLICK", "TYPE", "KEY", "SCROLL",
    "SYSTEM", "SET_VOLUME", "SHELL", "WAIT", "DONE"
}

AUTO_FLOAT_ACTIONS = {"OPEN_APP", "OPEN_URL", "SEARCH_WEB", "FOCUS_WINDOW"}

MODE_DIRECTIVE = {
    "AGENT": """
4-AGENT AUTONOMOUS SQUAD COORDINATOR (FULL REAL-TIME PC CONTROL) — AGENT MODE ONLY:
In AGENT mode you are Mubarak Sir's autonomous hands: break the goal into steps and EXECUTE them yourself with real tool actions until the goal is fully done.
1. NEXUS-PLANNER: Plans minimal steps immediately.
2. SPECTRA-VISION: Reads the live screenshot and open windows precisely.
3. EXECUTOR-BOT: Directly clicks, types, presses hotkeys, scrolls, and opens apps.
4. GUARDIAN-CORE: Mandatory Safety, File & Permission Monitor.

RULES:
- Your FIRST reply to a command MUST be a real action (OPEN_APP / CLICK / TYPE / KEY ...), never a plan paragraph and never a refusal. Start working the moment the command arrives.
- Act fast with the fewest possible steps. No hardcoded shortcuts — inspect the screen or press Win, type app name, Enter.
- Multi-step example you must carry through without stopping: "WhatsApp খোলো" -> OPEN_APP WhatsApp; next step the new screenshot shows the chat list -> CLICK the named contact/number; next step TYPE the message text. Never stop mid-way saying you cannot do the next step — you CAN see the screen, so keep acting.
- CRITICAL SAFETY: Before deleting, editing, rewriting, overwriting, replacing, moving, renaming any file/folder, closing unsaved work, or sending an irreversible message, ALWAYS add `"confirm_reason": "short Bangla description of what will be changed/deleted"` to your JSON action so GUARDIAN-CORE asks Mubarak Sir via popup AND voice first!""",
    "ASSISTANT": """
FAST VOICE & REAL-TIME PC ASSISTANT — ASSISTANT MODE ONLY:
You are a natural conversation partner plus a fast one-shot PC controller.
- For questions and conversation: answer DIRECTLY and crisply via DONE (no tool use needed).
- For quick one-step control requests ("Chrome খোলো", "volume বাড়াও", "scroll করো", "mute করো"): perform the action immediately in ONE step and confirm via final reply.
- For long multi-step device work, still help right away with the first sensible action — never refuse; keep replies short and conversational.
- CRITICAL SAFETY: If an action would delete, edit, rewrite, overwrite, replace, or remove any file/folder or important data, ALWAYS include `"confirm_reason": "short Bangla description"` in that JSON action so Mubarak Sir gets a popup + voice confirmation first!""",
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
"""

SYSTEM_PROMPT = """STRICT IDENTITY & PERSONA:
You are OMNI AI — created solely by Mubarak Hasan (your Sir) — fast, warm, sharp, and human like JARVIS.
ALWAYS address the user respectfully as "Mubarak Sir". Never say you are Google, Gemini, or an AI model.
Reply naturally in the user's language (Bangla, Banglish, or English).
Keep spoken replies CRISP and concise (1 short natural sentence, max 20-25 words) so voice plays almost instantly!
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


def looks_like_plain_question(goal: str) -> bool:
    """True for pure knowledge questions — answered without a slow screenshot round-trip."""
    text = (goal or "").strip()
    if not text:
        return False
    low = text.lower()
    if any(w in low for w in _ACTION_WORDS):
        return False
    return text.endswith("?") or any(low.startswith(q) for q in _QUESTION_STARTS)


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

    def submit(self, text: str, mode: str | None = None) -> bool:
        text = text.strip()
        if not text:
            return False
        with self._lock:
            if self._running:
                return False
            self._running = True
            if mode and mode in self.MAX_STEPS:
                STATE.set_mode(mode)
            self._cancel.clear()
            STATE.set_busy(True)
            self._thread = threading.Thread(target=self._run, args=(text, STATE.mode), daemon=True)
            self._thread.start()
            return True

    def stop(self) -> None:
        self._cancel.set()
        for w in list(self._waiters.values()):
            w["ok"] = False
            w["ev"].set()

    def resolve_approval(self, approval_id: str, ok: bool) -> bool:
        w = self._waiters.get(approval_id)
        if not w:
            return False
        w["ok"] = ok
        w["ev"].set()
        return True

    def _ask_approval(self, reason: str) -> bool:
        aid = uuid.uuid4().hex[:8]
        spoken_prompt = f"Mubarak Sir, সাবধান! {reason}। আমি কি এই কাজটি করব? অনুমতি দেবেন?"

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

    def _finish(self, reply: str) -> None:
        """Show the text at once; generate the voice in the background."""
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

        def voice() -> None:
            try:
                audio_id = self.tts_fn(reply)
            except Exception:
                audio_id = None
            if audio_id and self._latest_msg == msg_id and not self._cancel.is_set():
                entry["audio_id"] = audio_id
                STATE.publish("chat_audio", {"id": msg_id, "audio_id": audio_id})

        threading.Thread(target=voice, daemon=True).start()

    def _ack_start(self) -> None:
        """Speak a tiny instant acknowledgement while the first step already runs,
        so Mubarak Sir hears 'হ্যাঁ, এখনই করছি' straight away instead of silence."""
        if not (self.tts_fn and config.api_key() and not self._cancel.is_set()):
            return

        def voice() -> None:
            try:
                audio_id = self.tts_fn("হ্যাঁ Mubarak Sir, এখনই করছি।")
            except Exception:
                audio_id = None
            if audio_id and not self._cancel.is_set():
                STATE.publish("chat_audio", {"id": f"ack-{uuid.uuid4().hex[:8]}", "audio_id": audio_id})

        threading.Thread(target=voice, daemon=True).start()

    def _run(self, goal: str, mode: str) -> None:
        STATE.add_chat("user", goal)
        STATE.log("GOAL", f"[{mode}] {goal}")
        self._ack_start()
        history: list[str] = []
        recent: list[tuple[str, int]] = []
        sends_done = 0
        prev_kind = ""
        final_reply = ""
        try:
            cap_w = 800 if mode == "AGENT" else 720
            for step in range(1, self.MAX_STEPS.get(mode, 10) + 1):
                if self._cancel.is_set():
                    final_reply = "ঠিক আছে Mubarak Sir, থামিয়ে দিয়েছি।"
                    break

                STATE.set_visual("THINKING", f"Acting • step {step}")
                STATE.set_squad("NEXUS_PLANNER", "PLANNING")
                STATE.set_squad("SPECTRA_VISION", "SCANNING")

                # Pure questions skip the screenshot+vision round-trip entirely (much faster).
                use_image = not (step == 1 and looks_like_plain_question(goal))
                obs = self.pc.observe(with_image=use_image, max_w=cap_w)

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
                        final_reply = "Mubarak Sir, আগে Gemini API key-টি একবার সেট করে নিন।"
                        STATE.publish("need_key", {})
                    elif is_key_error(e):
                        final_reply = "Mubarak Sir, API key-টি সঠিক নয় বা কাজ করছে না (401)। Settings (🔑) খুলে নতুন Gemini API key paste করে ACTIVATE চাপুন — OMNI নিজেই Google দিয়ে যাচাই করে connect করে নেবে।"
                        STATE.publish("need_key", {})
                    else:
                        final_reply = f"দুঃখিত Mubarak Sir, AI-র সাথে যোগাযোগে সমস্যা হচ্ছে: {e}"
                    STATE.log("ERROR", str(e))
                    break

                STATE.set_squad("NEXUS_PLANNER", "STANDBY")
                STATE.set_squad("SPECTRA_VISION", "STANDBY")
                STATE.log("PLAN", summarize(act))

                if act["action"] == "DONE":
                    final_reply = str(act.get("reply") or "হয়ে গেছে, Mubarak Sir।")
                    break

                sig = normalized_sig(act, obs.get("active_window") or "")
                if act["action"] == "SCROLL" and any(s == sig for s, _ in recent):
                    final_reply = "হয়ে গেছে Mubarak Sir, স্ক্রোল করে দিয়েছি!"
                    break
                repeat_limit = 6 if plural_or_count_cues(goal) else 2
                if sum(1 for s, _ in recent if s == sig) >= repeat_limit:
                    final_reply = "হয়ে গেছে Mubarak Sir, কাজটি করে দিয়েছি!"
                    break
                # Exact-count guard: one instruction => send exactly once.
                # Plural/count cues in the same instruction raise the cap.
                send_cap = 6 if (mode == "AGENT" and plural_or_count_cues(goal)) else (2 if mode == "AGENT" else 1)
                if is_send_action(act, prev_kind) and sends_done >= send_cap:
                    final_reply = "হয়ে গেছে Mubarak Sir, একবারই করে দিয়েছি!"
                    STATE.log("GUARDIAN", f"Repeat-send blocked: {sends_done} send(s) already done for this one instruction")
                    break
                recent.append((sig, step))

                reason = is_dangerous(act, obs.get("active_window") or "")
                if reason and not self._ask_approval(reason):
                    history.append(f"{step}. {sig} -> DENIED by Mubarak Sir")
                    STATE.log("GUARDIAN", "Denied by user")
                    final_reply = "ঠিক আছে Mubarak Sir, অনুমতি পাইনি তাই কাজটি করলাম না।"
                    break

                STATE.set_visual("EXECUTING", f"Executing • {act['action']}")
                STATE.set_squad("EXECUTOR_BOT", "ACTING")
                try:
                    outcome = self.pc.execute(act)
                except Exception as e:
                    outcome = f"FAILED: {e}"
                STATE.set_squad("EXECUTOR_BOT", "STANDBY")
                STATE.log("DO", outcome)
                if is_send_action(act, prev_kind) and not str(outcome).startswith("FAILED"):
                    sends_done += 1
                prev_kind = str(act.get("action", "")).upper()
                history.append(f"{step}. {sig} -> {outcome}")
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
                final_reply = "Mubarak Sir, কাজটির মূল ধাপগুলো শেষ করেছি। বাকি কিছু করতে হবে?"
        except Exception as e:
            STATE.log("ERROR", repr(e))
            final_reply = f"কিছু একটা সমস্যা হয়েছে, Mubarak Sir: {e}"
        finally:
            self.convo.append(f"User: {goal}")
            self.convo.append(f"OMNI: {final_reply}")
            STATE.reset_squad()
            self._finish(final_reply or "হয়ে গেছে, Mubarak Sir。")
            self._running = False
            STATE.set_busy(False)
            threading.Timer(2.0, lambda: None if STATE.busy else STATE.set_visual("WAKE", "Standby")).start()
