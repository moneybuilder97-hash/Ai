"""End-to-end tests (no Windows / no real Gemini needed).
Run:  python -m unittest discover -s tests -v      (from the pc/ folder)
"""
import base64
import json
import os
import shutil
import sys
import tempfile
import threading
import time
import unittest
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer, ThreadingHTTPServer

os.environ["OMNI_DRY_RUN"] = "1"
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from omni_pc import agent, config, remote as remotemod, server  # noqa: E402
from omni_pc.agent import Orchestrator, parse_action  # noqa: E402
from omni_pc.control import PCController, is_dangerous, _bgra_to_png  # noqa: E402
from omni_pc.state import STATE  # noqa: E402

SCRIPT: list = []
SEEN: list = []


class FakeGemini(BaseHTTPRequestHandler):
    def log_message(self, *a): pass

    def do_GET(self):  # noqa: N802
        # Models list = the endpoint OMNI uses to verify an API key at ACTIVATE time.
        key = self.headers.get("x-goog-api-key", "")
        if str(key).startswith("BADKEY"):
            out = json.dumps({"error": {"message": "API key not valid. Please pass a valid API key.", "status": "INVALID_ARGUMENT"}}).encode()
            self.send_response(401)
        else:
            out = json.dumps({"models": []}).encode()
            self.send_response(200)
        self.send_header("Content-Length", str(len(out)))
        self.end_headers()
        self.wfile.write(out)

    def do_POST(self):  # noqa: N802
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        SEEN.append(body)
        if str(self.headers.get("x-goog-api-key", "")).startswith("BADKEY"):
            out = json.dumps({"error": {"message": "API key not valid. Please pass a valid API key.", "status": "INVALID_ARGUMENT"}}).encode()
            self.send_response(401)
            self.send_header("Content-Length", str(len(out)))
            self.end_headers()
            self.wfile.write(out)
            return
        act = SCRIPT.pop(0) if SCRIPT and "system_instruction" in body else {"action": "DONE", "reply": "ok"}
        if isinstance(act, dict) and "_delay" in act:  # simulate a slow in-flight model call
            time.sleep(float(act.pop("_delay")))
        out = json.dumps({"candidates": [{"content": {"parts": [{"text": json.dumps(act)}]}}]}).encode()
        self.send_response(200)
        self.send_header("Content-Length", str(len(out)))
        self.end_headers()
        self.wfile.write(out)


class Base(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.fake = HTTPServer(("127.0.0.1", 0), FakeGemini)
        threading.Thread(target=cls.fake.serve_forever, daemon=True).start()
        os.environ["GEMINI_BASE_URL"] = f"http://127.0.0.1:{cls.fake.server_address[1]}"
        os.environ["GEMINI_API_KEY"] = "AIza" + "x" * 30
        cls.ctx = server.Ctx()
        cls.ctx.controller = PCController()
        cls.ctx.orch = Orchestrator(cls.ctx.controller)
        cls.srv = server.start(cls.ctx, 0)
        cls.base = f"http://127.0.0.1:{cls.ctx.port}"

    @classmethod
    def tearDownClass(cls):
        cls.srv.shutdown(); cls.fake.shutdown()

    def call(self, path, body=None, token=None, headers=None):
        h = {"X-Omni-Token": server.TOKEN if token is None else token, "Content-Type": "application/json"}
        h.update(headers or {})
        req = urllib.request.Request(self.base + path, data=None if body is None else json.dumps(body).encode(), headers=h)
        try:
            with urllib.request.urlopen(req, timeout=10) as r:
                return r.status, json.loads(r.read())
        except urllib.error.HTTPError as e:
            return e.code, json.loads(e.read() or b"{}")

    def wait_idle(self, t=10):
        end = time.time() + t
        while time.time() < end:
            if not STATE.busy:
                return
            time.sleep(0.05)
        self.fail("agent stayed busy")


class TestParsing(unittest.TestCase):
    def test_parse_plain_and_fenced(self):
        self.assertEqual(parse_action('{"action":"open_app","name":"x"}')["action"], "OPEN_APP")
        self.assertEqual(parse_action('```json\n{"action":"DONE","reply":"hi"}\n```')["reply"], "hi")

    def test_parse_rejects_unknown(self):
        with self.assertRaises(RuntimeError):
            parse_action('{"action":"FORMAT_C"}')

    def test_guardian(self):
        self.assertIsNotNone(is_dangerous({"action": "SHELL", "command": "dir"}))
        self.assertIsNotNone(is_dangerous({"action": "SYSTEM", "command": "shutdown"}))
        self.assertIsNone(is_dangerous({"action": "SYSTEM", "command": "MUTE"}))

    def test_permission_rules(self):
        self.assertIsNotNone(is_dangerous({"action": "KEY", "keys": "ctrl+s"}))
        self.assertIsNotNone(is_dangerous({"action": "KEY", "keys": "shift+delete"}))
        self.assertIsNotNone(is_dangerous({"action": "TYPE", "input_text": "x"}, "report.docx - Word"))
        self.assertIsNone(is_dangerous({"action": "TYPE", "input_text": "x"}, "Untitled - Notepad"))
        self.assertIsNotNone(is_dangerous({"action": "CLICK", "x": 1, "y": 1, "confirm_reason": "delete file"}))

    def test_png_encoder(self):
        w, h = 8, 4
        png = _bgra_to_png(bytes([10, 20, 30, 255]) * w * h, w, h, 4)
        self.assertTrue(png.startswith(b"\x89PNG"))


class TestServer(Base):
    def test_security(self):
        self.assertEqual(self.call("/api/state", token="bad")[0], 401)
        self.assertEqual(self.call("/api/state", headers={"Host": "evil.com"})[0], 403)
        self.assertEqual(self.call("/api/state", headers={"Origin": "http://evil.com"})[0], 401)
        self.assertEqual(self.call("/api/state")[0], 200)

    def test_index_needs_token_and_injects_it(self):
        with self.assertRaises(urllib.error.HTTPError):
            urllib.request.urlopen(self.base + "/")
        html = urllib.request.urlopen(f"{self.base}/?token={server.TOKEN}").read().decode()
        self.assertIn(server.TOKEN, html)
        self.assertNotIn("__OMNI_TOKEN__\";</script>", html)

    def test_telemetry(self):
        code, t = self.call("/api/telemetry")
        self.assertEqual(code, 200)
        self.assertIn("cpu", t); self.assertIn("ram", t)

    def test_quick_actions(self):
        code, r = self.call("/api/quick", {"action": "VOLUME_UP"})
        self.assertTrue(r["ok"], r)
        self.assertIn("volume", r["result"].lower())
        code, r = self.call("/api/quick", {"action": "SHUTDOWN"})
        self.assertTrue(r.get("needs_confirm"))
        code, r = self.call("/api/quick", {"action": "SHUTDOWN", "confirmed": True})
        self.assertTrue(r["ok"])
        self.assertEqual(self.call("/api/quick", {"action": "NOPE"})[0], 400)

    def test_key_validation(self):
        self.assertEqual(self.call("/api/key", {"key": "short"})[0], 400)


CF_UUID = "123e4567-e89b-42d3-a456-426614174000"
CF_ACCOUNT = "abcdef0123456789abcdef0123456789"
CF_EXISTING = {"v": False}
CF_FLAGS = {"list_status": 200, "account_status": 200, "create_status": 200}
CF_SEEN: list = []


class FakeCloudflare(BaseHTTPRequestHandler):
    def log_message(self, *a): pass

    def _reply(self, result):
        out = json.dumps({"success": True, "result": result}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(out)))
        self.end_headers()
        self.wfile.write(out)

    def _api_error(self, status):
        out = json.dumps({"success": False, "errors": [{"code": 10000, "message": "Authentication error"}]}).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(out)))
        self.end_headers()
        self.wfile.write(out)

    def _handle(self):
        parsed = urllib.parse.urlparse(self.path)
        path, qs = parsed.path, urllib.parse.parse_qs(parsed.query)
        body = {}
        if self.command == "POST":
            raw = self.rfile.read(int(self.headers.get("Content-Length") or 0))
            body = json.loads(raw or b"{}")
            CF_SEEN.append((self.command, path, body))
        import re as _re
        if self.command == "GET" and _re.fullmatch(r"/accounts/[^/]+", path):
            if CF_FLAGS["account_status"] != 200:
                return self._api_error(CF_FLAGS["account_status"])
            return self._reply({"id": CF_ACCOUNT, "name": "Test Account"})
        if path.endswith("/cfd_tunnel") and self.command == "GET" and CF_FLAGS["list_status"] != 200:
            return self._api_error(CF_FLAGS["list_status"])
        if path.endswith("/cfd_tunnel") and self.command == "POST" and CF_FLAGS["create_status"] != 200:
            return self._api_error(CF_FLAGS["create_status"])
        if path.endswith("/cfd_tunnel") and self.command == "GET":
            self._reply([{"id": CF_UUID, "name": "omni-ai"}] if CF_EXISTING["v"] else [])
        elif path.endswith("/cfd_tunnel") and self.command == "POST":
            self.assert_name = body.get("name")
            self._reply({"id": CF_UUID, "name": "omni-ai", "credentials_file": {
                "AccountTag": "acc123", "TunnelSecret": body.get("tunnel_secret", ""),
                "TunnelID": CF_UUID, "PrivateKey": "FAKEPRIVATEKEY"}})
        elif path == "/zones" and self.command == "GET":
            self._reply([{"id": "zone123"}])
        elif path.endswith("/dns_records") and self.command == "GET":
            self._reply([])
        elif path.endswith("/dns_records") and self.command == "POST":
            self._reply({"id": "dns123"})
        else:
            self._reply({})

    do_GET = _handle
    do_POST = _handle


class TestFixedTunnel(Base):
    """Permanent omni-ai named tunnel: same URL every run, never random."""

    def _patched(self):
        tmp = tempfile.mkdtemp(prefix="omni_cf_")
        orig = (remotemod.CF_DIR, remotemod.IDENTITY_FILE, remotemod.SECRETS_FILE, remotemod.TUNNEL_CONFIG_FILE)
        remotemod.CF_DIR = tmp
        remotemod.IDENTITY_FILE = os.path.join(tmp, "tunnel_identity.json")
        remotemod.SECRETS_FILE = os.path.join(tmp, "secrets.json")
        remotemod.TUNNEL_CONFIG_FILE = os.path.join(tmp, "config.yml")
        saved_env = {k: os.environ.get(k) for k in
                     ("CF_TUNNEL_TOKEN", "CF_API_TOKEN", "CF_ACCOUNT_ID", "CF_TUNNEL_ID", "OMNI_PUBLIC_HOST", "CF_API_BASE_URL")}
        for k in saved_env:
            os.environ.pop(k, None)
        return tmp, orig, saved_env

    def _restore(self, tmp, orig, saved_env):
        remotemod.CF_DIR, remotemod.IDENTITY_FILE, remotemod.SECRETS_FILE, remotemod.TUNNEL_CONFIG_FILE = orig
        for k, v in saved_env.items():
            if v is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = v
        server.REMOTE.__dict__.pop("_find_cloudflared", None)
        CF_EXISTING["v"] = False
        CF_FLAGS.update({"list_status": 200, "account_status": 200, "create_status": 200})
        CF_SEEN.clear()
        shutil.rmtree(tmp, ignore_errors=True)

    def test_fixed_tunnel_created_via_api_same_url(self):
        tmp, orig, saved_env = self._patched()
        cf = ThreadingHTTPServer(("127.0.0.1", 0), FakeCloudflare)
        threading.Thread(target=cf.serve_forever, daemon=True).start()
        try:
            os.environ["CF_API_BASE_URL"] = f"http://127.0.0.1:{cf.server_address[1]}"
            server.REMOTE._find_cloudflared = lambda: "/bin/true"  # never download in tests
            CF_SEEN.clear()
            # Through the real HTTP endpoint Sir uses in Settings.
            code, r = self.call("/api/remote/tunnel-setup", {
                "api_token": "CFAKETOKEN", "account_id": CF_ACCOUNT, "hostname": "omni.example.com"})
            self.assertEqual(code, 200, r)
            self.assertTrue(r.get("ok"), r)
            self.assertEqual(r.get("fixed_url"), "https://omni.example.com")
            self.assertEqual(r.get("active_url"), "https://omni.example.com")  # fixed wins, forever
            dump = json.dumps(r)
            self.assertNotIn("CFAKETOKEN", dump)       # secrets never leave the PC API
            self.assertNotIn("FAKEPRIVATEKEY", dump)
            # Tunnel created once with the fixed name + credentials saved locally.
            creates = [b for _, p, b in CF_SEEN if p.endswith("/cfd_tunnel")]
            self.assertTrue(creates and creates[0].get("name") == "omni-ai")
            self.assertTrue(os.path.isfile(os.path.join(tmp, f"{CF_UUID}.json")))
            dns = [b for _, p, b in CF_SEEN if p.endswith("/dns_records") and b]
            self.assertTrue(any(b.get("content") == f"{CF_UUID}.cfargotunnel.com" for b in dns), CF_SEEN)
            # Command builder: named tunnel run, ingress -> local server.
            cmd, kind = server.REMOTE._tunnel_command("cloudflared", 8765)
            self.assertEqual(kind, "fixed")
            self.assertEqual(cmd[-2:], ["run", "omni-ai"])
            with open(remotemod.TUNNEL_CONFIG_FILE, encoding="utf-8") as fh:
                cfg = fh.read()
            self.assertIn("hostname: omni.example.com", cfg)
            self.assertIn("http://127.0.0.1:8765", cfg)
            # Tunnel already exists remotely but creds lost -> clear Bangla guidance, no crash.
            CF_EXISTING["v"] = True
            os.remove(os.path.join(tmp, f"{CF_UUID}.json"))
            ok, msg = server.REMOTE.setup_fixed_tunnel(api_token="CFAKETOKEN", account_id=CF_ACCOUNT)
            self.assertFalse(ok)
            self.assertIn("credentials", msg)
        finally:
            cf.shutdown()
            self._restore(tmp, orig, saved_env)

    def test_fixed_tunnel_from_tunnel_token(self):
        tmp, orig, saved_env = self._patched()
        try:
            def b64u(d):
                return base64.urlsafe_b64encode(json.dumps(d).encode()).decode().rstrip("=")
            token = b64u({"alg": "HS256"}) + "." + b64u({"a": "acc123", "t": CF_UUID, "s": "x" * 32}) + ".sig"
            self.assertEqual(remotemod.RemoteManager.tunnel_id_from_token(token), CF_UUID)
            ok, msg = server.REMOTE.setup_fixed_tunnel(tunnel_token=token)
            self.assertTrue(ok, msg)
            self.assertEqual(server.REMOTE.fixed_url(), f"https://{CF_UUID}.cfargotunnel.com")
            cmd, kind = server.REMOTE._tunnel_command("cloudflared", 8765)
            self.assertEqual(kind, "fixed")
            self.assertIn("--token", cmd)
            self.assertIn(token, cmd)
            info = server.REMOTE.info()
            self.assertNotIn(token, json.dumps(info))
        finally:
            self._restore(tmp, orig, saved_env)

    def test_setup_403_diagnoses_token_or_account(self):
        tmp, orig, saved_env = self._patched()
        cf = ThreadingHTTPServer(("127.0.0.1", 0), FakeCloudflare)
        threading.Thread(target=cf.serve_forever, daemon=True).start()
        try:
            os.environ["CF_API_BASE_URL"] = f"http://127.0.0.1:{cf.server_address[1]}"
            CF_FLAGS.update({"list_status": 403, "account_status": 403, "create_status": 403})
            # Messy paste (spaces in token, full dashboard URL as Account ID) is cleaned,
            # then the 403 is diagnosed instead of surfacing a bare API error.
            ok, msg = server.REMOTE.setup_fixed_tunnel(
                api_token="  TOK EN ", account_id=f"https://dash.cloudflare.com/{CF_ACCOUNT.upper()}/zones")
            self.assertFalse(ok)
            self.assertIn("Zone ID", msg)
            self.assertIn("Account ID", msg)
            self.assertFalse(server.REMOTE.fixed_configured())  # failed setup must not half-save a tunnel
        finally:
            cf.shutdown()
            self._restore(tmp, orig, saved_env)

    def test_setup_403_permission_missing_when_account_ok(self):
        tmp, orig, saved_env = self._patched()
        cf = ThreadingHTTPServer(("127.0.0.1", 0), FakeCloudflare)
        threading.Thread(target=cf.serve_forever, daemon=True).start()
        try:
            os.environ["CF_API_BASE_URL"] = f"http://127.0.0.1:{cf.server_address[1]}"
            CF_FLAGS.update({"list_status": 403, "account_status": 200, "create_status": 403})
            ok, msg = server.REMOTE.setup_fixed_tunnel(api_token="GOODTOKEN", account_id=CF_ACCOUNT)
            self.assertFalse(ok)
            self.assertIn("Tunnel permission", msg)
            self.assertIn("Specific account", msg)
        finally:
            cf.shutdown()
            self._restore(tmp, orig, saved_env)

    def test_setup_create_fallback_when_list_denied(self):
        tmp, orig, saved_env = self._patched()
        cf = ThreadingHTTPServer(("127.0.0.1", 0), FakeCloudflare)
        threading.Thread(target=cf.serve_forever, daemon=True).start()
        try:
            os.environ["CF_API_BASE_URL"] = f"http://127.0.0.1:{cf.server_address[1]}"
            CF_FLAGS.update({"list_status": 403, "account_status": 200, "create_status": 200})
            ok, msg = server.REMOTE.setup_fixed_tunnel(api_token="GOODTOKEN", account_id=CF_ACCOUNT)
            self.assertTrue(ok, msg)
            self.assertEqual(server.REMOTE.fixed_url(), f"https://{CF_UUID}.cfargotunnel.com")
            self.assertTrue(os.path.isfile(os.path.join(tmp, f"{CF_UUID}.json")))
        finally:
            cf.shutdown()
            self._restore(tmp, orig, saved_env)

    def test_quick_fallback_only_when_fixed_not_setup(self):
        tmp, orig, saved_env = self._patched()
        try:
            self.assertEqual(server.REMOTE.fixed_url(), "")
            cmd, kind = server.REMOTE._tunnel_command("cloudflared", 8765)
            self.assertEqual(kind, "quick")
            self.assertIn("--url", cmd)
            self.assertIn("http://127.0.0.1:8765", cmd)
        finally:
            self._restore(tmp, orig, saved_env)


class TestAgent(Base):
    def test_open_app_then_done(self):
        SCRIPT[:] = [{"action": "OPEN_URL", "url": "youtube.com"}, {"action": "DONE", "reply": "খুলে দিয়েছি Mubarak Sir"}]
        code, r = self.call("/api/command", {"text": "youtube kholo", "mode": "ASSISTANT"})
        self.assertTrue(r["ok"])
        self.wait_idle()
        self.assertIn("খুলে দিয়েছি", [c["text"] for c in STATE.chat][-1])
        self.assertTrue(any("youtube.com" in c for c in self.ctx.controller.be.calls))
        # second step must carry a screenshot-capable prompt with step history
        # (the last request seen by the fake Gemini may be the voice/TTS call, so search all of them)
        self.assertTrue(any("PREVIOUS STEPS" in b["contents"][0]["parts"][0].get("text", "") for b in SEEN if b.get("contents")))

    def test_click_uses_normalized_grid(self):
        SCRIPT[:] = [{"action": "CLICK", "x": 500, "y": 500}, {"action": "DONE", "reply": "ok"}]
        self.call("/api/command", {"text": "click middle", "mode": "AGENT"})
        self.wait_idle()
        self.assertTrue(any(c.startswith("click 959,539") or c.startswith("click 959,540") for c in self.ctx.controller.be.calls),
                        self.ctx.controller.be.calls[-3:])

    def test_approval_allow_and_deny(self):
        for allow in (True, False):
            before = len(self.ctx.controller.be.calls)
            SCRIPT[:] = [{"action": "SHELL", "command": "ipconfig"}, {"action": "DONE", "reply": "done"}]
            self.call("/api/command", {"text": "run ipconfig", "mode": "AGENT"})
            end = time.time() + 5
            while time.time() < end and not STATE.approvals:
                time.sleep(0.05)
            self.assertTrue(STATE.approvals, "approval was not requested")
            aid = list(STATE.approvals)[0]
            self.call("/api/approve", {"id": aid, "ok": allow})
            self.wait_idle()
            ran = any("shell ipconfig" in c for c in self.ctx.controller.be.calls[before:])
            self.assertEqual(ran, allow)

    def test_stop(self):
        SCRIPT[:] = [{"action": "WAIT", "seconds": 8}] * 5
        self.call("/api/command", {"text": "wait a lot", "mode": "AGENT"})
        time.sleep(0.4)
        self.call("/api/stop", {})
        self.wait_idle(12)

    def test_missing_key_message(self):
        old = os.environ.pop("GEMINI_API_KEY")
        orig = config.ENV_FILES[:]
        config.ENV_FILES[:] = []
        try:
            self.call("/api/command", {"text": "hello"})
            self.wait_idle()
            self.assertIn("API key", [c["text"] for c in STATE.chat][-1])
        finally:
            os.environ["GEMINI_API_KEY"] = old
            config.ENV_FILES[:] = orig



class TestPromptsAndSpeed(Base):
    def test_never_refuse_rule_in_both_modes(self):
        for mode, only_marker, other_marker in (
            ("AGENT", "AGENT MODE ONLY", "ASSISTANT MODE ONLY"),
            ("ASSISTANT", "ASSISTANT MODE ONLY", "AGENT MODE ONLY"),
        ):
            SCRIPT[:] = [{"action": "DONE", "reply": "ok"}]
            agent.GeminiPC().decide(goal="hello", mode=mode, obs={}, apps_summary="",
                                     history=[], convo=[], use_image=False)
            sys_text = SEEN[-1]["system_instruction"]["parts"][0]["text"]
            self.assertIn(only_marker, sys_text)
            self.assertNotIn(other_marker, sys_text)
            self.assertIn("NEVER-REFUSE & ACT-INSTANTLY RULE", sys_text)
            self.assertIn("পারবো না", sys_text)  # explicitly banned refusal phrase
            self.assertNotIn("{never_refuse}", sys_text)
            self.assertNotIn("{mode}", sys_text)

    def test_plain_question_fast_path(self):
        self.assertTrue(agent.looks_like_plain_question("কে আবিষ্কার করেছিল পৃথিবী?"))
        self.assertTrue(agent.looks_like_plain_question("What is the capital of France?"))
        self.assertFalse(agent.looks_like_plain_question("Chrome খোলো"))
        self.assertFalse(agent.looks_like_plain_question("open youtube and search lo-fi"))
        self.assertFalse(agent.looks_like_plain_question("আমার স্ক্রিনে কী দেখা যাচ্ছে?"))

    def test_ack_start_publishes_immediately(self):
        orch = Orchestrator(self.ctx.controller)
        orch.tts_fn = lambda text, style=None: "ACKID"
        orch._cancel.clear()
        q = STATE.subscribe()
        try:
            orch._ack_start()
            end = time.time() + 3
            found = None
            while time.time() < end and found is None:
                try:
                    payload = json.loads(q.get(timeout=0.5))
                except Exception:
                    continue
                if payload.get("event") == "chat_audio":
                    found = payload["data"]
            self.assertIsNotNone(found, "ack audio was not published")
            self.assertEqual(found.get("audio_id"), "ACKID")
        finally:
            STATE.unsubscribe(q)

    def test_api_key_connect_flow(self):
        original = config.api_key()
        try:
            # messy paste (spaces + quotes) must be cleaned, verified with Google, then saved
            code, r = self.call("/api/key", {"key": '  "GOODKEYTESTKEYTESTKEY12345"  '})
            self.assertEqual(code, 200, r)
            self.assertTrue(r.get("ok") and r.get("validated"))
            self.assertEqual(config.api_key(), "GOODKEYTESTKEYTESTKEY12345")
        finally:
            if original:
                config.save_key(original)

    def test_api_key_rejected_by_google_keeps_old_key(self):
        original = config.api_key()
        try:
            config.save_key("GOODKEYTESTKEYTESTKEY12345")
            code, r = self.call("/api/key", {"key": "BADKEYTESTKEYTESTKEY12345"})
            self.assertEqual(code, 400, r)
            self.assertIn("Google", r.get("error", ""))
            # the previously working key must survive a rejected new one
            self.assertEqual(config.api_key(), "GOODKEYTESTKEYTESTKEY12345")
        finally:
            if original:
                config.save_key(original)

    def test_send_exactly_once_per_instruction(self):
        # LLM tries to send variation after variation; guard must stop after ONE send.
        before = len(self.ctx.controller.be.calls)
        SCRIPT[:] = [
            {"action": "TYPE", "input_text": "আমি OMNI, Mubarak Sir-এর সহকারী।", "submit": True},
            {"action": "TYPE", "input_text": "আরেকটা বার্তা OMNI সম্পর্কে।", "submit": True},
            {"action": "TYPE", "input_text": "তৃতীয় বার্তা।", "submit": True},
            {"action": "DONE", "reply": "ok"},
        ]
        self.call("/api/command", {"text": "তোমার বিষয়ে কিছু লিখো", "mode": "ASSISTANT"})
        self.wait_idle()
        types = [c for c in self.ctx.controller.be.calls[before:] if c.startswith("type ")]
        self.assertEqual(len(types), 1, types)
        self.assertIn("একবারই করে দিয়েছি", [c["text"] for c in STATE.chat][-1])

    def test_plural_cues_allow_multiple_sends(self):
        before = len(self.ctx.controller.be.calls)
        SCRIPT[:] = [
            {"action": "TYPE", "input_text": "hi 1", "submit": True},
            {"action": "TYPE", "input_text": "hi 2", "submit": True},
            {"action": "TYPE", "input_text": "hi 3", "submit": True},
            {"action": "DONE", "reply": "সবাইকে পাঠিয়ে দিয়েছি"},
        ]
        self.call("/api/command", {"text": "সবাইকে হাই পাঠাও", "mode": "AGENT"})
        self.wait_idle()
        types = [c for c in self.ctx.controller.be.calls[before:] if c.startswith("type ")]
        self.assertEqual(len(types), 3, types)

    def test_count_cues_and_send_detection(self):
        self.assertTrue(agent.plural_or_count_cues("সবাইকে হাই পাঠাও"))
        self.assertTrue(agent.plural_or_count_cues("দুটো মেসেজ পাঠাও"))
        self.assertTrue(agent.plural_or_count_cues("send to everyone"))
        self.assertFalse(agent.plural_or_count_cues("তোমার বিষয়ে কিছু লিখো"))
        self.assertFalse(agent.plural_or_count_cues("একটা মেসেজ লিখো"))
        self.assertTrue(agent.is_send_action({"action": "TYPE", "submit": True}))
        self.assertFalse(agent.is_send_action({"action": "TYPE", "submit": False}))
        self.assertTrue(agent.is_send_action({"action": "KEY", "keys": "enter"}, prev_kind="TYPE"))
        self.assertFalse(agent.is_send_action({"action": "KEY", "keys": "enter"}, prev_kind="OPEN_APP"))

    def test_blueprint_and_steer_classification(self):
        bp = agent.build_blueprint("WhatsApp খোলো, রহিমকে মেসেজ পাঠাও", "AGENT")
        agents = [s["agent"] for s in bp["steps"]]
        self.assertEqual(agents[0], "NEXUS_PLANNER")          # main agent makes the নকশা
        self.assertIn("EXECUTOR_BOT", agents)                  # assistants do the steps
        self.assertIn("SPECTRA_VISION", agents)
        self.assertIn("GUARDIAN_CORE", agents)
        self.assertTrue(any("খোলা" in s["task"] for s in bp["steps"]))
        self.assertTrue(any("পাঠানো" in s["task"] for s in bp["steps"]))
        # Mid-task steering classification (Sir speaking while work runs)
        self.assertEqual(agent.classify_steer("এখন থামো"), "stop")
        self.assertEqual(agent.classify_steer("কাজটা করতে থাকো, এটাও করো নতুনটা"), "add")
        self.assertEqual(agent.classify_steer("এটা ছেড়ে অন্য কাজটা করো"), "replace")
        self.assertEqual(agent.classify_steer("কতদূর হলো কাজটা?"), "note")
        self.assertEqual(agent.classify_steer("YouTube খোলো"), "replace")  # new command while busy

    def test_midtask_stop_by_voice_text(self):
        SCRIPT[:] = [{"action": "WAIT", "seconds": 2}, {"action": "DONE", "reply": "পুরোনো উত্তর STOPTEST"}]
        self.call("/api/command", {"text": "কাজ শুরু করো STOPTEST", "mode": "AGENT"})
        time.sleep(0.4)
        code, r = self.call("/api/command", {"text": "এখন থামো", "mode": "AGENT"})
        self.assertEqual(r.get("action"), "stopped", r)
        self.wait_idle(8)
        texts = [c["text"] for c in STATE.chat]
        self.assertTrue(any("থামি" in t for t in texts[-2:]), texts[-2:])
        self.assertFalse(any("STOPTEST" in t and "উত্তর" in t for t in texts))

    def test_midtask_add_queues_second_goal(self):
        SCRIPT[:] = [
            {"action": "WAIT", "seconds": 2},
            {"action": "DONE", "reply": "প্রথম কাজ শেষ QUEUE1"},
            {"action": "DONE", "reply": "দ্বিতীয় কাজ শেষ QUEUE2"},
        ]
        self.call("/api/command", {"text": "প্রথম কাজটা শুরু করো", "mode": "AGENT"})
        time.sleep(0.4)
        code, r = self.call("/api/command", {"text": "এ কাজটা করতে থাকো, এটাও করো দ্বিতীয় কাজ", "mode": "AGENT"})
        self.assertEqual(r.get("action"), "queued", r)
        self.wait_idle(10)
        texts = [c["text"] for c in STATE.chat]
        self.assertTrue(any("QUEUE1" in t for t in texts), texts[-3:])
        self.assertTrue(any("QUEUE2" in t for t in texts), texts[-3:])

    def test_midtask_replace_starts_new_goal(self):
        # First model call is SLOW (in-flight) and would answer the OLD goal;
        # Sir's mid-task replacement must discard that stale answer entirely.
        SCRIPT[:] = [
            {"action": "DONE", "reply": "পুরোনো কাজের উত্তর REPLACEDOLD", "_delay": 1.2},
            {"action": "DONE", "reply": "নতুন কাজের উত্তর REPLACEDNEW"},
        ]
        self.call("/api/command", {"text": "পুরোনো কাজটা শুরু করো", "mode": "AGENT"})
        time.sleep(0.4)
        code, r = self.call("/api/command", {"text": "এটা ছেড়ে নতুন কাজটা করো", "mode": "AGENT"})
        self.assertEqual(r.get("action"), "replacing", r)
        self.wait_idle(10)
        texts = [c["text"] for c in STATE.chat]
        self.assertTrue(any("REPLACEDNEW" in t for t in texts), texts[-3:])
        self.assertFalse(any("REPLACEDOLD" in t for t in texts))

    def test_ask_user_midtask_answer(self):
        SCRIPT[:] = [
            {"action": "ASK_USER", "question": "কোন contact-কে মেসেজ পাঠাবো Sir?"},
            {"action": "DONE", "reply": "রহিমকে পাঠিয়ে দিয়েছি ASKTEST"},
        ]
        self.call("/api/command", {"text": "মেসেজ পাঠাও", "mode": "AGENT"})
        end = time.time() + 5
        while time.time() < end and not STATE.ask_pending:
            time.sleep(0.05)
        self.assertTrue(STATE.ask_pending, "OMNI did not ask its mid-task question")
        code, r = self.call("/api/command", {"text": "রহিম", "mode": "AGENT"})
        self.assertEqual(r.get("action"), "answered", r)
        self.wait_idle(8)
        self.assertTrue(any("ASKTEST" in c["text"] for c in STATE.chat))
        prompts = [b["contents"][0]["parts"][0].get("text", "") for b in SEEN if b.get("contents")]
        self.assertTrue(any("ANSWER: রহিম" in p for p in prompts), "Sir's answer never reached the loop")

    def test_agent_bad_key_asks_for_new_key(self):
        original = config.api_key()
        q = STATE.subscribe()
        try:
            os.environ["GEMINI_API_KEY"] = "BADKEYTESTKEYTESTKEY12345"
            self.call("/api/command", {"text": "hello omni"})
            self.wait_idle()
            last = [c["text"] for c in STATE.chat][-1]
            self.assertIn("API key-টি সঠিক নয়", last)
            events = []
            end = time.time() + 2
            while time.time() < end:
                try:
                    events.append(json.loads(q.get(timeout=0.3)))
                except Exception:
                    break
            self.assertTrue(any(e.get("event") == "need_key" for e in events))
        finally:
            STATE.unsubscribe(q)
            if original:
                config.save_key(original)


if __name__ == "__main__":
    unittest.main()
