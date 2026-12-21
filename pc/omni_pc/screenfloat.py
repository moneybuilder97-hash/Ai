"""Always-on-top floating live view of this PC's screen. Run: python -m omni_pc.screenfloat"""
import base64
import sys
import threading
import tkinter as tk

from .control import PCController


def main() -> None:
    be = PCController().be
    root = tk.Tk()
    root.title("OMNI Live Screen")
    root.configure(bg="#020506")
    root.attributes("-topmost", True)
    root.geometry(f"480x290+{max(0, root.winfo_screenwidth() - 500)}+20")
    label = tk.Label(root, bg="#020506", fg="#00E5FF", text="Loading screen...")
    label.pack(fill="both", expand=True)
    root.update()
    if sys.platform == "win32":
        # Hide this window from screen captures, so neither the preview nor the AI sees itself.
        import ctypes
        u32 = ctypes.windll.user32
        u32.GetParent.restype = ctypes.c_void_p
        u32.GetParent.argtypes = [ctypes.c_void_p]
        u32.SetWindowDisplayAffinity.argtypes = [ctypes.c_void_p, ctypes.c_uint32]
        u32.SetWindowDisplayAffinity(u32.GetParent(root.winfo_id()), 0x11)

    def tick() -> None:
        try:
            png = be.screenshot_png(max(320, label.winfo_width()))
            if png:
                img = tk.PhotoImage(data=base64.b64encode(png).decode())
                label.configure(image=img, text="")
                label.image = img
            else:
                label.configure(text="Screen capture is not available.")
        except Exception as e:
            label.configure(image="", text=str(e)[:80])
        root.after(200, tick)

    # Close together with the OMNI server (stdin reaches EOF when it exits).
    closed = threading.Event()
    threading.Thread(target=lambda: (sys.stdin.read(), closed.set()), daemon=True).start()

    def watch() -> None:
        if closed.is_set():
            root.destroy()
        else:
            root.after(500, watch)

    watch()
    tick()
    root.mainloop()


if __name__ == "__main__":
    main()
