"""Quick actions: open apps, volume, brightness, media, power.

Every action returns (ok, message) truthfully; a missing tool is reported,
never hidden. Screenshot is handled by the server (it also sends the PNG
to the phone), so it is not implemented here.
"""
import os
import shutil
import subprocess

DANGEROUS = {"sleep", "restart", "shutdown"}
KNOWN = {
    "terminal", "browser", "files", "screenshot", "volume_up", "volume_down",
    "mute", "brightness_up", "brightness_down", "media_play", "media_next",
    "media_prev", "lock", "sleep", "restart", "shutdown",
}


def _spawn(cmd):
    subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                     start_new_session=True)


def _run(cmd):
    result = subprocess.run(cmd, capture_output=True, text=True, timeout=15)
    return result.returncode == 0, (result.stderr.strip()[-200:])


def _first_tool(names):
    for name in names:
        if shutil.which(name):
            return name
    return None


class SystemActions:
    def do(self, name, confirm=False):
        if name not in KNOWN:
            return False, "Unknown action: %s" % name
        if name in DANGEROUS and confirm is not True:
            return False, "This action needs confirmation on the phone first."
        handler = getattr(self, "_do_" + name, None)
        if handler is None:
            return False, "Action %s is handled by the server." % name
        try:
            return handler()
        except Exception as exc:
            return False, "Could not do %s: %s" % (name, exc)

    # -- open apps -------------------------------------------------------
    def _do_terminal(self):
        tool = _first_tool(["x-terminal-emulator", "gnome-terminal",
                            "xfce4-terminal", "konsole", "mate-terminal",
                            "tilix", "xterm"])
        if not tool:
            return False, "No terminal app was found on this laptop."
        _spawn([tool])
        return True, "Terminal opened."

    def _do_browser(self):
        tool = _first_tool(["xdg-open"])
        if tool:
            _spawn([tool, "about:blank"])
            return True, "Browser opened."
        tool = _first_tool(["firefox", "chromium", "chromium-browser",
                            "google-chrome", "brave-browser"])
        if not tool:
            return False, "No browser was found on this laptop."
        _spawn([tool, "about:blank"])
        return True, "Browser opened."

    def _do_files(self):
        home = os.path.expanduser("~")
        if shutil.which("xdg-open"):
            _spawn(["xdg-open", home])
            return True, "Files opened."
        tool = _first_tool(["nemo", "nautilus", "thunar", "dolphin", "caja"])
        if not tool:
            return False, "No file manager was found on this laptop."
        _spawn([tool, home])
        return True, "Files opened."

    # -- volume / brightness / media ------------------------------------
    def _volume(self, pactl_arg, amixer_arg, label):
        if shutil.which("pactl"):
            ok, err = _run(["pactl", "set-sink-volume", "@DEFAULT_SINK@", pactl_arg])
            if ok:
                return True, label
            return False, "Volume change failed: %s" % err
        if shutil.which("amixer"):
            ok, err = _run(["amixer", "-q", "sset", "Master", amixer_arg])
            if ok:
                return True, label
            return False, "Volume change failed: %s" % err
        return False, "No volume tool (pactl/amixer) was found."

    def _do_volume_up(self):
        return self._volume("+5%", "5%+", "Volume up.")

    def _do_volume_down(self):
        return self._volume("-5%", "5%-", "Volume down.")

    def _do_mute(self):
        if shutil.which("pactl"):
            ok, err = _run(["pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle"])
            return (True, "Mute toggled.") if ok else (False, "Mute failed: %s" % err)
        if shutil.which("amixer"):
            ok, err = _run(["amixer", "-q", "sset", "Master", "toggle"])
            return (True, "Mute toggled.") if ok else (False, "Mute failed: %s" % err)
        return False, "No volume tool (pactl/amixer) was found."

    def _brightness(self, direction, label):
        if shutil.which("brightnessctl"):
            arg = "5%+" if direction > 0 else "5%-"
            ok, err = _run(["brightnessctl", "set", arg])
            return (True, label) if ok else (False, "Brightness failed: %s" % err)
        if shutil.which("xbacklight"):
            arg = ["-inc", "5"] if direction > 0 else ["-dec", "5"]
            ok, err = _run(["xbacklight"] + arg)
            return (True, label) if ok else (False, "Brightness failed: %s" % err)
        return False, "No brightness tool (brightnessctl/xbacklight) was found."

    def _do_brightness_up(self):
        return self._brightness(1, "Brightness up.")

    def _do_brightness_down(self):
        return self._brightness(-1, "Brightness down.")

    def _media(self, playerctl_arg, keysym, label):
        if shutil.which("playerctl"):
            ok, _ = _run(["playerctl", playerctl_arg])
            if ok:
                return True, label
        if shutil.which("xdotool"):
            ok, err = _run(["xdotool", "key", keysym])
            return (True, label) if ok else (False, "Media key failed: %s" % err)
        return False, "No media tool (playerctl/xdotool) was found."

    def _do_media_play(self):
        return self._media("play-pause", "XF86AudioPlay", "Play/pause sent.")

    def _do_media_next(self):
        return self._media("next", "XF86AudioNext", "Next track sent.")

    def _do_media_prev(self):
        return self._media("previous", "XF86AudioPrev", "Previous track sent.")

    # -- lock / power -----------------------------------------------------
    def _do_lock(self):
        attempts = []
        if shutil.which("loginctl"):
            attempts.append(["loginctl", "lock-session"])
        if shutil.which("cinnamon-screensaver-command"):
            attempts.append(["cinnamon-screensaver-command", "--lock"])
        if shutil.which("xdg-screensaver"):
            attempts.append(["xdg-screensaver", "lock"])
        if shutil.which("gnome-screensaver-command"):
            attempts.append(["gnome-screensaver-command", "--lock"])
        for cmd in attempts:
            ok, _ = _run(cmd)
            if ok:
                return True, "Screen locked."
        return False, "Could not lock the screen with any available tool."

    def _power(self, verb, label):
        if not shutil.which("systemctl"):
            return False, "systemctl was not found on this laptop."
        ok, err = _run(["systemctl", verb])
        return (True, label) if ok else (False, "%s failed: %s" % (verb, err))

    def _do_sleep(self):
        return self._power("suspend", "Sleeping now.")

    def _do_restart(self):
        return self._power("reboot", "Restarting now.")

    def _do_shutdown(self):
        return self._power("poweroff", "Shutting down now.")
