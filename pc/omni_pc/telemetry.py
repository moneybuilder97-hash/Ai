"""Hardware telemetry for the HUD. Uses psutil when present, stdlib fallbacks otherwise."""
from __future__ import annotations

import os
import platform
import shutil
import socket
import sys
import time

try:  # optional
    import psutil  # type: ignore
except Exception:  # pragma: no cover
    psutil = None

_last_cpu = None


def _cpu_percent() -> float:
    global _last_cpu
    if psutil:
        return float(psutil.cpu_percent(interval=None))
    if sys.platform.startswith("linux"):
        try:
            with open("/proc/stat") as f:
                parts = [float(x) for x in f.readline().split()[1:]]
            idle, total = parts[3], sum(parts)
            if _last_cpu:
                di, dt = idle - _last_cpu[0], total - _last_cpu[1]
                _last_cpu = (idle, total)
                return round(100 * (1 - di / dt), 1) if dt > 0 else 0.0
            _last_cpu = (idle, total)
        except Exception:
            pass
    if sys.platform == "win32":
        try:
            import ctypes
            from ctypes import wintypes

            class FT(ctypes.Structure):
                _fields_ = [("lo", wintypes.DWORD), ("hi", wintypes.DWORD)]

            idle, kern, user = FT(), FT(), FT()
            ctypes.windll.kernel32.GetSystemTimes(ctypes.byref(idle), ctypes.byref(kern), ctypes.byref(user))
            val = lambda f: (f.hi << 32) | f.lo
            i, t = val(idle), val(kern) + val(user)
            if _last_cpu:
                di, dt = i - _last_cpu[0], t - _last_cpu[1]
                _last_cpu = (i, t)
                return round(100 * (1 - di / dt), 1) if dt > 0 else 0.0
            _last_cpu = (i, t)
        except Exception:
            pass
    return 0.0


def _ram() -> tuple[float, float, float]:
    """returns (percent, used_gb, total_gb)"""
    if psutil:
        m = psutil.virtual_memory()
        return float(m.percent), m.used / 2**30, m.total / 2**30
    if sys.platform == "win32":
        try:
            import ctypes

            class MS(ctypes.Structure):
                _fields_ = [("l", ctypes.c_ulong), ("load", ctypes.c_ulong), ("tp", ctypes.c_ulonglong),
                            ("ap", ctypes.c_ulonglong), ("tpf", ctypes.c_ulonglong), ("apf", ctypes.c_ulonglong),
                            ("tv", ctypes.c_ulonglong), ("av", ctypes.c_ulonglong), ("ae", ctypes.c_ulonglong)]

            ms = MS()
            ms.l = ctypes.sizeof(MS)
            ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(ms))
            return float(ms.load), (ms.tp - ms.ap) / 2**30, ms.tp / 2**30
        except Exception:
            pass
    try:
        info = {}
        with open("/proc/meminfo") as f:
            for line in f:
                k, v = line.split(":", 1)
                info[k] = float(v.split()[0]) * 1024
        total, avail = info["MemTotal"], info["MemAvailable"]
        return round(100 * (1 - avail / total), 1), (total - avail) / 2**30, total / 2**30
    except Exception:
        return 0.0, 0.0, 0.0


def _battery() -> dict | None:
    if psutil and hasattr(psutil, "sensors_battery"):
        try:
            b = psutil.sensors_battery()
            if b:
                return {"percent": round(b.percent), "plugged": bool(b.power_plugged)}
        except Exception:
            pass
    if sys.platform == "win32":
        try:
            import ctypes

            class SPS(ctypes.Structure):
                _fields_ = [("ac", ctypes.c_ubyte), ("flag", ctypes.c_ubyte), ("pct", ctypes.c_ubyte),
                            ("saver", ctypes.c_ubyte), ("life", ctypes.c_ulong), ("full", ctypes.c_ulong)]

            s = SPS()
            ctypes.windll.kernel32.GetSystemPowerStatus(ctypes.byref(s))
            if s.pct != 255 and s.flag != 128:
                return {"percent": int(s.pct), "plugged": s.ac == 1}
        except Exception:
            pass
    return None


def _uptime_s() -> int:
    if psutil:
        return int(time.time() - psutil.boot_time())
    if sys.platform == "win32":
        try:
            import ctypes

            return int(ctypes.windll.kernel32.GetTickCount64() / 1000)
        except Exception:
            return 0
    try:
        with open("/proc/uptime") as f:
            return int(float(f.read().split()[0]))
    except Exception:
        return 0


def _online() -> bool:
    try:
        socket.create_connection(("8.8.8.8", 53), timeout=0.8).close()
        return True
    except Exception:
        return False


_online_cache = (0.0, False)


def read() -> dict:
    global _online_cache
    ram_pct, ram_used, ram_total = _ram()
    root = os.path.abspath(os.sep)
    try:
        du = shutil.disk_usage(root)
        disk = {"percent": round(du.used / du.total * 100, 1), "free_gb": round(du.free / 2**30, 1)}
    except Exception:
        disk = {"percent": 0, "free_gb": 0}
    if time.time() - _online_cache[0] > 15:
        _online_cache = (time.time(), _online())
    return {
        "cpu": round(_cpu_percent(), 1),
        "ram": {"percent": round(ram_pct, 1), "used_gb": round(ram_used, 1), "total_gb": round(ram_total, 1)},
        "disk": disk,
        "battery": _battery(),
        "uptime_s": _uptime_s(),
        "online": _online_cache[1],
        "host": platform.node(),
        "os": f"{platform.system()} {platform.release()}",
    }
