"""Just Drop it desktop presentation. All widget access stays on the Tk thread."""
from functools import lru_cache
from pathlib import Path
import platform
import re
import threading
import tkinter as tk

import customtkinter as ctk
from PIL import Image, ImageDraw, ImageTk
import qrcode


BG = "#0b0d15"
CARD = "#181b28"
SOFT = "#272b3f"
BORDER = "#282c3d"
HOVER = "#343953"
INK = "#f4f6ff"
MUTED = "#a7b0c9"
DIM = "#8993b0"
BLUE = "#a1aeff"
CYAN = "#75d5ff"
GREEN = "#57e6b9"
RED = "#ff939a"
PRIMARY = "#5c5ce4"
HERO = "#1d2341"
FONT = "Segoe UI" if platform.system() == "Windows" else "DejaVu Sans"
ASSETS = Path(__file__).resolve().parent / "desktop_assets"


@lru_cache(maxsize=64)
def image(name, size, color=None):
    with Image.open(ASSETS / f"{name}.png") as source:
        bitmap = source.convert("RGBA")
    if color:
        tint = Image.new("RGBA", bitmap.size, color)
        tint.putalpha(bitmap.getchannel("A"))
        bitmap = tint
    dims = (size, size) if isinstance(size, int) else size
    return ctk.CTkImage(light_image=bitmap, dark_image=bitmap, size=dims)


def frame(parent, fill="transparent", radius=0, border=False, **kwargs):
    return ctk.CTkFrame(parent, fg_color=fill, corner_radius=radius,
                        border_width=int(border), border_color=BORDER, **kwargs)


def label(parent, text, size=14, color=INK, bold=False, **kwargs):
    kwargs.setdefault("anchor", "w")
    kwargs.setdefault("height", 0)
    kwargs.setdefault("width", 1)
    return ctk.CTkLabel(parent, text=text, text_color=color,
                        font=(FONT, size, "bold" if bold else "normal"), **kwargs)


def button(parent, text, command, icon=None, style="soft", width=110, height=38, size=13):
    fill, hover, color = {
        "primary": (PRIMARY, "#7373fa", "#ffffff"),
        "white": (INK, "#d9dfff", "#24264a"),
        "glass": ("#353b62", "#454b75", INK),
        "soft": (SOFT, HOVER, INK),
        "text": ("transparent", SOFT, BLUE),
        "danger": ("#36212d", "#492936", RED),
        "round": (CARD, SOFT, MUTED),
    }[style]
    return ctk.CTkButton(
        parent, text=text, command=command, width=width, height=height,
        image=image(icon, 20 if style == "round" else 17, color) if icon else None,
        text_color=color, fg_color=fill, hover_color=hover, cursor="hand2",
        corner_radius=10 if not text else min(12, height // 3),
        font=(FONT, size, "bold"), border_spacing=4,
    )


def tile(parent, icon, color=BLUE, fill="#282d52", size=44):
    return label(parent, "", image=image(icon, size // 2, color), anchor="center",
                 fg_color=fill, corner_radius=14, width=size, height=size)


def scroll(parent, fill=CARD, **kwargs):
    return ctk.CTkScrollableFrame(parent, fg_color=fill, corner_radius=0,
        scrollbar_button_color="#353b54", scrollbar_button_hover_color="#495174",
        scrollbar_fg_color=fill, **kwargs)


def dialog(root, title, width, height, branding, modal=False):
    win = ctk.CTkToplevel(root, fg_color=BG)
    win.title(title)
    win.transient(root)
    win.minsize(width, height)
    root.update_idletasks()
    scale = root.winfo_width() / max(1, int(root.geometry().split("x")[0]))
    x = max(0, root.winfo_rootx() + (root.winfo_width() - int(width * scale)) // 2)
    y = max(0, root.winfo_rooty() + (root.winfo_height() - int(height * scale)) // 2)
    win.geometry(f"{width}x{height}+{x}+{y}")
    branding(win)
    win.bind("<Escape>", lambda _: win.destroy())
    if modal:
        win.grab_set()
    win.lift()
    return win


class Banner(ctk.CTkFrame):
    """Scale the artwork with the window while keeping the text at native DPI."""

    def __init__(self, parent, name, qr_command, copy_command, height):
        super().__init__(parent, fg_color=BG, height=height, corner_radius=0)
        self.pack_propagate(False)
        self.art = tk.Label(self, background=BG, borderwidth=0, highlightthickness=0)
        self.art.place(relwidth=1, relheight=1)
        self.art.bind("<Configure>", self._paint)
        with Image.open(ASSETS / "desktop.png") as source:
            self.original = source.convert("RGB")
        self.pending = None
        left = frame(self, HERO, bg_color=HERO)
        left.place(relx=0.032, rely=0.5, anchor="w")
        status = frame(left)
        status.pack(anchor="w")
        self.dot = frame(status, GREEN, 5, width=9, height=9)
        self.dot.pack(side="left", padx=(0, 8))
        self.status = label(status, "Discoverable", 13, GREEN, True)
        self.status.pack(side="left")
        label(left, name, 28, INK, True).pack(anchor="w", pady=(5, 0))
        self.address = label(left, "", 15, "#c4cbec")
        self.address.pack(anchor="w", pady=(2, 0))
        actions = frame(left)
        actions.pack(anchor="w", pady=(16, 0))
        self.qr = button(actions, "QR & link", qr_command, "qr", "white", 126, 40, 14)
        self.qr.pack(side="left")
        self.copy = button(actions, "Copy address", copy_command, "copy", "glass", 154, 40, 14)
        self.copy.pack(side="left", padx=(10, 0))

    def _paint(self, event):
        if self.pending is not None:
            self.after_cancel(self.pending)
        self.pending = self.after(20, self._draw_banner, event.width, event.height)

    def _draw_banner(self, w, h):
        self.pending = None
        if min(w, h) < 10:
            return
        scale = h / 190
        bitmap = Image.new("RGB", (w, h), HERO)
        # Leave space for the QR controls on compact screens.
        art_w = min(round(h * 3), round(w * .62))
        art = self.original.resize((art_w, h), Image.Resampling.LANCZOS)
        bitmap.paste(art, (w - art_w, 0))
        mask = Image.new("L", (2 * w, 2 * h))
        ImageDraw.Draw(mask).rounded_rectangle((0, 0, 2*w-1, 2*h-1), radius=44*scale, fill=255)
        bitmap = Image.composite(bitmap, Image.new("RGB", (w, h), BG),
                                 mask.resize((w, h), Image.Resampling.LANCZOS))
        self.photo = ImageTk.PhotoImage(bitmap, master=self.art)
        self.art.configure(image=self.photo)

    code = ""

    def network(self, ip, port, available):
        color = GREEN if ip and available else "#ffcd8b"
        self.dot.configure(fg_color=color)
        self.status.configure(text=("Discoverable" if available else "Link only") if ip else "Offline",
                              text_color=color)
        self.address.configure(text=f"{ip}:{port}    ·    Pair {self.code}" if ip else "Join Wi-Fi or start a hotspot")
        for btn in (self.qr, self.copy):
            btn.configure(state="normal" if ip else "disabled")


class DropZone(tk.Canvas):
    """A dashed, rounded target around the file picker."""

    def __init__(self, parent, on_pick):
        super().__init__(parent, bg=CARD, height=1, width=1, highlightthickness=0, cursor="hand2")
        self.bind("<Configure>", self._draw)
        self.bind("<Button-1>", lambda _: on_pick())
        self.bind("<Enter>", lambda _: self.itemconfigure("edge", fill=BLUE))
        self.bind("<Leave>", lambda _: self.itemconfigure("edge", fill="#474f73"))

    def _draw(self, event):
        self.delete("edge")
        w, h = event.width-2, event.height-2
        r = min(18, w // 3, h // 3)
        self.create_line(r, 1, w-r, 1, w, 1, w, r, w, h-r, w, h, w-r, h,
                         r, h, 1, h, 1, h-r, 1, r, 1, 1, r, 1, smooth=True,
                         dash=(5, 5), width=1.5, fill="#474f73", tags="edge")


def qr_dialog(root, url, branding, count=None):
    title = "Share via browser" if count is None else "Send via QR"
    win = dialog(root, title, 440, 475, branding)
    label(win, title, 23, INK, True).pack(pady=(20, 7))
    text = ("Scan to send or download files on the same Wi-Fi." if count is None else
            f"Scan to receive {count} {'file' if count == 1 else 'files'} on the same Wi-Fi.")
    label(win, text, 14, MUTED, wraplength=390).pack(pady=(0, 17))
    qr = qrcode.QRCode(box_size=12, border=3)
    qr.add_data(url)
    qr.make(fit=True)
    bitmap = qr.make_image(fill_color="#090b16", back_color="white").convert("RGB")
    panel = frame(win, "#ffffff", 20)
    panel.pack()
    label(panel, "", image=ctk.CTkImage(bitmap, size=(206, 206))).pack(padx=9, pady=9)
    label(win, url, 14, BLUE, True, wraplength=390).pack(pady=16)

    def copy():
        root.clipboard_clear()
        root.clipboard_append(url)
        copy_button.configure(text="Copied", image=image("check", 17, INK))

    copy_button = button(win, "Copy link", copy, "copy", "primary", 170, 42, 14)
    copy_button.pack()
    label(win, "Unencrypted link · Only use on a trusted network.", 12, MUTED).pack(pady=(13, 0))
    return win


def transfer_title(text):
    return re.sub(r"\b(\d+) file\(s\)", lambda m: m[1] + (" file" if m[1] == "1" else " files"), text)


class Transfers:
    """Coalesce worker updates and keep concurrent transfers accessible."""

    def __init__(self, root, parent, folder, open_folder, branding, shorten, format_size):
        self.root = root
        self.branding = branding
        self.shorten = shorten
        self.format_size = format_size
        self.lock = threading.Lock()
        self.items = {}
        self.changed = set()
        self.window = None
        self.rows = {}
        self.batches = {}
        self.pages = {}
        self.targets = {}
        self.current = None
        self.last_progress = 0
        self.target = 0
        self.animating = False
        head = frame(parent)
        head.pack(fill="x", pady=(14, 8))
        label(head, "Transfers", 19, INK, True).pack(side="left")
        button(head, "Open folder", open_folder, "folder", "text", 122, 32).pack(side="right")
        box = frame(parent, CARD, 18, True)
        box.pack(fill="x")
        self.icon = tile(box, "swap", MUTED, SOFT)
        self.icon.pack(side="left", padx=(18, 14), pady=17)
        self.details = button(box, "Details", self.show, "history", "soft", 100, 34)
        self.pause = button(box, "Pause", lambda: self.toggle(self.current), None, "soft", 78, 34)
        self.stop = button(box, "Cancel", self.cancel_main, None, "danger", 96, 34)
        self.summary = frame(box)
        self.summary.pack(side="left", expand=True, fill="x", padx=(0, 16))
        self.name = label(self.summary, "No transfers yet", 15, INK, True)
        self.name.pack(anchor="w")
        self.note = label(self.summary, "", 13, MUTED)
        self.note.pack(anchor="w", pady=(3, 0))
        self.bar = ctk.CTkProgressBar(self.summary, height=5, fg_color=SOFT, progress_color=BLUE)
        self.set_folder(folder)
        self.poll()

    def set_folder(self, folder):
        if not self.current:
            self.note.configure(text="Received files go to " + self.shorten(folder, 72))

    def start(self, key, title, files, cancel, cancel_one):
        with self.lock:
            self.items[key] = dict(title=transfer_title(title), files=files, cancel=cancel, cancel_one=cancel_one,
                                   pause=getattr(cancel, "paused", None),
                                   total=self.format_size(sum(f["size"] for f in files)),
                                   receiving=title.startswith(("Receiving", "Downloading")),
                                   state="active", percent=0, updates={})
            self.changed.add(key)

    def update(self, key, title, percent, updates, state):
        with self.lock:
            item = self.items.get(key)
            if not item or item["state"] != "active":
                return
            item.update(title=transfer_title(title), state=state)
            if percent is not None:
                item["percent"] = max(0, min(1, percent))
            item["updates"].update({str(k): v for k, v in (updates or {}).items()})
            if state != "active":
                item.update(cancel=None, cancel_one=None)
            self.changed.add(key)

    def toggle(self, key):
        with self.lock:
            flag = self.items.get(key, {}).get("pause")
            if flag is not None:
                flag.clear() if flag.is_set() else flag.set()
                self.changed.add(key)

    def cancel_main(self):
        with self.lock:
            cancel = self.items.get(self.current, {}).get("cancel")
        if cancel:
            cancel()

    def poll(self):
        with self.lock:
            if not self.changed:
                self.root.after(50, self.poll)
                return
            # Retain recent results for the current session only.
            completed = [k for k, x in self.items.items() if x["state"] != "active"]
            for key in completed[:-8]:
                del self.items[key]
            recent = list(reversed(self.items))
            current = next((k for k in recent if self.items[k]["state"] == "active"), recent[0])
            entry = self.items[current].copy()
            changed = self.changed
            self.changed = set()
        if current != self.current:
            self.current = current
            self.stop.configure(text="Cancel all" if len(entry["files"]) > 1 else "Cancel")
            self.bar.set(0)
            if len(entry["files"]) > 1 and entry["state"] == "active":
                self.show()
            changed.add(current)
            self.details.pack(side="right", padx=(8, 16), before=self.summary)
            self.last_progress = 0
        if current in changed or self.last_progress != entry["percent"]:
            self._display(entry)
        if self.window and self.window.winfo_exists():
            self._render_details(changed)
        self.root.after(33, self.poll)

    def _display(self, entry):
        files = entry["files"]
        state = entry["state"]
        name = files[0]["name"] if len(files) == 1 else f"{len(files)} files"
        self.name.configure(text=self.shorten(name, 50) + "   ·   " + entry["total"])
        flag = entry["pause"] if state == "active" else None
        if flag is not None:
            self.pause.configure(text="Resume" if flag.is_set() else "Pause")
            if not self.pause.winfo_manager():
                self.pause.pack(side="right", before=self.summary, padx=(0, 8))
        else:
            self.pause.pack_forget()
        self.note.configure(text="Paused" if flag and flag.is_set() else self.shorten(entry["title"], 58))
        icon = "down" if entry["receiving"] else "up"
        color, fill = BLUE, "#282d52"
        if state == "active":
            if not self.stop.winfo_manager():
                self.stop.pack(side="right", before=self.summary)
                self.bar.pack(fill="x", pady=(6, 0))
        else:
            self.stop.pack_forget()
            self.bar.pack_forget()
            if state == "done":
                color, fill = GREEN, "#193336"
            else:
                color, fill, icon = RED, "#36212d", "alert"
        self.icon.configure(image=image(icon, 22, color), fg_color=fill)
        self.last_progress = entry["percent"]
        self.target = self.last_progress
        if state == "active" and not self.animating:
            self._animate()

    def _animate(self):
        delta = self.target - self.bar.get()
        self.animating = abs(delta) > .001 and bool(self.bar.winfo_manager())
        if self.animating:
            self.bar.set(self.bar.get() + .25 * delta)
            self.root.after(16, self._animate)
        else:
            self.bar.set(self.target)

    def show(self):
        if self.window and self.window.winfo_exists():
            self.window.lift()
            return
        self.window = dialog(self.root, "Transfer details", 640, 500, self.branding)
        head = frame(self.window)
        head.pack(fill="x", padx=22, pady=18)
        label(head, "", image=image("logo", 30)).pack(side="left", padx=(0, 10))
        label(head, "Transfers", 22, INK, True).pack(side="left")
        self.list = scroll(self.window, BG)
        self.list.pack(fill="both", expand=True, padx=(18, 10), pady=(0, 18))
        self._render_details(set(), rebuild=True)

    def _page(self, key, offset):
        self.pages[key] = offset
        self._render_details(set(), rebuild=True)

    def _smooth_rows(self):
        for bar, target in list(self.targets.items()):
            if not bar.winfo_exists():
                self.targets.pop(bar, None)
                continue
            gap = target - bar.get()
            bar.set(target if abs(gap) < .001 else bar.get() + gap * .28)
            if abs(gap) < .001:
                self.targets.pop(bar, None)
        if self.targets:
            self.root.after(16, self._smooth_rows)

    def _render_details(self, changed, rebuild=False):
        with self.lock:
            keys = list(reversed(self.items))
            rebuild = rebuild or list(self.batches) != keys
            snapshots = {key: dict(self.items[key], updates=self.items[key]["updates"].copy())
                         for key in keys if rebuild or key in changed}
        if rebuild:
            self.pages = {key: self.pages.get(key, 0) for key in keys}
            self.batches.clear()
            self.rows.clear()
            for child in self.list.winfo_children():
                child.destroy()
        for key, item in snapshots.items():
            offset = self.pages.get(key, 0)
            visible = item["files"][offset:offset + 12]
            if rebuild:
                box = frame(self.list, CARD, 16, True)
                box.pack(fill="x", pady=(0, 10))
                header = frame(box)
                header.pack(fill="x", padx=14, pady=(12, 6))
                stop = button(header, "Cancel all", item["cancel"], None, "danger", 88, 30)
                stop.pack(side="right")
                pause = button(header, "Pause", lambda k=key: self.toggle(k), None, "soft", 78, 30)
                if item["pause"]:
                    pause.pack(side="right", padx=6)
                summary = label(header, "", 14, BLUE, True, wraplength=340, justify="left")
                summary.pack(side="left")
                self.batches[key] = summary, stop, pause
                if len(item["files"]) > 12:
                    nav = frame(box)
                    nav.pack(fill="x", padx=14, pady=(0, 10))
                    label(nav, f"{offset + 1}–{offset + len(visible)} of {len(item['files'])}", 13, MUTED).pack(side="left")
                    if offset + 12 < len(item["files"]):
                        button(nav, "Next", lambda k=key, pos=offset: self._page(k, pos + 12),
                               width=74, height=30).pack(side="right")
                    if offset:
                        button(nav, "Previous", lambda k=key, pos=offset: self._page(k, pos - 12),
                               width=86, height=30).pack(side="right", padx=8)
                for f in visible:
                    fid = str(f["key"])
                    row = frame(box, SOFT, 12)
                    row.pack(fill="x", padx=12, pady=(0, 10))
                    cancel_one = item["cancel_one"]
                    cancel = button(row, "Cancel", lambda i=fid, fn=cancel_one: fn(i),
                                    style="danger", width=70, height=30)
                    if cancel_one:
                        cancel.pack(side="right", padx=(0, 10))
                    col = frame(row)
                    col.pack(side="left", fill="x", expand=True, padx=12, pady=10)
                    label(col, self.shorten(f["name"], 49), 13, INK, True).pack(anchor="w")
                    note = label(col, f.get("status", "Queued"), 12, MUTED)
                    note.pack(anchor="w", pady=(1, 5))
                    bar = ctk.CTkProgressBar(col, fg_color=BG, progress_color=BLUE, height=4)
                    bar.set(0)
                    bar.pack(fill="x")
                    self.rows[key, fid] = note, bar, cancel
            summary, stop, pause = self.batches[key]
            paused = item["pause"] and item["pause"].is_set() and item["state"] == "active"
            pause.configure(text="Resume" if paused else "Pause")
            summary.configure(text="Paused" if paused else item["title"])
            finished = item["state"] != "active"
            if finished:
                stop.pack_forget()
                pause.pack_forget()
            for f in visible:
                fid = str(f["key"])
                pct, text = item["updates"].get(fid, (0, f.get("status", "Queued")))
                note, bar, cancel = self.rows[key, fid]
                if finished and text not in ("Done", "Cancelled", "Skipped", "Declined", "Failed"):
                    text = "Done" if item["state"] == "done" else "Cancelled"
                color = GREEN if text == "Done" else RED if text in ("Cancelled", "Skipped", "Declined", "Failed") else BLUE
                if color != BLUE:
                    cancel.pack_forget()
                if note.cget("text") != text or finished:
                    note.configure(text=text, text_color=color)
                    bar.configure(progress_color=color)
                if finished or color != BLUE:
                    self.targets.pop(bar, None)
                    bar.set(pct or 0)
                elif pct and pct != bar.get():
                    start = not self.targets
                    self.targets[bar] = pct
                    if start:
                        self._smooth_rows()
