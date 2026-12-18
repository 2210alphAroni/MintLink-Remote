"""MintLink Remote agent server.

One authenticated phone controls at a time: a second phone that tries to
pair or authenticate while one is connected is rejected with a clear
"busy" error (the connected phone is never kicked by another phone; only
the laptop user can disconnect it from the agent window).
"""
import datetime
import hashlib
import json
import os
import secrets
import socket
import ssl
import threading
import time
import traceback
import uuid

from . import CONTROL_PORT, DEFAULT_PORT, DISCOVERY_PORT, VERSION, config
from .actions import DANGEROUS, KNOWN, SystemActions
from .auth import DeviceStore, PairingManager
from .capture import CaptureError, XlibCapture
from .clipboard import MAX_CLIPBOARD_BYTES, ClipboardError, XClipboard
from .discovery import DiscoveryResponder
from .files import (MAX_FILE_SIZE, collision_free_path, find_shared,
                    is_safe_shared_name, list_shared, sanitise_filename)
from .input_backend import InputError, XdotoolInput
from .protocol import (FrameReader, ProtocolError, encode_data, encode_json,
                       encode_video, parse_json_frame)

CHUNK = 64 * 1024
INTERNAL_MESSAGE = ("The laptop hit an internal error. Check the MintLink "
                    "window / agent.log.")
# A phone whose pair_ok reply was lost may retry with the same (already
# consumed) code + device name for this long and get the same token back.
PAIR_RETRY_TTL_SECONDS = 60


class Connection:
    def __init__(self, server, sock, addr):
        self.server = server
        self.sock = sock
        self.addr = addr
        self.authenticated = False
        self.device = None
        self.alive = True
        self._send_lock = threading.Lock()
        self.stream = {"on": False, "quality": 70, "fps": 15, "scale": 0.75}
        self._stream_thread = None
        self.upload = None  # dict: id, name, size, received, fh, tmp_path
        # Set when a specific close reason (error/kicked) was already
        # recorded, so generic disconnect handling does not overwrite it.
        self._close_event_recorded = False

    def send_json(self, obj):
        self.send_raw(encode_json(obj))

    def send_error(self, code, message):
        try:
            self.send_json({"t": "error", "code": code, "message": message})
        except Exception as exc:  # best effort; never silent, never fatal
            self.server._log("Could not send %s error to %s: %s: %s"
                             % (code, self.server._addr_label(self),
                                type(exc).__name__, exc))

    def send_raw(self, data):
        with self._send_lock:
            self.sock.sendall(data)

    def close(self):
        self.alive = False
        self.stream["on"] = False
        try:
            self.sock.shutdown(socket.SHUT_RDWR)
        except OSError:
            pass
        try:
            self.sock.close()
        except OSError:
            pass


class MintLinkServer:
    def __init__(self, config_dir=None, host="0.0.0.0", port=DEFAULT_PORT,
                 control_port=CONTROL_PORT, discovery_port=DISCOVERY_PORT,
                 capture=None, input_backend=None, clipboard=None,
                 actions=None, downloads=None, pictures=None):
        self.config_dir = config_dir or config.default_config_dir()
        self.host = host
        self.port = port
        self.control_port = control_port
        self.discovery_port = discovery_port
        self.downloads = downloads or config.downloads_dir()
        self.pictures = pictures or config.pictures_dir()
        os.makedirs(self.config_dir, mode=0o700, exist_ok=True)
        os.makedirs(self.downloads, exist_ok=True)
        os.makedirs(self.pictures, exist_ok=True)

        self.capture = capture if capture is not None else XlibCapture()
        self.clipboard = clipboard if clipboard is not None else XClipboard()
        self.input = input_backend if input_backend is not None \
            else XdotoolInput(self.capture, self.clipboard)
        self.actions = actions if actions is not None else SystemActions()

        self.pairing = PairingManager()
        self.devices = DeviceStore(os.path.join(self.config_dir, "devices.json"))
        cert, key = config.ensure_certificate(self.config_dir)
        self.fingerprint = config.cert_fingerprint_code(cert)
        self._ssl = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        self._ssl.minimum_version = ssl.TLSVersion.TLSv1_2
        self._ssl.load_cert_chain(cert, key)

        self._lock = threading.Lock()
        self._controller = None
        self._connections = set()
        # Diagnostics: append-only log in the config dir plus the most
        # recent phone event, shown in the MintLink window via status.
        # Neither ever contains a pairing code or a device token.
        self._log_path = os.path.join(self.config_dir, "agent.log")
        self._log_lock = threading.Lock()
        self._event_lock = threading.Lock()
        self.last_event = ""
        # Idempotent pairing retries, memory only:
        # sha256(code + device name) -> (token, monotonic expiry).
        self._pair_retries = {}
        self._pair_retry_lock = threading.Lock()
        self._stop = threading.Event()
        self._listen_sock = None
        self._control_sock = None
        self._discovery = None
        self.actual_port = None
        self.actual_control_port = None
        self.pairing.new_code()

    # -- diagnostics (agent.log + last_event) ------------------------------
    # Logging must never crash the server, and must never contain a
    # pairing code or a device token: callers only pass result words,
    # device names and addresses.
    def _log(self, message):
        try:
            stamp = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
            with self._log_lock:
                fd = os.open(self._log_path,
                             os.O_WRONLY | os.O_CREAT | os.O_APPEND, 0o600)
                with os.fdopen(fd, "a", encoding="utf-8") as fh:
                    fh.write("%s %s\n" % (stamp, message))
        except Exception:
            pass

    def _log_exception(self, context):
        """Log the active exception with its full traceback."""
        try:
            detail = traceback.format_exc().rstrip()
        except Exception:
            detail = "(traceback unavailable)"
        self._log("%s\n%s" % (context, detail))

    def _set_event(self, text):
        try:
            stamp = datetime.datetime.now().strftime("%H:%M:%S")
            with self._event_lock:
                self.last_event = "%s %s" % (stamp, text)
        except Exception:
            pass

    def _event(self, event_text, log_text=None):
        """Record the last phone event for the window, and log it."""
        self._set_event(event_text)
        self._log(log_text if log_text is not None else event_text)

    @staticmethod
    def _device_label(msg):
        device = msg.get("device") if isinstance(msg, dict) else None
        if not isinstance(device, str) or not device.strip():
            return "Phone"
        return device.replace("\r", " ").replace("\n", " ").strip()[:80]

    @staticmethod
    def _addr_label(conn):
        try:
            return "%s:%s" % (conn.addr[0], conn.addr[1])
        except Exception:
            return "unknown address"

    # -- lifecycle --------------------------------------------------------
    def warnings(self):
        result = []
        for backend in (self.capture, self.input, self.clipboard):
            result.extend(getattr(backend, "warnings", []) or [])
        if config.session_type() == "wayland" and not any(
                "Wayland" in w for w in result):
            result.append("This laptop is using a Wayland session; screen "
                          "view and control need the X11 (default) session.")
        if self._discovery is not None and self._discovery.error:
            result.append(self._discovery.error +
                          " The phone can still connect by typing the IP address.")
        return result

    def start(self):
        try:
            self._listen_sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            self._listen_sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            self._listen_sock.bind((self.host, self.port))
            self._listen_sock.listen(8)
            self._listen_sock.settimeout(0.5)
            self.actual_port = self._listen_sock.getsockname()[1]
            self._start_control()
            if self.discovery_port:
                self._discovery = DiscoveryResponder(self.discovery_port,
                                                     self.actual_port)
                self._discovery.start()
            threading.Thread(target=self._accept_loop, daemon=True,
                             name="mintlink-accept").start()
        except Exception:
            self._log_exception("Server failed to start")
            raise
        self._log("Server start: MintLink Remote %s, port %s, control "
                  "port %s, session %s" % (VERSION, self.actual_port,
                                           self.actual_control_port,
                                           config.session_type()))
        return self

    def stop(self):
        self._log("Server stop")
        self._stop.set()
        if self._discovery:
            self._discovery.stop()
        for conn in list(self._connections):
            conn.close()
        for sock in (self._listen_sock, self._control_sock):
            if sock is not None:
                try:
                    sock.close()
                except OSError:
                    pass

    def serve_forever(self):
        self.start()
        try:
            while not self._stop.is_set():
                time.sleep(0.5)
        except KeyboardInterrupt:
            pass
        finally:
            self.stop()

    # -- control socket (GUI / CLI, loopback + token file) -----------------
    def _start_control(self):
        token_path = os.path.join(self.config_dir, "control.token")
        token = secrets.token_urlsafe(32)
        fd = os.open(token_path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w") as fh:
            fh.write(token)
        os.chmod(token_path, 0o600)
        self._control_token = token
        self._control_sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self._control_sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self._control_sock.bind(("127.0.0.1", self.control_port))
        self._control_sock.listen(4)
        self._control_sock.settimeout(0.5)
        self.actual_control_port = self._control_sock.getsockname()[1]
        port_path = os.path.join(self.config_dir, "control.port")
        fd = os.open(port_path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w") as fh:
            fh.write(str(self.actual_control_port))
        threading.Thread(target=self._control_loop, daemon=True,
                         name="mintlink-control").start()

    def _control_loop(self):
        while not self._stop.is_set():
            try:
                client, _ = self._control_sock.accept()
            except socket.timeout:
                continue
            except OSError as exc:
                if not self._stop.is_set():
                    self._log("Control socket accept failed: %s: %s"
                              % (type(exc).__name__, exc))
                break
            threading.Thread(target=self._handle_control, args=(client,),
                             daemon=True).start()

    def _handle_control(self, client):
        try:
            client.settimeout(5)
            data = b""
            while b"\n" not in data and len(data) < 8192:
                chunk = client.recv(4096)
                if not chunk:
                    break
                data += chunk
            request = json.loads(data.decode("utf-8") or "{}")
            if not isinstance(request, dict) or \
                    request.get("token") != self._control_token:
                self._log("Control request rejected: bad control token")
                reply = {"ok": False, "message": "Bad control token."}
            else:
                try:
                    reply = self.control_command(request.get("cmd", ""))
                except Exception:
                    self._log_exception("Control command %r failed"
                                        % (request.get("cmd", ""),))
                    self._set_event("Internal error on the laptop "
                                    "(see agent.log)")
                    reply = {"ok": False, "message": INTERNAL_MESSAGE}
            client.sendall((json.dumps(reply) + "\n").encode("utf-8"))
        except (OSError, ValueError) as exc:
            self._log("Control request failed: %s: %s"
                      % (type(exc).__name__, exc))
        except Exception:
            self._log_exception("Control request failed unexpectedly")
        finally:
            try:
                client.close()
            except OSError:
                pass

    def control_command(self, cmd):
        if cmd == "status":
            code, left = self.pairing.current()
            with self._lock:
                self._clear_stale_controller_locked()
                connected = self._controller.device if self._controller else None
            return {"ok": True, "name": config.hostname(), "ip": config.local_ip(),
                    "port": self.actual_port, "version": VERSION,
                    "fingerprint": self.fingerprint, "pair_code": code,
                    "pair_seconds_left": left, "connected": connected,
                    "paired_count": self.devices.count(),
                    "last_event": self.last_event,
                    "session": config.session_type(), "warnings": self.warnings()}
        if cmd == "new_code":
            code = self.pairing.new_code()  # the code itself is never logged
            self._log("New pairing code created from the laptop")
            return {"ok": True, "pair_code": code, "pair_seconds_left": 300}
        if cmd == "disconnect":
            return {"ok": True, "disconnected": self.disconnect_controller(
                "Disconnected from the laptop")}
        if cmd == "revoke_all":
            count = self.devices.revoke_all()
            with self._pair_retry_lock:
                self._pair_retries.clear()  # revoked tokens stay revoked
            self._log("All paired phones removed from the laptop (%d)"
                      % count)
            self.disconnect_controller("Paired phones were removed on the laptop")
            return {"ok": True, "revoked": count}
        self._log("Unknown control command: %r" % (cmd,))
        return {"ok": False, "message": "Unknown command."}

    def _clear_stale_controller_locked(self):
        """Caller must hold self._lock. Drop a dead controller claim."""
        if self._controller is not None and not self._controller.alive:
            self._controller = None

    def disconnect_controller(self, reason):
        with self._lock:
            controller, self._controller = self._controller, None
        if controller is None:
            self._log("Disconnect requested from the laptop, but no phone "
                      "is connected")
            return False
        device = controller.device or "Phone"
        controller._close_event_recorded = True
        self._event("%s was disconnected from the laptop" % device,
                    "Disconnect from laptop: device=%s addr=%s reason=%s"
                    % (device, self._addr_label(controller), reason))
        try:
            controller.send_json({"t": "kicked", "reason": reason})
        except Exception as exc:
            self._log("Could not send kicked message to %s: %s: %s"
                      % (device, type(exc).__name__, exc))
        controller.close()
        return True

    # -- phone connections --------------------------------------------------
    def _accept_loop(self):
        while not self._stop.is_set():
            try:
                raw, addr = self._listen_sock.accept()
            except socket.timeout:
                continue
            except OSError as exc:
                if not self._stop.is_set():
                    self._log("Accept failed: %s: %s"
                              % (type(exc).__name__, exc))
                break
            threading.Thread(target=self._handle_client, args=(raw, addr),
                             daemon=True).start()

    def _handle_client(self, raw, addr):
        conn = None
        try:
            raw.settimeout(30)
            sock = self._ssl.wrap_socket(raw, server_side=True)
            sock.settimeout(None)
            conn = Connection(self, sock, addr)
            with self._lock:
                self._connections.add(conn)
            self._log("Connection opened from %s" % self._addr_label(conn))
            reader = FrameReader(sock.makefile("rb"))
            while conn.alive and not self._stop.is_set():
                payload = reader.read_frame()
                if payload is None:
                    break
                kind = payload[:1]
                if kind == b"D":
                    try:
                        self._on_file_data(conn, payload[1:])
                    except Exception:
                        # Logged with traceback, phone told, connection
                        # stays usable; never a silent death.
                        self._log_exception(
                            "File data handling failed for %s"
                            % self._addr_label(conn))
                        self._set_event("Internal error on the laptop "
                                        "while receiving a file "
                                        "(see agent.log)")
                        if conn.upload is not None:
                            self._discard_upload(conn)
                        conn.send_error("internal", INTERNAL_MESSAGE)
                elif kind == b"J":
                    try:
                        msg = parse_json_frame(payload)
                    except Exception as exc:
                        self._log("Bad JSON frame from %s: %s: %s"
                                  % (self._addr_label(conn),
                                     type(exc).__name__, exc))
                        conn._close_event_recorded = True
                        self._set_event("A phone sent something the "
                                        "laptop could not understand")
                        conn.send_error("bad_frame",
                                        "That message was not understood.")
                        break
                    try:
                        keep_open = self._on_message(conn, msg)
                    except Exception:
                        # _on_message already guards itself; this is the
                        # belt-and-braces path so nothing escapes silent.
                        self._log_exception(
                            "Message handling failed for %s"
                            % self._addr_label(conn))
                        self._set_event("Internal error on the laptop "
                                        "(see agent.log)")
                        conn.send_error("internal", INTERNAL_MESSAGE)
                        keep_open = True
                    if not keep_open:
                        break
                else:
                    self._log("Unknown frame type from %s"
                              % self._addr_label(conn))
                    conn._close_event_recorded = True
                    self._set_event("A phone sent something the laptop "
                                    "could not understand")
                    conn.send_error("bad_frame", "Unknown frame type.")
                    break
        except (OSError, ssl.SSLError, ProtocolError, ValueError) as exc:
            # Includes TLS handshake failures and dropped connections:
            # expected on a LAN, but never silent any more.
            where = self._addr_label(conn) if conn is not None \
                else "%s:%s" % (addr[0], addr[1])
            self._log("Connection from %s ended with error: %s: %s"
                      % (where, type(exc).__name__, exc))
            if conn is not None and not conn._close_event_recorded:
                conn._close_event_recorded = True
                device = conn.device or "A phone"
                self._set_event("%s connection dropped (%s)"
                                % (device, type(exc).__name__))
        except Exception:
            self._log_exception("Connection handling failed unexpectedly "
                                "for %s:%s" % (addr[0], addr[1]))
            if conn is not None:
                conn._close_event_recorded = True
                self._set_event("Internal error on the laptop "
                                "(see agent.log)")
                conn.send_error("internal", INTERNAL_MESSAGE)
        finally:
            if conn is not None:
                self._cleanup(conn)
                conn.close()
            else:
                try:
                    raw.close()
                except OSError:
                    pass

    def _cleanup(self, conn):
        with self._lock:
            self._connections.discard(conn)
            if self._controller is conn:
                self._controller = None
        if conn.upload is not None:
            self._discard_upload(conn)
        device = conn.device or "Phone"
        self._log("Disconnect: device=%s addr=%s authenticated=%s"
                  % (device, self._addr_label(conn), conn.authenticated))
        if not conn._close_event_recorded:
            if conn.authenticated:
                self._set_event("%s disconnected" % device)
            else:
                self._set_event("A phone disconnected before pairing")

    def _is_busy(self, conn):
        """True if another live phone controls; clears a stale claim."""
        with self._lock:
            self._clear_stale_controller_locked()
            return self._controller is not None \
                and self._controller is not conn

    def _claim_controller(self, conn, device):
        """Reject-new: only one authenticated phone at a time."""
        with self._lock:
            self._clear_stale_controller_locked()
            if self._controller is not None and self._controller is not conn:
                return False
            self._controller = conn
            conn.authenticated = True
            conn.device = str(device or "Phone") \
                .replace("\r", " ").replace("\n", " ")[:80]
            return True

    def _release_controller(self, conn):
        """Undo a claim (e.g. token issuing failed after claiming)."""
        with self._lock:
            if self._controller is conn:
                self._controller = None
        conn.authenticated = False

    def _busy(self, conn):
        with self._lock:
            self._clear_stale_controller_locked()
            other = self._controller.device if self._controller else "another phone"
        conn.send_error("busy", "%s is already connected. Disconnect it on "
                                "the laptop first, then try again." % other)

    # -- messages -------------------------------------------------------------
    def _on_message(self, conn, msg):
        """Return False to close the connection.

        Any unexpected exception is logged with a traceback, recorded as
        the last event, and answered with an "internal" error (best
        effort); the connection stays usable if possible.
        """
        kind = msg.get("t") if isinstance(msg, dict) else None
        try:
            return self._dispatch_message(conn, msg)
        except Exception:
            if kind == "pair":
                context = "Pair attempt result=internal device=%s addr=%s" % (
                    self._device_label(msg), self._addr_label(conn))
            elif kind == "auth":
                context = "Auth attempt result=internal device=%s addr=%s" % (
                    self._device_label(msg), self._addr_label(conn))
            elif kind == "hello":
                context = "Hello result=internal device=%s addr=%s" % (
                    self._device_label(msg), self._addr_label(conn))
            else:
                context = "Message %r failed unexpectedly for %s" % (
                    kind, self._addr_label(conn))
            self._log_exception(context)
            self._set_event("Internal error on the laptop (see agent.log)")
            conn.send_error("internal", INTERNAL_MESSAGE)
            return True

    def _dispatch_message(self, conn, msg):
        kind = msg.get("t")
        if kind == "hello":
            device = self._device_label(msg)
            app = msg.get("app")
            self._event(
                "%s is trying to connect (hello)" % device,
                "Hello from device=%s addr=%s app=%s"
                % (device, self._addr_label(conn),
                   app if isinstance(app, str) else "unknown"))
            conn.send_json({
                "t": "hello_ok", "name": config.hostname(), "version": VERSION,
                "session": config.session_type(),
                "screen": self.capture.screen_size(),
                "fingerprint": self.fingerprint, "warnings": self.warnings()})
            return True
        if kind == "pair":
            return self._on_pair(conn, msg)
        if kind == "auth":
            return self._on_auth(conn, msg)
        if kind == "bye":
            self._log("Bye from device=%s addr=%s"
                      % (conn.device or "Phone", self._addr_label(conn)))
            return False
        if not conn.authenticated:
            self._event(
                "A phone tried to control the laptop before pairing",
                "Unauthenticated %r message from addr=%s"
                % (kind, self._addr_label(conn)))
            conn.send_error("unauthenticated",
                            "Pair or sign in with a paired phone first.")
            return True
        try:
            self._on_control(conn, msg)
        except (InputError, ClipboardError, CaptureError) as exc:
            self._log("Control %r failed for %s: %s"
                      % (kind, conn.device or "Phone", exc))
            conn.send_error("failed", str(exc))
        except (ValueError, TypeError, KeyError) as exc:
            self._log("Control %r was not understood from %s: %s: %s"
                      % (kind, conn.device or "Phone",
                         type(exc).__name__, exc))
            conn.send_error("bad_request", "That request was not understood.")
        return True

    # -- idempotent pairing retries (memory only) ---------------------------
    @staticmethod
    def _pair_retry_key(code, device_name):
        if not isinstance(code, str) or not code:
            return None
        return hashlib.sha256((code + device_name).encode("utf-8")).hexdigest()

    def _pair_retry_lookup(self, key):
        """Same token for a same code+device retry within the TTL, else None."""
        if key is None:
            return None
        now = time.monotonic()
        with self._pair_retry_lock:
            expired = [k for k, (_t, expiry) in self._pair_retries.items()
                       if expiry <= now]
            for k in expired:
                del self._pair_retries[k]
            entry = self._pair_retries.get(key)
            return entry[0] if entry is not None else None

    def _pair_retry_remember(self, key, token):
        if key is None:
            return
        with self._pair_retry_lock:
            self._pair_retries[key] = (
                token, time.monotonic() + PAIR_RETRY_TTL_SECONDS)

    def _pair_busy(self, conn, device):
        self._event(
            "Pairing from %s was refused: another phone is connected"
            % device,
            "Pair attempt result=busy device=%s addr=%s"
            % (device, self._addr_label(conn)))
        self._busy(conn)
        return True

    def _on_pair(self, conn, msg):
        device = self._device_label(msg)
        raw_device = msg.get("device")
        device_name = raw_device if isinstance(raw_device, str) \
            and raw_device else "Phone"
        retry_key = self._pair_retry_key(msg.get("code"), device_name)

        # Idempotent retry: this code+device already paired moments ago
        # (its pair_ok may have been lost). Return the same token even
        # though the single-use code is consumed.
        retry_token = self._pair_retry_lookup(retry_key)
        if retry_token is not None:
            if self._is_busy(conn):
                return self._pair_busy(conn, device)
            if not self._claim_controller(conn, device):
                return self._pair_busy(conn, device)
            self._event(
                "Pairing succeeded for %s (retry, same token)" % device,
                "Pair attempt result=ok (idempotent retry) device=%s "
                "addr=%s" % (device, self._addr_label(conn)))
            conn.send_json({"t": "pair_ok", "token": retry_token})
            self._send_status(conn)
            return True

        if self._is_busy(conn):  # before consuming the single-use code
            return self._pair_busy(conn, device)
        result = self.pairing.verify(msg.get("code"))
        if result != "ok":
            messages = {
                "bad_code": "Wrong pairing code. Check the laptop screen and try again.",
                "code_expired": "The pairing code has expired. Tap New code on the laptop.",
                "too_many_attempts": "Too many wrong codes. Tap New code on the laptop.",
            }
            log_results = {"bad_code": "bad_code",
                           "code_expired": "expired",
                           "too_many_attempts": "too_many"}
            event_texts = {
                "bad_code": "Pairing failed for %s: wrong code" % device,
                "code_expired": "Pairing failed for %s: code expired" % device,
                "too_many_attempts": "Pairing failed for %s: too many "
                                     "wrong codes" % device,
            }
            self._event(
                event_texts[result],
                "Pair attempt result=%s device=%s addr=%s"
                % (log_results[result], device, self._addr_label(conn)))
            conn.send_error(result, messages[result])
            return True
        # Claim first, then issue: a token is only created for a phone
        # that actually became the controller.
        if not self._claim_controller(conn, device):
            return self._pair_busy(conn, device)
        try:
            token = self.devices.issue_token(device)
        except Exception:
            self._release_controller(conn)
            self._log_exception(
                "Pair attempt result=internal device=%s addr=%s "
                "(issuing the device token failed)"
                % (device, self._addr_label(conn)))
            self._set_event("Pairing failed for %s: internal error on "
                            "the laptop (see agent.log)" % device)
            conn.send_error("internal", INTERNAL_MESSAGE)
            return True
        # Remember before replying, so a lost pair_ok can be retried.
        self._pair_retry_remember(retry_key, token)
        self._event(
            "Pairing succeeded for %s" % device,
            "Pair attempt result=ok device=%s addr=%s"
            % (device, self._addr_label(conn)))
        conn.send_json({"t": "pair_ok", "token": token})
        self._send_status(conn)
        return True

    def _on_auth(self, conn, msg):
        device = self._device_label(msg)
        if not self.devices.verify_token(msg.get("token")):
            self._event(
                "Sign-in failed for %s: phone is not paired" % device,
                "Auth attempt result=bad_token device=%s addr=%s"
                % (device, self._addr_label(conn)))
            conn.send_error("bad_token",
                            "This phone is not paired anymore. Pair again "
                            "with the code on the laptop.")
            return True
        if not self._claim_controller(conn, device):
            self._event(
                "Sign-in from %s was refused: another phone is connected"
                % device,
                "Auth attempt result=busy device=%s addr=%s"
                % (device, self._addr_label(conn)))
            self._busy(conn)
            return True
        self._event(
            "%s connected (paired phone)" % device,
            "Auth attempt result=ok device=%s addr=%s"
            % (device, self._addr_label(conn)))
        conn.send_json({"t": "auth_ok", "screen": self.capture.screen_size(),
                        "session": config.session_type()})
        self._send_status(conn)
        return True

    def _send_status(self, conn):
        conn.send_json({"t": "status", "connected": conn.device,
                        "session": config.session_type(),
                        "warnings": self.warnings()})

    def _on_control(self, conn, msg):
        kind = msg.get("t")
        if kind == "ping":
            conn.send_json({"t": "pong", "ts": msg.get("ts")})
        elif kind == "stream":
            self._on_stream(conn, msg)
        elif kind == "pointer":
            self.input.pointer(msg.get("action"), msg.get("x", 0), msg.get("y", 0))
        elif kind == "pointer_rel":
            self.input.pointer_rel(msg.get("dx", 0), msg.get("dy", 0))
        elif kind == "scroll":
            self.input.scroll(msg.get("dy", 0), msg.get("x"), msg.get("y"))
        elif kind == "key":
            self.input.key(msg.get("key"))
        elif kind == "text":
            self.input.text(msg.get("text", ""))
        elif kind == "clipboard_set":
            text = msg.get("text", "")
            if not isinstance(text, str) or \
                    len(text.encode("utf-8")) > MAX_CLIPBOARD_BYTES:
                conn.send_error("too_large", "Clipboard text is larger than 1 MiB.")
            else:
                self.clipboard.set(text)
        elif kind == "clipboard_get":
            conn.send_json({"t": "clipboard", "text": self.clipboard.get()})
        elif kind == "action":
            self._on_action(conn, msg)
        elif kind == "file_begin":
            self._on_file_begin(conn, msg)
        elif kind == "file_end":
            self._on_file_end(conn, msg)
        elif kind == "list_shared":
            conn.send_json({"t": "shared_files", "files": list_shared(
                [self.downloads, self.pictures])})
        elif kind == "download":
            self._on_download(conn, msg)
        else:
            self._log("Unknown message type %r from %s"
                      % (kind, conn.device or "Phone"))
            conn.send_error("unknown", "Unknown message type: %s" % kind)

    # -- streaming -------------------------------------------------------------
    def _on_stream(self, conn, msg):
        if not msg.get("on"):
            conn.stream["on"] = False
            return
        if not getattr(self.capture, "available", True):
            warnings = getattr(self.capture, "warnings", [])
            self._log("Stream refused for %s: screen capture unavailable"
                      % (conn.device or "Phone"))
            conn.send_error("no_screen", warnings[0] if warnings
                            else "Screen capture is not available on this laptop.")
            return
        conn.stream.update({
            "on": True,
            "quality": min(92, max(30, int(msg.get("quality", 70)))),
            "fps": min(30, max(1, int(msg.get("fps", 15)))),
            "scale": min(1.0, max(0.4, float(msg.get("scale", 0.75)))),
        })
        if conn._stream_thread is None or not conn._stream_thread.is_alive():
            conn._stream_thread = threading.Thread(
                target=self._stream_loop, args=(conn,), daemon=True,
                name="mintlink-stream")
            conn._stream_thread.start()

    def _stream_loop(self, conn):
        seq = 0
        while conn.alive and conn.stream["on"] and not self._stop.is_set():
            started = time.monotonic()
            try:
                jpeg, width, height = self.capture.capture_jpeg(
                    conn.stream["scale"], conn.stream["quality"])
            except CaptureError as exc:
                self._log("Stream capture failed for %s: %s"
                          % (conn.device or "Phone", exc))
                conn.send_error("no_screen", str(exc))
                conn.stream["on"] = False
                return
            except Exception:
                self._log_exception("Stream capture failed unexpectedly "
                                    "for %s" % (conn.device or "Phone"))
                self._set_event("Internal error on the laptop while "
                                "streaming the screen (see agent.log)")
                conn.send_error("internal", INTERNAL_MESSAGE)
                conn.stream["on"] = False
                return
            seq += 1
            try:
                conn.send_raw(encode_video(jpeg, width, height, seq,
                                           int(time.time() * 1000)))
            except OSError as exc:
                self._log("Stream send failed for %s: %s: %s"
                          % (conn.device or "Phone",
                             type(exc).__name__, exc))
                conn.close()
                return
            except Exception:
                self._log_exception("Stream send failed unexpectedly "
                                    "for %s" % (conn.device or "Phone"))
                conn.stream["on"] = False
                return
            # Adaptive: sleep only the time left in this frame's budget;
            # if capture fell behind, the next frame starts at once and
            # missed frames are skipped, never queued.
            interval = 1.0 / max(1, conn.stream["fps"])
            remaining = interval - (time.monotonic() - started)
            if remaining > 0:
                time.sleep(remaining)

    # -- actions -----------------------------------------------------------------
    def _on_action(self, conn, msg):
        name = msg.get("name")
        if name not in KNOWN:
            self._log("Unknown action %r from %s"
                      % (name, conn.device or "Phone"))
            conn.send_json({"t": "action_result", "name": name, "ok": False,
                            "message": "Unknown action."})
            return
        if name in DANGEROUS and msg.get("confirm") is not True:
            conn.send_json({"t": "action_result", "name": name, "ok": False,
                            "message": "This action needs confirmation on "
                                       "the phone first."})
            return
        if name == "screenshot":
            self._do_screenshot(conn)
            return
        ok, message = self.actions.do(name, confirm=msg.get("confirm") is True)
        conn.send_json({"t": "action_result", "name": name, "ok": bool(ok),
                        "message": message})

    def _do_screenshot(self, conn):
        try:
            png = self.capture.capture_png()
        except CaptureError as exc:
            self._log("Screenshot failed for %s: %s"
                      % (conn.device or "Phone", exc))
            conn.send_json({"t": "action_result", "name": "screenshot",
                            "ok": False, "message": str(exc)})
            return
        stamp = datetime.datetime.now().strftime("%Y%m%d-%H%M%S")
        name = "screenshot-%s.png" % stamp
        path = collision_free_path(self.pictures, name)
        with open(path, "wb") as fh:
            fh.write(png)
        conn.send_json({"t": "action_result", "name": "screenshot", "ok": True,
                        "message": "Screenshot saved to ~/Pictures/MintLink/ "
                                   "and sent to your phone."})
        self._send_file(conn, os.path.basename(path), png)

    # -- file transfer -------------------------------------------------------------
    def _send_file(self, conn, name, data=None, path=None):
        size = len(data) if data is not None else os.path.getsize(path)
        transfer_id = str(uuid.uuid4())
        conn.send_json({"t": "file_begin", "id": transfer_id,
                        "name": name, "size": size})
        if data is not None:
            for i in range(0, len(data), CHUNK):
                conn.send_raw(encode_data(data[i:i + CHUNK]))
        else:
            with open(path, "rb") as fh:
                while True:
                    chunk = fh.read(CHUNK)
                    if not chunk:
                        break
                    conn.send_raw(encode_data(chunk))
        conn.send_json({"t": "file_end", "id": transfer_id})

    def _on_download(self, conn, msg):
        name = msg.get("name")
        if not is_safe_shared_name(name):
            conn.send_json({"t": "file_error", "id": msg.get("id"),
                            "message": "That file name is not allowed."})
            return
        path = find_shared([self.downloads, self.pictures], name)
        if path is None:
            conn.send_json({"t": "file_error", "id": msg.get("id"),
                            "message": "That file is not in the shared folders."})
            return
        if os.path.getsize(path) > MAX_FILE_SIZE:
            conn.send_json({"t": "file_error", "id": msg.get("id"),
                            "message": "That file is larger than 200 MiB."})
            return
        self._send_file(conn, name, path=path)

    def _on_file_begin(self, conn, msg):
        if conn.upload is not None:
            self._discard_upload(conn)
        size = msg.get("size")
        if not isinstance(size, int) or size < 0 or size > MAX_FILE_SIZE:
            conn.send_json({"t": "file_error", "id": msg.get("id"),
                            "message": "File is larger than 200 MiB."})
            return
        name = sanitise_filename(msg.get("name"))
        tmp_path = os.path.join(self.downloads, ".upload-%s.part" % uuid.uuid4())
        conn.upload = {"id": msg.get("id"), "name": name, "size": size,
                       "received": 0, "tmp_path": tmp_path,
                       "fh": open(tmp_path, "wb")}

    def _on_file_data(self, conn, chunk):
        if not conn.authenticated or conn.upload is None:
            return
        upload = conn.upload
        upload["received"] += len(chunk)
        if upload["received"] > MAX_FILE_SIZE or \
                upload["received"] > upload["size"]:
            transfer_id = upload["id"]
            self._discard_upload(conn)
            conn.send_json({"t": "file_error", "id": transfer_id,
                            "message": "File is larger than 200 MiB."})
            return
        upload["fh"].write(chunk)

    def _on_file_end(self, conn, msg):
        upload = conn.upload
        if upload is None or upload["id"] != msg.get("id"):
            conn.send_json({"t": "file_error", "id": msg.get("id"),
                            "message": "No matching file transfer."})
            return
        conn.upload = None
        upload["fh"].close()
        if upload["received"] != upload["size"]:
            try:
                os.remove(upload["tmp_path"])
            except OSError as exc:
                self._log("Could not remove incomplete upload %s: %s"
                          % (upload["tmp_path"], exc))
            conn.send_json({"t": "file_error", "id": upload["id"],
                            "message": "File arrived incomplete (%d of %d bytes)."
                                       % (upload["received"], upload["size"])})
            return
        final = collision_free_path(self.downloads, upload["name"])
        os.replace(upload["tmp_path"], final)
        display = "~/Downloads/MintLink/" + os.path.basename(final)
        conn.send_json({"t": "file_saved", "id": upload["id"],
                        "name": os.path.basename(final), "path": display})

    def _discard_upload(self, conn):
        upload, conn.upload = conn.upload, None
        if upload is None:
            return
        try:
            upload["fh"].close()
        except OSError as exc:
            self._log("Could not close discarded upload %s: %s"
                      % (upload["tmp_path"], exc))
        try:
            os.remove(upload["tmp_path"])
        except OSError as exc:
            self._log("Could not remove discarded upload %s: %s"
                      % (upload["tmp_path"], exc))
