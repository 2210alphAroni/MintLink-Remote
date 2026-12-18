"""Wire framing for MintLink Remote protocol v1 (see docs/PROTOCOL.md)."""
import json
import struct

MAX_FRAME = 16 * 1024 * 1024
_HEADER = struct.Struct(">I")


class ProtocolError(Exception):
    pass


def encode_frame(payload: bytes) -> bytes:
    if len(payload) > MAX_FRAME:
        raise ProtocolError("frame too large")
    return _HEADER.pack(len(payload)) + payload


def encode_json(obj: dict) -> bytes:
    return encode_frame(b"J" + json.dumps(obj, ensure_ascii=False).encode("utf-8"))


def encode_video(jpeg: bytes, width: int, height: int, seq: int, ts_ms: int) -> bytes:
    header = json.dumps({"w": width, "h": height, "seq": seq, "ts": ts_ms}).encode("utf-8")
    return encode_frame(b"V" + struct.pack(">H", len(header)) + header + jpeg)


def encode_data(chunk: bytes) -> bytes:
    return encode_frame(b"D" + chunk)


def decode_video(payload: bytes):
    """Return (header dict, jpeg bytes) for a V payload (without length prefix)."""
    if not payload or payload[:1] != b"V" or len(payload) < 3:
        raise ProtocolError("not a video frame")
    (hlen,) = struct.unpack(">H", payload[1:3])
    header = json.loads(payload[3:3 + hlen].decode("utf-8"))
    return header, payload[3 + hlen:]


class FrameReader:
    """Reads length-prefixed frames from a buffered binary stream."""

    def __init__(self, stream):
        self._stream = stream

    def read_frame(self):
        """Return payload bytes, or None on clean EOF. Raises ProtocolError."""
        raw = self._read_exact(4)
        if raw is None:
            return None
        (length,) = _HEADER.unpack(raw)
        if length > MAX_FRAME:
            raise ProtocolError("announced frame length exceeds 16 MiB")
        if length == 0:
            raise ProtocolError("empty frame")
        payload = self._read_exact(length)
        if payload is None:
            raise ProtocolError("connection closed mid-frame")
        return payload

    def _read_exact(self, n):
        chunks = []
        remaining = n
        while remaining > 0:
            chunk = self._stream.read(remaining)
            if not chunk:
                if not chunks:
                    return None
                raise ProtocolError("connection closed mid-frame")
            chunks.append(chunk)
            remaining -= len(chunk)
        return b"".join(chunks)


def parse_json_frame(payload: bytes) -> dict:
    if not payload or payload[:1] != b"J":
        raise ProtocolError("not a JSON frame")
    obj = json.loads(payload[1:].decode("utf-8"))
    if not isinstance(obj, dict) or "t" not in obj:
        raise ProtocolError("JSON frame without message type")
    return obj
