"""Local + Secure Remote web server for OMNI PC:
- Warm persistent Gemini Live WebSocket for ultra-fast Google AI Studio voice
- Automatic Always-On-Top floating window API
- Mobile remote control API with QR code, 6-digit PIN pairing, and unbuffered SSE stream
"""
from __future__ import annotations

import base64
import hashlib
import http.client
import json
import mimetypes
import os
import queue
import re
import secrets
import socket
import ssl
import struct
import subprocess
import sys
import threading
import time
import urllib.parse
from collections import OrderedDict
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

from . import config, news, telemetry
from .agent import Orchestrator, _post_json_keepalive, extract_text
from .control import PCController, is_dangerous
from .remote import RemoteManager, render_qr_svg
from .state import MODES, STATE
from . import task_memory
from .task_memory import MEMORY

WEB_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "web")
TOKEN = secrets.token_urlsafe(24)
# Phone/LAN access is opt-in: set OMNI_ALLOW_LAN=1. Default = this PC only (127.0.0.1).
LAN_ENABLED = os.environ.get("OMNI_ALLOW_LAN") == "1"
BIND_HOST = "0.0.0.0" if LAN_ENABLED else "127.0.0.1"
REMOTE = RemoteManager()

QUICK = {
    "VOLUME_UP", "VOLUME_DOWN", "MUTE", "PLAY_PAUSE", "NEXT", "PREV", "LOCK", "MINIMIZE_ALL", "SCREENSHOT",
    "BRIGHTNESS_UP", "BRIGHTNESS_DOWN", "SLEEP", "RESTART", "SHUTDOWN",
}

_TLS_LOCAL = threading.local()
_MODEL_COOLDOWN: dict[str, float] = {}
_COOLDOWN_LOCK = threading.Lock()

_AUDIO_CACHE: OrderedDict[str, tuple[bytes, str]] = OrderedDict()
_AUDIO_LOCK = threading.Lock()
_AUDIO_CACHE_MAX = 24

_LIVE_VOICE_MODELS = (
    {"id": "gemini-3.8-live", "label": "Gemini 3.8 Live (Native Audio)", "desc": "Persistent real-time voice engine"},
)


_FLOAT_LOCK = threading.Lock()
_FLOAT_PROC: subprocess.Popen | None = None


def toggle_screen_float() -> bool:
    """Open or close the floating live-screen window. Returns True when it is now open."""
    global _FLOAT_PROC
    with _FLOAT_LOCK:
        if _FLOAT_PROC and _FLOAT_PROC.poll() is None:
            _FLOAT_PROC.terminate()
            _FLOAT_PROC = None
            return False
        _FLOAT_PROC = subprocess.Popen(
            [sys.executable, "-m", "omni_pc.screenfloat"],
            cwd=config.PC_DIR, stdin=subprocess.PIPE,
        )
        time.sleep(0.8)
        if _FLOAT_PROC.poll() is not None:
            _FLOAT_PROC = None
            raise RuntimeError("floating window failed")
        return True


class Ctx:
    controller: PCController
    orch: Orchestrator
    port: int = 0


def _is_model_cooled_down(model_id: str) -> bool:
    with _COOLDOWN_LOCK:
        until = _MODEL_COOLDOWN.get(model_id, 0.0)
        if until <= time.time():
            _MODEL_COOLDOWN.pop(model_id, None)
            return False
        return True


def _mark_model_cooldown(model_id: str, seconds: float) -> None:
    with _COOLDOWN_LOCK:
        _MODEL_COOLDOWN[model_id] = time.time() + max(30.0, seconds)


def _parse_retry_seconds(err_msg: str, default: float = 600.0) -> float:
    m = re.search(r"retry in\s+(?:(\d+)h)?(?:(\d+)m)?(?:([\d.]+)s)?", err_msg or "", re.I)
    if m and any(m.groups()):
        total = float(m.group(1) or 0) * 3600 + float(m.group(2) or 0) * 60 + float(m.group(3) or 0)
        if total > 0:
            return min(total, 1800.0)
    return default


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


def _post_json_keepalive(base_url: str, path: str, payload: dict, headers: dict, timeout: int = 30) -> tuple[int, str]:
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


def _google_key_check(key: str) -> str:
    """Ask Google itself whether this key works. Returns ok|invalid|quota|network.

    A wrong/dead key must be caught HERE (at ACTIVATE time) with a clear message,
    instead of being saved and then failing every later command with a raw 401.
    """
    base = config.get("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com").rstrip("/")
    parsed = urllib.parse.urlparse(base)
    host = parsed.hostname or "generativelanguage.googleapis.com"
    scheme = (parsed.scheme or "https").lower()
    port = parsed.port or (443 if scheme == "https" else 80)
    prefix = parsed.path.rstrip("/")
    conn = None
    try:
        conn_cls = http.client.HTTPSConnection if scheme == "https" else http.client.HTTPConnection
        conn = conn_cls(host, port, timeout=8)
        conn.request("GET", prefix + "/v1beta/models", headers={"x-goog-api-key": key,
                                                                 "Connection": "close"})
        resp = conn.getresponse()
        resp.read()
        if resp.status == 200:
            return "ok"
        if resp.status == 429:
            return "quota"
        if resp.status in (400, 401, 403):
            return "invalid"
        return "network"
    except (OSError, http.client.HTTPException, ssl.SSLError):
        return "network"
    finally:
        if conn is not None:
            try:
                conn.close()
            except Exception:
                pass


def _wrap_pcm_as_wav(pcm: bytes, sample_rate: int = 24000, channels: int = 1, bits_per_sample: int = 16) -> bytes:
    if pcm.startswith(b"RIFF") and len(pcm) > 44:
        return pcm
    byte_rate = sample_rate * channels * (bits_per_sample // 8)
    block_align = channels * (bits_per_sample // 8)
    data_size = len(pcm)
    header = struct.pack(
        "<4sI4s4sIHHIIHH4sI",
        b"RIFF", 36 + data_size, b"WAVE", b"fmt ", 16, 1,
        channels, sample_rate, byte_rate, block_align, bits_per_sample,
        b"data", data_size,
    )
    return header + pcm


def _parse_sample_rate(mime_type: str) -> int:
    m = re.search(r"rate=(\d+)", mime_type or "", re.I)
    if m:
        rate = int(m.group(1))
        if 8000 <= rate <= 48000:
            return rate
    return 24000


def _ws_send_frame(sock: ssl.SSLSocket, opcode: int, payload: bytes) -> None:
    header = bytearray([0x80 | (opcode & 0x0F)])
    n = len(payload)
    if n < 126:
        header.append(0x80 | n)
    elif n < 65536:
        header.append(0x80 | 126)
        header.extend(struct.pack("!H", n))
    else:
        header.append(0x80 | 127)
        header.extend(struct.pack("!Q", n))
    mask = os.urandom(4)
    header.extend(mask)
    masked = bytes(b ^ mask[i & 3] for i, b in enumerate(payload))
    sock.sendall(bytes(header) + masked)


def _ws_read_exact(sock: ssl.SSLSocket, buf: bytearray, n: int) -> bytes:
    while len(buf) < n:
        chunk = sock.recv(max(4096, n - len(buf)))
        if not chunk:
            raise ConnectionError("WebSocket closed.")
        buf.extend(chunk)
    out = bytes(buf[:n])
    del buf[:n]
    return out


def _ws_recv_frame(sock: ssl.SSLSocket, buf: bytearray) -> tuple[int, bytes]:
    while True:
        hdr = _ws_read_exact(sock, buf, 2)
        opcode = hdr[0] & 0x0F
        masked = (hdr[1] & 0x80) != 0
        length = hdr[1] & 0x7F
        if length == 126:
            length = struct.unpack("!H", _ws_read_exact(sock, buf, 2))[0]
        elif length == 127:
            length = struct.unpack("!Q", _ws_read_exact(sock, buf, 8))[0]
        mask = _ws_read_exact(sock, buf, 4) if masked else b""
        payload = _ws_read_exact(sock, buf, length) if length > 0 else b""
        if masked:
            payload = bytes(b ^ mask[i & 3] for i, b in enumerate(payload))
        if opcode == 0x9:
            _ws_send_frame(sock, 0xA, payload)
            continue
        if opcode == 0xA:
            continue
        return opcode, payload


class _LiveVoicePool:
    """Maintains one warm, pre-connected Gemini Live WebSocket so voice replies start almost instantly."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._sock: ssl.SSLSocket | None = None
        self._buf = bytearray()
        self._sig: str = ""
        self._turns: int = 0
        self._last_used: float = 0.0

    def _close_locked(self) -> None:
        if self._sock is not None:
            try:
                _ws_send_frame(self._sock, 0x8, struct.pack("!H", 1000))
            except Exception:
                pass
            try:
                self._sock.close()
            except Exception:
                pass
        self._sock = None
        self._buf = bytearray()
        self._sig = ""
        self._turns = 0

    def reset(self) -> None:
        with self._lock:
            self._close_locked()

    def _connect_locked(self, model_id: str, voice_name: str, key: str, base_url: str) -> None:
        self._close_locked()
        parsed = urllib.parse.urlparse(base_url)
        host = parsed.hostname or "generativelanguage.googleapis.com"
        port = parsed.port or 443
        ws_path = f"/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key={urllib.parse.quote(key)}"
        ws_key = base64.b64encode(os.urandom(16)).decode("ascii")

        raw_sock = socket.create_connection((host, port), timeout=10)
        sock = ssl.create_default_context().wrap_socket(raw_sock, server_hostname=host)
        sock.settimeout(12)

        upgrade_req = (
            f"GET {ws_path} HTTP/1.1\r\n"
            f"Host: {host}\r\n"
            f"Upgrade: websocket\r\n"
            f"Connection: Upgrade\r\n"
            f"Sec-WebSocket-Key: {ws_key}\r\n"
            f"Sec-WebSocket-Version: 13\r\n\r\n"
        ).encode("ascii")
        sock.sendall(upgrade_req)

        buf = bytearray()
        while b"\r\n\r\n" not in buf:
            chunk = sock.recv(4096)
            if not chunk:
                sock.close()
                raise RuntimeError(f"Live API handshake failed ({model_id}).")
            buf.extend(chunk)
        hdr_end = buf.index(b"\r\n\r\n")
        resp_hdr = bytes(buf[:hdr_end]).decode("latin-1", "ignore")
        del buf[:hdr_end + 4]
        status_line = resp_hdr.splitlines()[0] if resp_hdr else ""
        if " 101 " not in status_line:
            sock.close()
            raise RuntimeError(f"Live API upgrade rejected ({model_id}): {status_line}")

        setup_msg = {
            "setup": {
                "model": f"models/{model_id}",
                "systemInstruction": {
                    "parts": [{
                        "text": (
                            "You are a pure verbatim text-to-speech voice engine for OMNI AI. "
                            "For every user message, read ONLY that exact latest text aloud quickly, warmly, and naturally "
                            "in its original language (Bangla or English). Never add replies, greetings, or extra words."
                        )
                    }]
                },
                "generationConfig": {
                    "responseModalities": ["AUDIO"],
                    "speechConfig": {
                        "voiceConfig": {
                            "prebuiltVoiceConfig": {
                                "voiceName": voice_name,
                            }
                        }
                    },
                },
            }
        }
        _ws_send_frame(sock, 0x1, json.dumps(setup_msg).encode("utf-8"))

        deadline = time.time() + 7.0
        while time.time() < deadline:
            op, payload = _ws_recv_frame(sock, buf)
            if op == 0x8:
                sock.close()
                raise RuntimeError(f"Live API closed during setup ({model_id}).")
            if op in (0x1, 0x2):
                msg = json.loads(payload.decode("utf-8", "ignore"))
                if "setupComplete" in msg:
                    self._sock = sock
                    self._buf = buf
                    self._sig = f"{key}|{model_id}|{voice_name}|{base_url}"
                    self._turns = 0
                    self._last_used = time.time()
                    return
        sock.close()
        raise RuntimeError(f"Live API setup timed out ({model_id}).")

    def synthesize(self, clean_text: str, model_id: str, voice_name: str, key: str, base_url: str) -> tuple[bytes, str]:
        sig = f"{key}|{model_id}|{voice_name}|{base_url}"
        with self._lock:
            for attempt in range(2):
                stale = (
                    self._sock is None
                    or self._sig != sig
                    or self._turns >= 14
                    or (time.time() - self._last_used) > 120.0
                )
                if stale:
                    self._connect_locked(model_id, voice_name, key, base_url)
                assert self._sock is not None
                try:
                    self._sock.settimeout(12)
                    client_msg = {
                        "clientContent": {
                            "turns": [{"role": "user", "parts": [{"text": clean_text}]}],
                            "turnComplete": True,
                        }
                    }
                    _ws_send_frame(self._sock, 0x1, json.dumps(client_msg).encode("utf-8"))

                    pcm_chunks = bytearray()
                    sample_rate = 24000
                    deadline = time.time() + 14.0
                    while time.time() < deadline:
                        op, payload = _ws_recv_frame(self._sock, self._buf)
                        if op == 0x8:
                            raise ConnectionError("Live API closed socket.")
                        if op not in (0x1, 0x2):
                            continue
                        msg = json.loads(payload.decode("utf-8", "ignore"))
                        sc = msg.get("serverContent") or {}
                        mt = sc.get("modelTurn") or {}
                        for p in mt.get("parts") or []:
                            inline = p.get("inlineData") or p.get("inline_data")
                            if inline and inline.get("data"):
                                mime = str(inline.get("mimeType") or inline.get("mime_type") or "")
                                if mime:
                                    sample_rate = _parse_sample_rate(mime)
                                pcm_chunks.extend(base64.b64decode(inline["data"]))
                        if sc.get("turnComplete"):
                            inter_status = str(sc.get("interactionStatus") or "IDLE").upper()
                            if inter_status in ("IDLE", ""):
                                break

                    if not pcm_chunks:
                        raise RuntimeError(f"Live API returned no audio ({model_id}).")
                    self._turns += 1
                    self._last_used = time.time()
                    return _wrap_pcm_as_wav(bytes(pcm_chunks), sample_rate=sample_rate), "audio/wav"
                except Exception:
                    self._close_locked()
                    if attempt == 1:
                        raise
        raise RuntimeError("Live voice synthesis failed.")

    def prewarm_async(self) -> None:
        def worker():
            key = config.api_key()
            if not key:
                return
            base = config.get("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com").rstrip("/")
            model = config.tts_model()
            if "live" not in model.lower():
                return  # REST TTS needs no warm socket
            voice = config.tts_voice()
            with self._lock:
                try:
                    self._connect_locked(model, voice, key, base)
                except Exception:
                    self._close_locked()

        threading.Thread(target=worker, daemon=True).start()


_LIVE_POOL = _LiveVoicePool()


def _synthesize_via_rest_tts(
    clean_text: str,
    candidate_model: str,
    voice_name: str,
    style: str,
    key: str,
    base: str,
) -> tuple[bytes, str]:
    path = f"/v1beta/models/{candidate_model}:generateContent"
    last_err = f"REST TTS failed ({candidate_model})"
    for include_style in (True, False):
        part: dict = {"text": clean_text}
        if include_style and style:
            part["speechMetadata"] = {"style": style}

        body = {
            "contents": [{"role": "user", "parts": [part]}],
            "generationConfig": {
                "responseModalities": ["AUDIO"],
                "speechConfig": {
                    "voiceConfig": {
                        "prebuiltVoiceConfig": {
                            "voiceName": voice_name,
                        }
                    }
                },
            },
        }
        status, raw_text = _post_json_keepalive(
            base, path, body, {"x-goog-api-key": key}, timeout=20,
        )
        if status == 200:
            raw = json.loads(raw_text)
            parts = raw["candidates"][0]["content"]["parts"]
            for p in parts:
                inline = p.get("inlineData") or p.get("inline_data")
                if inline and inline.get("data"):
                    audio_bytes = base64.b64decode(inline["data"])
                    mime = str(inline.get("mimeType") or inline.get("mime_type") or "audio/wav")
                    if "wav" in mime.lower() or audio_bytes.startswith(b"RIFF"):
                        return audio_bytes, "audio/wav"
                    if "mpeg" in mime.lower() or "mp3" in mime.lower():
                        return audio_bytes, "audio/mpeg"
                    if "ogg" in mime.lower():
                        return audio_bytes, "audio/ogg"
                    return _wrap_pcm_as_wav(audio_bytes, sample_rate=_parse_sample_rate(mime)), "audio/wav"
            raise RuntimeError(f"Model {candidate_model} returned no audio.")

        try:
            err_msg = json.loads(raw_text)["error"]["message"]
        except Exception:
            err_msg = raw_text[:200]
        last_err = f"HTTP {status}: {err_msg}"

        if status == 400 and include_style:
            continue
        if status == 429:
            _mark_model_cooldown(candidate_model, _parse_retry_seconds(err_msg, 900.0))
            raise RuntimeError(last_err)
        if status == 404:
            _mark_model_cooldown(candidate_model, 1800.0)
            raise RuntimeError(last_err)
        raise RuntimeError(last_err)

    raise RuntimeError(last_err)


def synthesize_gemini_tts(
    text: str,
    model: str | None = None,
    voice: str | None = None,
    style: str | None = None,
) -> tuple[bytes, str]:
    key = config.api_key()
    if not key:
        raise RuntimeError("NO_KEY")

    clean_text = re.sub(r"[*_#`~]+", " ", str(text or "")).strip()
    clean_text = re.sub(r"https?://\S+", "", clean_text).strip()
    clean_text = re.sub(r"\s+", " ", clean_text).strip()
    if len(clean_text) > 4000:  # never cut mid-sentence: end at a sentence boundary
        _cut = max(clean_text.rfind("।", 0, 4000), clean_text.rfind(".", 0, 4000))
        clean_text = clean_text[:_cut + 1] if _cut > 2000 else clean_text[:4000]
    if not clean_text:
        raise RuntimeError("Empty text for TTS.")

    base = config.get("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com").rstrip("/")
    chosen_model = (model or config.tts_model()).removeprefix("models/").strip()
    chosen_voice = (voice or config.tts_voice()).strip() or "Fenrir"
    _requested_voice = chosen_voice
    chosen_voice = config.resolve_speech_voice(chosen_voice)
    if chosen_voice != _requested_voice:
        try:
            config.save_voice_settings(voice=chosen_voice)
            STATE.log("VOICE", f"gender lock: {_requested_voice} -> {chosen_voice}")
        except Exception:
            pass
    chosen_style = (style or "warm, natural, friendly human voice, clear, brisk and fast at a natural conversational speed (about 170 words per minute), smooth continuous speech with no long pauses, no robotic or monotone tone, exactly like a real human assistant speaking quickly and warmly to Sir").strip()

    ordered_models: list[str] = []
    for m in (
        chosen_model,
        "gemini-3.8-flash-lite-tts",
        "gemini-3.8-flash-tts",
        "gemini-3.8-live",
    ):
        if m and m not in ordered_models:
            ordered_models.append(m)

    active_pass = [m for m in ordered_models if not _is_model_cooled_down(m)]
    if not active_pass:
        active_pass = ["gemini-3.8-flash-lite-tts", "gemini-3.8-live"]

    errors: list[str] = []
    for candidate_model in active_pass:
        try:
            if "live" in candidate_model.lower():
                return _LIVE_POOL.synthesize(clean_text, candidate_model, chosen_voice, key, base)
            return _synthesize_via_rest_tts(clean_text, candidate_model, chosen_voice, chosen_style, key, base)
        except Exception as e:
            err_s = str(e)
            errors.append(f"{candidate_model}: {err_s[:100]}")
            if "429" in err_s or "quota" in err_s.lower():
                _mark_model_cooldown(candidate_model, _parse_retry_seconds(err_s, 600.0))
            elif "404" in err_s or "rejected" in err_s.lower():
                _mark_model_cooldown(candidate_model, 1800.0)
            continue

    raise RuntimeError(" | ".join(errors) or "Google AI Studio voice unavailable.")


def cache_tts_audio(text: str, style: str | None = None) -> str | None:
    try:
        audio_bytes, mime = synthesize_gemini_tts(text, style=style)
    except Exception as e:
        STATE.log("VOICE", f"Audio skipped: {str(e)[:120]}")
        return None
    audio_id = secrets.token_urlsafe(10)
    with _AUDIO_LOCK:
        _AUDIO_CACHE[audio_id] = (audio_bytes, mime)
        while len(_AUDIO_CACHE) > _AUDIO_CACHE_MAX:
            _AUDIO_CACHE.popitem(last=False)
    return audio_id


def transcribe_audio(audio_bytes: bytes, mime: str) -> str:
    """Speech-to-text via Gemini — the mic fallback for browsers without
    SpeechRecognition (e.g. phone Safari) and a backup on any phone:
    the browser records audio, POSTs it to /api/stt, we transcribe exactly."""
    key = config.api_key()
    if not key:
        raise RuntimeError("NO_KEY")
    if not audio_bytes:
        raise RuntimeError("Empty recording.")
    mime = (mime or "audio/webm").split(";")[0].strip().lower()
    if not mime.startswith("audio/"):
        mime = "audio/webm"
    base = config.get("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com").rstrip("/")
    candidates: list[str] = []
    for m in (config.model_name(), "gemini-3.5-flash-lite", "gemini-3.8-flash"):
        if m and m not in candidates:
            candidates.append(m)
    payload = {
        "contents": [{"role": "user", "parts": [
            {"text": "Transcribe this speech EXACTLY as spoken (Bangla/Banglish/English as-is). Return ONLY the transcript text, nothing else."},
            {"inline_data": {"mime_type": mime, "data": base64.b64encode(audio_bytes).decode()}},
        ]}],
        "generationConfig": {"maxOutputTokens": 400},
    }
    last_err = "STT failed"
    for candidate in candidates:
        conn = http.client.HTTPSConnection(
            urllib.parse.urlparse(base).hostname or "generativelanguage.googleapis.com",
            urllib.parse.urlparse(base).port or 443, timeout=30,
        ) if base.startswith("https") else http.client.HTTPConnection(
            urllib.parse.urlparse(base).hostname or "generativelanguage.googleapis.com",
            urllib.parse.urlparse(base).port or 80, timeout=30,
        )
        try:
            path = urllib.parse.urlparse(base).path.rstrip("/") + f"/v1beta/models/{candidate}:generateContent"
            conn.request("POST", path, json.dumps(payload).encode(),
                         {"Content-Type": "application/json", "x-goog-api-key": key})
            resp = conn.getresponse()
            raw_text = resp.read().decode("utf-8", "ignore")
            if resp.status != 200:
                last_err = f"STT API error {resp.status}: {raw_text[:160]}"
                continue
            raw = json.loads(raw_text)
            parts = raw["candidates"][0]["content"]["parts"]
            text_out = "".join(p.get("text", "") for p in parts if not p.get("thought")).strip()
            # Tolerate a JSON-wrapped transcript if a model wraps it anyway.
            if text_out.startswith("{"):
                try:
                    obj = json.loads(text_out)
                    if isinstance(obj, dict):
                        text_out = str(obj.get("text") or obj.get("transcript") or text_out)
                except Exception:
                    pass
            return re.sub(r"\s+", " ", text_out).strip()[:600]
        except Exception as e:
            last_err = f"STT problem: {e}"
        finally:
            try:
                conn.close()
            except Exception:
                pass
    raise RuntimeError(last_err)


# ---- Phase 7 startup brief (Task Memory reminder + top news) ----
_STARTUP_LOCK = threading.RLock()
_STARTUP_CACHE: dict | None = None
_STARTUP_THREAD: threading.Thread | None = None
_VISIT_TOUCHED = False
_VISIT_PREV_TS: int | None = None


def _touch_visit_once() -> None:
    """Stamp this launch as a visit exactly once; keeps the PREVIOUS visit's
    timestamp so the brief can say how long Sir was away."""
    global _VISIT_PREV_TS, _VISIT_TOUCHED
    if _VISIT_TOUCHED:
        return
    _VISIT_TOUCHED = True
    try:
        _VISIT_PREV_TS = MEMORY.touch_visit()
    except Exception:
        _VISIT_PREV_TS = None


def _startup_visit_line() -> str:
    prev = _VISIT_PREV_TS
    if not isinstance(prev, int):
        try:
            prev = MEMORY.previous_visit()
        except Exception:
            prev = 0
    if not isinstance(prev, int):
        return ""
    try:
        return task_memory.visit_gap_line(prev)
    except Exception:
        return ""


def _startup_setting_value(value, default=None):
    if value is None:
        return default
    if isinstance(value, bool):
        return value
    if isinstance(value, (int, float)):
        return bool(value)
    if isinstance(value, str):
        return value.strip().lower() not in ("0", "off", "no", "false", "disabled", "disable")
    return default


def _startup_reminder(task: dict) -> str:
    if not task:
        return ""
    goal = re.sub(r"\s+", " ", str(task.get("goal", "") or "")).strip()[:160]
    if not goal:
        return ""
    detail = re.sub(r"\s+", " ", str(task.get("error", "") or task.get("result", "") or "")).strip()[:160]
    status = str(task.get("status", "") or "").lower()
    if status == "failed":
        why = f" শেষবার সেখানে আটকে গিয়েছিলাম: {detail}।" if detail else "।"
        return f"আগের অসমাপ্ত কাজ: {goal}{why} চাইলে এখান থেকে আবার শুরু করতে পারি।"
    if status == "stopped":
        return f"শেষবার কাজটা মাঝপথে থেমে গিয়েছিল: {goal}। চাইলে এখান থেকে আবার শুরু করতে পারি।"
    return f"আগের কাজের প্রসঙ্গে: {goal}।"


def _bangla_news_brief(items: list[dict], context: str = "") -> dict | None:
    """The WHOLE spoken startup brief, made by Sir's brain (Gemini) — nothing
    hard-coded: greeting + last-visit / what-he-was-doing context + short
    Bangla news summary, plus Bangla titles for the screen.

    Uses the EXACT payload the working brain uses (agent.decide): system
    instruction + responseMimeType json + thinking MINIMAL first, then a
    temperature config, per model, with the brain's model fallbacks. The
    previous version omitted responseMimeType/thinkingConfig, so on Sir's
    PC the reply came back unparseable and everything silently failed.

    Layered so one bad reply cannot kill the brief: full JSON (speech +
    titles) -> grounded-search headlines when RSS gave nothing -> plain
    spoken-text call -> titles-only translation call. Every failure is
    logged to the NEWS log line so Sir can see WHY in the LOG panel.
    Returns {"speech_text", "titles_bn", "sources"} or None."""
    if os.environ.get("OMNI_NEWS_BANGLA") == "0":
        return None
    key = config.api_key()
    if not key:
        STATE.log("NEWS", "Bangla brief skipped: API key নেই।")
        return None
    items = items or []
    base = config.get("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com").rstrip("/")
    candidates: list[str] = []
    for _m in (config.model_name(), "gemini-3.5-flash-lite", "gemini-3.8-flash"):
        if _m and _m not in candidates:
            candidates.append(_m)
    _system = "তুমি Omni, Sir-এর personal assistant। সব কথা পরিষ্কার বাংলায় বলবে।"

    def _call(prompt: str, json_mode: bool = True, grounded: bool = False,
              max_tokens: int = 2500):
        """One brain call mirroring agent.decide's transport exactly.
        Returns (text_or_None, last_error)."""
        last_err = "no response"
        for model in candidates:
            model_dead = False
            stop_all = False
            for fast_cfg in (True, False):
                if model_dead or stop_all:
                    break
                gen: dict = {"maxOutputTokens": max_tokens}
                if json_mode:
                    gen["responseMimeType"] = "application/json"
                if fast_cfg:
                    gen["thinkingConfig"] = {"thinkingLevel": "MINIMAL"}
                else:
                    gen["temperature"] = 0.3
                body = {"system_instruction": {"parts": [{"text": _system}]},
                        "contents": [{"role": "user", "parts": [{"text": prompt}]}],
                        "generationConfig": gen}
                if grounded:
                    body["tools"] = [{"google_search": {}}]
                for _attempt in range(2):
                    try:
                        status, raw_text = _post_json_keepalive(
                            base, f"/v1beta/models/{model}:generateContent", body,
                            {"x-goog-api-key": key}, timeout=25)
                    except Exception as e:
                        last_err = f"{model} network: {e}"
                        continue
                    if status != 200:
                        try:
                            msg = json.loads(raw_text)["error"]["message"]
                        except Exception:
                            msg = str(raw_text)[:160]
                        last_err = f"{model} HTTP {status}: {msg}"
                        if status == 401:
                            stop_all = True
                            break
                        if status == 404:
                            model_dead = True
                            break
                        if status == 400 and fast_cfg:
                            break
                        continue
                    try:
                        return extract_text(json.loads(raw_text)), ""
                    except Exception as e:
                        last_err = f"{model} bad response: {e}"
                        continue
            if stop_all:
                break
        return None, last_err

    def _loads(text):
        if not text:
            return None
        t = text.replace("```json", " ").replace("```", " ").strip()
        s, e = t.find("{"), t.rfind("}")
        try:
            if s != -1 and e > s:
                return json.loads(t[s:e + 1])
            return json.loads(t)
        except Exception:
            return None

    def _clean_titles(raw_titles):
        return [str(x).strip()[:220] for x in (raw_titles or []) if str(x).strip()]

    speech = ""
    titles: list[str] = []
    sources: list[str] = []
    errs: list[str] = []
    listing_lines = []
    for i, it in enumerate(items, 1):
        listing_lines.append(f"{i}. [{it.get('source', '')}] {it.get('title', '')} — {it.get('summary', '')}"[:300])

    # Layer 1: one JSON call -> spoken brief + Bangla titles.
    if items:
        prompt = ("নিচের প্রসঙ্গ ব্যবহার করে শুধু JSON দাও, কোনো ব্যাখ্যা নয়: "
                  "{\"speech_text\": \"...\", \"titles_bn\": [\"...\"]}। "
                  f"প্রসঙ্গ: {context} "
                  "speech_text হবে পরিষ্কার বাংলায় মুখে বলার মতো স্বাভাবিক কথা: শুরুতে সময় অনুযায়ী সালাম, "
                  "তারপর প্রসঙ্গে থাকা শেষ আগমন ও আগের কাজের/বিষয়ের কথা নিজের ভাষায় এক-দুই বাক্যে, এরপর "
                  "সবচেয়ে গুরুত্বপূর্ণ ২-৩টা খবর মোট ৩-৪ বাক্যে source-এর নামসহ (বাকি খবর মুখে বলবে না), "
                  "শেষে স্বাভাবিকভাবে বলবে এখন Sir-এর কথা শোনার জন্য প্রস্তুত। মোট ৪-৭ বাক্য। "
                  "titles_bn হবে প্রতিটা শিরোনামের স্বাভাবিক বাংলা অনুবাদ একই ক্রমে।\n"
                  + "\n".join(listing_lines))
        _text, _err = _call(prompt)
        _obj = _loads(_text) if _text else None
        if isinstance(_obj, dict):
            speech = str(_obj.get("speech_text") or "").strip()
            titles = _clean_titles(_obj.get("titles_bn"))
        elif _err:
            errs.append(f"full: {_err}")

    # Layer 2: RSS gave nothing -> the brain itself fetches today's news
    # from the internet (grounded search) and answers in Bangla.
    if not items:
        prompt_g = (f"প্রসঙ্গ: {context} "
                    "ইন্টারনেটে আজকের সবচেয়ে গুরুত্বপূর্ণ ৫টা খবর খুঁজে শুধু JSON দাও: "
                    "{\"speech_text\": \"...\", \"headlines\": [{\"title_bn\": \"...\", \"source\": \"...\"}]}। "
                    "headlines-এর title_bn হবে প্রতিটা খবরের বাংলায় শিরোনাম, source হবে খবরের মাধ্যমের নাম বাংলায়। "
                    "speech_text হবে পরিষ্কার বাংলায় মুখে বলার মতো: শুরুতে সময় অনুযায়ী সালাম, তারপর প্রসঙ্গের "
                    "শেষ আগমন ও আগের বিষয়ের কথা এক-দুই বাক্যে, এরপর সবচেয়ে গুরুত্বপূর্ণ ২-৩টা খবর source-সহ, "
                    "শেষে স্বাভাবিকভাবে এখন Sir-এর কথা শোনার জন্য প্রস্তুত বলবে। মোট ৪-৬ বাক্য।")
        _text, _err = _call(prompt_g, grounded=True)
        _obj = _loads(_text) if _text else None
        if not isinstance(_obj, dict):
            _text2, _err2 = _call(prompt_g, json_mode=False, grounded=True, max_tokens=1500)
            _obj2 = _loads(_text2) if _text2 else None
            if isinstance(_obj2, dict):
                _obj, _err = _obj2, ""
            elif _err2:
                _err = _err2
        if isinstance(_obj, dict):
            speech = str(_obj.get("speech_text") or "").strip()
            for _h in (_obj.get("headlines") or []):
                if isinstance(_h, dict) and str(_h.get("title_bn") or "").strip():
                    titles.append(str(_h["title_bn"]).strip()[:220])
                    sources.append(str(_h.get("source") or "").strip()[:60])
            if not titles:
                titles = _clean_titles(_obj.get("titles_bn"))
        elif _err:
            errs.append(f"grounded: {_err}")

    # Layer 3: plain spoken-text call (no JSON to break).
    if not speech:
        prompt_p = (f"প্রসঙ্গ: {context} "
                    + (("আজকের খবর:\n" + "\n".join(listing_lines) + " ") if listing_lines else "")
                    + "শুধু মুখে বলার কথাটা লেখো, কোনো JSON নয়, কোনো ব্যাখ্যা নয়। সময় অনুযায়ী সালাম, "
                      "প্রসঙ্গের শেষ আগমন ও আগের বিষয়ের কথা, গুরুত্বপূর্ণ ২-৩টা খবর source-সহ (খবর থাকলে), "
                      "শেষে এখন Sir-এর কথা শোনার জন্য প্রস্তুত — মোট ৪-৬ বাক্য, পরিষ্কার বাংলায়।")
        _text, _err = _call(prompt_p, json_mode=False, max_tokens=900)
        if _text and _text.strip():
            speech = re.sub(r"\s+", " ", _text).strip()
        elif _err:
            errs.append(f"plain: {_err}")

    # Layer 4: titles-only translation (short output, hard to break).
    if items and len(titles) < len(items):
        numbered = "\n".join(f"{i}. {it.get('title', '')}" for i, it in enumerate(items, 1))
        prompt_t = ("নিচের শিরোনামগুলো স্বাভাবিক বাংলায় অনুবাদ করে শুধু JSON দাও: "
                    "{\"titles_bn\": [\"...\"]} — প্রতিটা শিরোনামের বাংলা, একই ক্রমে, কোনো ব্যাখ্যা নয়।\n"
                    + numbered)
        _text, _err = _call(prompt_t, max_tokens=1200)
        _obj = _loads(_text) if _text else None
        if isinstance(_obj, dict):
            _got = _clean_titles(_obj.get("titles_bn"))
            if len(_got) > len(titles):
                titles = _got
        elif _err:
            errs.append(f"titles: {_err}")

    if items:
        titles = titles[:len(items)]
    if speech or titles:
        STATE.log("NEWS", f"Bangla brief ok: speech {len(speech)} chars, Bangla titles {len(titles)}/{len(items) if items else '?'}")
        return {"speech_text": speech, "titles_bn": titles, "sources": sources}
    STATE.log("NEWS", "Bangla brief FAILED (সব brain layer): " + ("; ".join(errs) or "no brain response")[:300])
    return None

def build_startup_brief(include_news: bool = True, complete: bool = True, on_items=None) -> dict:
    """Reminder-only when include_news is False (fast path for /api/state);
    the background refresh rebuilds it complete with real fetched headlines."""
    settings = config.startup_settings()
    generated_at = time.strftime("%H:%M:%S")
    if not settings.get("brief"):
        return {"id": "disabled", "enabled": False, "complete": True, "reminder": "", "visit_line": "",
                "speech_text": "", "news": [], "settings": settings, "generated_at": generated_at}
    try:
        task = MEMORY.last_unfinished() or {}
    except Exception:
        task = {}
    reminder = _startup_reminder(task)
    visit_line = _startup_visit_line()
    items: list[dict] = []
    if settings.get("news") and include_news:
        try:
            raw_items = news.fetch_top_news(5) or []
        except Exception:
            raw_items = []
        for it in raw_items[:5]:
            if not isinstance(it, dict):
                continue
            title = re.sub(r"\s+", " ", str(it.get("title", "") or "")).strip()
            if title:
                items.append({
                    "title": title[:220],
                    "source": str(it.get("source", "") or "সংবাদ মাধ্যম")[:60],
                    "link": str(it.get("link", "") or "")[:400],
                    "published": str(it.get("published", "") or "")[:60],
                    "summary": str(it.get("summary", "") or "")[:180],
                })
    if on_items is not None and items:
        # Sir wants headlines the moment the app opens: publish what RSS
        # already returned NOW; Bangla titles + speech follow in the final
        # payload built below.
        try:
            on_items({"id": "briefing", "enabled": True, "complete": False,
                      "reminder": reminder, "visit_line": visit_line, "speech_text": "",
                      "news": [dict(_it) for _it in items], "settings": settings,
                      "generated_at": generated_at})
        except Exception:
            pass
    _hour = time.localtime().tm_hour
    _daypart = ("সকাল" if 5 <= _hour < 12 else "দুপুর" if 12 <= _hour < 17 else
                "সন্ধ্যা" if 17 <= _hour < 21 else "রাত্রি")
    # Sir's rule: no hard-coded greeting/filler sentences. The brain opens
    # the brief (greeting + visit/unfinished context + short news summary)
    # in ONE line it phrases itself; if that call is unavailable, only the
    # factual data readouts are spoken — never a written canned sentence.
    # Rich brain context: when Sir last came, what he said/did last time —
    # the brain phrases it all itself (Sir: no hard-coded spoken sentences).
    _ctx_bits = [f"এখন {_daypart} সময়"]
    if visit_line:
        _ctx_bits.append(f"শেষ আগমন: {visit_line}")
    _task_goal = ""
    if task:
        _task_goal = re.sub(r"\s+", " ", str(task.get("goal", "") or "")).strip()[:160]
        _detail = re.sub(r"\s+", " ", str(task.get("error", "") or task.get("result", "") or "")).strip()[:160]
        _status = str(task.get("status", "") or "")
        if _task_goal:
            _ctx_bits.append(f"আগের অসমাপ্ত কাজ: {_task_goal} (অবস্থা: {_status}" + (f", বিবরণ: {_detail}" if _detail else "") + ")")
    try:
        _recent = MEMORY.recent_tasks(2) or []
    except Exception:
        _recent = []
    if isinstance(_recent, list):
        for _t in _recent:
            if not isinstance(_t, dict):
                continue
            _g = re.sub(r"\s+", " ", str(_t.get("goal", "") or "")).strip()[:120]
            _r = re.sub(r"\s+", " ", str(_t.get("result", "") or "")).strip()[:160]
            if _g and _g != _task_goal:
                _ctx_bits.append(f"সম্প্রতি Sir বলেছিলেন: {_g}" + (f" — ফল ছিল: {_r}" if _r else ""))
    _opening_context = "। ".join(_ctx_bits) + "।"
    _bn_speech = ""
    if complete:
        _bn = _bangla_news_brief(items, _opening_context)
        if _bn:
            if items:
                for _idx, _title_bn in enumerate(_bn.get("titles_bn") or []):
                    if _title_bn and _idx < len(items):
                        items[_idx]["title_bn"] = _title_bn[:220]
            elif settings.get("news"):
                # RSS empty: the brain's own internet headlines (already Bangla).
                _srcs = _bn.get("sources") or []
                for _idx, _tb in enumerate(_bn.get("titles_bn") or []):
                    if not str(_tb or "").strip():
                        continue
                    _src = str(_srcs[_idx] or "").strip()[:60] if _idx < len(_srcs) else ""
                    items.append({"title": str(_tb)[:220], "title_bn": str(_tb)[:220],
                                  "source": _src or "Gemini খবর", "link": "",
                                  "published": "", "summary": ""})
            _bn_speech = str(_bn.get("speech_text") or "").strip()
    # Brain-made opening, or silence — never a written canned sentence.
    speech = _bn_speech
    brief_id = hashlib.sha1((speech + "|" + generated_at).encode("utf-8", "ignore")).hexdigest()[:12]
    return {"id": brief_id, "enabled": True, "complete": bool(complete), "reminder": reminder,
            "visit_line": visit_line,
            "speech_text": speech, "news": items, "settings": settings, "generated_at": generated_at}


def _startup_copy(payload: dict) -> dict:
    out = dict(payload or {})
    out["news"] = [dict(x) for x in (out.get("news") or [])]
    out["settings"] = dict(out.get("settings") or {})
    return out


def get_startup_brief() -> dict:
    global _STARTUP_CACHE
    with _STARTUP_LOCK:
        cached = _STARTUP_CACHE
    if cached:
        if not cached.get("complete"):
            ensure_startup_brief_async()
        return _startup_copy(cached)
    settings = config.startup_settings()
    payload = build_startup_brief(include_news=False, complete=False)
    with _STARTUP_LOCK:
        if _STARTUP_CACHE is None:
            _STARTUP_CACHE = payload
        else:
            payload = _STARTUP_CACHE
    if settings.get("brief") and not payload.get("complete"):
        ensure_startup_brief_async()
    return _startup_copy(payload)


def _refresh_startup_brief() -> dict:
    global _STARTUP_CACHE, _STARTUP_THREAD
    def _publish_fast(fast_payload: dict) -> None:
        try:
            STATE.set_startup_brief(_startup_copy(fast_payload))
        except Exception:
            pass
    try:
        payload = build_startup_brief(include_news=True, complete=True, on_items=_publish_fast)
    except Exception:
        payload = {"id": "empty", "enabled": True, "complete": True, "reminder": "",
                   "visit_line": "", "speech_text": "", "news": [],
                   "settings": config.startup_settings(), "generated_at": time.strftime("%H:%M:%S")}
    with _STARTUP_LOCK:
        _STARTUP_CACHE = payload
        _STARTUP_THREAD = None
    STATE.set_startup_brief(payload)
    STATE.log("NEWS", f"Startup brief ready: {len(payload.get('news') or [])} headlines")
    return payload


def ensure_startup_brief_async() -> None:
    """Kick off the (network) news fetch once, in the background, so launch
    and /api/state never block on RSS. OMNI_SKIP_STARTUP_BRIEF=1 is a test
    guard so unit tests never touch the real feeds."""
    global _STARTUP_THREAD
    if os.environ.get("OMNI_SKIP_STARTUP_BRIEF") == "1":
        return
    _touch_visit_once()
    with _STARTUP_LOCK:
        if _STARTUP_CACHE and _STARTUP_CACHE.get("complete"):
            return
        if _STARTUP_THREAD is not None and _STARTUP_THREAD.is_alive():
            return
        _STARTUP_THREAD = threading.Thread(target=_refresh_startup_brief, daemon=True, name="omni-startup-brief")
        _STARTUP_THREAD.start()


def make_handler(ctx: Ctx):
    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        server_version = "OmniPC"

        def log_message(self, *a):
            pass

        def _is_local_client(self) -> bool:
            ip = self.client_address[0] if self.client_address else ""
            if ip not in ("127.0.0.1", "::1"):
                return False
            if self.headers.get("CF-Connecting-IP") or self.headers.get("X-Forwarded-For"):
                return False
            return True

        def _host_ok(self) -> bool:
            """Block DNS-rebinding: only accept our own host names."""
            host = (self.headers.get("Host") or "").strip().lower()
            if host.startswith("["):
                name = host[1:].split("]")[0]
            else:
                name = host.rsplit(":", 1)[0] if host.count(":") == 1 else host
            if name in ("localhost", "127.0.0.1", "::1"):
                return True
            if name.endswith(".trycloudflare.com"):
                return True
            if LAN_ENABLED and re.fullmatch(r"(10\.\d+\.\d+\.\d+|192\.168\.\d+\.\d+|172\.(1[6-9]|2\d|3[01])\.\d+\.\d+)", name):
                return True
            return False

        def _origin_ok(self) -> bool:
            origin = self.headers.get("Origin")
            if not origin:
                return True
            return urlparse(origin).netloc.lower() == (self.headers.get("Host") or "").strip().lower()

        def _extract_token(self) -> str:
            tok = self.headers.get("X-Omni-Token") or self.path.partition("token=")[2].split("&")[0]
            if not tok:
                tok = self.headers.get("Authorization", "").removeprefix("Bearer ").strip()
            return tok.strip()

        def _auth_any(self) -> bool:
            tok = self._extract_token()
            if not tok:
                return False
            if secrets.compare_digest(tok, TOKEN):
                return True
            return REMOTE.is_valid_token(tok)

        def _auth_local_only(self) -> bool:
            tok = self._extract_token()
            return self._is_local_client() and bool(tok and secrets.compare_digest(tok, TOKEN))

        def _json(self, obj, code: int = 200) -> None:
            body = json.dumps(obj, ensure_ascii=False).encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)

        def _body(self) -> dict:
            n = int(self.headers.get("Content-Length") or 0)
            if n <= 0 or n > 200_000:
                return {}
            try:
                return json.loads(self.rfile.read(n).decode("utf-8"))
            except Exception:
                return {}

        def _client_ip(self) -> str:
            peer = self.client_address[0] if self.client_address else "unknown"
            # Forwarding headers are only trusted when the request really comes from our own tunnel process.
            if peer in ("127.0.0.1", "::1"):
                return self.headers.get("CF-Connecting-IP") or peer
            return peer

        def do_GET(self):  # noqa: N802
            path = urlparse(self.path).path
            if not self._host_ok():
                return self._json({"error": "bad host"}, 403)
            if path.startswith("/api/"):
                if not self._origin_ok():
                    return self._json({"error": "unauthorized"}, 401)
                if path == "/api/token":
                    if self._is_local_client():
                        return self._json({"token": TOKEN, "is_remote": False})
                    return self._json({"error": "pairing required", "is_remote": True}, 401)
                if not self._auth_any():
                    return self._json({"error": "unauthorized"}, 401)
                if path.startswith("/api/audio/"):
                    aid = path.removeprefix("/api/audio/").strip()
                    with _AUDIO_LOCK:
                        item = _AUDIO_CACHE.get(aid)
                    if not item:
                        return self._json({"error": "audio expired"}, 404)
                    audio_bytes, mime = item
                    self.send_response(200)
                    self.send_header("Content-Type", mime)
                    self.send_header("Content-Length", str(len(audio_bytes)))
                    self.send_header("Cache-Control", "no-store")
                    self.end_headers()
                    self.wfile.write(audio_bytes)
                    return None
                if path == "/api/state":
                    snap = STATE.snapshot()
                    snap["has_key"] = bool(config.api_key())
                    snap["tts_model"] = config.tts_model()
                    snap["tts_voice"] = config.resolve_speech_voice()
                    snap["persona_gender"] = config.persona_gender()
                    snap["startup_settings"] = config.startup_settings()
                    snap["startup_brief"] = get_startup_brief()
                    snap["news"] = list(snap["startup_brief"].get("news") or [])
                    snap["is_remote"] = not self._is_local_client()
                    return self._json(snap)
                if path == "/api/voices":
                    all_models = list(_LIVE_VOICE_MODELS) + list(config.GEMINI_TTS_MODELS)
                    return self._json({
                        "models": all_models,
                        "voices": config.GEMINI_PREBUILT_VOICES,
                        "model": config.tts_model(),
                        "voice": config.tts_voice(),
                        "persona_gender": config.persona_gender(),
                    })
                if path == "/api/remote/info":
                    if not self._auth_local_only():
                        return self._json({"error": "desktop only"}, 403)
                    return self._json(REMOTE.info())
                if path == "/api/remote/qr":
                    if not self._auth_local_only():
                        return self._json({"error": "desktop only"}, 403)
                    svg = render_qr_svg(REMOTE.info()["pair_url"])
                    self.send_response(200)
                    self.send_header("Content-Type", "image/svg+xml")
                    self.send_header("Content-Length", str(len(svg)))
                    self.send_header("Cache-Control", "no-store")
                    self.end_headers()
                    self.wfile.write(svg)
                    return None
                if path == "/api/window/pos":
                    if not self._auth_local_only():
                        return self._json({"error": "desktop only"}, 403)
                    pos = ctx.controller.get_window_pos()
                    return self._json({"ok": pos is not None, "x": pos[0] if pos else 0, "y": pos[1] if pos else 0})
                if path == "/api/screen":
                    png = ctx.controller.be.screenshot_png(960)
                    if not png:
                        return self._json({"error": "capture unavailable"}, 503)
                    self.send_response(200)
                    self.send_header("Content-Type", "image/png")
                    self.send_header("Content-Length", str(len(png)))
                    self.send_header("Cache-Control", "no-store")
                    self.end_headers()
                    self.wfile.write(png)
                    return None
                if path == "/api/telemetry":
                    return self._json(telemetry.read())
                if path == "/api/stream":
                    return self._stream()
                return self._json({"error": "not found"}, 404)
            return self._static(path)

        def _static(self, path: str) -> None:
            if path in ("", "/"):
                path = "/index.html"
            full = os.path.normpath(os.path.join(WEB_DIR, path.lstrip("/")))
            if os.path.commonpath([full, WEB_DIR]) != WEB_DIR or not os.path.isfile(full):
                return self._json({"error": "not found"}, 404)
            with open(full, "rb") as f:
                data = f.read()
            if path == "/index.html":
                if self._is_local_client():
                    tok = (urllib.parse.parse_qs(urlparse(self.path).query).get("token") or [""])[0]
                    if not (tok and secrets.compare_digest(tok, TOKEN)):
                        return self._json({"error": "unauthorized — open OMNI PC with START_OMNI_PC.bat"}, 401)
                    data = data.replace(b"__OMNI_TOKEN__", TOKEN.encode())
                    inject = b"<script>window.__OMNI_REMOTE__ = false;</script></head>"
                else:
                    data = data.replace(b"__OMNI_TOKEN__", b"")
                    inject = b"<script>window.__OMNI_REMOTE__ = true;</script></head>"
                data = data.replace(b"</head>", inject, 1)
            ctype = mimetypes.guess_type(full)[0] or "application/octet-stream"
            # Never cache HTML, JS, or CSS so updates apply immediately without stale browser cache
            no_cache = path in ("/index.html", "/app.js", "/style.css")
            self.send_response(200)
            self.send_header("Content-Type", ctype + ("; charset=utf-8" if ctype.startswith("text") or "javascript" in ctype else ""))
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store, must-revalidate" if no_cache else "max-age=3600")
            self.end_headers()
            self.wfile.write(data)

        def _stream(self) -> None:
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream; charset=utf-8")
            self.send_header("Cache-Control", "no-store, no-transform")
            self.send_header("X-Accel-Buffering", "no")
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            q = STATE.subscribe()
            try:
                self.wfile.write((":" + (" " * 2048) + "\n: hello\n\n").encode("utf-8"))
                self.wfile.flush()
                while True:
                    try:
                        payload = q.get(timeout=5)
                        self.wfile.write(b"data: " + payload.encode("utf-8") + b"\n\n")
                    except queue.Empty:
                        self.wfile.write(b": ping\n\n")
                    self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError, OSError):
                pass
            finally:
                STATE.unsubscribe(q)
            self.close_connection = True

        def do_POST(self):  # noqa: N802
            global _STARTUP_CACHE, _STARTUP_THREAD
            path = urlparse(self.path).path
            if not self._host_ok():
                return self._json({"error": "bad host"}, 403)
            if not self._origin_ok():
                return self._json({"error": "unauthorized"}, 401)

            if path == "/api/stt":
                # Raw audio upload (phone mic fallback) — read it directly,
                # _body()'s small JSON limit must not touch this stream.
                if not self._auth_any():
                    return self._json({"ok": False, "error": "unauthorized"}, 401)
                n = int(self.headers.get("Content-Length") or 0)
                if n <= 0 or n > 10_000_000:
                    return self._json({"ok": False, "error": "empty or too large recording"}, 400)
                audio = self.rfile.read(n)
                try:
                    text = transcribe_audio(audio, self.headers.get("Content-Type", ""))
                except RuntimeError as e:
                    err_text = str(e)
                    STATE.log("STT", err_text[:160])
                    return self._json({"ok": False, "error": err_text}, 400 if err_text == "NO_KEY" else 502)
                STATE.log("STT", text[:120])
                return self._json({"ok": True, "text": text})

            data = self._body()

            if path == "/api/remote/pair":
                ok, new_tok, err = REMOTE.verify_pin_and_create_session(data.get("pin", ""), self._client_ip())
                if ok:
                    STATE.log("REMOTE", f"Mobile connected from {self._client_ip()}")
                    return self._json({"ok": True, "token": new_tok})
                return self._json({"ok": False, "error": err}, 401)

            if path == "/api/key":
                if not self._auth_local_only():
                    return self._json({"error": "desktop only"}, 403)
                # Forgiving cleanup: copied keys often have quotes/spaces/newlines around them.
                key = re.sub(r"\s+", "", str(data.get("key", "")).strip().strip('"').strip("'"))
                if len(key) < 20:
                    return self._json({"ok": False, "error": "API key-টি খুব ছোট মনে হচ্ছে — পুরো key-টি copy করে paste করুন।"}, 400)
                # Verify with Google BEFORE saving: a dead/typed-wrong key is rejected right
                # here with a clear message, and the previously working key (if any) is kept.
                verdict = _google_key_check(key)
                if verdict == "invalid":
                    return self._json({"ok": False, "error": "এই API key-টি Google গ্রহণ করেনি (401: API key not valid)। পুরনো বা বাতিল key হতে পারে — https://aistudio.google.com/apikey থেকে নতুন key বানিয়ে আবার ACTIVATE চাপুন।"}, 400)
                config.save_key(key)
                with _COOLDOWN_LOCK:
                    _MODEL_COOLDOWN.clear()
                _LIVE_POOL.reset()
                _LIVE_POOL.prewarm_async()
                STATE.has_key = True
                STATE.publish("state", {"has_key": True})
                STATE.log("VOICE", f"API key {'verified with Google' if verdict in ('ok', 'quota') else 'saved (could not verify - network)'}")
                return self._json({"ok": True, "token": TOKEN, "validated": verdict in ("ok", "quota"), "quota": verdict == "quota"})

            if not self._auth_any():
                return self._json({"error": "unauthorized"}, 401)

            if path == "/api/remote/refresh-pin":
                if not self._auth_local_only():
                    return self._json({"error": "desktop only"}, 403)
                REMOTE.refresh_pin(revoke_sessions=bool(data.get("revoke", False)))
                info = REMOTE.info()
                STATE.publish("remote", info)
                return self._json(info)

            if path == "/api/remote/tunnel":
                if not self._auth_local_only():
                    return self._json({"error": "desktop only"}, 403)
                action = str(data.get("action", "start")).lower()
                if action == "stop":
                    REMOTE.stop_tunnel(lambda inf: STATE.publish("remote", inf))
                else:
                    REMOTE.start_tunnel_async(lambda inf: STATE.publish("remote", inf))
                return self._json(REMOTE.info())

            if path == "/api/window/float":
                if not self._auth_local_only():
                    return self._json({"error": "desktop only"}, 403)
                enabled = bool(data.get("enabled", True))
                w = int(data.get("width", 350))
                h = int(data.get("height", 470))
                ok = ctx.controller.set_floating_mode(enabled, width=w, height=h)
                STATE.publish("window_mode", {"float": enabled, "topmost": enabled})
                return self._json({"ok": ok, "float": enabled})

            if path == "/api/window/pin":
                if not self._auth_local_only():
                    return self._json({"error": "desktop only"}, 403)
                enabled = bool(data.get("enabled", True))
                ok = ctx.controller.set_topmost(enabled)
                STATE.publish("window_mode", {"topmost": enabled})
                return self._json({"ok": ok, "topmost": enabled})

            if path == "/api/window/move":
                if not self._auth_local_only():
                    return self._json({"error": "desktop only"}, 403)
                ok = ctx.controller.move_window(int(data.get("x", 0)), int(data.get("y", 0)))
                return self._json({"ok": ok})

            if path == "/api/screen/float":
                if not self._auth_local_only():
                    return self._json({"error": "desktop only"}, 403)
                try:
                    return self._json({"ok": True, "open": toggle_screen_float()})
                except Exception as e:
                    STATE.log("ERROR", str(e))
                    return self._json({"ok": False, "error": str(e)})

            if path == "/api/startup-settings":
                if not self._is_local_client():
                    return self._json({"ok": False, "error": "desktop only"}, 403)
                brief_val = _startup_setting_value(data.get("brief"), None)
                news_val = _startup_setting_value(data.get("news"), None)
                saved = config.save_startup_settings(brief=brief_val, news=news_val)
                with _STARTUP_LOCK:
                    _STARTUP_CACHE = None
                    _STARTUP_THREAD = None
                payload = get_startup_brief()
                STATE.set_startup_brief(payload)
                STATE.publish("startup_settings", saved)
                return self._json({"ok": True, "settings": saved, "startup_brief": payload})

            if path == "/api/persona":
                raw_gender = str(data.get("gender", "") or "").strip().lower()
                _aliases = {"female": "female", "aria": "female", "f": "female", "woman": "female",
                            "male": "male", "archer": "male", "m": "male", "man": "male",
                            "orb": "orb"}
                gender = _aliases.get(raw_gender, "")
                if not gender:
                    return self._json({"ok": False, "error": "bad gender"}, 400)
                _current_voice = config.tts_voice()
                _prev_gender = config.persona_gender()
                if gender == "orb":
                    _corrected = config.orb_voice()  # back to Sir's own Orb voice
                else:
                    if _prev_gender == "orb":
                        config.save_orb_voice(_current_voice)  # remember it before locking away
                    _corrected = config.ensure_gender_voice(_current_voice, gender)
                config.save_persona_gender(gender)
                if _corrected != _current_voice:
                    config.save_voice_settings(voice=_corrected)
                saved = {"gender": gender, "model": config.tts_model(), "voice": config.tts_voice()}
                STATE.publish("persona", saved)
                if saved["voice"] != _current_voice:
                    STATE.publish("voice", {"model": saved["model"], "voice": saved["voice"]})
                STATE.log("VOICE", f"Persona lock: {gender} -> {saved['voice']}")
                return self._json({"ok": True, **saved})

            if path == "/api/voice":
                model = data.get("model")
                voice = data.get("voice")
                _pre_voice = config.tts_voice()
                _pre_persona = config.persona_gender()
                config.save_voice_settings(
                    model=str(model) if model is not None else None,
                    voice=str(voice) if voice is not None else None,
                )
                _persona = config.persona_gender()
                if voice is not None:
                    if _pre_persona == "orb":
                        config.save_orb_voice(_pre_voice)
                    _vg = config.voice_gender(config.tts_voice())
                    if _vg:
                        _persona = config.save_persona_gender(_vg)
                _LIVE_POOL.reset()
                _LIVE_POOL.prewarm_async()
                saved = {"model": config.tts_model(), "voice": config.tts_voice(), "persona_gender": _persona}
                STATE.publish("voice", saved)
                STATE.publish("persona", {"gender": _persona, "model": saved["model"], "voice": saved["voice"]})
                STATE.log("VOICE", f"Switched to {saved['model']} • {saved['voice']}")
                return self._json({"ok": True, **saved})

            if path == "/api/tts":
                text = str(data.get("text", "")).strip()
                if not text:
                    return self._json({"ok": False, "error": "Empty text."}, 400)
                model = str(data["model"]) if data.get("model") else None
                voice = str(data["voice"]) if data.get("voice") else None
                style = str(data["style"]) if data.get("style") else None
                try:
                    audio_bytes, mime = synthesize_gemini_tts(text, model=model, voice=voice, style=style)
                    self.send_response(200)
                    self.send_header("Content-Type", mime)
                    self.send_header("Content-Length", str(len(audio_bytes)))
                    self.send_header("Cache-Control", "no-store")
                    self.end_headers()
                    self.wfile.write(audio_bytes)
                    return None
                except RuntimeError as e:
                    err_text = str(e)
                    STATE.log("VOICE", err_text[:180])
                    code = 400 if err_text == "NO_KEY" else 502
                    return self._json({"ok": False, "error": err_text}, code)

            if path == "/api/command":
                text = str(data.get("text", "")).strip()
                mode = data.get("mode")
                if not text:
                    return self._json({"ok": False, "error": "empty"}, 400)
                try:
                    MEMORY.touch_visit()
                except Exception:
                    pass
                # While a goal is running this STEERS it (stop/replace/queue/answer)
                # instead of rejecting the command as busy.
                res = ctx.orch.submit_rich(text, mode if mode in MODES else None)
                return self._json({
                    "ok": bool(res.get("ok")),
                    "busy": STATE.busy,
                    "action": res.get("action", ""),
                    "kind": res.get("kind", ""),
                    "position": res.get("position"),
                    "queue": list(STATE.snapshot()["work_queue"]),
                })
            if path == "/api/stop":
                ctx.orch.stop()
                return self._json({"ok": True})
            if path == "/api/mode":
                STATE.set_mode(str(data.get("mode", "")))
                return self._json({"ok": True})
            if path == "/api/visual":
                v = str(data.get("visual", ""))
                if v in ("LISTENING", "WAKE", "SPEAKING") and not STATE.busy:
                    STATE.set_visual(v, {"LISTENING": "Listening", "SPEAKING": "Speaking", "WAKE": "Standby"}[v])
                return self._json({"ok": True})
            if path == "/api/approve":
                ok = ctx.orch.resolve_approval(str(data.get("id", "")), bool(data.get("ok")))
                return self._json({"ok": ok})
            if path == "/api/quick":
                return self._quick(str(data.get("action", "")).upper(), data)
            return self._json({"error": "not found"}, 404)

        def _quick(self, action: str, data: dict) -> None:
            if action == "SET_VOLUME":
                act = {"action": "SET_VOLUME", "percent": int(data.get("percent", 50))}
            elif action == "OPEN_APP":
                act = {"action": "OPEN_APP", "name": str(data.get("name", ""))}
            elif action == "OPEN_URL":
                act = {"action": "OPEN_URL", "url": str(data.get("url", ""))}
            elif action in QUICK:
                act = {"action": "SYSTEM", "command": action}
            else:
                return self._json({"ok": False, "error": "unknown quick action"}, 400)
            reason = is_dangerous(act)
            if reason and not data.get("confirmed"):
                return self._json({"ok": False, "needs_confirm": True, "reason": reason})
            try:
                out = ctx.controller.execute(act)
                STATE.log("QUICK", out)
                return self._json({"ok": True, "result": out})
            except Exception as e:
                STATE.log("ERROR", str(e))
                return self._json({"ok": False, "error": str(e)}, 500)

    return Handler


def start(ctx: Ctx, port: int = 0) -> ThreadingHTTPServer:
    def _auto_float(enabled: bool) -> None:
        ctx.controller.set_floating_mode(enabled, width=350, height=470)
        STATE.publish("window_mode", {"float": enabled, "topmost": enabled})

    ctx.orch.tts_fn = cache_tts_audio
    ctx.orch.float_fn = _auto_float

    ThreadingHTTPServer.daemon_threads = True
    try:
        srv = ThreadingHTTPServer((BIND_HOST, port), make_handler(ctx))
    except OSError:
        srv = ThreadingHTTPServer((BIND_HOST, 0), make_handler(ctx))
    ctx.port = srv.server_address[1]
    REMOTE.set_port(ctx.port)

    _LIVE_POOL.prewarm_async()
    ensure_startup_brief_async()

    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv