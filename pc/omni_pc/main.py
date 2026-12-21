"""OMNI PC launcher: starts the local server and opens the HUD in a full-screen desktop window."""
from __future__ import annotations

import os
import shutil
import subprocess
import sys
import time
import webbrowser

from . import config, server
from .agent import Orchestrator
from .control import PCController
from .state import STATE


def _find_app_browser() -> str | None:
    """Edge ships with Windows 10/11 and Chrome is common; both support chromeless --app windows."""
    cands: list[str] = []
    if sys.platform == "win32":
        for base in (os.environ.get("PROGRAMFILES(X86)"), os.environ.get("PROGRAMFILES"), os.environ.get("LOCALAPPDATA")):
            if base:
                cands += [
                    os.path.join(base, r"Microsoft\Edge\Application\msedge.exe"),
                    os.path.join(base, r"Google\Chrome\Application\chrome.exe"),
                ]
    elif sys.platform == "darwin":
        cands += [
            "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
            "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
        ]
    else:
        for n in ("google-chrome", "chromium", "chromium-browser", "microsoft-edge"):
            p = shutil.which(n)
            if p:
                cands.append(p)
    return next((c for c in cands if c and os.path.exists(c)), None)


def open_window(url: str) -> None:
    exe = _find_app_browser()
    if exe:
        profile = os.path.join(config.PC_DIR, ".omni_profile")
        # Launch full screen desktop window without mobile constraint
        subprocess.Popen([
            exe,
            f"--app={url}",
            "--start-maximized",
            f"--user-data-dir={profile}",
            "--no-first-run",
            "--no-default-browser-check",
            "--autoplay-policy=no-user-gesture-required",
        ])
    else:
        webbrowser.open(url)


def main() -> None:
    ctx = server.Ctx()
    ctx.controller = PCController()
    ctx.orch = Orchestrator(ctx.controller)
    STATE.has_key = bool(config.api_key())
    port = int(os.environ.get("OMNI_PORT", "0"))
    srv = server.start(ctx, port)
    # Phase 7: prepare the spoken startup brief (Task Memory reminder +
    # top news) in the background; the HUD shows it the moment it loads.
    server.ensure_startup_brief_async()
    url = f"http://127.0.0.1:{ctx.port}/?token={server.TOKEN}"
    print("=" * 60)
    print("  OMNI PC DESKTOP AGENT ONLINE — Full Screen Mode")
    print(f"  Backend Engine : {ctx.controller.be.name}")
    print(f"  Control URL    : {url}")
    print("=" * 60)
    if os.environ.get("OMNI_NO_WINDOW") != "1":
        open_window(url)
    else:
        print(url)
    try:
        while True:
            time.sleep(1)
    except KeyboardInterrupt:
        pass
    finally:
        srv.shutdown()


if __name__ == "__main__":
    main()