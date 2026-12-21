"""PC control layer: fast screen capture, mouse/keyboard/window control,
Guardian safety checks, and native Windows Always-On-Top floating widget mode."""
from __future__ import annotations

import base64
import os
import re
import shutil
import struct
import subprocess
import sys
import time
import webbrowser
import zlib

from . import apps as appmod

DANGEROUS_SYSTEM = {"SHUTDOWN", "RESTART", "SLEEP"}
DANGEROUS_SHELL_TOKENS = {
    "del", "erase", "rmdir", "rd", "remove-item", "rm", "unlink", "format",
    "diskpart", "move", "move-item", "mv", "rename", "ren", "rename-item",
    "set-content", "add-content", "out-file", "clear-content", "truncate",
    "sed", "reg", "shutdown", "restart-computer", "stop-computer", "cipher",
}
DANGEROUS_SHELL_PATTERNS = (
    r"(^|\s)>>?(\s|$)",
    r"\bwrite\b",
    r"\boverwrite\b",
    r"\brewrite\b",
    r"\breplace\b",
    r"\breg\s+(delete|add)\b",
    r"\bopen\s*\([^)]*['\"][wax+]",
)
FILE_WINDOW_RE = re.compile(
    r"[\w\-. ()\[\]]+\.(txt|docx?|xlsx?|pptx?|pdf|rtf|odt|md|csv|json|xml|ya?ml|ini|cfg|py|js|ts|jsx|tsx|html?|css|java|kt|c|cpp|h|cs|php|sql|sh|bat|ps1)\b",
    re.I,
)
SAVE_OR_CUT_KEYS = {"ctrl+s", "ctrl+shift+s", "ctrl+x", "f2"}
NO_WINDOW = 0x08000000 if sys.platform == "win32" else 0


def _png(rgb_rows: bytes, w: int, h: int) -> bytes:
    def chunk(tag: bytes, data: bytes) -> bytes:
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rgb_rows, 1)) + chunk(b"IEND", b""))


def _bgra_to_png(buf, w: int, h: int, max_w: int) -> bytes:
    k = max(1, -(-w // max_w))
    ow, oh = w // k, h // k
    mv = memoryview(buf)
    row_stride = w * 4
    step_x = k * 4
    raw = bytearray()
    for y in range(0, oh * k, k):
        row_start = y * row_stride
        row = mv[row_start:row_start + row_stride]
        line = bytearray(ow * 3)
        line[0::3] = row[2::step_x][:ow]
        line[1::3] = row[1::step_x][:ow]
        line[2::3] = row[0::step_x][:ow]
        raw.append(0)
        raw += line
    return _png(bytes(raw), ow, oh)


# --------------------------------------------------------------------------
class Backend:
    name = "base"

    def screen_size(self) -> tuple[int, int]: return (1920, 1080)
    def screenshot_png(self, max_w: int = 800) -> bytes | None: return None
    def windows(self) -> list[str]: return []
    def active_window(self) -> str: return ""
    def click(self, x: int, y: int, button: str = "left", double: bool = False) -> str: raise NotImplementedError
    def type_text(self, text: str) -> str: raise NotImplementedError
    def key(self, combo: str) -> str: raise NotImplementedError
    def scroll(self, direction: str, amount: int = 5) -> str: raise NotImplementedError
    def focus_window(self, title: str) -> str: raise NotImplementedError
    def lock(self) -> str: raise NotImplementedError
    def media(self, what: str) -> str: raise NotImplementedError
    def brightness(self, delta: int) -> str: return "Brightness control is not available on this PC."
    def power(self, what: str) -> str: raise NotImplementedError

    # Native floating window hooks (implemented on Windows)
    def set_floating(self, enabled: bool, width: int = 350, height: int = 470) -> bool: return False
    def set_topmost(self, enabled: bool) -> bool: return False
    def move_omni_window(self, x: int, y: int) -> bool: return False
    def get_omni_window_pos(self) -> tuple[int, int] | None: return None

    def open_target(self, target: str) -> None:
        if sys.platform == "win32":
            os.startfile(target)  # type: ignore[attr-defined]
        elif sys.platform == "darwin":
            subprocess.Popen(["open", target])
        else:
            if target.endswith(".desktop") and shutil.which("gtk-launch"):
                subprocess.Popen(["gtk-launch", os.path.basename(target)])
            else:
                subprocess.Popen(["xdg-open", target])


# --------------------------------------------------------------------------
class WindowsBackend(Backend):
    name = "windows"

    VK = {
        "ctrl": 0x11, "control": 0x11, "shift": 0x10, "alt": 0x12, "win": 0x5B, "windows": 0x5B, "cmd": 0x5B,
        "enter": 0x0D, "return": 0x0D, "tab": 0x09, "esc": 0x1B, "escape": 0x1B, "space": 0x20,
        "backspace": 0x08, "delete": 0x2E, "del": 0x2E, "insert": 0x2D, "home": 0x24, "end": 0x23,
        "pageup": 0x21, "pagedown": 0x22, "left": 0x25, "up": 0x26, "right": 0x27, "down": 0x28,
        "printscreen": 0x2C, "capslock": 0x14,
        "volumemute": 0xAD, "volumedown": 0xAE, "volumeup": 0xAF,
        "nexttrack": 0xB0, "prevtrack": 0xB1, "playpause": 0xB3,
    }
    EXTENDED = {0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x2D, 0x2E, 0x5B, 0xAD, 0xAE, 0xAF, 0xB0, 0xB1, 0xB3}

    def __init__(self) -> None:
        import ctypes
        from ctypes import wintypes

        self.ct = ctypes
        self.wt = wintypes
        self.u32 = ctypes.windll.user32
        self.g32 = ctypes.windll.gdi32
        self.k32 = ctypes.windll.kernel32
        try:
            ctypes.windll.shcore.SetProcessDpiAwareness(2)
        except Exception:
            try:
                self.u32.SetProcessDPIAware()
            except Exception:
                pass
        H = ctypes.c_void_p
        self.u32.GetDC.restype = H
        self.u32.GetDC.argtypes = [H]
        self.u32.ReleaseDC.argtypes = [H, H]
        self.g32.CreateCompatibleDC.restype = H
        self.g32.CreateCompatibleDC.argtypes = [H]
        self.g32.CreateCompatibleBitmap.restype = H
        self.g32.CreateCompatibleBitmap.argtypes = [H, ctypes.c_int, ctypes.c_int]
        self.g32.SelectObject.restype = H
        self.g32.SelectObject.argtypes = [H, H]
        self.g32.BitBlt.argtypes = [H, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_int, H,
                                    ctypes.c_int, ctypes.c_int, ctypes.c_uint]
        self.g32.GetDIBits.argtypes = [H, H, ctypes.c_uint, ctypes.c_uint, ctypes.c_void_p, ctypes.c_void_p, ctypes.c_uint]
        self.g32.DeleteObject.argtypes = [H]
        self.g32.DeleteDC.argtypes = [H]
        self.u32.GetForegroundWindow.restype = H
        self.u32.SetForegroundWindow.argtypes = [H]
        self.u32.ShowWindow.argtypes = [H, ctypes.c_int]
        self.u32.IsIconic.argtypes = [H]
        self.u32.IsWindowVisible.argtypes = [H]
        self.u32.GetWindowTextLengthW.argtypes = [H]
        self.u32.GetWindowTextW.argtypes = [H, ctypes.c_wchar_p, ctypes.c_int]
        self.u32.SetWindowPos.argtypes = [H, H, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_int, wintypes.UINT]
        self.u32.GetWindowRect.argtypes = [H, ctypes.c_void_p]
        self.u32.SystemParametersInfoW.argtypes = [wintypes.UINT, wintypes.UINT, ctypes.c_void_p, wintypes.UINT]

        LONG, DWORD, WORD, PTR = wintypes.LONG, wintypes.DWORD, wintypes.WORD, wintypes.WPARAM

        class RECT(ctypes.Structure):
            _fields_ = [("left", LONG), ("top", LONG), ("right", LONG), ("bottom", LONG)]

        class MOUSEINPUT(ctypes.Structure):
            _fields_ = [("dx", LONG), ("dy", LONG), ("mouseData", DWORD), ("dwFlags", DWORD), ("time", DWORD), ("extra", PTR)]

        class KEYBDINPUT(ctypes.Structure):
            _fields_ = [("wVk", WORD), ("wScan", WORD), ("dwFlags", DWORD), ("time", DWORD), ("extra", PTR)]

        class HARDWAREINPUT(ctypes.Structure):
            _fields_ = [("uMsg", DWORD), ("wParamL", WORD), ("wParamH", WORD)]

        class _U(ctypes.Union):
            _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT), ("hi", HARDWAREINPUT)]

        class INPUT(ctypes.Structure):
            _fields_ = [("type", DWORD), ("u", _U)]

        self.RECT = RECT
        self.INPUT, self.KEYBDINPUT = INPUT, KEYBDINPUT
        self.u32.SendInput.argtypes = [wintypes.UINT, ctypes.POINTER(INPUT), ctypes.c_int]

    # -- native OMNI PC floating window helpers -------------------------------
    def _find_omni_hwnd(self):
        ct = self.ct
        found = []
        proc = ct.WINFUNCTYPE(ct.c_bool, ct.c_void_p, ct.c_void_p)

        def cb(hwnd, _):
            try:
                if not self.u32.IsWindowVisible(hwnd):
                    return True
                n = self.u32.GetWindowTextLengthW(hwnd)
                if n > 0:
                    buf = ct.create_unicode_buffer(n + 1)
                    self.u32.GetWindowTextW(hwnd, buf, n + 1)
                    title = buf.value.strip()
                    if "OMNI PC" in title:
                        found.append(hwnd)
                        return False
            except Exception:
                pass
            return True

        self.u32.EnumWindows(proc(cb), 0)
        return found[0] if found else None

    def _work_area(self) -> tuple[int, int, int, int]:
        rect = self.RECT()
        ok = self.u32.SystemParametersInfoW(0x0030, 0, self.ct.byref(rect), 0)  # SPI_GETWORKAREA
        if ok:
            return rect.left, rect.top, rect.right, rect.bottom
        w, h = self.screen_size()
        return 0, 0, w, h

    def set_floating(self, enabled: bool, width: int = 350, height: int = 470) -> bool:
        hwnd = self._find_omni_hwnd()
        if not hwnd:
            return False
        H = self.ct.c_void_p
        HWND_TOPMOST = H(-1)
        HWND_NOTOPMOST = H(-2)
        SW_RESTORE = 9
        SW_MAXIMIZE = 3
        SWP_SHOWWINDOW = 0x0040
        SWP_NOMOVE = 0x0002
        SWP_NOSIZE = 0x0001

        if enabled:
            self.u32.ShowWindow(hwnd, SW_RESTORE)
            _, _, right, bottom = self._work_area()
            x = max(8, right - width - 20)
            y = max(8, bottom - height - 20)
            self.u32.SetWindowPos(hwnd, HWND_TOPMOST, x, y, width, height, SWP_SHOWWINDOW)
        else:
            self.u32.SetWindowPos(hwnd, HWND_NOTOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_SHOWWINDOW)
            self.u32.ShowWindow(hwnd, SW_MAXIMIZE)
        return True

    def set_topmost(self, enabled: bool) -> bool:
        hwnd = self._find_omni_hwnd()
        if not hwnd:
            return False
        H = self.ct.c_void_p
        z_order = H(-1) if enabled else H(-2)
        self.u32.SetWindowPos(hwnd, z_order, 0, 0, 0, 0, 0x0001 | 0x0002 | 0x0040)
        return True

    def get_omni_window_pos(self) -> tuple[int, int] | None:
        hwnd = self._find_omni_hwnd()
        if not hwnd:
            return None
        rect = self.RECT()
        self.u32.GetWindowRect(hwnd, self.ct.byref(rect))
        return rect.left, rect.top

    def move_omni_window(self, x: int, y: int) -> bool:
        hwnd = self._find_omni_hwnd()
        if not hwnd:
            return False
        # SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE
        self.u32.SetWindowPos(hwnd, None, int(x), int(y), 0, 0, 0x0001 | 0x0004 | 0x0010)
        return True

    # -- low level ------------------------------------------------------------
    def _send_key(self, vk: int = 0, scan: int = 0, flags: int = 0) -> None:
        inp = self.INPUT(type=1)
        inp.u.ki = self.KEYBDINPUT(vk, scan, flags, 0, 0)
        self.u32.SendInput(1, self.ct.byref(inp), self.ct.sizeof(self.INPUT))

    def _vk(self, name: str) -> int:
        n = name.strip().lower()
        if n in self.VK:
            return self.VK[n]
        if len(n) == 1:
            return self.u32.VkKeyScanW(ord(n)) & 0xFF
        if n.startswith("f") and n[1:].isdigit() and 1 <= int(n[1:]) <= 12:
            return 0x70 + int(n[1:]) - 1
        raise ValueError(f"Unknown key '{name}'")

    def _tap(self, vk: int) -> None:
        ext = 1 if vk in self.EXTENDED else 0
        self._send_key(vk, 0, ext)
        self._send_key(vk, 0, ext | 2)

    def screen_size(self) -> tuple[int, int]:
        return self.u32.GetSystemMetrics(0), self.u32.GetSystemMetrics(1)

    def screenshot_png(self, max_w: int = 800) -> bytes | None:
        ct = self.ct
        w, h = self.screen_size()
        hdc = self.u32.GetDC(None)
        mdc = self.g32.CreateCompatibleDC(hdc)
        bmp = self.g32.CreateCompatibleBitmap(hdc, w, h)
        old = self.g32.SelectObject(mdc, bmp)
        try:
            self.g32.BitBlt(mdc, 0, 0, w, h, hdc, 0, 0, 0x00CC0020 | 0x40000000)

            class BIH(ct.Structure):
                _fields_ = [("size", ct.c_uint32), ("w", ct.c_int32), ("h", ct.c_int32), ("planes", ct.c_uint16),
                            ("bpp", ct.c_uint16), ("comp", ct.c_uint32), ("img", ct.c_uint32), ("xp", ct.c_int32),
                            ("yp", ct.c_int32), ("used", ct.c_uint32), ("imp", ct.c_uint32)]

            bih = BIH(40, w, -h, 1, 32, 0, 0, 0, 0, 0, 0)
            buf = ct.create_string_buffer(w * h * 4)
            self.g32.GetDIBits(mdc, bmp, 0, h, buf, ct.byref(bih), 0)
            return _bgra_to_png(buf.raw, w, h, max_w)
        finally:
            self.g32.SelectObject(mdc, old)
            self.g32.DeleteObject(bmp)
            self.g32.DeleteDC(mdc)
            self.u32.ReleaseDC(None, hdc)

    def windows(self) -> list[str]:
        ct = self.ct
        out: list[str] = []
        proc = ct.WINFUNCTYPE(ct.c_bool, ct.c_void_p, ct.c_void_p)

        def cb(hwnd, _):
            try:
                if not self.u32.IsWindowVisible(hwnd):
                    return True
                cloaked = ct.c_int(0)
                try:
                    ct.windll.dwmapi.DwmGetWindowAttribute(ct.c_void_p(hwnd), 14, ct.byref(cloaked), 4)
                except Exception:
                    pass
                if cloaked.value:
                    return True
                n = self.u32.GetWindowTextLengthW(hwnd)
                if n > 0:
                    buf = ct.create_unicode_buffer(n + 1)
                    self.u32.GetWindowTextW(hwnd, buf, n + 1)
                    t = buf.value.strip()
                    if t and t not in ("Program Manager", "Settings") and t not in out:
                        out.append(t)
            except Exception:
                pass
            return True

        self.u32.EnumWindows(proc(cb), 0)
        return out[:25]

    def active_window(self) -> str:
        hwnd = self.u32.GetForegroundWindow()
        if not hwnd:
            return ""
        n = self.u32.GetWindowTextLengthW(hwnd)
        buf = self.ct.create_unicode_buffer(n + 1)
        self.u32.GetWindowTextW(hwnd, buf, n + 1)
        return buf.value

    def focus_window(self, title: str) -> str:
        want = title.lower().strip()
        target = []

        proc = self.ct.WINFUNCTYPE(self.ct.c_bool, self.ct.c_void_p, self.ct.c_void_p)

        def cb(hwnd, _):
            n = self.u32.GetWindowTextLengthW(hwnd)
            if n > 0 and self.u32.IsWindowVisible(hwnd):
                buf = self.ct.create_unicode_buffer(n + 1)
                self.u32.GetWindowTextW(hwnd, buf, n + 1)
                if want in buf.value.lower():
                    target.append((hwnd, buf.value))
                    return False
            return True

        self.u32.EnumWindows(proc(cb), 0)
        if not target:
            return f"No window matching '{title}'."
        hwnd, name = target[0]
        if self.u32.IsIconic(hwnd):
            self.u32.ShowWindow(hwnd, 9)
        self._send_key(0x12, 0, 0)
        self.u32.SetForegroundWindow(hwnd)
        self._send_key(0x12, 0, 2)
        return f"Focused '{name}'."

    def click(self, x: int, y: int, button: str = "left", double: bool = False) -> str:
        self.u32.SetCursorPos(int(x), int(y))
        time.sleep(0.03)
        down, up = (0x0008, 0x0010) if button == "right" else (0x0002, 0x0004)
        for _ in range(2 if double else 1):
            self.u32.mouse_event(down, 0, 0, 0, 0)
            self.u32.mouse_event(up, 0, 0, 0, 0)
            time.sleep(0.04)
        return f"{'Double-' if double else ''}{button} click at ({x},{y})."

    def type_text(self, text: str) -> str:
        for ch in text:
            if ch in "\r\n":
                self._tap(0x0D)
                continue
            data = ch.encode("utf-16-le")
            for i in range(0, len(data), 2):
                unit = struct.unpack("<H", data[i:i + 2])[0]
                self._send_key(0, unit, 0x0004)
                self._send_key(0, unit, 0x0004 | 0x0002)
            time.sleep(0.004)
        return f"Typed {len(text)} characters."

    def key(self, combo: str) -> str:
        keys: list[int] = []
        for part in [p for p in combo.replace(" ", "").split("+") if p]:
            low = part.lower()
            if len(part) == 1 and low not in self.VK:
                scan = self.u32.VkKeyScanW(ord(part))
                if scan == -1:
                    raise ValueError(f"Unknown key '{part}'")
                if (scan >> 8) & 1 and 0x10 not in keys:
                    keys.append(0x10)
                keys.append(scan & 0xFF)
            else:
                keys.append(self._vk(part))
        for vk in keys:
            self._send_key(vk, 0, 1 if vk in self.EXTENDED else 0)
        for vk in reversed(keys):
            self._send_key(vk, 0, (1 if vk in self.EXTENDED else 0) | 2)
        return f"Pressed {combo}."

    def scroll(self, direction: str, amount: int = 5) -> str:
        d = direction.upper()
        delta = 120 * amount
        if d in ("DOWN", "RIGHT"):
            delta = -delta
        self.u32.mouse_event(0x0800 if d in ("UP", "DOWN") else 0x01000, 0, 0, self.ct.c_ulong(delta & 0xFFFFFFFF).value, 0)
        return f"Scrolled {d.lower()}."

    def lock(self) -> str:
        self.u32.LockWorkStation()
        return "PC locked."

    def media(self, what: str) -> str:
        vk = {"VOLUME_UP": 0xAF, "VOLUME_DOWN": 0xAE, "MUTE": 0xAD, "PLAY_PAUSE": 0xB3, "NEXT": 0xB0, "PREV": 0xB1}[what]
        times = 3 if what in ("VOLUME_UP", "VOLUME_DOWN") else 1
        for _ in range(times):
            self._tap(vk)
            time.sleep(0.02)
        return what.replace("_", " ").title() + " done."

    def _ps(self, script: str, timeout: int = 15) -> str:
        r = subprocess.run(["powershell", "-NoProfile", "-NonInteractive", "-Command", script],
                           capture_output=True, text=True, timeout=timeout, creationflags=NO_WINDOW)
        return (r.stdout or r.stderr or "").strip()

    def brightness(self, delta: int) -> str:
        cur = self._ps("(Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightness).CurrentBrightness")
        if not cur.strip().isdigit():
            return "Brightness control is not available on this display (desktop monitors need their own buttons)."
        nxt = max(5, min(100, int(cur.strip()) + delta))
        self._ps("Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightnessMethods | "
                 f"Invoke-CimMethod -MethodName WmiSetBrightness -Arguments @{{Timeout=1;Brightness={nxt}}}")
        return f"Brightness set to {nxt}%."

    def power(self, what: str) -> str:
        cmds = {
            "SHUTDOWN": ["shutdown", "/s", "/t", "15"],
            "RESTART": ["shutdown", "/r", "/t", "15"],
            "SLEEP": ["rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0"],
        }
        subprocess.Popen(cmds[what], creationflags=NO_WINDOW)
        if what == "SLEEP":
            return "Going to sleep."
        return f"{what.title()} in 15 seconds (run 'shutdown /a' to abort)."


# --------------------------------------------------------------------------
class LinuxMacBackend(Backend):
    name = "unix"

    def __init__(self) -> None:
        self.mac = sys.platform == "darwin"

    def _run(self, *args: str) -> str:
        r = subprocess.run(list(args), capture_output=True, text=True, timeout=15)
        return (r.stdout or r.stderr or "").strip()

    def _need(self, tool: str) -> None:
        if not shutil.which(tool):
            raise RuntimeError(f"'{tool}' is required for this action on this OS.")

    def screen_size(self) -> tuple[int, int]:
        try:
            if shutil.which("xdotool"):
                a, b = self._run("xdotool", "getdisplaygeometry").split()
                return int(a), int(b)
        except Exception:
            pass
        return (1920, 1080)

    def screenshot_png(self, max_w: int = 800) -> bytes | None:
        path = os.path.join(os.environ.get("TMPDIR", "/tmp"), f"omni_{int(time.time())}.png")
        try:
            if self.mac:
                subprocess.run(["screencapture", "-x", path], timeout=10)
            elif shutil.which("scrot"):
                subprocess.run(["scrot", "-o", path], timeout=10)
            elif shutil.which("import"):
                subprocess.run(["import", "-window", "root", path], timeout=10)
            else:
                return None
            with open(path, "rb") as f:
                return f.read()
        except Exception:
            return None
        finally:
            try:
                os.remove(path)
            except Exception:
                pass

    def windows(self) -> list[str]:
        if shutil.which("wmctrl"):
            lines = self._run("wmctrl", "-l").splitlines()
            return [l.split(None, 3)[-1] for l in lines if len(l.split(None, 3)) == 4][:25]
        return []

    def active_window(self) -> str:
        return self._run("xdotool", "getactivewindow", "getwindowname") if shutil.which("xdotool") else ""

    def focus_window(self, title: str) -> str:
        self._need("wmctrl")
        self._run("wmctrl", "-a", title)
        return f"Focused '{title}'."

    def click(self, x: int, y: int, button: str = "left", double: bool = False) -> str:
        self._need("xdotool")
        self._run("xdotool", "mousemove", str(x), str(y))
        self._run("xdotool", "click", "--repeat", "2" if double else "1", "3" if button == "right" else "1")
        return f"Clicked at ({x},{y})."

    def type_text(self, text: str) -> str:
        self._need("xdotool")
        self._run("xdotool", "type", "--delay", "6", text)
        return f"Typed {len(text)} characters."

    def key(self, combo: str) -> str:
        self._need("xdotool")
        self._run("xdotool", "key", combo.replace("win", "super").replace("enter", "Return"))
        return f"Pressed {combo}."

    def scroll(self, direction: str, amount: int = 5) -> str:
        self._need("xdotool")
        btn = {"UP": "4", "DOWN": "5", "LEFT": "6", "RIGHT": "7"}.get(direction.upper(), "5")
        self._run("xdotool", "click", "--repeat", str(amount), btn)
        return f"Scrolled {direction.lower()}."

    def lock(self) -> str:
        for cmd in (["loginctl", "lock-session"], ["xdg-screensaver", "lock"], ["pmset", "displaysleepnow"]):
            if shutil.which(cmd[0]):
                subprocess.Popen(cmd)
                return "PC locked."
        raise RuntimeError("No lock command found.")

    def media(self, what: str) -> str:
        key = {"VOLUME_UP": "XF86AudioRaiseVolume", "VOLUME_DOWN": "XF86AudioLowerVolume", "MUTE": "XF86AudioMute",
               "PLAY_PAUSE": "XF86AudioPlay", "NEXT": "XF86AudioNext", "PREV": "XF86AudioPrev"}[what]
        self._need("xdotool")
        self._run("xdotool", "key", key)
        return what.replace("_", " ").title() + " done."

    def power(self, what: str) -> str:
        cmd = {"SHUTDOWN": ["systemctl", "poweroff"], "RESTART": ["systemctl", "reboot"], "SLEEP": ["systemctl", "suspend"]}[what]
        subprocess.Popen(cmd)
        return what.title() + " requested."


# --------------------------------------------------------------------------
class DryRunBackend(Backend):
    name = "dry-run"

    def __init__(self) -> None:
        self.calls: list[str] = []

    def _r(self, msg: str) -> str:
        self.calls.append(msg)
        return "[dry-run] " + msg

    def windows(self) -> list[str]: return ["Demo Window - Notepad", "Demo Browser - Chrome"]
    def active_window(self) -> str: return "Demo Window - Notepad"
    def click(self, x, y, button="left", double=False): return self._r(f"click {x},{y} {button} double={double}")
    def type_text(self, text): return self._r(f"type {text!r}")
    def key(self, combo): return self._r(f"key {combo}")
    def scroll(self, direction, amount=5): return self._r(f"scroll {direction} x{amount}")
    def focus_window(self, title): return self._r(f"focus {title}")
    def lock(self): return self._r("lock")
    def media(self, what): return self._r(f"media {what}")
    def brightness(self, delta): return self._r(f"brightness {delta:+d}")
    def power(self, what): return self._r(f"power {what}")
    def open_target(self, target): self._r(f"open {target}")


# --------------------------------------------------------------------------
class PCController:
    def __init__(self) -> None:
        if os.environ.get("OMNI_DRY_RUN") == "1":
            self.be: Backend = DryRunBackend()
        elif sys.platform == "win32":
            self.be = WindowsBackend()
        else:
            self.be = LinuxMacBackend()
        self._sw, self._sh = self.be.screen_size()

    # -- floating widget controls --
    def set_floating_mode(self, enabled: bool, width: int = 350, height: int = 470) -> bool:
        return self.be.set_floating(enabled, width, height)

    def set_topmost(self, enabled: bool) -> bool:
        return self.be.set_topmost(enabled)

    def move_window(self, x: int, y: int) -> bool:
        return self.be.move_omni_window(x, y)

    def get_window_pos(self) -> tuple[int, int] | None:
        return self.be.get_omni_window_pos()

    def observe(self, with_image: bool = True, max_w: int = 800) -> dict:
        w, h = self.be.screen_size()
        self._sw, self._sh = w, h
        png = None
        if with_image:
            try:
                png = self.be.screenshot_png(max_w)
            except Exception:
                png = None
        return {
            "screen": f"{w}x{h}",
            "active_window": self.be.active_window(),
            "windows": self.be.windows(),
            "png_b64": base64.b64encode(png).decode() if png else "",
        }

    def _px(self, nx: float, ny: float) -> tuple[int, int]:
        x = int(max(0, min(1000, float(nx))) / 1000 * (self._sw - 1))
        y = int(max(0, min(1000, float(ny))) / 1000 * (self._sh - 1))
        return x, y

    def open_app(self, name: str) -> str:
        hit = appmod.resolve(name)
        if hit:
            display, target = hit
            self.be.open_target(target)
            return f"Opened {display}."

        if sys.platform == "win32":
            self.be.key("win")
            time.sleep(0.25)
            self.be.type_text(name)
            time.sleep(0.25)
            self.be.key("enter")
            return f"Searched and launched '{name}' on Windows."

        return f"Could not launch '{name}'."

    def open_url(self, url: str) -> str:
        if not url.lower().startswith(("http://", "https://")):
            url = "https://" + url
        if isinstance(self.be, DryRunBackend):
            return self.be._r(f"url {url}")
        webbrowser.open(url)
        return f"Opened {url}."

    def search_web(self, query: str) -> str:
        from urllib.parse import quote_plus
        return self.open_url("https://www.google.com/search?q=" + quote_plus(query))

    # --- File Worker tools (Phase 3): direct text file operations ---------
    def read_file(self, path: str, max_chars: int = 4000) -> str:
        try:
            p = os.path.expanduser(str(path or "").strip())
            if not p or not os.path.isfile(p):
                return f"FAILED: file not found: {path}"
            with open(p, "r", encoding="utf-8", errors="ignore") as f:
                data = f.read(max_chars + 1)
            note = " ...(truncated)" if len(data) > max_chars else ""
            return f"File {p}:\n{data[:max_chars]}{note}"
        except Exception as e:
            return f"FAILED: read {path}: {e}"

    def write_file(self, path: str, content: str) -> str:
        try:
            p = os.path.expanduser(str(path or "").strip())
            if not p:
                return "FAILED: empty path"
            parent = os.path.dirname(os.path.abspath(p))
            os.makedirs(parent, exist_ok=True)
            with open(p, "w", encoding="utf-8") as f:
                f.write(content or "")
            return f"Wrote {p} ({len(content or '')} chars)"
        except Exception as e:
            return f"FAILED: write {path}: {e}"

    def list_dir(self, path: str) -> str:
        try:
            p = os.path.expanduser(str(path or ".").strip()) or "."
            if not os.path.isdir(p):
                return f"FAILED: folder not found: {path}"
            names = sorted(os.listdir(p))[:60]
            return f"Folder {p}: " + (", ".join(names) if names else "(empty)")
        except Exception as e:
            return f"FAILED: list {path}: {e}"

    def shell(self, command: str) -> str:
        if isinstance(self.be, DryRunBackend):
            return self.be._r(f"shell {command}")
        r = subprocess.run(command, shell=True, capture_output=True, text=True, timeout=30, creationflags=NO_WINDOW)
        out = ((r.stdout or "") + (r.stderr or "")).strip()
        return (out[:700] or f"(exit code {r.returncode})")

    def screenshot_to_file(self) -> str:
        png = self.be.screenshot_png(4096)
        if not png:
            return "Screenshot is not available on this OS setup."
        folder = os.path.join(os.path.expanduser("~"), "Pictures", "OMNI")
        os.makedirs(folder, exist_ok=True)
        path = os.path.join(folder, time.strftime("omni_%Y%m%d_%H%M%S.png"))
        with open(path, "wb") as f:
            f.write(png)
        return f"Screenshot saved to {path}"

    def volume_set(self, percent: int) -> str:
        percent = max(0, min(100, int(percent)))
        win = isinstance(self.be, WindowsBackend)
        for _ in range(50):
            self.be.key("volumedown") if win else self.be.media("VOLUME_DOWN")
        for _ in range(percent // 2):
            self.be.key("volumeup") if win else self.be.media("VOLUME_UP")
        return f"Volume set to about {percent}%."

    def system(self, command: str) -> str:
        c = command.upper().strip()
        if c in ("VOLUME_UP", "VOLUME_DOWN", "MUTE", "PLAY_PAUSE", "NEXT", "PREV"):
            return self.be.media(c)
        if c == "LOCK":
            return self.be.lock()
        if c == "MINIMIZE_ALL":
            return self.be.key("win+d")
        if c == "SCREENSHOT":
            return self.screenshot_to_file()
        if c == "BRIGHTNESS_UP":
            return self.be.brightness(+15)
        if c == "BRIGHTNESS_DOWN":
            return self.be.brightness(-15)
        if c in DANGEROUS_SYSTEM:
            return self.be.power(c)
        if c == "BACK":
            return self.be.key("alt+left")
        return f"Unknown system command '{command}'."

    def execute(self, act: dict) -> str:
        kind = str(act.get("action", "")).upper()
        if kind == "OPEN_APP":
            return self.open_app(str(act.get("name") or act.get("package_name") or ""))
        if kind == "OPEN_URL":
            return self.open_url(str(act.get("url", "")))
        if kind == "SEARCH_WEB":
            return self.search_web(str(act.get("query", "")))
        if kind == "FOCUS_WINDOW":
            return self.be.focus_window(str(act.get("title", "")))
        if kind == "CLICK":
            x, y = self._px(act.get("x", 500), act.get("y", 500))
            return self.be.click(x, y, str(act.get("button", "left")).lower(), bool(act.get("double", False)))
        if kind == "TYPE":
            out = self.be.type_text(str(act.get("input_text", "")))
            if act.get("submit", False):
                out += " " + self.be.key("enter")
            return out
        if kind == "KEY":
            return self.be.key(str(act.get("keys", "")))
        if kind == "SCROLL":
            return self.be.scroll(str(act.get("direction", "DOWN")), int(act.get("amount", 5)))
        if kind == "SYSTEM":
            return self.system(str(act.get("command", "")))
        if kind == "SET_VOLUME":
            return self.volume_set(int(act.get("percent", 50)))
        if kind == "SHELL":
            return self.shell(str(act.get("command", "")))
        if kind == "WAIT":
            time.sleep(max(0.15, min(6.0, float(act.get("seconds", 0.6)))))
            return "Waited."
        if kind == "FILE_READ":
            return self.read_file(str(act.get("path") or ""))
        if kind == "FILE_WRITE":
            return self.write_file(str(act.get("path") or ""), str(act.get("content") or ""))
        if kind == "FILE_LIST":
            return self.list_dir(str(act.get("path") or "."))
        raise ValueError(f"Unknown action '{kind}'")


def is_dangerous(act: dict, active_window: str = "") -> str | None:
    """GUARDIAN-CORE: returns a human reason when an action deletes, edits, rewrites, overwrites, or risks system safety."""
    confirm_reason = str(act.get("confirm_reason") or "").strip()
    if confirm_reason:
        return confirm_reason

    kind = str(act.get("action", "")).upper()

    if kind == "FILE_WRITE":
        return f"ফাইল লেখা/তৈরি হবে: {str(act.get('path') or '(path নেই)')[:80]}"

    if kind == "SHELL":
        cmd = str(act.get("command", "")).lower().strip()
        tokens = re.split(r"[\s|&;]+", cmd)
        for t in tokens:
            if t in DANGEROUS_SHELL_TOKENS:
                return f"ফাইল ডিলিট/পরিবর্তন বা সংবেদনশীল কমান্ড: '{cmd}'"
        for pat in DANGEROUS_SHELL_PATTERNS:
            if re.search(pat, cmd, re.I):
                return f"ফাইল এডিট/ওভাররাইট/রিরাইট কমান্ড: '{cmd}'"
        return f"শেল কমান্ড চালানোর অনুমতি: '{cmd}'"

    if kind == "SYSTEM" and str(act.get("command", "")).upper() in DANGEROUS_SYSTEM:
        return f"পাওয়ার অ্যাকশন: {str(act.get('command')).upper()}"

    if kind == "KEY":
        k = str(act.get("keys", "")).lower().replace(" ", "")
        if "delete" in k or k in ("alt+f4", "ctrl+w", "ctrl+shift+w", "shift+delete", "ctrl+alt+delete"):
            return f"ফাইল ডিলিট বা উইন্ডো বন্ধ করার শর্টকাট: '{k}'"
        if k in SAVE_OR_CUT_KEYS:
            return f"ফাইল সেভ/ওভাররাইট/কাট/রিনেম শর্টকাট: '{k}'"

    if kind == "TYPE" and active_window and FILE_WINDOW_RE.search(active_window):
        return f"সেভ করা ফাইলে লেখা/এডিট হবে: '{active_window[:70]}'"

    return None