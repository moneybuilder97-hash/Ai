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
from unittest import mock
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer, ThreadingHTTPServer

os.environ["OMNI_DRY_RUN"] = "1"
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from omni_pc import agent, agents, config, news, research, remote as remotemod, server, task_memory  # noqa: E402
from omni_pc.agent import Orchestrator, parse_action  # noqa: E402
from omni_pc.control import PCController, is_dangerous, _bgra_to_png  # noqa: E402
from omni_pc.state import STATE  # noqa: E402

SCRIPT: list = []
SEEN: list = []
PLAN_SCRIPT: list = []  # Planner Agent responses (Phase 2); never touches SCRIPT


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
        _sys = ""
        try:
            _sys = str(((body.get("system_instruction") or {}).get("parts") or [{}])[0].get("text", ""))
        except Exception:
            _sys = ""
        if "OMNI-PLANNER" in _sys:  # Planner Agent call: answer a plan, never eat SCRIPT
            plan = PLAN_SCRIPT.pop(0) if PLAN_SCRIPT else {"steps": [{"task": "কাজটি করা", "action": "OPEN_APP"}]}
            out = json.dumps({"candidates": [{"content": {"parts": [{"text": json.dumps(plan)}]}}]}).encode()
            self.send_response(200)
            self.send_header("Content-Length", str(len(out)))
            self.end_headers()
            self.wfile.write(out)
            return
        act = SCRIPT.pop(0) if SCRIPT and ("system_instruction" in body or "inline_data" in str(body)) else {"action": "DONE", "reply": "ok"}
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
        os.environ["OMNI_SKIP_STARTUP_BRIEF"] = "1"  # tests never fetch real RSS feeds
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


class TestQuickTunnel(Base):
    """Simple outside link (Sir's rollback): Cloudflare Quick Tunnel, one tap,
    fresh random link each start — no fixed-tunnel setup, no API tokens."""

    def test_tunnel_command_is_simple_quick_even_with_old_cf_env(self):
        prev = os.environ.get("CF_TUNNEL_TOKEN")
        os.environ["CF_TUNNEL_TOKEN"] = "old-fixed-token-that-must-be-ignored"
        try:
            cmd, kind = server.REMOTE._tunnel_command("cloudflared", 8765)
            self.assertEqual(kind, "quick")
            self.assertEqual(cmd, ["cloudflared", "tunnel", "--no-autoupdate", "--url", "http://127.0.0.1:8765"])
        finally:
            if prev is None:
                os.environ.pop("CF_TUNNEL_TOKEN", None)
            else:
                os.environ["CF_TUNNEL_TOKEN"] = prev

    def test_tunnel_setup_endpoint_removed(self):
        code, r = self.call("/api/remote/tunnel-setup", {"api_token": "x", "account_id": "y"})
        self.assertEqual(code, 404, r)

    def test_quick_tunnel_start_stop_with_fake_cloudflared(self):
        tmp = tempfile.mkdtemp(prefix="omni_tunnel_")
        try:
            fake = os.path.join(tmp, "cloudflared_fake")
            with open(fake, "w", encoding="utf-8") as f:
                f.write("#!/usr/bin/env python3\n"
                        "import time\n"
                        "print('https://test-link.trycloudflare.com', flush=True)\n"
                        "time.sleep(30)\n")
            os.chmod(fake, 0o755)
            server.REMOTE._find_cloudflared = lambda: fake
            server.REMOTE.start_tunnel_async(None)
            end = time.time() + 6
            info = {}
            while time.time() < end:
                info = server.REMOTE.info()
                if info.get("tunnel_status") == "ONLINE":
                    break
                time.sleep(0.1)
            self.assertEqual(info.get("public_url"), "https://test-link.trycloudflare.com", info)
            self.assertEqual(info.get("active_url"), "https://test-link.trycloudflare.com")
            self.assertEqual(info.get("tunnel_kind"), "quick")
        finally:
            server.REMOTE.stop_tunnel()
            server.REMOTE.__dict__.pop("_find_cloudflared", None)
            shutil.rmtree(tmp, ignore_errors=True)
        self.assertEqual(server.REMOTE.info()["tunnel_status"], "OFF")
        self.assertEqual(server.REMOTE.info()["public_url"], "")

    def test_stt_endpoint_transcribes_phone_recording(self):
        # Phone mic fallback: browser records audio -> POST /api/stt -> transcript.
        SCRIPT[:] = [{"text": "হ্যালো OMNI"}]
        req = urllib.request.Request(
            self.base + "/api/stt", data=b"fake-audio-bytes",
            headers={"X-Omni-Token": server.TOKEN, "Content-Type": "audio/webm"}, method="POST")
        with urllib.request.urlopen(req, timeout=10) as resp:
            out = json.loads(resp.read().decode())
        self.assertTrue(out.get("ok"), out)
        self.assertEqual(out.get("text"), "হ্যালো OMNI")
        bodies = [b for b in SEEN if b.get("contents")]
        parts = bodies[-1]["contents"][0]["parts"]
        self.assertTrue(any("inline_data" in part for part in parts))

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



class TestPlannerDivider(Base):
    """Phase 2 multi-agent: Planner Agent plan + Task Divider worker assignment."""

    def test_infer_worker_rules(self):
        self.assertEqual(agents.infer_worker("YouTube এ সার্চ করো", "SEARCH_WEB"), "BROWSER_WORKER")
        self.assertEqual(agents.infer_worker("ফাইলটি পড়ো"), "FILE_WORKER")
        self.assertEqual(agents.infer_worker("Python কোড লিখো", "SHELL"), "CODE_WORKER")
        self.assertEqual(agents.infer_worker("রিপোর্ট সেভ করো", "SHELL"), "FILE_WORKER")
        self.assertEqual(agents.infer_worker("কথা পড়ে শোনাও"), "VOICE_WORKER")
        self.assertEqual(agents.infer_worker("অ্যাপ খোলো", "OPEN_APP"), "APP_WORKER")
        self.assertEqual(agents.infer_worker("স্ক্রিনে ক্লিক করো", "CLICK"), "APP_WORKER")

    def test_parse_plan_steps_tolerant(self):
        ok = agents.parse_plan_steps('```json\n{"steps":[{"task":"ইউটিউব খোলো","action":"OPEN_URL"}]}\n```')
        self.assertEqual(ok, [{"task": "ইউটিউব খোলো", "action": "OPEN_URL"}])
        self.assertIsNone(agents.parse_plan_steps('{"action":"CLICK","x":1}'))
        self.assertIsNone(agents.parse_plan_steps("not json at all"))
        self.assertIsNone(agents.parse_plan_steps(""))
        many = agents.parse_plan_steps(json.dumps({"steps": [{"task": f"step {i}"} for i in range(12)]}))
        self.assertEqual(len(many), 8)  # capped

    def test_fallback_blueprint_keeps_legacy_and_adds_workers(self):
        bp = agent.build_blueprint("WhatsApp খোলো, রহিমকে মেসেজ পাঠাও", "AGENT")
        legacy = [s["agent"] for s in bp["steps"]]
        self.assertEqual(legacy[0], "NEXUS_PLANNER")
        self.assertIn("GUARDIAN_CORE", legacy)
        self.assertIn("SPECTRA_VISION", legacy)
        for s in bp["steps"]:
            self.assertIn(s["worker"], agents.AGENT_IDS)
            self.assertTrue(s["worker_label"])
            self.assertEqual(s["status"], "pending")
            self.assertIn("batch", s)
        self.assertEqual(bp["source"], "fallback")

    def test_plan_blueprint_divides_to_workers(self):
        bp = agents.make_blueprint("report পড়ো আর কোড লিখো", "AGENT", [
            {"task": "google এ সার্চ করো", "action": "SEARCH_WEB"},
            {"task": "রিপোর্ট ফাইলটি পড়ো"},
            {"task": "Python কোড লিখো", "action": "SHELL"},
        ])
        workers = [s["worker"] for s in bp["steps"]]
        self.assertEqual(bp["source"], "planner")
        self.assertIn("BROWSER_WORKER", workers)
        self.assertIn("FILE_WORKER", workers)
        self.assertIn("CODE_WORKER", workers)
        search_step = [s for s in bp["steps"] if s["worker"] == "BROWSER_WORKER"][0]
        self.assertTrue(search_step["parallel_ok"])  # read-only -> safe batch

    def test_failed_step_survives_later_steps(self):
        orch = Orchestrator(self.ctx.controller)
        bp = agent.build_blueprint("youtube খোলো", "AGENT")
        orch._set_blueprint_step(bp, 0, "failed")
        orch._set_blueprint_step(bp, 1, "active")
        self.assertEqual(bp["steps"][0]["status"], "failed")  # not repainted done
        self.assertEqual(bp["steps"][1]["status"], "active")

    def test_planner_call_against_fake_gemini(self):
        PLAN_SCRIPT[:] = [{"steps": [{"task": "ইউটিউব খোলো", "action": "OPEN_URL"}, {"task": "ভিডিও চালাও", "action": "CLICK"}]}]
        try:
            steps = agent.GeminiPC().plan_goal("gopal bhar youtube te search koro")
        finally:
            PLAN_SCRIPT.clear()
        self.assertTrue(steps)
        self.assertEqual(steps[0]["action"], "OPEN_URL")

    def test_agent_mode_uses_planner_plan(self):
        PLAN_SCRIPT[:] = [{"steps": [{"task": "ইউটিউব খোলো", "action": "OPEN_URL"}, {"task": "গোপাল ভাঁড় লিখে সার্চ করো", "action": "SEARCH_WEB"}]}]
        SCRIPT[:] = [{"action": "OPEN_URL", "url": "youtube.com"}, {"action": "DONE", "reply": "হয়ে গেছে Sir"}]
        try:
            self.call("/api/command", {"text": "gopal bhar youtube te search koro", "mode": "AGENT"})
            self.wait_idle()
        finally:
            PLAN_SCRIPT.clear()
        bp = STATE.blueprint
        self.assertEqual(bp.get("source"), "planner")
        workers = [s.get("worker") for s in bp["steps"]]
        self.assertIn("BROWSER_WORKER", workers)
        self.assertTrue(any("গোপাল" in s["task"] for s in bp["steps"]))
        self.assertTrue(all(s["status"] in ("pending", "active", "running", "done", "failed") for s in bp["steps"]))
        self.assertIn("agent_activity", STATE.snapshot())

    def test_assistant_mode_skips_planner(self):
        PLAN_SCRIPT[:] = [{"steps": [{"task": "x", "action": "OPEN_APP"}]}]
        SCRIPT[:] = [{"action": "DONE", "reply": "ok"}]
        try:
            self.call("/api/command", {"text": "hello omni", "mode": "ASSISTANT"})
            self.wait_idle()
            self.assertEqual(len(PLAN_SCRIPT), 1)  # planner never called in ASSISTANT mode
        finally:
            PLAN_SCRIPT.clear()


class TestWorkers(Base):
    """Phase 3: Worker Agents — File/Code tools, worker reports, Voice Worker."""

    def test_file_helpers_roundtrip(self):
        ctl = PCController()
        with tempfile.TemporaryDirectory() as td:
            target = os.path.join(td, "sub", "note.txt")
            out = ctl.write_file(target, "hello file worker")
            self.assertIn("Wrote", out)
            back = ctl.read_file(target)
            self.assertIn("hello file worker", back)
            listing = ctl.list_dir(os.path.dirname(target))
            self.assertIn("note.txt", listing)
            self.assertTrue(ctl.read_file(os.path.join(td, "missing.txt")).startswith("FAILED"))

    def test_file_write_guardian_and_worker_mapping(self):
        self.assertIsNotNone(is_dangerous({"action": "FILE_WRITE", "path": "x.txt"}))
        self.assertIsNone(is_dangerous({"action": "FILE_READ", "path": "x.txt"}))
        self.assertIsNone(is_dangerous({"action": "FILE_LIST", "path": "."}))
        self.assertEqual(agents.infer_worker("কোড ফাইল লিখো", "FILE_WRITE"), "CODE_WORKER")
        self.assertEqual(agents.infer_worker("নোট লিখো", "FILE_WRITE"), "FILE_WORKER")
        self.assertIn("FILE_READ", agent.ALLOWED)

    def test_file_read_integration_with_worker_report(self):
        with tempfile.TemporaryDirectory() as td:
            target = os.path.join(td, "secret.txt")
            with open(target, "w", encoding="utf-8") as f:
                f.write("secret-notes-123")
            SCRIPT[:] = [{"action": "FILE_READ", "path": target}, {"action": "DONE", "reply": "পড়ে নিয়েছি Sir"}]
            self.call("/api/command", {"text": "file ta poro", "mode": "AGENT"})
            self.wait_idle()
            self.assertIn("পড়ে নিয়েছি", [c["text"] for c in STATE.chat][-1])
            self.assertTrue(any("secret-notes-123" in (s.get("report") or "") for s in STATE.blueprint["steps"]),
                            STATE.blueprint["steps"])

    def test_file_write_with_approval(self):
        with tempfile.TemporaryDirectory() as td:
            target = os.path.join(td, "made.txt")
            SCRIPT[:] = [{"action": "FILE_WRITE", "path": target, "content": "written-by-omni"}, {"action": "DONE", "reply": "লিখে দিয়েছি"}]
            self.call("/api/command", {"text": "file likho", "mode": "AGENT"})
            end = time.time() + 5
            while time.time() < end and not STATE.approvals:
                time.sleep(0.05)
            self.assertTrue(STATE.approvals, "FILE_WRITE must ask Guardian approval")
            aid = list(STATE.approvals)[0]
            self.call("/api/approve", {"id": aid, "ok": True})
            self.wait_idle()
            with open(target, encoding="utf-8") as f:
                self.assertEqual(f.read(), "written-by-omni")
            self.assertTrue(any("Wrote" in (s.get("report") or "") for s in STATE.blueprint["steps"]))

    def test_voice_worker_activity_on_reply(self):
        orch = Orchestrator(self.ctx.controller)
        orch.tts_fn = lambda text: "aid-voice-1"
        orch._finish("hello mubarak sir")
        end = time.time() + 3
        status = ""
        while time.time() < end:
            status = (STATE.agent_activity.get("VOICE_WORKER") or {}).get("status", "")
            if status == "DONE":
                break
            time.sleep(0.05)
        self.assertEqual(status, "DONE")


class _StubClient:
    """Scripted GeminiPC stand-in for direct Orchestrator._run_one tests."""

    def __init__(self, script):
        self.script = list(script)
        self.seen_history = []

    def plan_goal(self, goal, apps_summary=""):
        return None

    def decide(self, **kw):
        self.seen_history.append(list(kw.get("history") or []))
        return self.script.pop(0) if self.script else {"action": "DONE", "reply": "stub done"}


class TestCheckerMemory(Base):
    """Phase 4: Checker Agent verification/retry + Task Memory lessons."""

    def setUp(self):
        self._tmp = tempfile.mkdtemp(prefix="omni_mem_")
        self._old_mem = task_memory.MEMORY
        task_memory.MEMORY = task_memory.TaskMemory(os.path.join(self._tmp, "mem.json"))

    def tearDown(self):
        task_memory.MEMORY = self._old_mem
        shutil.rmtree(self._tmp, ignore_errors=True)

    def test_check_step_rules(self):
        self.assertEqual(agents.check_step({"action": "FILE_READ", "path": "x"}, "FAILED: nope", {})[0], False)
        self.assertEqual(agents.check_step({"action": "FILE_WRITE", "path": "x"}, "Wrote x", {}, True)[0], True)
        self.assertEqual(agents.check_step({"action": "FILE_WRITE", "path": "x"}, "Wrote x", {}, False)[0], False)
        self.assertEqual(agents.check_step({"action": "OPEN_APP", "name": "WhatsApp"}, "opened",
                                           {"windows": ["WhatsApp"], "active_window": "WhatsApp"})[0], True)
        self.assertEqual(agents.check_step({"action": "OPEN_APP", "name": "WhatsApp"}, "opened",
                                           {"windows": ["Chrome"], "active_window": "Chrome"})[0], False)
        self.assertIsNone(agents.check_step({"action": "OPEN_APP", "name": "WhatsApp"}, "opened", {"windows": []})[0])
        self.assertEqual(agents.check_step({"action": "CLICK"}, "clicked", {})[0], True)

    def test_task_memory_store(self):
        with tempfile.TemporaryDirectory() as td:
            path = os.path.join(td, "mem.json")
            mem = task_memory.TaskMemory(path)
            self.assertTrue(mem.record_task("youtube kholo", "AGENT", "done", "ok"))
            self.assertTrue(mem.record_task("file poro", "AGENT", "failed", "", "FAILED: not found"))
            self.assertEqual(mem.last_unfinished()["goal"], "file poro")
            self.assertTrue(mem.record_lesson("file poro", "FAILED: file not found", "check path first"))
            self.assertFalse(mem.record_lesson("file poro", "FAILED: file not found", "dup"))
            rel = mem.lessons_for("file poro again")
            self.assertTrue(rel and "not found" in rel[0]["error"])
            self.assertFalse(mem.lessons_for("totally unrelated cooking recipe"))
            mem.remember_entity("name", "Gopal Bhar", "cartoon name, not a number")
            self.assertEqual(mem.entity("name", "gopal bhar")["note"], "cartoon name, not a number")
            mem2 = task_memory.TaskMemory(path)  # reloads from disk
            self.assertEqual(len(mem2.recent_tasks(5)), 2)
            with open(path, "w", encoding="utf-8") as f:
                f.write("{broken")
            self.assertEqual(task_memory.TaskMemory(path).recent_tasks(5), [])  # corrupt -> empty, no crash

    def test_checker_retry_honest_stop_same_step(self):
        missing = os.path.join(self._tmp, "no-such-file.txt")
        stub = _StubClient([{"action": "FILE_READ", "path": missing}] * 3 + [{"action": "DONE", "reply": "ok"}])
        stub.say_line = lambda prompt: "থামিয়ে দিলাম Sir, কাজটা ঠিকমতো হলো না।"
        orch = Orchestrator(self.ctx.controller, client=stub)
        reply = orch._run_one("missing file ta poro", "AGENT")
        self.assertIn("থামিয়ে", reply)  # honest stop, never claims success
        self.assertTrue(any(e.get("tag") == "CHECKER" for e in STATE.logs))
        self.assertTrue(task_memory.MEMORY.lessons_for("missing file poro"))
        self.assertEqual(task_memory.MEMORY.recent_tasks(1)[0]["status"], "failed")

    def test_checker_asks_after_three_varied_failures(self):
        paths = [os.path.join(self._tmp, f"missing-{i}.txt") for i in range(3)]
        stub = _StubClient([{"action": "FILE_READ", "path": pth} for pth in paths] + [{"action": "DONE", "reply": "ok"}])
        stub.say_line = lambda prompt: "থামিয়ে দিলাম Sir, বারবার চেষ্টা করেও হলো না।"
        orch = Orchestrator(self.ctx.controller, client=stub)
        asked = []

        def _ask(q):
            asked.append(q)
            return "থামো"

        orch._ask_question = _ask
        reply = orch._run_one("missing files poro", "AGENT")
        self.assertTrue(asked, "checker must ask Sir after 3 consecutive failures")
        self.assertIn("থামিয়ে", reply)

    def test_lessons_injected_into_history(self):
        task_memory.MEMORY.record_lesson("youtube search koro", "FAILED: window not found", "wait then focus window")
        stub = _StubClient([{"action": "DONE", "reply": "stub done"}])
        orch = Orchestrator(self.ctx.controller, client=stub)
        orch._run_one("youtube search koro", "AGENT")
        self.assertTrue(stub.seen_history)
        self.assertTrue(any("MEMORY LESSONS" in h for h in stub.seen_history[0]))


class TestPhase5Ui(unittest.TestCase):
    """Phase 5: architecture view markup, cinema/SFX styles, synth sounds."""

    def _read(self, rel):
        import pathlib as _pl
        return (_pl.Path(__file__).resolve().parent.parent / "omni_pc" / "web" / rel).read_text(encoding="utf-8")

    def test_architecture_view_markup(self):
        html = self._read("index.html")
        for marker in ("archOverlay", "archStage", "archWires", "meetingSpot", "archBubble",
                       "archCloseBtn", "archListBtn", "cinemaAnimToggle", "sfxVolumeRange"):
            self.assertIn(marker, html)
        self.assertRegex(html, r"/app\.js\?v=\d+_\d+")

    def test_arch_styles_and_cinema(self):
        css = self._read("style.css")
        for marker in (".arch-node", ".meeting-spot", ".travel-dot", ".arch-bubble", "cinemaZoom", "no-cinema"):
            self.assertIn(marker, css)

    def test_sfx_synth_and_hooks(self):
        js = self._read("app.js")
        for marker in ("playStartupHumm", "playScanSweep", "playPlanBeep", "playMeetingChime",
                       "playTravelWhoosh", "playSplitClicks", "playTypeTok", "playMouseClick",
                       "playBrowserSearch", "playMemorySave", "playCheckerOk", "playCheckerFail",
                       "playFixSweep", "playNewsBoom", "playDoneMelody", "setSfxVolume",
                       "travelLight", "gatherMeeting", "archOnAgentActivity", "archOnBlueprint",
                       "__omniSpeaking", "omni_cinema_anim", "omni_sfx_volume"):
            self.assertIn(marker, js)


class TestPhase6Mode(Base):
    """Phase 6: Assistant/Agent separation + task continuity across mode switch."""

    def _read(self, rel):
        import pathlib as _pl
        return (_pl.Path(__file__).resolve().parent.parent / "omni_pc" / "web" / rel).read_text(encoding="utf-8")

    def test_mode_switch_keeps_running_task(self):
        SCRIPT[:] = [{"action": "WAIT", "seconds": 8}] * 5
        code, r = self.call("/api/command", {"text": "wait a lot", "mode": "AGENT"})
        self.assertTrue(r["ok"])
        time.sleep(0.5)
        self.assertTrue(STATE.busy)
        code, r = self.call("/api/mode", {"mode": "ASSISTANT"})
        self.assertTrue(r["ok"])
        self.assertEqual(STATE.mode, "ASSISTANT")
        self.assertTrue(STATE.busy)  # switching mode must NOT kill the running task
        self.call("/api/stop", {})
        self.wait_idle(12)

    def test_mode_separation_static(self):
        self.assertIn("9-Agent", STATE.snapshot()["modes"]["AGENT"])
        html = self._read("index.html")
        self.assertIn("archHomeSlot", html)
        css = self._read("style.css")
        for marker in ("body.mode-assistant #cardSquad", "body.mode-assistant #archOverlay",
                       "body.mode-agent #holoCircle", "body.mode-agent #archHomeSlot"):
            self.assertIn(marker, css)
        js = self._read("app.js")
        for marker in ("placeArchStage", "applyModeUi", "archVisible"):
            self.assertIn(marker, js)


class TestPhase7StartupNews(Base):
    """Phase 7: startup reminder speech + top-5 news (RSS, dedupe, settings)."""

    def _read(self, rel):
        import pathlib as _pl
        return (_pl.Path(__file__).resolve().parent.parent / "omni_pc" / "web" / rel).read_text(encoding="utf-8")

    def test_news_parser_dedupes_interleaves_and_remembers(self):
        def rss(items):
            body = "".join(
                f"<item><title>{title}</title><link>{link}</link><description>x</description></item>"
                for title, link in items)
            return f'<?xml version="1.0"?><rss version="2.0"><channel>{body}</channel></rss>'

        data = {
            "bbc": rss([("খবর A", "https://example.com/a?utm=1"),
                        ("খবর A-copy", "https://example.com/a"),
                        ("খবর B", "https://example.com/b")]),
            "prothom": rss([("খবর C", "https://example.com/c"),
                            ("খবর A again", "https://example.com/a"),
                            ("খবর D", "https://example.com/d")]),
            "aj": rss([("খবর E", "https://example.com/e"),
                       ("খবর F", "https://example.com/f")]),
        }
        feeds = [{"source": "বিবিসি বাংলা", "url": "bbc"},
                 {"source": "প্রথম আলো", "url": "prothom"},
                 {"source": "আল জাজিরা", "url": "aj"}]
        with tempfile.TemporaryDirectory() as td:
            seen_path = os.path.join(td, "seen.json")
            first = news.fetch_top_news(4, feeds=feeds, seen_path=seen_path, fetcher=lambda u: data[u])
            self.assertEqual([i["source"] for i in first],
                             ["বিবিসি বাংলা", "প্রথম আলো", "আল জাজিরা", "বিবিসি বাংলা"])
            self.assertEqual(first[0]["title"], "খবর A")  # duplicate link skipped
            second = news.fetch_top_news(5, feeds=feeds, seen_path=seen_path, fetcher=lambda u: data[u])
            first_keys = {news.news_key(i) for i in first}
            self.assertTrue(second)
            self.assertFalse(first_keys & {news.news_key(i) for i in second})  # no repeats

    def test_startup_brief_reminder_and_news_speech(self):
        fake_memory = mock.Mock()
        fake_memory.last_unfinished.return_value = {
            "goal": "youtube search করা", "status": "failed", "error": "window not found", "result": ""}
        headlines = [{"title": "প্রথম খবর", "source": "বিবিসি বাংলা", "link": "https://example.com/1"},
                     {"title": "Second headline", "source": "আল জাজিরা", "link": "https://example.com/2"}]
        with mock.patch.dict(os.environ, {"OMNI_STARTUP_BRIEF": "1", "OMNI_STARTUP_NEWS": "1"}), \
                mock.patch.object(server, "MEMORY", fake_memory), \
                mock.patch.object(server.news, "fetch_top_news", return_value=headlines), \
                mock.patch.object(server, "_bangla_news_brief",
                                  return_value={"speech_text": "প্রথম খবর — বিবিসি বাংলা থেকে।",
                                                "titles_bn": ["প্রথম খবর", "দ্বিতীয় শিরোনাম"]}):
            payload = server.build_startup_brief(include_news=True, complete=True)
        self.assertTrue(payload["enabled"])
        self.assertIn("youtube search করা", payload["reminder"])
        self.assertEqual(len(payload["news"]), 2)
        self.assertIn("প্রথম খবর", payload["speech_text"])
        self.assertIn("বিবিসি বাংলা", payload["speech_text"])
        with mock.patch.dict(os.environ, {"OMNI_STARTUP_BRIEF": "0", "OMNI_STARTUP_NEWS": "1"}), \
                mock.patch.object(server, "MEMORY", fake_memory):
            off = server.build_startup_brief(include_news=True, complete=True)
        self.assertFalse(off["enabled"])
        self.assertEqual(off["speech_text"], "")

    def test_startup_settings_endpoint_controls_brief(self):
        state = {"brief": True, "news": False}

        def fake_settings():
            return dict(state)

        def fake_save(brief=None, news=None):
            if brief is not None:
                state["brief"] = brief
            if news is not None:
                state["news"] = news
            return dict(state)

        fake_memory = mock.Mock()
        fake_memory.last_unfinished.return_value = None
        with mock.patch.dict(os.environ, {"OMNI_STARTUP_BRIEF": "1", "OMNI_STARTUP_NEWS": "0"}), \
                mock.patch.object(config, "startup_settings", side_effect=fake_settings), \
                mock.patch.object(config, "save_startup_settings", side_effect=fake_save), \
                mock.patch.object(server, "MEMORY", fake_memory), \
                mock.patch.object(server, "_STARTUP_CACHE", None):
            code, r = self.call("/api/state")
            self.assertEqual(r["startup_settings"], {"brief": True, "news": False})
            self.assertTrue(r["startup_brief"]["enabled"])
            self.assertEqual(r["startup_brief"]["news"], [])
            code, r = self.call("/api/startup-settings", {"brief": False, "news": False})
            self.assertTrue(r["ok"])
            self.assertFalse(r["settings"]["brief"])
            self.assertFalse(r["startup_brief"]["enabled"])

    def test_phase7_ui_static(self):
        html = self._read("index.html")
        for marker in ("startupBriefCard", "startupReminder", "startupNewsList",
                       "startupSpeakBtn", "startupBriefToggle", "startupNewsToggle"):
            self.assertIn(marker, html)
        self.assertRegex(html, r"/app\.js\?v=\d+_\d+")
        css = self._read("style.css")
        for marker in (".startup-card", ".startup-news"):
            self.assertIn(marker, css)
        js = self._read("app.js")
        for marker in ("renderStartupBrief", "speakStartupText", "pendingStartupSpeechText",
                       "startup_brief", "startup-settings", "syncStartupSettings"):
            self.assertIn(marker, js)


class TestPhase8BrainVoiceResearch(Base):
    """Phase 8: brain-first entities, unique speech, voice-gender lock, research."""

    def _read(self, rel):
        import pathlib as _pl
        return (_pl.Path(__file__).resolve().parent.parent / "omni_pc" / "web" / rel).read_text(encoding="utf-8")

    def test_gender_lock_helpers_and_persistence(self):
        self.assertEqual(config.voice_gender("Aoede"), "female")
        self.assertEqual(config.voice_gender("fenrir"), "male")
        self.assertEqual(config.voice_gender("Nope"), "")
        self.assertEqual(config.ensure_gender_voice("Fenrir", "female"), "Aoede")
        self.assertEqual(config.ensure_gender_voice("Kore", "female"), "Kore")
        self.assertEqual(config.ensure_gender_voice("Aoede", "male"), "Fenrir")
        self.assertEqual(config.ensure_gender_voice("Kore", "orb"), "Kore")
        self.assertEqual(config.voice_gender(config.ensure_gender_voice(None, "male")), "male")
        self.assertEqual(config.normalize_persona_gender("archer"), "male")
        self.assertEqual(config.normalize_persona_gender("junk"), "orb")
        with tempfile.TemporaryDirectory() as td:
            env_path = os.path.join(td, ".env")
            with mock.patch.object(config, "ENV_FILES", [env_path]), \
                    mock.patch.dict(os.environ, {}, clear=False):
                os.environ.pop("OMNI_PERSONA_GENDER", None)
                self.assertEqual(config.persona_gender(), "orb")
                self.assertEqual(config.save_persona_gender("female"), "female")
                self.assertEqual(config.persona_gender(), "female")  # persists in .env

    def test_persona_endpoint_locks_avatar_voice(self):
        state = {"voice": "Fenrir", "gender": "orb"}
        voice_saves: list = []

        def fake_save_persona(g):
            state["gender"] = g
            return g

        def fake_save_voice(model=None, voice=None):
            if voice:
                state["voice"] = voice
                voice_saves.append(voice)

        orb_record = {"v": ""}

        def fake_save_orb(v):
            orb_record["v"] = v
            return v

        def fake_orb_voice():
            return orb_record["v"] or state["voice"]

        with mock.patch.object(config, "tts_voice", side_effect=lambda: state["voice"]), \
                mock.patch.object(config, "save_persona_gender", side_effect=fake_save_persona), \
                mock.patch.object(config, "save_voice_settings", side_effect=fake_save_voice), \
                mock.patch.object(config, "save_orb_voice", side_effect=fake_save_orb), \
                mock.patch.object(config, "orb_voice", side_effect=fake_orb_voice), \
                mock.patch.object(config, "tts_model", return_value="gemini-3.8-flash-lite-tts"):
            code, r = self.call("/api/persona", {"gender": "aria"})
            self.assertTrue(r["ok"], r)
            self.assertEqual(r["gender"], "female")
            self.assertEqual(r["voice"], "Aoede")  # wrong gender corrected by the lock
            self.assertEqual(voice_saves, ["Aoede"])
            code, r = self.call("/api/persona", {"gender": "orb"})
            self.assertEqual(r["gender"], "orb")
            self.assertEqual(r["voice"], "Fenrir")  # back to Sir's recorded Orb (designated) voice
            self.assertEqual(voice_saves, ["Aoede", "Fenrir"])
            code, r = self.call("/api/persona", {"gender": "junk"})
            self.assertEqual(code, 400)

    def test_voice_save_sets_persona_gender(self):
        state = {"voice": "Fenrir"}
        persona_saves: list = []

        def fake_save_voice(model=None, voice=None):
            if voice:
                state["voice"] = voice

        def fake_save_persona(g):
            persona_saves.append(g)
            return g

        with mock.patch.object(config, "tts_voice", side_effect=lambda: state["voice"]), \
                mock.patch.object(config, "save_voice_settings", side_effect=fake_save_voice), \
                mock.patch.object(config, "save_persona_gender", side_effect=fake_save_persona), \
                mock.patch.object(config, "save_orb_voice", return_value="Fenrir"), \
                mock.patch.object(config, "persona_gender", return_value="orb"), \
                mock.patch.object(config, "tts_model", return_value="gemini-3.8-flash-lite-tts"):
            code, r = self.call("/api/voice", {"voice": "Kore"})
            self.assertTrue(r["ok"], r)
            self.assertEqual(r["persona_gender"], "female")
            self.assertEqual(persona_saves, ["female"])

    def test_research_keywords_parser_and_format(self):
        self.assertTrue(research.looks_like_research("আজকের সোনার দাম কত"))
        self.assertTrue(research.looks_like_research("what is the latest price?"))
        self.assertFalse(research.looks_like_research("Chrome খোলো"))
        self.assertFalse(research.looks_like_research(""))
        page = (
            '<a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fwww.example.com%2Fgold">সোনার দাম আজ</a>'
            '<a class="result__snippet">আজ ভরি প্রতি দাম বেড়েছে</a>'
            '<a rel="nofollow" href="https://other.example.org/b" class="result__a">দ্বিতীয় ফল</a>'
            '<a class="result__snippet">সারাংশ দুই</a>'
        )
        items = research.parse_duckduckgo_html(page, 5)
        self.assertEqual(items[0]["source"], "example.com")
        self.assertEqual(items[0]["link"], "https://www.example.com/gold")
        self.assertEqual(items[1]["source"], "other.example.org")
        self.assertIn("example.com", research.format_findings(items))

        def fetcher(url):
            return page if "duckduckgo" in url else "<rss></rss>"

        found = research.research("gold price today", 5, fetcher=fetcher, feeds=[])
        self.assertEqual(found[0]["title"], "সোনার দাম আজ")
        self.assertEqual(research.research("gold price today", 5, fetcher=lambda u: (_ for _ in ()).throw(OSError("down")), feeds=[]), [])

    def test_brain_injections_entities_spoken_and_research(self):
        mem = task_memory.TaskMemory(os.path.join(tempfile.mkdtemp(), "mem.json"))
        mem.remember_entity("name", "গোপাল ভাঁড়", "cartoon name")
        mem.record_spoken("হয়ে গেছে Sir।")
        findings = [{"title": "সোনার দাম বেড়েছে", "source": "example.com",
                     "link": "https://example.com/gold", "snippet": "আজ ভরি প্রতি দাম বেড়েছে", "published": ""}]
        with mock.patch.object(agent.task_memory, "MEMORY", mem), \
                mock.patch.object(agent.research, "research", return_value=findings):
            stub = _StubClient([{"action": "DONE", "reply": "সোনার দাম বলছি Sir।"}])
            orch = Orchestrator(PCController())
            orch.client = stub
            orch.tts_fn = None
            reply = orch._run_one("আজকের সোনার দাম কত", "ASSISTANT")
            hist = " ".join(stub.seen_history[0]) if stub.seen_history else ""
        self.assertEqual(reply, "সোনার দাম বলছি Sir।")
        self.assertIn("গোপাল ভাঁড়", hist)          # learned entity reaches the brain
        self.assertIn("RECENT OMNI LINES", hist)     # unique-speech context
        self.assertIn("হয়ে গেছে Sir।", hist)
        self.assertIn("RESEARCH FINDINGS", hist)     # live facts with sources
        self.assertIn("সোনার দাম বেড়েছে", hist)
        self.assertIn("example.com", hist)

    def test_unique_speech_finish_varies_and_remembers(self):
        mem = task_memory.TaskMemory(os.path.join(tempfile.mkdtemp(), "mem.json"))
        with mock.patch.object(agent.task_memory, "MEMORY", mem):
            orch = Orchestrator(PCController())
            orch.tts_fn = lambda text: "fake-audio"
            orch.client.say_line = lambda prompt: "হয়ে গেছে Sir, unique-speech-test-xyz — আবার বলছি।"
            marker = "হয়ে গেছে Sir, unique-speech-test-xyz।"
            orch._finish(marker)
            orch._finish(marker)
            time.sleep(0.3)
            texts = [c["text"] for c in STATE.snapshot()["chat"]
                     if c.get("role") == "omni" and "unique-speech-test-xyz" in str(c.get("text", ""))]
        self.assertGreaterEqual(len(texts), 2)
        self.assertNotEqual(texts[-1], texts[-2])  # same line is never looped
        self.assertEqual(mem.recent_spoken(1), [texts[-1]])  # and Omni remembers saying it

    def test_phase8_ui_static(self):
        html = self._read("index.html")
        self.assertIn("Voice-gender lock", html)
        self.assertRegex(html, r"/app\.js\?v=\d+_\d+")
        js = self._read("app.js")
        for marker in ("/api/persona", "syncAvatarToPersona", "syncAvatarToVoiceGender",
                       "personaGenderForVoice", "persona_gender"):
            self.assertIn(marker, js)


class TestPhase8FollowUp(Base):
    """User follow-up fixes: Orb return, Bangla news via Gemini, brisk +
    structured unique speech, blueprint card-flow design."""

    def _read(self, rel):
        import pathlib as _pl
        return (_pl.Path(__file__).resolve().parent.parent / "omni_pc" / "web" / rel).read_text(encoding="utf-8")

    def test_orb_voice_recorded_and_restored(self):
        state = {"voice": "Kore", "gender": "orb"}
        orb_record: dict = {}

        def fake_save_persona(g):
            state["gender"] = g
            return g

        def fake_save_voice(model=None, voice=None):
            if voice:
                state["voice"] = voice

        def fake_save_orb(v):
            orb_record["v"] = v
            return v

        def fake_orb_voice():
            return orb_record.get("v") or state["voice"]

        with mock.patch.object(config, "tts_voice", side_effect=lambda: state["voice"]), \
                mock.patch.object(config, "persona_gender", side_effect=lambda: state["gender"]), \
                mock.patch.object(config, "save_persona_gender", side_effect=fake_save_persona), \
                mock.patch.object(config, "save_voice_settings", side_effect=fake_save_voice), \
                mock.patch.object(config, "save_orb_voice", side_effect=fake_save_orb), \
                mock.patch.object(config, "orb_voice", side_effect=fake_orb_voice), \
                mock.patch.object(config, "tts_model", return_value="gemini-3.8-flash-lite-tts"):
            # Leave Orb for Male: Kore (the Orb voice) is remembered, Fenrir speaks.
            code, r = self.call("/api/persona", {"gender": "male"})
            self.assertEqual(orb_record.get("v"), "Kore")
            self.assertEqual(r["voice"], "Fenrir")
            # Come back to Orb: Kore is restored — she can always return.
            code, r = self.call("/api/persona", {"gender": "orb"})
            self.assertEqual(r["gender"], "orb")
            self.assertEqual(r["voice"], "Kore")

    def test_bangla_news_via_gemini_in_brief(self):
        items = [{"title": "Senate passes chip controls", "source": "Al Jazeera",
                  "link": "https://example.com/a", "summary": "s"}]
        fake_memory = mock.Mock()
        fake_memory.last_unfinished.return_value = None
        with mock.patch.dict(os.environ, {"OMNI_STARTUP_BRIEF": "1", "OMNI_STARTUP_NEWS": "1"}), \
                mock.patch.object(server, "MEMORY", fake_memory), \
                mock.patch.object(server.news, "fetch_top_news", return_value=[dict(x) for x in items]), \
                mock.patch.object(server, "_bangla_news_brief",
                                  return_value={"speech_text": "সিনেট চিপ নিয়ন্ত্রণ পাস করেছে Sir।",
                                                "titles_bn": ["সিনেট চিপ নিয়ন্ত্রণ পাস করেছে"]}):
            payload = server.build_startup_brief(include_news=True, complete=True)
            self.assertIn("সিনেট চিপ নিয়ন্ত্রণ পাস করেছে Sir।", payload["speech_text"])
            self.assertEqual(payload["news"][0].get("title_bn"), "সিনেট চিপ নিয়ন্ত্রণ পাস করেছে")
        with mock.patch.dict(os.environ, {"OMNI_STARTUP_BRIEF": "1", "OMNI_STARTUP_NEWS": "1"}), \
                mock.patch.object(server, "MEMORY", fake_memory), \
                mock.patch.object(server.news, "fetch_top_news", return_value=[dict(x) for x in items]), \
                mock.patch.object(server, "_bangla_news_brief", return_value=None):
            payload = server.build_startup_brief(include_news=True, complete=True)
            self.assertEqual(payload["speech_text"], "")  # brain unavailable -> silence, never canned
            self.assertEqual(payload["news"][0]["title"], "Senate passes chip controls")  # screen keeps the raw title

    def test_prompt_structure_and_length_rules(self):
        self.assertIn("STRUCTURE & CONSISTENCY RULE", agent.NEVER_REFUSE_RULE)
        self.assertIn("LANGUAGE RULE", agent.NEVER_REFUSE_RULE)
        self.assertIn("max 12-18 words", agent.SYSTEM_PROMPT)

    def test_speech_cap_and_fuzzy_vary(self):
        self.assertEqual(agent._speech_text("ছোট উত্তর Sir।"), "ছোট উত্তর Sir।")
        long_text = ("কথা " * 200).strip()
        spoken = agent._speech_text(long_text)
        self.assertLess(len(spoken), 560)
        self.assertNotIn("বিস্তারিতটা", spoken)  # no canned tail sentence any more
        self.assertTrue(spoken.endswith("।"))
        mem = task_memory.TaskMemory(os.path.join(tempfile.mkdtemp(), "mem.json"))
        mem.record_spoken("Chrome খুলে দিয়েছি Sir।")
        with mock.patch.object(agent.task_memory, "MEMORY", mem):
            orch = Orchestrator(PCController())
            orch.client.say_line = lambda prompt: "Chrome চালু করে দিয়েছি Sir।"
            self.assertEqual(orch._vary_reply("Chrome খুলেছি Sir।"), "Chrome চালু করে দিয়েছি Sir।")
            self.assertEqual(orch._vary_reply("YouTube-এ গোপাল ভাঁড় খুলেছি Sir।"),
                             "YouTube-এ গোপাল ভাঁড় খুলেছি Sir।")

    def test_followup_ui_static(self):
        html = self._read("index.html")
        self.assertRegex(html, r"/app\.js\?v=\d+_\d+")
        js = self._read("app.js")
        for marker in ("currentPersonaGender", "drawBpDiagram", "bp2-card", "bp2-wrap", "title_bn"):
            self.assertIn(marker, js)
        css = self._read("style.css")
        for marker in (".bp2-card", ".bp2-wire", ".bp2-wrap", "bp2Dash"):
            self.assertIn(marker, css)


class TestVisitClockNews(Base):
    """Returning-visit memory (minutes to a year), Jarvis clock, short Bangla
    spoken news summary with the rest as on-screen headlines."""

    def _read(self, rel):
        import pathlib as _pl
        return (_pl.Path(__file__).resolve().parent.parent / "omni_pc" / "web" / rel).read_text(encoding="utf-8")

    def test_visit_gap_formatting(self):
        now = 1767225600
        self.assertIn("২ ঘণ্টা আগে", task_memory.visit_gap_line(now - 2 * 3600, now))
        self.assertIn("৩ দিন আগে", task_memory.visit_gap_line(now - 3 * 86400, now))
        self.assertIn("১ মাস আগে", task_memory.visit_gap_line(now - 40 * 86400, now))
        self.assertIn("১ বছর", task_memory.visit_gap_line(now - 400 * 86400, now))
        self.assertIn("আবার স্বাগতম Sir।", task_memory.visit_gap_line(now - 86400, now))
        self.assertEqual(task_memory.visit_gap_line(now - 30, now), "")   # just reloaded
        self.assertEqual(task_memory.visit_gap_line(0, now), "")          # first ever visit
        self.assertEqual(task_memory.format_gap_bangla(45 * 60), "৪৫ মিনিট আগে")
        when = task_memory.format_when_bangla(now - 86400)
        self.assertIn("ডিসেম্বর", when)

    def test_touch_visit_roundtrip(self):
        path = os.path.join(tempfile.mkdtemp(), "mem.json")
        mem = task_memory.TaskMemory(path)
        self.assertEqual(mem.previous_visit(), 0)
        self.assertEqual(mem.touch_visit(), 0)
        self.assertGreater(mem.previous_visit(), 0)
        prev = int(time.time()) - 3 * 86400
        mem._data["last_seen"] = prev
        mem._save()
        mem2 = task_memory.TaskMemory(path)
        self.assertEqual(mem2.previous_visit(), prev)
        self.assertEqual(mem2.touch_visit(), prev)  # returns the OLD stamp, then stamps now

    def test_startup_brief_includes_visit_line_before_news(self):
        mem = task_memory.TaskMemory(os.path.join(tempfile.mkdtemp(), "mem.json"))
        mem._data["last_seen"] = int(time.time()) - 3 * 86400
        mem._save()
        items = [{"title": "Big story today", "source": "Al Jazeera",
                  "link": "https://example.com/a", "summary": "s"}]
        bn_mock = mock.Mock(return_value={"speech_text": "আজকের প্রধান খবর বলছি Sir।", "titles_bn": ["বড় খবর"]})
        with mock.patch.object(server, "MEMORY", mem), \
                mock.patch.object(server, "_VISIT_PREV_TS", None), \
                mock.patch.object(server.news, "fetch_top_news", return_value=[dict(x) for x in items]), \
                mock.patch.object(server, "_bangla_news_brief", bn_mock), \
                mock.patch.dict(os.environ, {"OMNI_STARTUP_BRIEF": "1", "OMNI_STARTUP_NEWS": "1"}):
            payload = server.build_startup_brief(include_news=True, complete=True)
        self.assertIn("৩ দিন আগে", payload["visit_line"])
        self.assertEqual(payload["speech_text"], "আজকের প্রধান খবর বলছি Sir।")  # brain-made opening
        self.assertIn("৩ দিন আগে", bn_mock.call_args[0][1])  # visit context fed to the brain
        self.assertEqual(payload["news"][0]["title_bn"], "বড় খবর")  # rest stays as headlines

    def test_news_prompt_short_summary_and_clock_ui(self):
        import pathlib as _pl
        server_src = _pl.Path(server.__file__).read_text(encoding="utf-8")
        self.assertIn("৩-৪ বাক্যে", server_src)   # spoken summary stays short
        self.assertIn("বাকি খবর মুখে বলবে না", server_src)
        html = self._read("index.html")
        self.assertIn("hudClock", html)
        self.assertRegex(html, r"/app\.js\?v=\d+_\d+")
        js = self._read("app.js")
        for marker in ("updateHudClock", "bnDigits", "visit_line"):
            self.assertIn(marker, js)
        css = self._read("style.css")
        self.assertIn(".hud-clock-bar", css)


class TestSpeechSpeedBlueprint(Base):
    """Speed/human speech (no mid-sentence cuts) + blueprint circuit diagram
    + plan-requests actually building the diagram."""

    def _read(self, rel):
        import pathlib as _pl
        return (_pl.Path(__file__).resolve().parent.parent / "omni_pc" / "web" / rel).read_text(encoding="utf-8")

    def test_tts_fast_human_style_and_sentence_cap(self):
        seen: list = []

        def fake_rest(text, model, voice, style, key, base):
            seen.append((text, style))
            return (b"RIFFfake", "audio/wav")

        with mock.patch.object(server, "_synthesize_via_rest_tts", side_effect=fake_rest):
            server.synthesize_gemini_tts("কথা। " * 900)
        self.assertTrue(seen)
        text, style = seen[0]
        self.assertLessEqual(len(text), 4001)
        self.assertTrue(text.endswith("।"))  # never cut mid-sentence
        self.assertIn("170 words per minute", style)
        self.assertIn("human", style)
        self.assertIn("no robotic", style)

    def test_plan_request_builds_completed_diagram(self):
        self.assertTrue(agent.looks_like_plan_request("তুমি একটা প্ল্যান তৈরি করো"))
        self.assertTrue(agent.looks_like_plan_request("একটা নকশা বানাও"))
        self.assertFalse(agent.looks_like_plan_request("Chrome খোলো"))
        stub = _StubClient([])
        stub.say_line = lambda prompt: "নকশা তৈরি Sir, কার্ডগুলোতে ধাপগুলো দেখুন।"
        stub.plan_goal = lambda goal, apps_summary="": [
            {"task": "Chrome খোলো", "action": "OPEN_APP"},
            {"task": "ভিডিও সার্চ করো", "action": "SEARCH_WEB"},
        ]
        orch = Orchestrator(PCController())
        orch.client = stub
        orch.tts_fn = None
        reply = orch._run_one("একটা প্ল্যান তৈরি করো", "AGENT")
        self.assertEqual(reply, "নকশা তৈরি Sir, কার্ডগুলোতে ধাপগুলো দেখুন।")  # brain-phrased, not canned
        self.assertEqual(stub.seen_history, [])  # plan delivered without acting steps
        bp = STATE.snapshot()["blueprint"]
        self.assertTrue(bp.get("plan_only"))
        self.assertTrue(bp["steps"])
        self.assertTrue(all(s["status"] == "done" for s in bp["steps"]))

    def test_diagram_and_fast_playback_static(self):
        js = self._read("app.js")
        for marker in ("playSpeechBytes", "playbackRate = 1.25", "preservesPitch",
                       "drawBpDiagram", "bp2-input", "bp2-orch", "bp2-final", "bp2-wrap",
                       "flashBlueprintPanel", "USER TASK INPUT", "FINAL OUTPUT",
                       "speechQueue", "enqueueSpeech", "Task Delegation", "loopback"):
            self.assertIn(marker, js)
        self.assertNotIn("__bpAutoOpenedFor", js)  # no floating window auto-open any more
        self.assertNotIn("blueprintOverlay", js)
        css = self._read("style.css")
        for marker in ("#blueprintPanel", ".bp2-card", ".bp2-wrap", ".bp2-pill", ".bp2-wire-label"):
            self.assertIn(marker, css)
        html = self._read("index.html")
        self.assertRegex(html, r"/app\.js\?v=\d+_\d+")
        # Sir's rule: the diagram lives inline in a side panel of the same
        # interface — no separate floating blueprint window any more.
        self.assertIn('id="blueprintPanel"', html)
        self.assertIn('id="bp2Scroll"', html)
        self.assertNotIn('id="blueprintOverlay"', html)


class TestStartupFastBangla(Base):
    """Startup follow-up: headlines appear the moment RSS lands (parallel
    fetch + early publish), Bangla titles reliably come back from Gemini
    (token room + retry), and the brief speech can start on app open."""

    def test_bangla_brief_retries_with_token_room(self):
        calls: list = []

        def fake_post(base, path, body, headers, timeout=0):
            calls.append((path, body))
            if len(calls) == 1:
                return 500, '{"error": {"message": "boom"}}'
            payload = {"candidates": [{"content": {"parts": [
                {"text": json.dumps({"speech_text": "আজকের খবর বলছি Sir।",
                                     "titles_bn": ["বাংলা শিরোনাম"]}, ensure_ascii=False)}]}}]}
            return 200, json.dumps(payload)

        with mock.patch.object(server, "_post_json_keepalive", fake_post), \
                mock.patch.object(server.config, "api_key", return_value="KEY"), \
                mock.patch.object(server.config, "model_name", return_value="model-a"):
            out = server._bangla_news_brief(
                [{"title": "English title", "source": "BBC", "summary": "s"}], "এখন সকাল সময়।")
        self.assertEqual(len(calls), 2)  # retried after the 500, then succeeded
        self.assertIn("model-a", calls[0][0])
        body0 = calls[0][1]
        # EXACTLY like the working brain (agent.decide): system instruction,
        # JSON mime, MINIMAL thinking — the missing pieces that made the
        # news call fail silently on Sir's PC before.
        self.assertIn("system_instruction", body0)
        gen = body0["generationConfig"]
        self.assertEqual(gen.get("responseMimeType"), "application/json")
        self.assertEqual(gen.get("thinkingConfig"), {"thinkingLevel": "MINIMAL"})
        self.assertGreaterEqual(gen["maxOutputTokens"], 2000)  # no truncated JSON
        self.assertIn("সকাল", body0["contents"][0]["parts"][0]["text"])  # context reaches the brain
        self.assertEqual(out["titles_bn"], ["বাংলা শিরোনাম"])
        self.assertIn("খবর", out["speech_text"])

    def test_bangla_brief_plain_and_titles_layers(self):
        # JSON layers answer garbage -> plain spoken-text layer + titles-only
        # layer must still produce the spoken brief and Bangla titles.
        def fake_post(base, path, body, headers, timeout=0):
            gen = body.get("generationConfig", {})
            prompt = body["contents"][0]["parts"][0]["text"]
            text = prompt
            if gen.get("responseMimeType") == "application/json" and "speech_text" in prompt:
                payload = {"candidates": [{"content": {"parts": [{"text": "এটা JSON নয়"}]}}]}
            elif gen.get("responseMimeType") == "application/json":
                payload = {"candidates": [{"content": {"parts": [
                    {"text": json.dumps({"titles_bn": ["শুধু শিরোনাম বাংলা"]}, ensure_ascii=False)}]}}]}
            else:
                payload = {"candidates": [{"content": {"parts": [
                    {"text": "শুভ দুপুর Sir। আজকের খবর বলছি, শেষে আপনার কথা শুনব।"}]}}]}
            return 200, json.dumps(payload)

        with mock.patch.object(server, "_post_json_keepalive", fake_post), \
                mock.patch.object(server.config, "api_key", return_value="KEY"), \
                mock.patch.object(server.config, "model_name", return_value="model-a"):
            out = server._bangla_news_brief(
                [{"title": "English title", "source": "BBC", "summary": "s"}], "এখন দুপুর সময়।")
        self.assertIsNotNone(out)
        self.assertIn("শুভ দুপুর", out["speech_text"])  # plain-text layer spoke
        self.assertEqual(out["titles_bn"], ["শুধু শিরোনাম বাংলা"])  # titles layer filled

    def test_grounded_news_when_rss_empty(self):
        # No RSS items -> the brain fetches today's headlines itself
        # (grounded search), already in Bangla, and build_startup_brief
        # puts them on screen with their sources.
        def fake_post(base, path, body, headers, timeout=0):
            self.assertIn("tools", body)  # google_search grounding requested
            payload = {"candidates": [{"content": {"parts": [
                {"text": json.dumps(
                    {"speech_text": "শুভ দুপুর Sir, ইন্টারনেটের খবর বলছি।",
                     "headlines": [{"title_bn": "আজকের বড় খবর", "source": "বিবিসি"},
                                   {"title_bn": "দ্বিতীয় খবর", "source": "প্রথম আলো"}]},
                    ensure_ascii=False)}]}}]}
            return 200, json.dumps(payload)

        with mock.patch.object(server, "_post_json_keepalive", fake_post), \
                mock.patch.object(server.config, "api_key", return_value="KEY"), \
                mock.patch.object(server.config, "model_name", return_value="model-a"):
            out = server._bangla_news_brief([], "এখন দুপুর সময়।")
        self.assertEqual(out["titles_bn"], ["আজকের বড় খবর", "দ্বিতীয় খবর"])
        self.assertEqual(out["sources"], ["বিবিসি", "প্রথম আলো"])
        fm = mock.Mock()
        fm.last_unfinished.return_value = None
        fm.recent_tasks.return_value = []
        with mock.patch.object(server.config, "startup_settings", return_value={"brief": True, "news": True}), \
                mock.patch.object(server, "MEMORY", fm), \
                mock.patch.object(server, "_startup_visit_line", return_value=""), \
                mock.patch.object(server.news, "fetch_top_news", return_value=[]), \
                mock.patch.object(server, "_bangla_news_brief", return_value=out):
            payload = server.build_startup_brief(include_news=True, complete=True)
        self.assertEqual([n["title_bn"] for n in payload["news"]], ["আজকের বড় খবর", "দ্বিতীয় খবর"])
        self.assertEqual(payload["news"][0]["title"], "আজকের বড় খবর")  # screen title itself Bangla
        self.assertEqual(payload["news"][0]["source"], "বিবিসি")
        self.assertIn("ইন্টারনেটের খবর", payload["speech_text"])

    def test_brief_context_has_last_visit_and_topics(self):
        mem = task_memory.TaskMemory(os.path.join(tempfile.mkdtemp(), "mem.json"))
        mem._data["last_seen"] = int(time.time()) - 3 * 86400
        mem.record_task("YouTube-এ গোপাল ভাঁড় দেখো", "AGENT", "failed", "", "window not found")
        mem.record_task("Chrome-এ সোনার দাম দেখো", "ASSISTANT", "done", "সোনার দাম দেখানো হয়েছে")
        mem._save()
        bn = mock.Mock(return_value={"speech_text": "ব্রেইনের ব্রিফিং।", "titles_bn": []})
        with mock.patch.object(server, "MEMORY", mem), \
                mock.patch.object(server, "_VISIT_PREV_TS", None), \
                mock.patch.object(server.news, "fetch_top_news", return_value=[]), \
                mock.patch.object(server, "_bangla_news_brief", bn), \
                mock.patch.dict(os.environ, {"OMNI_STARTUP_BRIEF": "1", "OMNI_STARTUP_NEWS": "1"}):
            payload = server.build_startup_brief(include_news=True, complete=True)
        self.assertEqual(payload["speech_text"], "ব্রেইনের ব্রিফিং।")
        ctx = bn.call_args[0][1]
        self.assertIn("৩ দিন আগে", ctx)       # when he last came
        self.assertIn("গোপাল ভাঁড়", ctx)       # unfinished topic
        self.assertIn("সোনার দাম", ctx)         # what he said last time
        self.assertEqual(bn.call_args[0][0], [])  # brain opening even with no news items

    def test_build_brief_publishes_headlines_early(self):
        fast: list = []
        items = [{"title": "Markets rally today", "source": "বিবিসি বাংলা",
                  "link": "http://x/1", "published": "", "summary": "stocks up"}]
        with mock.patch.object(server.news, "fetch_top_news", return_value=list(items)), \
                mock.patch.object(server, "_bangla_news_brief",
                                  return_value={"speech_text": "বাজারে উত্থান হয়েছে।",
                                                "titles_bn": ["বাজারে উত্থান"]}), \
                mock.patch.object(server.config, "startup_settings",
                                  return_value={"brief": True, "news": True}), \
                mock.patch.object(server, "_startup_reminder", return_value=""), \
                mock.patch.object(server, "_startup_visit_line", return_value=""):
            final = server.build_startup_brief(include_news=True, complete=True,
                                               on_items=fast.append)
        self.assertEqual(len(fast), 1)  # headlines went out before Gemini answered
        self.assertFalse(fast[0]["complete"])
        self.assertEqual(fast[0]["news"][0]["title"], "Markets rally today")
        self.assertEqual(final["news"][0].get("title_bn"), "বাজারে উত্থান")
        self.assertTrue(final["complete"])
        self.assertIn("উত্থান", final["speech_text"])

    def test_news_fetch_is_parallel(self):
        def fake(url):
            time.sleep(0.5)  # every feed slow: sequential would take >= 1.0s
            n = "1" if url.endswith("1") else "2"
            return (f"<rss><channel>"
                    f"<item><title>খবর {n} ক</title><link>http://x/{n}a</link></item>"
                    f"<item><title>খবর {n} খ</title><link>http://x/{n}b</link></item>"
                    f"</channel></rss>")

        t0 = time.time()
        out = news.fetch_top_news(
            4, feeds=[{"source": "a", "url": "http://f/1"}, {"source": "b", "url": "http://f/2"}],
            seen_path=False, fetcher=fake)
        self.assertLess(time.time() - t0, 0.85)
        self.assertEqual([i["title"] for i in out],
                         ["খবর 1 ক", "খবর 2 ক", "খবর 1 খ", "খবর 2 খ"])  # interleaved, feed order kept

    def test_startup_speech_flush_static(self):
        import pathlib as _pl
        js = (_pl.Path(__file__).resolve().parent.parent / "omni_pc" / "web" / "app.js").read_text(encoding="utf-8")
        self.assertIn("unlockAudioEngine();", js)  # queueStartupSpeech tries sound immediately
        self.assertIn("pendingStartupSpeechText) unlockAudioEngine()", js)  # flushed when idle again
        self.assertIn("audioUnlockBanner.hidden = false", js)  # tap hint while waiting
        self.assertIn("speakBriefOnce", js)  # START AI: brief first, then listen
        self.assertIn("speakStartupText(brief.speech_text, beginListening)", js)
        self.assertNotIn("if (speak) queueStartupSpeech(speech)", js)  # auto-speak on open, no START AI needed
        self.assertIn("শেষ হলে শুনবে", js)  # START AI never cuts the auto-spoken brief


class TestStepAnnounce(Base):
    """Real-time voice (Sir: ধাপ শেষ হলেই মুখে বলবে, সমস্যা হলেও বলবে):
    step announcements are brain-phrased and spoken one-by-one through the
    announcer queue; Assistant mode keeps only the direct answer."""

    def _wait_spoken(self, seen, n, timeout=6):
        end = time.time() + timeout
        while time.time() < end and len(seen) < n:
            time.sleep(0.05)
        return seen

    def test_officer_names_convey_expertise(self):
        names = {a["name"] for a in agents.AGENTS}
        for expected in ("Browser Officer", "File Officer", "Code Officer",
                         "App Officer", "Voice Officer"):
            self.assertIn(expected, names)

    def test_plan_and_each_step_spoken_in_agent_mode(self):
        stub = _StubClient([
            {"action": "WAIT", "seconds": 0},
            {"action": "WAIT", "seconds": 0},
            {"action": "DONE", "reply": "সব শেষ Sir।"},
        ])
        stub.plan_goal = lambda goal, apps_summary="": [
            {"task": "একটু অপেক্ষা করো", "action": "WAIT"},
            {"task": "আবার অপেক্ষা করো", "action": "WAIT"},
        ]
        stub.say_line = lambda prompt: "ধাপ শেষ Sir।"
        orch = Orchestrator(self.ctx.controller, client=stub)
        seen: list = []
        orch.tts_fn = lambda text, style=None: (seen.append(text), "AUD")[1]
        mem = task_memory.TaskMemory(os.path.join(tempfile.mkdtemp(), "mem.json"))
        with mock.patch.object(agent.task_memory, "MEMORY", mem):
            reply = orch._run_one("অপেক্ষা করো দুবার", "AGENT")
        self.assertEqual(reply, "সব শেষ Sir।")
        self._wait_spoken(seen, 4)
        # plan-ready line + one announcement per finished step + final reply
        self.assertEqual(seen.count("ধাপ শেষ Sir।"), 3)
        self.assertEqual(seen[-1], "সব শেষ Sir।")

    def test_checker_problem_spoken_immediately(self):
        missing = os.path.join(tempfile.mkdtemp(), "nope-announce.txt")
        stub = _StubClient([{"action": "FILE_READ", "path": missing}] * 3)
        stub.plan_goal = lambda goal, apps_summary="": [
            {"task": "ফাইল পড়ো", "action": "FILE_READ"}]
        stub.say_line = lambda prompt: "সমস্যা হয়েছে Sir, ঠিক করে আবার চেষ্টা করছি।"
        orch = Orchestrator(self.ctx.controller, client=stub)
        orch._ask_question = lambda q: "না"
        seen: list = []
        orch.tts_fn = lambda text, style=None: (seen.append(text), "AUD")[1]
        orch._run_one("ফাইলটা পড়ো", "AGENT")
        self._wait_spoken(seen, 2)
        self.assertTrue(any("সমস্যা" in s for s in seen), seen)

    def test_assistant_mode_speaks_only_the_answer(self):
        stub = _StubClient([{"action": "DONE", "reply": "সরাসরি উত্তর Sir।"}])
        stub.say_line = lambda prompt: "ধাপ শেষ Sir।"
        orch = Orchestrator(self.ctx.controller, client=stub)
        seen: list = []
        orch.tts_fn = lambda text, style=None: (seen.append(text), "AUD")[1]
        orch._run_one("কেমন আছো?", "ASSISTANT")
        time.sleep(0.6)
        self.assertEqual(seen, ["সরাসরি উত্তর Sir।"])

    def test_announce_fallback_is_factual_readout(self):
        # No brain line available (stub has no say_line): the announcement
        # falls back to the step's factual report/task text — never canned.
        stub = _StubClient([
            {"action": "WAIT", "seconds": 0},
            {"action": "DONE", "reply": "শেষ Sir।"},
        ])
        stub.plan_goal = lambda goal, apps_summary="": [
            {"task": "একটু অপেক্ষা করো", "action": "WAIT"}]
        orch = Orchestrator(self.ctx.controller, client=stub)
        seen: list = []
        orch.tts_fn = lambda text, style=None: (seen.append(text), "AUD")[1]
        mem = task_memory.TaskMemory(os.path.join(tempfile.mkdtemp(), "mem.json"))
        with mock.patch.object(agent.task_memory, "MEMORY", mem):
            orch._run_one("একটু অপেক্ষা করো", "AGENT")
        self._wait_spoken(seen, 3)
        self.assertTrue(any(("WAIT" in s or "Waited" in s or "অপেক্ষা" in s) for s in seen), seen)
        self.assertNotIn("ধাপ শেষ Sir।", seen)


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

    def test_no_canned_ack_speech(self):
        # Sir's rule: no hard-coded filler words in the code. Asking
        # "কেমন আছো?" must get the real answer spoken — never a canned
        # "এখনই করছি" claim — and no canned ack round-trip may delay speech.
        import pathlib as _pl
        base = _pl.Path(__file__).resolve().parent.parent / "omni_pc"
        agent_src = (base / "agent.py").read_text(encoding="utf-8")
        self.assertNotIn("_ack_start", agent_src)
        self.assertNotIn("এখনই করছি", agent_src)
        self.assertNotIn("_ack_text", agent_src)
        self.assertNotIn("বিস্তারিতটা লিখে দিয়েছি", agent_src)
        self.assertNotIn("আর কিছু লাগলে বলুন", agent_src)
        self.assertNotIn("থামিয়ে দিয়েছি", agent_src)
        self.assertNotIn("সাবধান!", agent_src)
        js = (base / "web" / "app.js").read_text(encoding="utf-8")
        self.assertNotIn("ACK_LINES", js)
        self.assertNotIn("pickAckLine", js)
        orch = Orchestrator(self.ctx.controller)
        self.assertFalse(hasattr(orch, "_ack_start"))
        self.assertFalse(hasattr(orch, "_ack_text"))
        import pathlib as _pl2
        server_src = (_pl2.Path(__file__).resolve().parent.parent / "omni_pc" / "server.py").read_text(encoding="utf-8")
        self.assertNotIn("Omni হাজির", server_src)
        self.assertNotIn("নতুন খবর পাইনি", server_src)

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
        self.assertIn("একবারই", [c["text"] for c in STATE.chat][-1])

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
        self.assertFalse(any(c.get("role") == "omni" and "STOPTEST" in str(c.get("text", "")) for c in STATE.chat),
                         "stopped goal stays silent — no canned line, no stale reply")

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

    def test_stop_ai_is_synchronous_and_exception_proof(self):
        # Sir's rule: START AI -> STOP AI click turns EVERYTHING off instantly,
        # every time. Stop must run before any await, before the fallback
        # branch, with an anti-bounce guard so a second click can't flip it
        # back ON, and a pointerdown fast-stop so it dies on finger-down.
        import pathlib
        web = pathlib.Path(__file__).resolve().parent.parent / "omni_pc" / "web"
        app_js = (web / "app.js").read_text(encoding="utf-8")
        stop_fn = app_js[app_js.index("function stopContinuousVoiceNow()"):]
        stop_fn = stop_fn[:stop_fn.index("\n  async function toggleContinuousVoice")]
        self.assertNotIn("await ", stop_fn)                         # nothing awaited before stop
        self.assertIn("continuousMicMode = false", stop_fn)         # state off first
        self.assertLess(stop_fn.index("recognition.abort()"),       # mic killed...
                        stop_fn.index("playMicSleep"))              # ...sound only at the end
        self.assertIn('startAiLabel.textContent = "START AI"', stop_fn)  # label set directly
        self.assertIn("/api/stop", stop_fn)                         # server task stopped too
        toggle = app_js[app_js.index("async function toggleContinuousVoice()"):]
        toggle = toggle[:toggle.index("if (mic) mic.addEventListener")]
        self.assertLess(toggle.index("if (continuousMicMode)"),     # STOP checked...
                        toggle.index("if (!recognition)"))          # ...before fallback branch
        self.assertIn("Date.now() < stopGuardUntil", toggle)        # anti-bounce guard
        self.assertIn('addEventListener("pointerdown"', app_js)     # finger-down fast stop
        self.assertIn('if (!continuousMicMode) return', app_js)     # late recognition results discarded
        # Fresh-asset version: a bumped ?v= forces browsers to fetch the new JS
        # instead of running code cached in an already-open tab.
        html = (web / "index.html").read_text(encoding="utf-8")
        self.assertRegex(html, r"/app\.js\?v=\d+_\d+")  # bumped version forces fresh JS
        self.assertNotIn("?v=20261221_6", html)  # ancient cached version must not return

    def test_app_js_never_cached_even_with_version_query(self):
        with urllib.request.urlopen(self.base + "/app.js?v=cachetest123") as resp:
            self.assertIn("no-store", resp.headers.get("Cache-Control", ""))

    def test_agent_bad_key_asks_for_new_key(self):
        original = config.api_key()
        q = STATE.subscribe()
        try:
            os.environ["GEMINI_API_KEY"] = "BADKEYTESTKEYTESTKEY12345"
            self.call("/api/command", {"text": "hello omni"})
            self.wait_idle()
            last = [c["text"] for c in STATE.chat][-1]
            self.assertIn("API key সঠিক নয়", last)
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
