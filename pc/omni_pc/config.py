"""Zero-setup configuration. The only thing OMNI ever needs is a Gemini API key, entered once in the UI
(or already present in .env / the GEMINI_API_KEY environment variable)."""
from __future__ import annotations

import os
import re

PC_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENV_FILES = [os.path.join(PC_DIR, ".env"), os.path.join(os.path.dirname(PC_DIR), ".env")]

GEMINI_TTS_MODELS = [
    {"id": "gemini-3.8-flash-lite-tts", "label": "Gemini 3.8 Flash-Lite TTS", "desc": "Fast & low-latency (Recommended)"},
    {"id": "gemini-3.8-flash-tts", "label": "Gemini 3.8 Flash TTS", "desc": "Studio-grade expressive voice"},
]

GEMINI_PREBUILT_VOICES = [
    {"name": "Aoede", "gender": "Female", "style": "Breezy & natural (ARIA default)"},
    {"name": "Kore", "gender": "Female", "style": "Firm & strong"},
    {"name": "Leda", "gender": "Female", "style": "Youthful & energetic"},
    {"name": "Zephyr", "gender": "Female", "style": "Bright & clear"},
    {"name": "Callirrhoe", "gender": "Female", "style": "Easy-going & friendly"},
    {"name": "Autonoe", "gender": "Female", "style": "Bright & cheerful"},
    {"name": "Despina", "gender": "Female", "style": "Smooth & gentle"},
    {"name": "Erinome", "gender": "Female", "style": "Clear & articulate"},
    {"name": "Laomedeia", "gender": "Female", "style": "Upbeat & positive"},
    {"name": "Achernar", "gender": "Female", "style": "Soft & warm"},
    {"name": "Gacrux", "gender": "Female", "style": "Mature & poised"},
    {"name": "Pulcherrima", "gender": "Female", "style": "Forward & confident"},
    {"name": "Vindemiatrix", "gender": "Female", "style": "Gentle & calm"},
    {"name": "Sulafat", "gender": "Female", "style": "Warm & soothing"},
    {"name": "Fenrir", "gender": "Male", "style": "Excitable & bold (ARCHER default)"},
    {"name": "Charon", "gender": "Male", "style": "Informative & calm"},
    {"name": "Orus", "gender": "Male", "style": "Firm & strategic"},
    {"name": "Puck", "gender": "Male", "style": "Upbeat & lively"},
    {"name": "Enceladus", "gender": "Male", "style": "Breathy & soft"},
    {"name": "Iapetus", "gender": "Male", "style": "Clear & clean"},
    {"name": "Umbriel", "gender": "Male", "style": "Easy-going & relaxed"},
    {"name": "Algieba", "gender": "Male", "style": "Smooth & flowing"},
    {"name": "Algenib", "gender": "Male", "style": "Gravelly & textured"},
    {"name": "Rasalgethi", "gender": "Male", "style": "Informative narrator"},
    {"name": "Alnilam", "gender": "Male", "style": "Confident & firm"},
    {"name": "Schedar", "gender": "Male", "style": "Even & steady"},
    {"name": "Achird", "gender": "Male", "style": "Friendly & warm"},
    {"name": "Zubenelgenubi", "gender": "Male", "style": "Casual & natural"},
    {"name": "Sadachbia", "gender": "Male", "style": "Lively & dynamic"},
    {"name": "Sadaltager", "gender": "Male", "style": "Knowledgeable & steady"},
]

_RETIRED_CHAT_MODELS = {"gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash", ""}
_RETIRED_TTS_MODELS = {
    "gemini-2.5-flash-preview-tts",
    "gemini-2.5-pro-preview-tts",
    "gemini-3.1-flash-tts-preview",
    "gemini-live-1",
    "gemini-4-live",
    "",
}


def _read_env_file(path: str) -> dict:
    out: dict = {}
    try:
        with open(path, encoding="utf-8") as f:
            for line in f:
                m = re.match(r"\s*([A-Z0-9_]+)\s*=\s*(.*?)\s*$", line)
                if m and not line.lstrip().startswith("#"):
                    val = m.group(2).strip().strip('"').strip("'")
                    if " #" in val:  # inline comment after the value
                        val = val.split(" #", 1)[0].strip()
                    out[m.group(1)] = val
    except OSError:
        pass
    return out


def _set_env_var(name: str, value: str) -> None:
    value = value.strip()
    path = ENV_FILES[0]
    lines: list[str] = []
    try:
        with open(path, encoding="utf-8") as f:
            lines = [l for l in f.read().splitlines() if not re.match(rf"\s*{re.escape(name)}\s*=", l)]
    except OSError:
        pass
    lines.append(f"{name}={value}")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    os.environ[name] = value


def get(name: str, default: str = "") -> str:
    if os.environ.get(name):
        return os.environ[name]
    for path in ENV_FILES:
        val = _read_env_file(path).get(name)
        if val:
            return val
    return default


def api_key() -> str:
    key = get("GEMINI_API_KEY")
    # Defence in depth: pasted keys often carry spaces/quotes/newlines — never send those to Google.
    key = re.sub(r"\s+", "", key.strip().strip('"').strip("'"))
    return "" if key in ("MY_GEMINI_API_KEY", "YOUR_API_KEY", "your_api_key_here") else key


def model_name() -> str:
    raw = get("GEMINI_MODEL", "gemini-3.5-flash-lite").removeprefix("models/").strip()
    if raw in _RETIRED_CHAT_MODELS:
        return "gemini-3.5-flash-lite"
    return raw


def tts_model() -> str:
    raw = get("GEMINI_TTS_MODEL", "gemini-3.8-flash-lite-tts").removeprefix("models/").strip()
    if raw in _RETIRED_TTS_MODELS:
        return "gemini-3.8-flash-lite-tts"
    return raw


def tts_voice() -> str:
    return get("GEMINI_TTS_VOICE", "Fenrir").strip() or "Fenrir"


def save_key(key: str) -> None:
    _set_env_var("GEMINI_API_KEY", key)


def save_voice_settings(model: str | None = None, voice: str | None = None) -> None:
    if model is not None:
        clean_model = model.removeprefix("models/").strip()
        if clean_model:
            _set_env_var("GEMINI_TTS_MODEL", clean_model)
    if voice is not None:
        clean_voice = voice.strip()
        if clean_voice:
            _set_env_var("GEMINI_TTS_VOICE", clean_voice)


def _bool_setting(name: str, default: bool = True) -> bool:
    raw = get(name, "").strip().lower()
    if not raw:
        return default
    if raw in ("0", "off", "no", "false", "disabled", "disable"):
        return False
    if raw in ("1", "on", "yes", "true", "enabled", "enable"):
        return True
    return default


def startup_settings() -> dict:
    """Phase 7: whether the startup spoken brief and its news section run.
    Stored in .env (OMNI_STARTUP_BRIEF / OMNI_STARTUP_NEWS), editable in
    Settings; both default ON."""
    return {
        "brief": _bool_setting("OMNI_STARTUP_BRIEF", True),
        "news": _bool_setting("OMNI_STARTUP_NEWS", True),
    }


def save_startup_settings(brief: bool | None = None, news: bool | None = None) -> dict:
    if brief is not None:
        _set_env_var("OMNI_STARTUP_BRIEF", "1" if brief else "0")
    if news is not None:
        _set_env_var("OMNI_STARTUP_NEWS", "1" if news else "0")
    return startup_settings()


# ---- Phase 8 voice-gender lock (Avatar + Soul + Voice move together) ----
PERSONA_GENDERS = ("female", "male", "orb")
_DEFAULT_VOICE_BY_GENDER = {"female": "Aoede", "male": "Fenrir"}


def normalize_persona_gender(value: str | None) -> str:
    g = str(value or "").strip().lower()
    if g in ("aria", "f", "woman"):
        return "female"
    if g in ("archer", "m", "man"):
        return "male"
    return g if g in PERSONA_GENDERS else "orb"


def voice_gender(name: str | None) -> str:
    """'female' / 'male' for a prebuilt Gemini voice name, '' when unknown."""
    want = str(name or "").strip().lower()
    if not want:
        return ""
    for v in GEMINI_PREBUILT_VOICES:
        if str(v.get("name", "")).lower() == want:
            return str(v.get("gender", "")).strip().lower()
    return ""


def default_voice_for_gender(gender: str | None) -> str:
    return _DEFAULT_VOICE_BY_GENDER.get(normalize_persona_gender(gender), "")


def ensure_gender_voice(voice: str | None, gender: str | None) -> str:
    """The lock: female persona always speaks with a female voice, male with
    a male voice, orb keeps its designated (currently saved) voice. A wrong
    gender is corrected to that gender's designated default."""
    g = normalize_persona_gender(gender)
    current = str(voice or "").strip() or tts_voice()
    if g == "orb":
        return current
    if voice_gender(current) == g:
        return current
    return _DEFAULT_VOICE_BY_GENDER[g]


def persona_gender() -> str:
    return normalize_persona_gender(get("OMNI_PERSONA_GENDER", "orb"))


def save_persona_gender(gender: str) -> str:
    g = normalize_persona_gender(gender)
    _set_env_var("OMNI_PERSONA_GENDER", g)
    return g


def resolve_speech_voice(voice: str | None = None) -> str:
    """What the server must actually speak with right now."""
    return ensure_gender_voice(voice if voice is not None else tts_voice(), persona_gender())


def orb_voice() -> str:
    """The voice Orb mode is designated to use. Recorded whenever Sir leaves
    Orb for a gendered persona (and whenever a voice is saved while in Orb),
    so Female/Male -> Orb always returns to Sir's own Orb voice instead of
    being stuck on the locked gender voice. Falls back to the saved voice
    while in Orb, else the male designated default (Fenrir)."""
    saved = get("OMNI_ORB_VOICE", "").strip()
    if saved and voice_gender(saved):
        return saved
    if persona_gender() == "orb":
        return tts_voice()
    return _DEFAULT_VOICE_BY_GENDER["male"]


def save_orb_voice(voice: str) -> str:
    v = str(voice or "").strip()
    if v and voice_gender(v):
        _set_env_var("OMNI_ORB_VOICE", v)
        return v
    return orb_voice()
