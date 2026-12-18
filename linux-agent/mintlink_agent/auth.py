"""Pairing codes and device tokens.

Pairing code: 6 digits, 5-minute expiry, single use, invalidated after
5 wrong attempts, compared in constant time.
Device token: 32 random bytes, base64url; only its SHA-256 hash is stored.
"""
import base64
import hashlib
import hmac
import json
import os
import secrets
import threading
import time

PAIR_TTL_SECONDS = 300
PAIR_MAX_ATTEMPTS = 5


class PairingManager:
    def __init__(self, clock=time.monotonic):
        self._clock = clock
        self._lock = threading.Lock()
        self._code = None
        self._expires_at = 0.0
        self._attempts = 0

    def new_code(self) -> str:
        with self._lock:
            self._code = "%06d" % secrets.randbelow(1000000)
            self._expires_at = self._clock() + PAIR_TTL_SECONDS
            self._attempts = 0
            return self._code

    def current(self):
        """(code, seconds_left) or (None, 0) if none/expired."""
        with self._lock:
            if self._code is None:
                return None, 0
            left = self._expires_at - self._clock()
            if left <= 0:
                self._code = None
                return None, 0
            return self._code, int(left)

    def verify(self, candidate) -> str:
        """Return 'ok', 'bad_code', 'code_expired' or 'too_many_attempts'."""
        with self._lock:
            if self._code is None:
                return "code_expired"
            if self._clock() > self._expires_at:
                self._code = None
                return "code_expired"
            if not isinstance(candidate, str) or not hmac.compare_digest(candidate, self._code):
                self._attempts += 1
                if self._attempts >= PAIR_MAX_ATTEMPTS:
                    self._code = None
                    return "too_many_attempts"
                return "bad_code"
            self._code = None  # single use
            return "ok"


def _token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


class DeviceStore:
    """Paired-device token hashes in devices.json (mode 0600)."""

    def __init__(self, path):
        self._path = path
        self._lock = threading.Lock()

    def _load(self):
        try:
            with open(self._path, "r", encoding="utf-8") as fh:
                data = json.load(fh)
            return data if isinstance(data, list) else []
        except (OSError, ValueError):
            return []

    def _save(self, devices):
        os.makedirs(os.path.dirname(self._path), exist_ok=True)
        tmp = self._path + ".tmp"
        fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as fh:
            json.dump(devices, fh, indent=2)
        os.replace(tmp, self._path)
        os.chmod(self._path, 0o600)

    def issue_token(self, device_name: str) -> str:
        token = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii").rstrip("=")
        with self._lock:
            devices = self._load()
            devices.append({
                "hash": _token_hash(token),
                "device": str(device_name or "Phone")[:80],
                "created": int(time.time()),
            })
            self._save(devices)
        return token

    def verify_token(self, token) -> bool:
        if not isinstance(token, str) or not token:
            return False
        digest = _token_hash(token)
        with self._lock:
            return any(hmac.compare_digest(digest, d.get("hash", "")) for d in self._load())

    def revoke_all(self) -> int:
        with self._lock:
            count = len(self._load())
            self._save([])
            return count

    def count(self) -> int:
        with self._lock:
            return len(self._load())
