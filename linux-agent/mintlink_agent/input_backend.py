"""Mouse/keyboard injection via xdotool.

Text typing: full Unicode (Bangla included) is typed by putting the text
on the clipboard with xclip and pasting with Shift+Insert, which works in
terminals and most GTK/Qt apps, then restoring the previous clipboard.
xdotool type alone cannot reliably produce Bangla conjuncts, so it is only
the fallback when no clipboard tool exists.
"""
import re
import shutil
import subprocess
import time


class InputError(Exception):
    pass


_MODIFIERS = {"ctrl", "alt", "shift", "super"}
_NAMED_KEYS = {
    "Return", "KP_Enter", "Escape", "Tab", "space", "BackSpace", "Delete",
    "Insert", "Home", "End", "Page_Up", "Page_Down", "Left", "Right", "Up",
    "Down", "Caps_Lock", "Num_Lock", "Scroll_Lock", "Print", "Pause",
    "Menu", "minus", "equal", "bracketleft", "bracketright", "semicolon",
    "apostrophe", "grave", "backslash", "comma", "period", "slash",
    "XF86AudioRaiseVolume", "XF86AudioLowerVolume", "XF86AudioMute",
    "XF86AudioPlay", "XF86AudioNext", "XF86AudioPrev",
    "XF86MonBrightnessUp", "XF86MonBrightnessDown",
}
_KEY_RE = re.compile(r"^[A-Za-z0-9_]+$")


def validate_key_combo(combo) -> bool:
    """Strict validation of an xdotool key combo such as 'ctrl+shift+t'."""
    if not isinstance(combo, str) or not combo or len(combo) > 64:
        return False
    parts = combo.split("+")
    if any(not part for part in parts):
        return False
    modifiers, key = parts[:-1], parts[-1]
    if len(modifiers) != len(set(modifiers)):
        return False
    if any(m not in _MODIFIERS for m in modifiers):
        return False
    if len(key) == 1:
        return key.isascii() and key.isalnum()
    if re.fullmatch(r"F([1-9]|[12][0-9]|3[0-5])", key):
        return True
    return key in _NAMED_KEYS and bool(_KEY_RE.match(key))


class XdotoolInput:
    def __init__(self, capture, clipboard):
        self._capture = capture
        self._clipboard = clipboard
        self.warnings = []
        if not shutil.which("xdotool"):
            self.warnings.append(
                "xdotool is not installed, so mouse and keyboard control "
                "will not work. Run the MintLink installer again.")

    @property
    def available(self) -> bool:
        return shutil.which("xdotool") is not None

    def _run(self, args):
        if not self.available:
            raise InputError(self.warnings[0] if self.warnings
                             else "xdotool is not installed.")
        result = subprocess.run(["xdotool"] + args, capture_output=True,
                                text=True, timeout=10)
        if result.returncode != 0:
            raise InputError("Input command failed: "
                             + (result.stderr.strip()[-200:] or args[0]))

    def _native(self, x, y):
        size = self._capture.screen_size()
        width, height = max(1, size["w"]), max(1, size["h"])
        nx = int(min(1.0, max(0.0, float(x))) * (width - 1))
        ny = int(min(1.0, max(0.0, float(y))) * (height - 1))
        return nx, ny

    def pointer(self, action, x, y):
        nx, ny = self._native(x, y)
        move = ["mousemove", "--sync", str(nx), str(ny)]
        if action == "move":
            self._run(move)
        elif action == "down":
            self._run(move + ["mousedown", "1"])
        elif action == "up":
            self._run(move + ["mouseup", "1"])
        elif action == "click":
            self._run(move + ["click", "1"])
        elif action == "dblclick":
            self._run(move + ["click", "--repeat", "2", "--delay", "120", "1"])
        elif action == "rightclick":
            self._run(move + ["click", "3"])
        elif action == "middleclick":
            self._run(move + ["click", "2"])
        else:
            raise InputError("Unknown pointer action: %s" % action)

    def pointer_rel(self, dx, dy):
        dx = max(-2000, min(2000, int(dx)))
        dy = max(-2000, min(2000, int(dy)))
        self._run(["mousemove_relative", "--sync", "--", str(dx), str(dy)])

    def scroll(self, dy, x=None, y=None):
        clicks = int(dy)
        if clicks == 0:
            return
        clicks = max(-50, min(50, clicks))
        args = []
        if x is not None and y is not None:
            nx, ny = self._native(x, y)
            args += ["mousemove", "--sync", str(nx), str(ny)]
        button = "5" if clicks > 0 else "4"  # protocol: negative = up
        args += ["click", "--repeat", str(abs(clicks)), "--delay", "30", button]
        self._run(args)

    def key(self, combo):
        if not validate_key_combo(combo):
            raise InputError("That key combination is not allowed.")
        self._run(["key", "--clearmodifiers", combo])

    def text(self, text):
        if not isinstance(text, str) or not text:
            return
        if len(text.encode("utf-8")) > 64 * 1024:
            raise InputError("Text is too long to type at once.")
        if self._clipboard is not None and self._clipboard.available:
            previous = None
            try:
                previous = self._clipboard.get()
            except Exception:
                previous = None
            self._clipboard.set(text)
            time.sleep(0.05)
            self._run(["key", "--clearmodifiers", "shift+Insert"])
            time.sleep(0.15)
            if previous is not None:
                try:
                    self._clipboard.set(previous)
                except Exception:
                    pass
        else:
            self._run(["type", "--clearmodifiers", "--delay", "5", "--", text])
