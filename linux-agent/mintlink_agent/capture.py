"""Screen capture via python-xlib + Pillow (X11).

If Xlib/Pillow is missing or the session is Wayland, the backend reports
itself unavailable with a plain warning; the server still runs and stream
requests get a clear error instead of failing silently.
"""
import io
import os

from . import config


class CaptureError(Exception):
    pass


class XlibCapture:
    def __init__(self):
        self.warnings = []
        self._display = None
        self._root = None
        self._size = (0, 0)
        session = config.session_type()
        if session == "wayland":
            self.warnings.append(
                "This laptop is using a Wayland session, so the screen cannot "
                "be shared. Log in with the X11 (default) session to use "
                "screen view and control.")
            return
        try:
            from Xlib import display as xdisplay  # noqa: F401
        except ImportError:
            self.warnings.append(
                "python3-xlib is not installed, so the screen cannot be "
                "shared. Run the MintLink installer again.")
            return
        try:
            import PIL.Image  # noqa: F401
        except ImportError:
            self.warnings.append(
                "python3-pil (Pillow) is not installed, so the screen cannot "
                "be shared. Run the MintLink installer again.")
            return
        if not os.environ.get("DISPLAY"):
            self.warnings.append(
                "No graphical display was found (DISPLAY is not set), so the "
                "screen cannot be shared.")
            return
        try:
            from Xlib import display as xdisplay
            self._display = xdisplay.Display()
            self._root = self._display.screen().root
            geom = self._root.get_geometry()
            self._size = (geom.width, geom.height)
        except Exception as exc:  # X errors vary by setup
            self._display = None
            self.warnings.append("Could not open the screen for sharing: %s" % exc)

    @property
    def available(self) -> bool:
        return self._display is not None

    def screen_size(self):
        if self.available:
            try:
                geom = self._root.get_geometry()
                self._size = (geom.width, geom.height)
            except Exception:
                pass
        return {"w": self._size[0], "h": self._size[1]}

    def _grab(self):
        if not self.available:
            raise CaptureError(self.warnings[0] if self.warnings
                               else "Screen capture is not available.")
        from PIL import Image
        from Xlib import X
        geom = self._root.get_geometry()
        width, height = geom.width, geom.height
        self._size = (width, height)
        raw = self._root.get_image(0, 0, width, height, X.ZPixmap, 0xFFFFFFFF)
        image = Image.frombytes("RGBX", (width, height), raw.data, "raw", "BGRX")
        return image.convert("RGB")

    def capture_jpeg(self, scale: float, quality: int):
        """Return (jpeg_bytes, width, height)."""
        image = self._grab()
        scale = min(1.0, max(0.4, float(scale)))
        if scale < 1.0:
            new_size = (max(1, int(image.width * scale)),
                        max(1, int(image.height * scale)))
            image = image.resize(new_size)
        buffer = io.BytesIO()
        image.save(buffer, "JPEG", quality=min(92, max(30, int(quality))))
        return buffer.getvalue(), image.width, image.height

    def capture_png(self) -> bytes:
        image = self._grab()
        buffer = io.BytesIO()
        image.save(buffer, "PNG")
        return buffer.getvalue()
