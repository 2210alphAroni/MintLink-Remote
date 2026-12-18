"""Integration: real TLS server on localhost, fake capture/input backends."""
import os
import socket
import ssl
import sys
import tempfile
import unittest
import uuid

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from mintlink_agent.protocol import (FrameReader, decode_video, encode_data,  # noqa: E402
                                     encode_json, parse_json_frame)
from mintlink_agent.server import MintLinkServer  # noqa: E402


class FakeCapture:
    warnings = []
    available = True

    def screen_size(self):
        return {"w": 1920, "h": 1080}

    def capture_jpeg(self, scale, quality):
        return b"\xff\xd8fake-jpeg\xff\xd9", 960, 540

    def capture_png(self):
        return b"\x89PNG-fake"


class FakeInput:
    warnings = []
    available = True

    def __init__(self):
        self.events = []

    def pointer(self, action, x, y):
        self.events.append(("pointer", action, x, y))

    def pointer_rel(self, dx, dy):
        self.events.append(("pointer_rel", dx, dy))

    def scroll(self, dy, x=None, y=None):
        self.events.append(("scroll", dy))

    def key(self, combo):
        from mintlink_agent.input_backend import validate_key_combo, InputError
        if not validate_key_combo(combo):
            raise InputError("That key combination is not allowed.")
        self.events.append(("key", combo))

    def text(self, text):
        self.events.append(("text", text))


class FakeClipboard:
    warnings = []
    available = True

    def __init__(self):
        self.value = "আগের লেখা"

    def get(self):
        return self.value

    def set(self, text):
        self.value = text


class FakeActions:
    def __init__(self):
        self.done = []

    def do(self, name, confirm=False):
        self.done.append((name, confirm))
        return True, name + " done"


class Client:
    def __init__(self, port):
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
        ctx.check_hostname = False
        ctx.verify_mode = ssl.CERT_NONE
        raw = socket.create_connection(("127.0.0.1", port), timeout=10)
        self.sock = ctx.wrap_socket(raw, server_hostname="localhost")
        self.reader = FrameReader(self.sock.makefile("rb"))

    def send(self, obj):
        self.sock.sendall(encode_json(obj))

    def send_data(self, chunk):
        self.sock.sendall(encode_data(chunk))

    def recv(self):
        payload = self.reader.read_frame()
        assert payload is not None, "server closed connection"
        if payload[:1] == b"V":
            return ("V",) + decode_video(payload)
        if payload[:1] == b"D":
            return ("D", payload[1:])
        return parse_json_frame(payload)

    def recv_until(self, kind):
        for _ in range(50):
            msg = self.recv()
            if isinstance(msg, dict) and msg.get("t") == kind:
                return msg
            if isinstance(msg, tuple) and msg[0] == kind:
                return msg
        raise AssertionError("never received %s" % kind)

    def close(self):
        try:
            self.sock.close()
        except OSError:
            pass


class IntegrationTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        base = cls.tmp.name
        cls.fake_input = FakeInput()
        cls.fake_clip = FakeClipboard()
        cls.fake_actions = FakeActions()
        cls.server = MintLinkServer(
            config_dir=os.path.join(base, "config"), host="127.0.0.1", port=0,
            control_port=0, discovery_port=0, capture=FakeCapture(),
            input_backend=cls.fake_input, clipboard=cls.fake_clip,
            actions=cls.fake_actions,
            downloads=os.path.join(base, "Downloads", "MintLink"),
            pictures=os.path.join(base, "Pictures", "MintLink"))
        cls.server.start()
        cls.port = cls.server.actual_port

    @classmethod
    def tearDownClass(cls):
        cls.server.stop()
        cls.tmp.cleanup()

    def test_full_flow(self):
        server = self.server
        phone = Client(self.port)
        # Unauthenticated control is rejected.
        phone.send({"t": "pointer", "action": "click", "x": 0.5, "y": 0.5})
        err = phone.recv_until("error")
        self.assertEqual(err["code"], "unauthenticated")
        self.assertEqual(self.fake_input.events, [])

        phone.send({"t": "hello", "device": "Roni phone", "app": "1.0.0"})
        hello = phone.recv_until("hello_ok")
        self.assertEqual(hello["screen"], {"w": 1920, "h": 1080})
        self.assertRegex(hello["fingerprint"], r"^[0-9A-F]{4}-[0-9A-F]{4}$")

        code, _ = server.pairing.current()
        phone.send({"t": "pair", "code": "999999" if code != "999999" else "000000",
                    "device": "Roni phone"})
        self.assertEqual(phone.recv_until("error")["code"], "bad_code")
        phone.send({"t": "pair", "code": code, "device": "Roni phone"})
        pair_ok = phone.recv_until("pair_ok")
        token = pair_ok["token"]
        self.assertTrue(token)
        phone.recv_until("status")

        # A second phone is rejected while the first controls (reject-new).
        other = Client(self.port)
        other.send({"t": "auth", "token": token, "device": "Other phone"})
        self.assertEqual(other.recv_until("error")["code"], "busy")
        other.close()

        # Stream: at least one video frame arrives.
        phone.send({"t": "stream", "on": True, "quality": 70, "fps": 15,
                    "scale": 0.5})
        frame = phone.recv_until("V")
        self.assertEqual((frame[1]["w"], frame[1]["h"]), (960, 540))
        self.assertTrue(frame[2].startswith(b"\xff\xd8"))
        phone.send({"t": "stream", "on": False})

        # Input + Bangla text.
        phone.send({"t": "pointer", "action": "click", "x": 0.25, "y": 0.75})
        phone.send({"t": "key", "key": "ctrl+c"})
        phone.send({"t": "text", "text": "আমি বাংলায় লিখি"})
        phone.send({"t": "ping", "ts": 42})
        self.assertEqual(phone.recv_until("pong")["ts"], 42)
        self.assertIn(("pointer", "click", 0.25, 0.75), self.fake_input.events)
        self.assertIn(("key", "ctrl+c"), self.fake_input.events)
        self.assertIn(("text", "আমি বাংলায় লিখি"), self.fake_input.events)

        # Clipboard both ways.
        phone.send({"t": "clipboard_set", "text": "হ্যালো"})
        phone.send({"t": "clipboard_get"})
        self.assertEqual(phone.recv_until("clipboard")["text"], "হ্যালো")

        # Dangerous action without confirm is rejected; with confirm runs.
        phone.send({"t": "action", "name": "shutdown"})
        result = phone.recv_until("action_result")
        self.assertFalse(result["ok"])
        phone.send({"t": "action", "name": "shutdown", "confirm": True})
        result = phone.recv_until("action_result")
        self.assertTrue(result["ok"])
        self.assertIn(("shutdown", True), self.fake_actions.done)

        # Screenshot: saved + sent to phone as file transfer.
        phone.send({"t": "action", "name": "screenshot"})
        result = phone.recv_until("action_result")
        self.assertTrue(result["ok"])
        begin = phone.recv_until("file_begin")
        self.assertTrue(begin["name"].startswith("screenshot-"))
        data = phone.recv()
        self.assertEqual(data, ("D", b"\x89PNG-fake"))
        phone.recv_until("file_end")

        # Upload phone -> laptop (traversal in name is sanitised).
        transfer_id = str(uuid.uuid4())
        content = b"hello mintlink" * 100
        phone.send({"t": "file_begin", "id": transfer_id,
                    "name": "../../notes.txt", "size": len(content)})
        phone.send_data(content[:500])
        phone.send_data(content[500:])
        phone.send({"t": "file_end", "id": transfer_id})
        saved = phone.recv_until("file_saved")
        self.assertEqual(saved["name"], "notes.txt")
        with open(os.path.join(server.downloads, "notes.txt"), "rb") as fh:
            self.assertEqual(fh.read(), content)

        # List + download back; traversal download rejected.
        phone.send({"t": "list_shared"})
        names = [f["name"] for f in phone.recv_until("shared_files")["files"]]
        self.assertIn("notes.txt", names)
        phone.send({"t": "download", "name": "../notes.txt"})
        self.assertEqual(phone.recv_until("file_error")["message"],
                         "That file name is not allowed.")
        phone.send({"t": "download", "name": "notes.txt"})
        begin = phone.recv_until("file_begin")
        self.assertEqual(begin["size"], len(content))
        received = b""
        while len(received) < len(content):
            received += phone.recv()[1]
        phone.recv_until("file_end")
        self.assertEqual(received, content)

        # Disconnect from laptop side, then token auth works again.
        reply = server.control_command("disconnect")
        self.assertTrue(reply["disconnected"])
        kicked = phone.recv_until("kicked")
        self.assertIn("Disconnected", kicked["reason"])
        phone.close()

        phone2 = Client(self.port)
        phone2.send({"t": "auth", "token": token, "device": "Roni phone"})
        self.assertEqual(phone2.recv_until("auth_ok")["screen"]["w"], 1920)
        phone2.recv_until("status")
        phone2.send({"t": "bye"})
        phone2.close()

        # Revoke all: token no longer works.
        server.control_command("revoke_all")
        phone3 = Client(self.port)
        phone3.send({"t": "auth", "token": token, "device": "Roni phone"})
        self.assertEqual(phone3.recv_until("error")["code"], "bad_token")
        phone3.close()


if __name__ == "__main__":
    unittest.main()
