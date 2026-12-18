"""Paths, TLS certificate generation and fingerprint."""
import hashlib
import os
import socket
import subprocess


def default_config_dir() -> str:
    return os.path.join(os.path.expanduser("~"), ".config", "mintlink")


def downloads_dir() -> str:
    return os.path.join(os.path.expanduser("~"), "Downloads", "MintLink")


def pictures_dir() -> str:
    return os.path.join(os.path.expanduser("~"), "Pictures", "MintLink")


def hostname() -> str:
    return socket.gethostname() or "Linux Mint"


def local_ip() -> str:
    """Best-effort LAN IP (no traffic is sent by UDP connect)."""
    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            sock.connect(("8.8.8.8", 80))
            return sock.getsockname()[0]
        finally:
            sock.close()
    except OSError:
        return "127.0.0.1"


def session_type() -> str:
    value = os.environ.get("XDG_SESSION_TYPE", "").strip().lower()
    if value in ("x11", "wayland"):
        return value
    if os.environ.get("WAYLAND_DISPLAY"):
        return "wayland"
    if os.environ.get("DISPLAY"):
        return "x11"
    return "unknown"


def ensure_certificate(config_dir: str):
    """Generate a self-signed cert with openssl on first run.

    Returns (cert_path, key_path). Private key is mode 0600.
    """
    os.makedirs(config_dir, mode=0o700, exist_ok=True)
    cert = os.path.join(config_dir, "cert.pem")
    key = os.path.join(config_dir, "key.pem")
    if os.path.exists(cert) and os.path.exists(key):
        return cert, key
    cmd = [
        "openssl", "req", "-x509", "-newkey", "rsa:2048",
        "-keyout", key, "-out", cert, "-days", "3650", "-nodes",
        "-subj", "/CN=MintLink Remote",
        "-addext", "subjectAltName=IP:127.0.0.1,DNS:localhost",
    ]
    result = subprocess.run(cmd, capture_output=True, text=True, timeout=60)
    if result.returncode != 0:
        raise RuntimeError("openssl could not create the certificate: "
                           + (result.stderr.strip()[-300:] or "unknown error"))
    os.chmod(key, 0o600)
    os.chmod(cert, 0o644)
    return cert, key


def cert_fingerprint_code(cert_path: str) -> str:
    """Short fingerprint code XXXX-XXXX from SHA-256 of the cert DER."""
    result = subprocess.run(
        ["openssl", "x509", "-in", cert_path, "-outform", "DER"],
        capture_output=True, timeout=30)
    if result.returncode != 0:
        raise RuntimeError("openssl could not read the certificate")
    digest = hashlib.sha256(result.stdout).hexdigest().upper()
    return digest[:4] + "-" + digest[4:8]
