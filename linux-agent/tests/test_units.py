import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from mintlink_agent.auth import DeviceStore, PairingManager  # noqa: E402
from mintlink_agent.files import (find_shared, is_safe_shared_name,  # noqa: E402
                                  sanitise_filename)
from mintlink_agent.input_backend import validate_key_combo  # noqa: E402
from mintlink_agent.protocol import (FrameReader, ProtocolError,  # noqa: E402
                                     decode_video, encode_data, encode_json,
                                     encode_video, parse_json_frame)
import io  # noqa: E402


class FramingTest(unittest.TestCase):
    def test_json_round_trip(self):
        payload = FrameReader(io.BytesIO(encode_json({"t": "ping", "ts": 7}))).read_frame()
        self.assertEqual(parse_json_frame(payload), {"t": "ping", "ts": 7})

    def test_video_round_trip(self):
        frame = encode_video(b"\xff\xd8jpeg", 800, 450, 3, 1234)
        header, jpeg = decode_video(FrameReader(io.BytesIO(frame)).read_frame())
        self.assertEqual((header["w"], header["h"], header["seq"]), (800, 450, 3))
        self.assertEqual(jpeg, b"\xff\xd8jpeg")

    def test_data_and_multiple_frames(self):
        stream = io.BytesIO(encode_data(b"abc") + encode_json({"t": "bye"}))
        reader = FrameReader(stream)
        self.assertEqual(reader.read_frame(), b"Dabc")
        self.assertEqual(parse_json_frame(reader.read_frame())["t"], "bye")
        self.assertIsNone(reader.read_frame())

    def test_oversized_frame_rejected(self):
        import struct
        stream = io.BytesIO(struct.pack(">I", 17 * 1024 * 1024) + b"J{}")
        with self.assertRaises(ProtocolError):
            FrameReader(stream).read_frame()


class PairingTest(unittest.TestCase):
    def test_single_use(self):
        pm = PairingManager()
        code = pm.new_code()
        self.assertEqual(len(code), 6)
        self.assertEqual(pm.verify(code), "ok")
        self.assertEqual(pm.verify(code), "code_expired")

    def test_expiry(self):
        now = [1000.0]
        pm = PairingManager(clock=lambda: now[0])
        code = pm.new_code()
        now[0] += 301
        self.assertEqual(pm.verify(code), "code_expired")

    def test_rate_limit_invalidates(self):
        pm = PairingManager()
        code = pm.new_code()
        wrong = "000000" if code != "000000" else "111111"
        for _ in range(4):
            self.assertEqual(pm.verify(wrong), "bad_code")
        self.assertEqual(pm.verify(wrong), "too_many_attempts")
        self.assertEqual(pm.verify(code), "code_expired")


class TokenTest(unittest.TestCase):
    def test_hash_only_storage_and_verify(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "devices.json")
            store = DeviceStore(path)
            token = store.issue_token("Roni phone")
            self.assertTrue(store.verify_token(token))
            self.assertFalse(store.verify_token(token + "x"))
            self.assertFalse(store.verify_token(""))
            with open(path) as fh:
                self.assertNotIn(token, fh.read())
            self.assertEqual(oct(os.stat(path).st_mode)[-3:], "600")
            self.assertEqual(store.revoke_all(), 1)
            self.assertFalse(store.verify_token(token))


class KeyValidationTest(unittest.TestCase):
    def test_valid(self):
        for combo in ["ctrl+c", "ctrl+shift+t", "alt+Tab", "super+d", "Return",
                      "Escape", "F5", "ctrl+alt+Delete", "a", "shift+Insert",
                      "XF86AudioPlay"]:
            self.assertTrue(validate_key_combo(combo), combo)

    def test_invalid(self):
        for combo in ["", "ctrl+", "+c", "ctrl++c", "ctrl+rm -rf", "ctrl+c;reboot",
                      "meta+c", "ctrl+ctrl+c", "ctrl+$(id)", "c d", None, 42,
                      "ctrl+alt+shift+super+hyper+x", "F99"]:
            self.assertFalse(validate_key_combo(combo), repr(combo))


class FilenameTest(unittest.TestCase):
    def test_sanitise(self):
        self.assertEqual(sanitise_filename("../../etc/passwd"), "passwd")
        self.assertEqual(sanitise_filename("a/b\\c.txt"), "c.txt")
        self.assertEqual(sanitise_filename("...hidden"), "hidden")
        self.assertEqual(sanitise_filename(""), "file")
        self.assertEqual(sanitise_filename("photo (1).jpg"), "photo (1).jpg")

    def test_traversal_rejected_for_download(self):
        for name in ["../secret", "a/b.txt", "a\\b.txt", "..", ".", "", None]:
            self.assertFalse(is_safe_shared_name(name), repr(name))
        self.assertTrue(is_safe_shared_name("photo.jpg"))
        with tempfile.TemporaryDirectory() as tmp:
            with open(os.path.join(tmp, "ok.txt"), "w") as fh:
                fh.write("x")
            self.assertIsNotNone(find_shared([tmp], "ok.txt"))
            self.assertIsNone(find_shared([tmp], "../ok.txt"))


if __name__ == "__main__":
    unittest.main()
