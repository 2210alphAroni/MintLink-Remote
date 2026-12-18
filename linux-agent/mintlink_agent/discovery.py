"""UDP discovery responder (port 47821)."""
import json
import socket
import threading

from . import VERSION, config

MAGIC = b"MINTLINK_DISCOVER_V1"


class DiscoveryResponder(threading.Thread):
    def __init__(self, port, tcp_port):
        super().__init__(daemon=True, name="mintlink-discovery")
        self._port = port
        self._tcp_port = tcp_port
        self._stop = threading.Event()
        self._sock = None
        self.error = None

    def run(self):
        try:
            self._sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            self._sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            self._sock.bind(("", self._port))
            self._sock.settimeout(0.5)
        except OSError as exc:
            self.error = "Discovery port %d unavailable: %s" % (self._port, exc)
            return
        reply = json.dumps({
            "app": "mintlink", "name": config.hostname(),
            "port": self._tcp_port, "version": VERSION,
        }).encode("utf-8")
        while not self._stop.is_set():
            try:
                data, addr = self._sock.recvfrom(1024)
            except socket.timeout:
                continue
            except OSError:
                break
            if data.strip() == MAGIC:
                try:
                    self._sock.sendto(reply, addr)
                except OSError:
                    pass
        self._sock.close()

    def stop(self):
        self._stop.set()
