"""Clipboard access via xclip (fallback xsel)."""
import shutil
import subprocess

MAX_CLIPBOARD_BYTES = 1024 * 1024


class ClipboardError(Exception):
    pass


class XClipboard:
    def __init__(self):
        self.warnings = []
        if shutil.which("xclip"):
            self._tool = "xclip"
        elif shutil.which("xsel"):
            self._tool = "xsel"
        else:
            self._tool = None
            self.warnings.append(
                "xclip is not installed, so clipboard and Bangla text typing "
                "may not work. Run the MintLink installer again.")

    @property
    def available(self) -> bool:
        return self._tool is not None

    def get(self) -> str:
        if not self.available:
            raise ClipboardError(self.warnings[0])
        if self._tool == "xclip":
            cmd = ["xclip", "-selection", "clipboard", "-out"]
        else:
            cmd = ["xsel", "--clipboard", "--output"]
        result = subprocess.run(cmd, capture_output=True, timeout=10)
        if result.returncode != 0:
            return ""  # empty clipboard exits non-zero on some setups
        return result.stdout[:MAX_CLIPBOARD_BYTES].decode("utf-8", "replace")

    def set(self, text: str) -> None:
        if not self.available:
            raise ClipboardError(self.warnings[0])
        data = text.encode("utf-8")
        if len(data) > MAX_CLIPBOARD_BYTES:
            raise ClipboardError("Clipboard text is larger than 1 MiB.")
        if self._tool == "xclip":
            cmd = ["xclip", "-selection", "clipboard", "-in"]
        else:
            cmd = ["xsel", "--clipboard", "--input"]
        # xclip/xsel fork into the background to own the selection.
        result = subprocess.run(cmd, input=data, capture_output=True, timeout=10)
        if result.returncode != 0:
            raise ClipboardError("Could not set the clipboard.")
