"""Installed-app discovery so the agent can open apps by plain name (no configuration needed)."""
from __future__ import annotations

import difflib
import glob
import os
import re
import sys
import time

_cache: dict = {"t": 0.0, "apps": {}}

WIN_BUILTINS = {
    "notepad": "notepad.exe", "calculator": "calc.exe", "calc": "calc.exe", "paint": "mspaint.exe",
    "cmd": "cmd.exe", "command prompt": "cmd.exe", "powershell": "powershell.exe",
    "file explorer": "explorer.exe", "explorer": "explorer.exe", "task manager": "taskmgr.exe",
    "settings": "ms-settings:", "control panel": "control.exe", "snipping tool": "snippingtool.exe",
    "wordpad": "write.exe", "registry editor": "regedit.exe",
}


def _norm(s: str) -> str:
    return re.sub(r"[^a-z0-9 ]+", "", s.lower()).strip()


def _scan() -> dict:
    apps: dict[str, str] = {}
    if sys.platform == "win32":
        roots = [
            os.path.join(os.environ.get("ProgramData", r"C:\ProgramData"), r"Microsoft\Windows\Start Menu\Programs"),
            os.path.join(os.environ.get("APPDATA", ""), r"Microsoft\Windows\Start Menu\Programs"),
        ]
        for root in roots:
            for path in glob.glob(os.path.join(root, "**", "*.lnk"), recursive=True):
                name = os.path.splitext(os.path.basename(path))[0]
                if re.search(r"uninstall|readme|help|license", name, re.I):
                    continue
                apps.setdefault(name, path)
        for k, v in WIN_BUILTINS.items():
            apps.setdefault(k.title(), v)
    elif sys.platform == "darwin":
        for d in ("/Applications", "/System/Applications", os.path.expanduser("~/Applications")):
            for path in glob.glob(os.path.join(d, "*.app")):
                apps.setdefault(os.path.splitext(os.path.basename(path))[0], path)
    else:
        dirs = ["/usr/share/applications", os.path.expanduser("~/.local/share/applications")]
        for d in dirs:
            for path in glob.glob(os.path.join(d, "*.desktop")):
                try:
                    with open(path, encoding="utf-8", errors="ignore") as f:
                        txt = f.read()
                    m = re.search(r"^Name=(.+)$", txt, re.M)
                    nd = re.search(r"^NoDisplay=true", txt, re.M)
                    if m and not nd:
                        apps.setdefault(m.group(1).strip(), path)
                except Exception:
                    pass
    return apps


def installed_apps(max_age: float = 300.0) -> dict:
    if time.time() - _cache["t"] > max_age or not _cache["apps"]:
        _cache["apps"] = _scan()
        _cache["t"] = time.time()
    return _cache["apps"]


def summary(limit: int = 160) -> str:
    names = sorted(installed_apps().keys(), key=str.lower)[:limit]
    return "Installed apps: " + ", ".join(names) if names else "Installed apps: (unknown)"


def resolve(query: str) -> tuple[str, str] | None:
    """Return (display_name, launch_target) for the best match, or None."""
    apps = installed_apps()
    q = _norm(query)
    if not q:
        return None
    norm_map = {_norm(n): n for n in apps}
    if q in norm_map:
        n = norm_map[q]
        return n, apps[n]
    contains = [n for k, n in norm_map.items() if q in k or k in q]
    if contains:
        n = min(contains, key=len)
        return n, apps[n]
    close = difflib.get_close_matches(q, list(norm_map.keys()), n=1, cutoff=0.6)
    if close:
        n = norm_map[close[0]]
        return n, apps[n]
    return None
