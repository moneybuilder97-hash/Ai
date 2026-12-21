"""Remote control manager for OMNI PC:
- LAN IP detection (zero external traffic)
- 6-digit pairing PIN + secure remote session tokens with brute-force lockout
- 100% offline pure-Python ISO/IEC 18004 QR code SVG generator (zero third-party leaks)
- FIXED Cloudflare named tunnel "omni-ai" (free HTTPS): one permanent URL that
  NEVER changes between runs — phone (anywhere in the world) talks to OMNI PC
  through it in real time (voice, chat, PC control). Created automatically via
  the Cloudflare API from a pasted API token, or driven by a pasted Zero Trust
  tunnel token. Falls back to a one-off Quick Tunnel only when no fixed tunnel
  has been set up yet (clearly labelled in the UI).
"""
from __future__ import annotations

import base64
import json
import os
import re
import secrets
import shutil
import socket
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request

NO_WINDOW = 0x08000000 if sys.platform == "win32" else 0
PC_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BIN_DIR = os.path.join(PC_DIR, "bin")

# The one and only OMNI tunnel identity. Created once, stored locally in
# pc/.cloudflared/ (gitignored), reused on every run — its URL never changes.
FIXED_TUNNEL_NAME = "omni-ai"
CF_DIR = os.path.join(PC_DIR, ".cloudflared")
IDENTITY_FILE = os.path.join(CF_DIR, "tunnel_identity.json")
SECRETS_FILE = os.path.join(CF_DIR, "secrets.json")
TUNNEL_CONFIG_FILE = os.path.join(CF_DIR, "config.yml")


def get_lan_ip() -> str:
    """Detect this PC's local Wi-Fi/Ethernet IPv4 address without sending any packets."""
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            return s.getsockname()[0]
    except Exception:
        try:
            return socket.gethostbyname(socket.gethostname())
        except Exception:
            return "127.0.0.1"


class RemoteManager:
    def __init__(self) -> None:
        self._lock = threading.Lock()
        self.pin: str = self._gen_pin()
        self.remote_tokens: dict[str, float] = {}  # token -> created_at
        self.failed_attempts: dict[str, list[float]] = {}  # client_ip -> timestamps
        self.port: int = 8765
        self.pin_created: float = time.time()
        self.global_failures: list[float] = []

        # Optional public HTTPS tunnel (Cloudflare named tunnel "omni-ai" preferred,
        # one-off Quick Tunnel only as a labelled fallback)
        self._tunnel_proc: subprocess.Popen | None = None
        self.public_url: str = ""
        self.tunnel_status: str = "OFF"  # OFF | DOWNLOADING | STARTING | ONLINE | ERROR
        self.tunnel_error: str = ""
        self.tunnel_kind: str = "off"  # fixed | quick | off — what public_url means

    def _gen_pin(self) -> str:
        return f"{secrets.randbelow(1_000_000):06d}"

    # ---- Fixed named-tunnel identity (one permanent URL, reused every run) ----
    def _read_json_file(self, path: str) -> dict:
        try:
            with open(path, encoding="utf-8") as f:
                data = json.load(f)
            return data if isinstance(data, dict) else {}
        except Exception:
            return {}

    def _write_json_file(self, path: str, data: dict) -> None:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2)
        os.replace(tmp, path)
        try:
            os.chmod(path, 0o600)
        except Exception:
            pass

    def _identity(self) -> dict:
        return self._read_json_file(IDENTITY_FILE)

    def _secrets(self) -> dict:
        return self._read_json_file(SECRETS_FILE)

    def _save_identity(self, data: dict) -> None:
        self._write_json_file(IDENTITY_FILE, data)

    def _save_secrets(self, **kw: str) -> None:
        current = self._secrets()
        for k, v in kw.items():
            if v:
                current[k] = v.strip()
        self._write_json_file(SECRETS_FILE, current)

    def _env(self, name: str) -> str:
        """Env var (process or pc/.env) without importing config at module level."""
        if os.environ.get(name):
            return os.environ[name].strip()
        try:
            from . import config
            return (config.get(name, "") or "").strip()
        except Exception:
            return ""

    @staticmethod
    def tunnel_id_from_token(token: str) -> str:
        """Extract the tunnel UUID embedded in a Zero Trust tunnel token (no secrets leak:
        only the public tunnel id, used to derive the permanent cfargotunnel URL)."""
        try:
            parts = (token or "").strip().split(".")
            if len(parts) < 2:
                return ""
            payload = parts[1] + "=" * (-len(parts[1]) % 4)
            data = json.loads(base64.urlsafe_b64decode(payload.encode()))
            tid = str(data.get("t") or "")
            return tid if re.fullmatch(r"[0-9a-fA-F-]{36}", tid) else ""
        except Exception:
            return ""

    def _named_creds_path(self) -> str:
        """Locate the locally-managed named-tunnel credentials file, if any."""
        identity = self._identity()
        tid = identity.get("tunnel_id") or self._env("CF_TUNNEL_ID")
        candidates: list[str] = []
        home_cf = os.path.join(os.path.expanduser("~"), ".cloudflared")
        if tid:
            candidates += [os.path.join(CF_DIR, f"{tid}.json"), os.path.join(home_cf, f"{tid}.json")]
        for folder in (CF_DIR, home_cf):
            try:
                for name in sorted(os.listdir(folder)):
                    if name.endswith(".json") and name not in ("secrets.json", "tunnel_identity.json"):
                        candidates.append(os.path.join(folder, name))
            except OSError:
                pass
        for path in candidates:
            data = self._read_json_file(path)
            if data.get("TunnelID"):
                return path
        return ""

    def tunnel_id(self) -> str:
        identity = self._identity()
        tid = str(identity.get("tunnel_id") or self._env("CF_TUNNEL_ID") or "")
        if tid:
            return tid
        creds = self._named_creds_path()
        if creds:
            return str(self._read_json_file(creds).get("TunnelID") or "")
        token = self._env("CF_TUNNEL_TOKEN") or str(self._secrets().get("tunnel_token") or "")
        return self.tunnel_id_from_token(token)

    def fixed_hostname(self) -> str:
        host = self._env("OMNI_PUBLIC_HOST") or str(self._identity().get("hostname") or "")
        host = host.strip().lower().removeprefix("https://").strip("/")
        return host if re.fullmatch(r"[a-z0-9.-]+\.[a-z]{2,}", host) else ""

    def fixed_url(self) -> str:
        """THE permanent OMNI URL. Same tunnel -> same URL on every run, forever
        (until Sir deliberately replaces the tunnel). Empty when not set up yet."""
        host = self.fixed_hostname()
        if host:
            return f"https://{host}"
        tid = self.tunnel_id()
        return f"https://{tid}.cfargotunnel.com" if tid else ""

    def fixed_configured(self) -> bool:
        return bool(self.fixed_url())

    def tunnel_mode(self) -> str:
        if self._env("CF_TUNNEL_TOKEN") or self._secrets().get("tunnel_token"):
            return "token"
        if self._named_creds_path():
            return "named"
        return "quick"

    def set_port(self, port: int) -> None:
        with self._lock:
            self.port = port

    PIN_TTL = 600.0  # a pairing PIN is valid for 10 minutes

    def _rotate_if_expired_locked(self) -> None:
        if time.time() - self.pin_created > self.PIN_TTL:
            self.pin = self._gen_pin()
            self.pin_created = time.time()

    def refresh_pin(self, revoke_sessions: bool = False) -> str:
        with self._lock:
            self.pin = self._gen_pin()
            self.pin_created = time.time()
            if revoke_sessions:
                self.remote_tokens.clear()
            return self.pin

    def is_valid_token(self, tok: str) -> bool:
        if not tok:
            return False
        with self._lock:
            for existing in self.remote_tokens:
                if secrets.compare_digest(tok, existing):
                    return True
        return False

    def verify_pin_and_create_session(self, submitted_pin: str, client_ip: str = "remote") -> tuple[bool, str, str]:
        """Returns (ok, token_or_empty, error_message)."""
        clean = re.sub(r"\D+", "", str(submitted_pin or ""))
        now = time.time()

        with self._lock:
            self._rotate_if_expired_locked()
            # Global brake: max 30 wrong attempts per 5 minutes from anyone
            self.global_failures = [t for t in self.global_failures if now - t < 300]
            if len(self.global_failures) >= 30:
                return False, "", "অনেকবার ভুল কোড দেওয়া হয়েছে। ৫ মিনিট পর আবার চেষ্টা করুন।"
            # Rate limit: max 8 wrong attempts per 5 minutes per IP
            recent = [t for t in self.failed_attempts.get(client_ip, []) if now - t < 300]
            if len(recent) >= 8:
                self.failed_attempts[client_ip] = recent
                return False, "", "অনেকবার ভুল কোড দেওয়া হয়েছে। ৫ মিনিট পর আবার চেষ্টা করুন।"

            if len(clean) == 6 and secrets.compare_digest(clean, self.pin):
                self.failed_attempts.pop(client_ip, None)
                new_tok = "rm_" + secrets.token_urlsafe(24)
                self.remote_tokens[new_tok] = now
                # Keep at most 16 active phone sessions
                if len(self.remote_tokens) > 16:
                    oldest_key = min(self.remote_tokens, key=lambda k: self.remote_tokens[k])
                    self.remote_tokens.pop(oldest_key, None)
                return True, new_tok, ""

            recent.append(now)
            self.global_failures.append(now)
            self.failed_attempts[client_ip] = recent
            left = max(0, 8 - len(recent))
            return False, "", f"ভুল ৬ সংখ্যার কোড! বাকি চেষ্টা: {left}"

    def active_url(self) -> tuple[str, str]:
        """Returns (base_url, lan_url). The FIXED tunnel URL always wins when set
        up — it is the same address every run, online or briefly offline."""
        lan_ip = get_lan_ip()
        lan_url = f"http://{lan_ip}:{self.port}"
        fixed = self.fixed_url()
        if fixed:
            return fixed, lan_url
        with self._lock:
            pub = self.public_url
        return (pub or lan_url), lan_url

    def info(self) -> dict:
        active, lan = self.active_url()
        with self._lock:
            self._rotate_if_expired_locked()
            pin = self.pin
            sessions = len(self.remote_tokens)
            pub = self.public_url
            t_status = self.tunnel_status
            t_err = self.tunnel_error
            t_kind = self.tunnel_kind
        fixed = self.fixed_url()
        mode = self.tunnel_mode()
        secs = self._secrets()
        return {
            "pin": pin,
            "lan_url": lan,
            # public_url is what is live RIGHT NOW; fixed_url is permanent (may be
            # momentarily offline between runs, but the address never changes).
            "public_url": pub or fixed,
            "fixed_url": fixed,
            "fixed_configured": bool(fixed),
            "tunnel_name": FIXED_TUNNEL_NAME,
            "tunnel_mode": mode,
            "tunnel_kind": t_kind if pub else ("fixed" if fixed else "off"),
            "has_api_token": bool(secs.get("api_token") or self._env("CF_API_TOKEN")),
            "has_tunnel_token": bool(secs.get("tunnel_token") or self._env("CF_TUNNEL_TOKEN")),
            "active_url": active,
            "pair_url": f"{active}/?pair={pin}",
            "sessions": sessions,
            "tunnel_status": t_status,
            "tunnel_error": t_err,
        }

    # ---- Optional Cloudflare Quick Tunnel (free HTTPS for outside access & mobile mic) ----
    def _find_cloudflared(self) -> str | None:
        found = shutil.which("cloudflared")
        if found:
            return found
        exe_name = "cloudflared.exe" if sys.platform == "win32" else "cloudflared"
        local_path = os.path.join(BIN_DIR, exe_name)
        if os.path.isfile(local_path):
            return local_path
        return None

    def _download_cloudflared(self) -> str:
        os.makedirs(BIN_DIR, exist_ok=True)
        if sys.platform == "win32":
            dl_url = "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe"
            dest = os.path.join(BIN_DIR, "cloudflared.exe")
        elif sys.platform == "darwin":
            dl_url = "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-darwin-amd64.tgz"
            dest = os.path.join(BIN_DIR, "cloudflared.tgz")
        else:
            dl_url = "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64"
            dest = os.path.join(BIN_DIR, "cloudflared")

        req = urllib.request.Request(dl_url, headers={"User-Agent": "OMNI-PC/1.0"})
        with urllib.request.urlopen(req, timeout=90) as resp, open(dest, "wb") as f:
            while True:
                chunk = resp.read(65536)
                if not chunk:
                    break
                f.write(chunk)
        if sys.platform != "win32" and not dest.endswith(".tgz"):
            os.chmod(dest, 0o755)
        if dest.endswith(".tgz"):
            import tarfile
            with tarfile.open(dest, "r:gz") as tf:
                member = next((m for m in tf.getmembers() if m.isfile() and os.path.basename(m.name) == "cloudflared"), None)
                if member is None:
                    raise RuntimeError("cloudflared not found in archive")
                member.name = "cloudflared"
                tf.extract(member, BIN_DIR)
            os.remove(dest)
            dest = os.path.join(BIN_DIR, "cloudflared")
            os.chmod(dest, 0o755)
        return dest

    def _write_tunnel_config(self, port: int) -> str:
        """Generate the named-tunnel config.yml (ingress -> local OMNI server)."""
        creds = self._named_creds_path()
        tid = self.tunnel_id()
        host = self.fixed_hostname()
        lines = [f"tunnel: {tid}", f"credentials-file: {creds}", "ingress:"]
        if host:
            lines += [f"  - hostname: {host}", f"    service: http://127.0.0.1:{port}"]
            lines.append("  - service: http_status:404")
        else:
            lines.append(f"  - service: http://127.0.0.1:{port}")
        os.makedirs(CF_DIR, exist_ok=True)
        with open(TUNNEL_CONFIG_FILE, "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
        return TUNNEL_CONFIG_FILE

    def _tunnel_command(self, exe: str, port: int) -> tuple[list[str], str]:
        """Build the cloudflared command. Returns (argv, kind) where kind is
        'fixed' (permanent omni-ai tunnel) or 'quick' (one-off random URL)."""
        token = self._env("CF_TUNNEL_TOKEN") or str(self._secrets().get("tunnel_token") or "")
        if token:
            return [exe, "tunnel", "--no-autoupdate", "run", "--token", token], "fixed"
        if self._named_creds_path() and self.tunnel_id():
            cfg = self._write_tunnel_config(port)
            return [exe, "tunnel", "--no-autoupdate", "--config", cfg, "run", FIXED_TUNNEL_NAME], "fixed"
        return [exe, "tunnel", "--no-autoupdate", "--url", f"http://127.0.0.1:{port}"], "quick"

    # ---- Cloudflare API: create/reuse the permanent "omni-ai" named tunnel ----
    def _cf_api_base(self) -> str:
        return (self._env("CF_API_BASE_URL") or "https://api.cloudflare.com/client/v4").rstrip("/")

    @staticmethod
    def _clean_secret(text: str) -> str:
        """Pasted tokens often carry spaces/quotes/newlines — strip ALL of it."""
        return re.sub(r"\s+", "", (text or "").strip().strip('"\'`'))

    @staticmethod
    def _extract_account_id(text: str) -> str:
        """Accept a raw 32-hex Account ID OR a pasted dashboard URL containing it
        (dash.cloudflare.com/<account_id>/...). Zone IDs pasted by mistake are the
        #1 cause of Cloudflare 403 'Authentication error' — the UI warns about it,
        and a Zone ID (also 32-hex) still fails auth, which we then diagnose."""
        raw = RemoteManager._clean_secret(text)
        if re.fullmatch(r"[0-9a-fA-F]{32}", raw):
            return raw.lower()
        m = re.search(r"([0-9a-fA-F]{32})", raw)
        return m.group(1).lower() if m else raw

    def _cf_api(self, method: str, path: str, api_token: str, body: dict | None = None) -> dict:
        url = self._cf_api_base() + path
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(url, data=data, method=method, headers={
            "Authorization": f"Bearer {api_token}",
            "Content-Type": "application/json",
            "User-Agent": "OMNI-PC/1.0",
        })
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                return json.loads(resp.read().decode("utf-8", "ignore") or "{}")
        except urllib.error.HTTPError as e:
            messages: list[str] = []
            code = 0
            try:
                errs = json.loads(e.read().decode("utf-8", "ignore")).get("errors", []) or []
                code = int(errs[0].get("code") or 0) if errs else 0
                messages = [str(x.get("message") or "") for x in errs if x.get("message")]
            except Exception:
                pass
            detail = "; ".join(messages) or e.reason
            err = RuntimeError(f"Cloudflare API {e.code}: {detail}")
            err.status = e.code        # type: ignore[attr-defined]
            err.cf_code = code         # type: ignore[attr-defined]
            err.cf_messages = messages  # type: ignore[attr-defined]
            raise err
        except Exception as e:
            raise RuntimeError(f"Cloudflare-এর সাথে যোগাযোগ হয়নি: {e}")

    def _diagnose_auth_failure(self, api_token: str, account_id: str, first: Exception) -> str:
        """Turn a raw Cloudflare 403 into an actionable Bangla checklist.
        Probes GET /accounts/{id}: reachable = token valid but Tunnel permission
        missing; unreachable = token itself wrong/expired or Account ID mismatch
        (Zone ID pasted instead of Account ID gives exactly this 403)."""
        try:
            self._cf_api("GET", f"/accounts/{account_id}", api_token)
        except RuntimeError as probe:
            if isinstance(probe, RuntimeError) and getattr(probe, "status", None) in (401, 403):
                return (
                    "Cloudflare 403 Authentication error — token বা Account ID মিলছে না। সাধারণ কারণ: "
                    "(১) Account ID-র জায়গায় Zone ID দেওয়া হয়েছে — Zone ID নয়, Account ID দিন "
                    "(dash.cloudflare.com-এর বাঁদিকে/sidebar-এ অথবা URL-এর dash.cloudflare.com/<Account ID>/ অংশে থাকে)। "
                    "(২) API Token ভুল copy হয়েছে / expire বা revoke হয়েছে — profile/api-tokens থেকে নতুন করে copy করুন। "
                    "(৩) Token অন্য Cloudflare account-এর জন্য বানানো — এই account-এর token দিন। "
                    "(৪) Token বানানোর সময় Resources-এ Specific account-এর বদলে শুধু Zone সিলেক্ট করা হয়েছে — "
                    "Include → Specific account → আপনার account সিলেক্ট করে token আবার বানান।"
                )
            return f"Cloudflare-এর সাথে যোগাযোগ হয়নি: {probe}"
        except Exception:
            pass
        return (
            "Token ঠিক আছে, কিন্তু Tunnel permission নেই (403)। নতুন API Token বানান এভাবে: "
            "Permissions → Account → Cloudflare Tunnel → Edit (Read-ও রাখুন); "
            "Token Resources → Include → Specific account → আপনার account সিলেক্ট করুন। "
            "তারপর নতুন token paste করে আবার CREATE চাপুন।"
        )

    def setup_fixed_tunnel(self, *, api_token: str = "", account_id: str = "",
                             hostname: str = "", tunnel_token: str = "") -> tuple[bool, str]:
        """Create (once) and persist the permanent OMNI-AI named tunnel.

        Two ways in, both end with the SAME tunnel reused on every future run:
        A) tunnel_token: paste a Zero Trust remotely-managed tunnel token.
        B) api_token + account_id: OMNI creates/reuses tunnel "omni-ai" via API,
           saves its credentials locally, and (if hostname given) points DNS at it.
        Returns (ok, bangla_message). Secrets stay only in pc/.cloudflared/."""
        hostname = (hostname or "").strip().lower().removeprefix("https://").removeprefix("http://")
        hostname = hostname.split("/")[0].strip().strip('"\'`')
        if hostname and not re.fullmatch(r"[a-z0-9.-]+\.[a-z]{2,}", hostname):
            return False, "Hostname ঠিক নেই — যেমন: omni.example.com"

        # --- Way A: Zero Trust tunnel token ---
        tunnel_token = self._clean_secret(tunnel_token)
        if tunnel_token:
            tid = self.tunnel_id_from_token(tunnel_token)
            if not tid:
                return False, "Tunnel token বুঝতে পারিনি — Zero Trust dashboard থেকে সঠিক tunnel token paste করুন।"
            self._save_secrets(tunnel_token=tunnel_token)
            identity = {"tunnel_id": tid, "tunnel_name": FIXED_TUNNEL_NAME, "mode": "token"}
            if hostname:
                identity["hostname"] = hostname
            self._save_identity(identity)
            url = self.fixed_url()
            return True, f"Fixed URL তৈরি হয়ে গেছে: {url} — এখন থেকে প্রতি run-এ এই একই লিংক থাকবে। START FIXED LINK চাপুন।"

        # --- Way B: Cloudflare API (create or reuse "omni-ai" named tunnel) ---
        api_token = self._clean_secret(api_token) or self._clean_secret(
            str(self._secrets().get("api_token") or self._env("CF_API_TOKEN")))
        account_raw = account_id or str(self._secrets().get("account_id") or self._env("CF_ACCOUNT_ID"))
        account_id = self._extract_account_id(str(account_raw))
        if not api_token or not account_id:
            return False, "Fixed URL বানাতে Cloudflare API Token + Account ID দিন, অথবা Tunnel Token (Zero Trust) paste করুন।"
        if not re.fullmatch(r"[0-9a-f]{32}", account_id):
            return False, ("Account ID ঠিক নেই — Account ID হলো 32 অক্ষরের কোড (Zone ID নয়!)। "
                           "dash.cloudflare.com-এ গিয়ে বাঁদিকের sidebar-এ অথবা URL-এর "
                           "dash.cloudflare.com/<Account ID>/ অংশে পাবেন। পুরো dashboard URL paste করলেও চলবে।")
        try:
            secret_b64 = base64.b64encode(os.urandom(32)).decode()
            tunnel = None
            try:
                listing = self._cf_api("GET", f"/accounts/{account_id}/cfd_tunnel?name={FIXED_TUNNEL_NAME}", api_token)
                existing = (listing.get("result") or [])
                tunnel = existing[0] if existing else None
            except RuntimeError as list_err:
                # Listing can be denied even when an Edit-scoped token may still
                # CREATE. Try create directly; if that also fails, explain why.
                try:
                    created = self._cf_api("POST", f"/accounts/{account_id}/cfd_tunnel", api_token,
                                           {"name": FIXED_TUNNEL_NAME, "tunnel_secret": secret_b64})
                    tunnel = created.get("result") or {}
                except RuntimeError as create_err:
                    joined = " ".join(getattr(create_err, "cf_messages", []) or [str(create_err)]).lower()
                    if "already exist" in joined or "duplicate" in joined:
                        return False, ("omni-ai tunnel আগেই তৈরি আছে, কিন্তু এই PC-তে তার credentials নেই "
                                       "(credentials শুধু তৈরির সময়ই পাওয়া যায়)। Zero Trust dashboard থেকে "
                                       "Tunnel Token paste করে setup করুন, অথবা dashboard-এ পুরোনো tunnel delete করে আবার চেষ্টা করুন।")
                    return False, self._diagnose_auth_failure(api_token, account_id, list_err)
            if tunnel is None:
                created = self._cf_api("POST", f"/accounts/{account_id}/cfd_tunnel", api_token,
                                       {"name": FIXED_TUNNEL_NAME, "tunnel_secret": secret_b64})
                tunnel = created.get("result") or {}
            tid = str(tunnel.get("id") or "")
            if not tid:
                return False, "Cloudflare tunnel তৈরি হয়নি — API token-এর অনুমতি চেক করুন।"

            # Credentials: only returned at creation time; otherwise reuse the saved file.
            creds_obj = tunnel.get("credentials_file") or {}
            if isinstance(creds_obj, str):
                try:
                    creds_obj = json.loads(creds_obj)
                except Exception:
                    creds_obj = {}
            creds_path = os.path.join(CF_DIR, f"{tid}.json")
            if creds_obj.get("TunnelSecret") or creds_obj.get("PrivateKey"):
                os.makedirs(CF_DIR, exist_ok=True)
                creds_norm = {
                    "AccountTag": creds_obj.get("AccountTag") or account_id,
                    "TunnelSecret": creds_obj.get("TunnelSecret") or secret_b64,
                    "TunnelID": tid,
                    "PrivateKey": creds_obj.get("PrivateKey") or "",
                }
                self._write_json_file(creds_path, creds_norm)
            elif not os.path.isfile(creds_path):
                return False, ("omni-ai tunnel আগেই তৈরি আছে, কিন্তু এই PC-তে তার credentials নেই "
                               "(credentials শুধু তৈরির সময়ই পাওয়া যায়)। Zero Trust dashboard থেকে "
                               "Tunnel Token paste করে setup করুন, অথবা dashboard-এ পুরোনো tunnel delete করে আবার চেষ্টা করুন।")

            identity = {"tunnel_id": tid, "tunnel_name": FIXED_TUNNEL_NAME, "mode": "named",
                        "account_id": account_id}
            if hostname:
                identity["hostname"] = hostname
            self._save_identity(identity)
            self._save_secrets(api_token=api_token, account_id=account_id)

            # Optional DNS: point the custom hostname at this tunnel (best effort).
            dns_note = ""
            if hostname:
                try:
                    apex = ".".join(hostname.split(".")[-2:])
                    zones = self._cf_api("GET", f"/zones?name={apex}", api_token).get("result") or []
                    zone_id = str(zones[0].get("id") or "") if zones else ""
                    if zone_id:
                        recs = self._cf_api("GET", f"/zones/{zone_id}/dns_records?type=CNAME&name={hostname}", api_token).get("result") or []
                        if not recs:
                            self._cf_api("POST", f"/zones/{zone_id}/dns_records", api_token, {
                                "type": "CNAME", "name": hostname,
                                "content": f"{tid}.cfargotunnel.com", "proxied": True, "ttl": 1,
                            })
                        dns_note = f" DNS: {hostname} -> tunnel সেট হয়েছে।"
                    else:
                        dns_note = " (domain-এর DNS zone পাওয়া যায়নি — cfargotunnel লিংকটাই ব্যবহার হবে।)"
                except Exception as e:
                    dns_note = f" (DNS সেট হয়নি: {e} — cfargotunnel লিংক ব্যবহার করুন।)"
            url = self.fixed_url()
            return True, f"Fixed URL তৈরি হয়ে গেছে: {url} — প্রতি run-এ এই একই লিংক থাকবে।{dns_note} START FIXED LINK চাপুন।"
        except RuntimeError as e:
            # Never surface a bare "Cloudflare API 403: Authentication error" —
            # always explain WHAT is wrong (token vs Account ID vs permission).
            if getattr(e, "status", None) in (401, 403):
                return False, self._diagnose_auth_failure(api_token, account_id, e)
            return False, str(e)[:220]

    def start_tunnel_async(self, on_update=None) -> None:
        with self._lock:
            if self.tunnel_status in ("DOWNLOADING", "STARTING", "ONLINE"):
                return
            self.tunnel_status = "STARTING"
            self.tunnel_error = ""
            if self.tunnel_kind != "fixed":
                self.public_url = ""
                self.tunnel_kind = "off"
        if on_update:
            on_update(self.info())

        def worker():
            try:
                exe = self._find_cloudflared()
                if not exe:
                    with self._lock:
                        self.tunnel_status = "DOWNLOADING"
                    if on_update:
                        on_update(self.info())
                    exe = self._download_cloudflared()

                with self._lock:
                    self.tunnel_status = "STARTING"
                    port = self.port
                if on_update:
                    on_update(self.info())

                cmd, kind = self._tunnel_command(exe, port)
                fixed = self.fixed_url() if kind == "fixed" else ""
                with self._lock:
                    self.tunnel_kind = kind
                    if fixed:
                        # The permanent address is known before the tunnel finishes
                        # registering — QR/bookmarks can use it immediately, and it
                        # is the SAME on every run.
                        self.public_url = fixed
                if on_update:
                    on_update(self.info())

                proc = subprocess.Popen(
                    cmd,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.STDOUT,
                    text=True,
                    creationflags=NO_WINDOW,
                )
                with self._lock:
                    self._tunnel_proc = proc

                url_found = fixed
                online = False
                assert proc.stdout is not None
                for line in proc.stdout:
                    if kind == "quick" and not url_found:
                        m = re.search(r"https://[a-z0-9-]+\.trycloudflare\.com", line, re.I)
                        if m:
                            url_found = m.group(0)
                            with self._lock:
                                self.public_url = url_found
                                self.tunnel_status = "ONLINE"
                                self.tunnel_error = ""
                            online = True
                            if on_update:
                                on_update(self.info())
                            continue
                    if not online and "Registered tunnel connection" in line:
                        online = True
                        with self._lock:
                            self.tunnel_status = "ONLINE"
                            self.tunnel_error = ""
                        if on_update:
                            on_update(self.info())

                # Process exited
                with self._lock:
                    if self._tunnel_proc is proc:
                        self._tunnel_proc = None
                        was_fixed = self.tunnel_kind == "fixed"
                        if self.tunnel_status != "OFF":
                            self.tunnel_status = "ERROR" if not online else "OFF"
                            if not online:
                                self.tunnel_error = (
                                    "Fixed tunnel (omni-ai) চালু হয়নি — credentials/token চেক করুন, "
                                    "অথবা ইন্টারনেট কানেকশন।" if was_fixed else
                                    "টানেল চালু করা যায়নি — ইন্টারনেট কানেকশন চেক করুন।"
                                )
                        if not was_fixed:
                            self.public_url = ""
                            self.tunnel_kind = "off"
                        # fixed: public_url deliberately kept — the address is permanent
                if on_update:
                    on_update(self.info())
            except Exception as e:
                with self._lock:
                    self._tunnel_proc = None
                    if self.tunnel_kind != "fixed":
                        self.public_url = ""
                        self.tunnel_kind = "off"
                    self.tunnel_status = "ERROR"
                    self.tunnel_error = str(e)[:180]
                if on_update:
                    on_update(self.info())

        threading.Thread(target=worker, daemon=True).start()

    def stop_tunnel(self, on_update=None) -> None:
        with self._lock:
            proc = self._tunnel_proc
            self._tunnel_proc = None
            was_fixed = self.tunnel_kind == "fixed"
            if not was_fixed:
                self.public_url = ""
                self.tunnel_kind = "off"
            # fixed: keep public_url — the permanent address does not change just
            # because the tunnel process stopped; next start reuses it as-is.
            self.tunnel_status = "OFF"
            self.tunnel_error = ""
        if proc is not None:
            try:
                proc.terminate()
            except Exception:
                pass
        if on_update:
            on_update(self.info())


# ==========================================================================
# Pure-Python ISO/IEC 18004 QR Code Generator (Byte Mode, ECC Level L, V1-V6)
# Zero dependencies, 100% offline, never leaks pairing URLs to external sites!
# ==========================================================================

_GF_EXP = [0] * 512
_GF_LOG = [0] * 256
_x = 1
for _i in range(255):
    _GF_EXP[_i] = _x
    _GF_LOG[_x] = _i
    _x <<= 1
    if _x & 0x100:
        _x ^= 0x11D
for _i in range(255, 512):
    _GF_EXP[_i] = _GF_EXP[_i - 255]


def _gf_mul(a: int, b: int) -> int:
    return 0 if a == 0 or b == 0 else _GF_EXP[_GF_LOG[a] + _GF_LOG[b]]


def _rs_gen_poly(deg: int) -> list[int]:
    poly = [1]
    for i in range(deg):
        nxt = [0] * (len(poly) + 1)
        root = _GF_EXP[i]
        for j, coef in enumerate(poly):
            nxt[j] ^= coef
            nxt[j + 1] ^= _gf_mul(coef, root)
        poly = nxt
    return poly


def _rs_encode(data: list[int], ec_len: int) -> list[int]:
    gen = _rs_gen_poly(ec_len)
    buf = data + [0] * ec_len
    for i in range(len(data)):
        factor = buf[i]
        if factor != 0:
            for j in range(1, len(gen)):
                buf[i + j] ^= _gf_mul(gen[j], factor)
    return buf[len(data):]


# (version, total_data_cw, ec_cw_per_block, num_blocks, align_coords)
_QR_SPECS_L = [
    (1, 19, 7, 1, []),
    (2, 34, 10, 1, [6, 18]),
    (3, 55, 15, 1, [6, 22]),
    (4, 80, 20, 1, [6, 26]),
    (5, 108, 26, 1, [6, 30]),
    (6, 136, 18, 2, [6, 34]),
]


def _format_bits_l(mask: int) -> int:
    data = (0b01 << 3) | (mask & 7)  # ECC Level L = 01
    rem = data << 10
    for i in range(4, -1, -1):
        if rem & (1 << (i + 10)):
            rem ^= 0x537 << i
    return ((data << 10) | rem) ^ 0x5412


def _make_qr_matrix(text: str) -> list[list[int]]:
    raw = text.encode("utf-8")
    spec = None
    for s in _QR_SPECS_L:
        # 4-bit mode + 8-bit length + payload bytes + up to 4-bit terminator
        if len(raw) + 2 <= s[1]:
            spec = s
            break
    if spec is None:
        raw = raw[:134]
        spec = _QR_SPECS_L[-1]

    version, total_data_cw, ec_cw, num_blocks, align = spec
    size = 17 + 4 * version

    # Build bit stream (Byte mode 0100 + 8-bit char count for V1-V9)
    bits: list[int] = [0, 1, 0, 0]
    bits.extend((len(raw) >> i) & 1 for i in range(7, -1, -1))
    for b in raw:
        bits.extend((b >> i) & 1 for i in range(7, -1, -1))
    max_bits = total_data_cw * 8
    bits.extend([0] * min(4, max_bits - len(bits)))
    while len(bits) % 8 != 0:
        bits.append(0)
    data_cw: list[int] = []
    for i in range(0, len(bits), 8):
        v = 0
        for j in range(8):
            v = (v << 1) | bits[i + j]
        data_cw.append(v)
    pad = [0xEC, 0x11]
    idx = 0
    while len(data_cw) < total_data_cw:
        data_cw.append(pad[idx & 1])
        idx += 1

    # Split into blocks & compute Reed-Solomon EC codewords
    block_size = total_data_cw // num_blocks
    data_blocks = [data_cw[i * block_size:(i + 1) * block_size] for i in range(num_blocks)]
    ec_blocks = [_rs_encode(blk, ec_cw) for blk in data_blocks]

    codewords: list[int] = []
    for i in range(block_size):
        for blk in data_blocks:
            codewords.append(blk[i])
    for i in range(ec_cw):
        for eblk in ec_blocks:
            codewords.append(eblk[i])

    # Reserve function patterns
    mat = [[0] * size for _ in range(size)]
    is_func = [[False] * size for _ in range(size)]

    def set_func(r: int, c: int, val: int) -> None:
        if 0 <= r < size and 0 <= c < size:
            mat[r][c] = 1 if val else 0
            is_func[r][c] = True

    def place_finder(top: int, left: int) -> None:
        for dr in range(-1, 8):
            for dc in range(-1, 8):
                r, c = top + dr, left + dc
                if not (0 <= r < size and 0 <= c < size):
                    continue
                if 0 <= dr <= 6 and 0 <= dc <= 6:
                    dark = (
                        dr in (0, 6)
                        or dc in (0, 6)
                        or (2 <= dr <= 4 and 2 <= dc <= 4)
                    )
                    set_func(r, c, 1 if dark else 0)
                else:
                    set_func(r, c, 0)

    place_finder(0, 0)
    place_finder(0, size - 7)
    place_finder(size - 7, 0)

    for r in align:
        for c in align:
            if (r == 6 and c == 6) or (r == 6 and c == size - 7) or (r == size - 7 and c == 6):
                continue
            for dr in range(-2, 3):
                for dc in range(-2, 3):
                    dark = max(abs(dr), abs(dc)) in (0, 2)
                    set_func(r + dr, c + dc, 1 if dark else 0)

    # Timing patterns
    for i in range(8, size - 8):
        set_func(6, i, 1 if i % 2 == 0 else 0)
        set_func(i, 6, 1 if i % 2 == 0 else 0)

    # Dark module
    set_func(4 * version + 9, 8, 1)

    # Reserve format info areas
    for i in range(9):
        if i != 6:
            set_func(8, i, 0)
            set_func(i, 8, 0)
    for i in range(8):
        set_func(8, size - 1 - i, 0)
        set_func(size - 1 - i, 8, 0)

    # Place data bits in zig-zag order
    stream_bits: list[int] = []
    for cw in codewords:
        stream_bits.extend((cw >> i) & 1 for i in range(7, -1, -1))
    b_idx = 0
    upward = True
    col = size - 1
    while col > 0:
        if col == 6:
            col -= 1
        rows = range(size - 1, -1, -1) if upward else range(size)
        for r in rows:
            for dc in (0, -1):
                c = col + dc
                if not is_func[r][c]:
                    mat[r][c] = stream_bits[b_idx] if b_idx < len(stream_bits) else 0
                    b_idx += 1
        upward = not upward
        col -= 2

    def apply_format(m: list[list[int]], fmt: int) -> None:
        coords1 = [
            (8, 0), (8, 1), (8, 2), (8, 3), (8, 4), (8, 5), (8, 7), (8, 8),
            (7, 8), (5, 8), (4, 8), (3, 8), (2, 8), (1, 8), (0, 8),
        ]
        coords2 = [(size - 1 - i, 8) for i in range(7)] + [(8, size - 8 + i) for i in range(8)]
        for i in range(15):
            bit = (fmt >> (14 - i)) & 1
            r1, c1 = coords1[i]
            r2, c2 = coords2[i]
            m[r1][c1] = bit
            m[r2][c2] = bit

    def mask_cond(mask: int, r: int, c: int) -> bool:
        if mask == 0:
            return (r + c) % 2 == 0
        if mask == 1:
            return r % 2 == 0
        if mask == 2:
            return c % 3 == 0
        if mask == 3:
            return (r + c) % 3 == 0
        if mask == 4:
            return ((r // 2) + (c // 3)) % 2 == 0
        if mask == 5:
            return ((r * c) % 2 + (r * c) % 3) == 0
        if mask == 6:
            return (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        return (((r + c) % 2) + ((r * c) % 3)) % 2 == 0

    def penalty(m: list[list[int]]) -> int:
        score = 0
        for r in range(size):
            run = 1
            for c in range(1, size):
                if m[r][c] == m[r][c - 1]:
                    run += 1
                else:
                    if run >= 5:
                        score += 3 + (run - 5)
                    run = 1
            if run >= 5:
                score += 3 + (run - 5)
        for c in range(size):
            run = 1
            for r in range(1, size):
                if m[r][c] == m[r - 1][c]:
                    run += 1
                else:
                    if run >= 5:
                        score += 3 + (run - 5)
                    run = 1
            if run >= 5:
                score += 3 + (run - 5)
        for r in range(size - 1):
            for c in range(size - 1):
                s = m[r][c] + m[r][c + 1] + m[r + 1][c] + m[r + 1][c + 1]
                if s in (0, 4):
                    score += 3
        return score

    best_mat = mat
    best_score = 10**9
    for mask in range(8):
        cand = [row[:] for row in mat]
        for r in range(size):
            for c in range(size):
                if not is_func[r][c] and mask_cond(mask, r, c):
                    cand[r][c] ^= 1
        apply_format(cand, _format_bits_l(mask))
        sc = penalty(cand)
        if sc < best_score:
            best_score = sc
            best_mat = cand

    return best_mat


def render_qr_svg(text: str) -> bytes:
    """Return a crisp, scannable SVG QR code with a 4-module white quiet zone."""
    mat = _make_qr_matrix(text)
    size = len(mat)
    quiet = 4
    total = size + quiet * 2
    parts = [f"M{c + quiet},{r + quiet}h1v1h-1z" for r, row in enumerate(mat) for c, v in enumerate(row) if v]
    d = "".join(parts)
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {total} {total}" '
        f'shape-rendering="crispEdges">'
        f'<rect width="{total}" height="{total}" fill="#ffffff"/>'
        f'<path d="{d}" fill="#040A0C"/>'
        f"</svg>"
    )
    return svg.encode("utf-8")