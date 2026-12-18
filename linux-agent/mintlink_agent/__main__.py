"""Command line entry: run the agent, or talk to a running one.

  mintlink-agent            run the agent (used by the systemd user service)
  mintlink-agent status     show pairing code, fingerprint, connection
  mintlink-agent new-code   make a new pairing code
  mintlink-agent disconnect disconnect the phone
  mintlink-agent revoke-all remove all paired phones
"""
import argparse
import json
import os
import socket
import sys

from . import CONTROL_PORT, DEFAULT_PORT, VERSION, config
from .server import MintLinkServer


def control_request(cmd, config_dir=None):
    config_dir = config_dir or config.default_config_dir()
    with open(os.path.join(config_dir, "control.token")) as fh:
        token = fh.read().strip()
    port = CONTROL_PORT
    try:
        with open(os.path.join(config_dir, "control.port")) as fh:
            port = int(fh.read().strip())
    except (OSError, ValueError):
        pass
    with socket.create_connection(("127.0.0.1", port), timeout=5) as sock:
        sock.sendall((json.dumps({"token": token, "cmd": cmd}) + "\n").encode())
        data = b""
        while b"\n" not in data:
            chunk = sock.recv(4096)
            if not chunk:
                break
            data += chunk
    return json.loads(data.decode("utf-8"))


def main(argv=None):
    parser = argparse.ArgumentParser(prog="mintlink-agent",
                                     description="MintLink Remote agent")
    parser.add_argument("command", nargs="?", default="run",
                        choices=["run", "status", "new-code", "disconnect",
                                 "revoke-all"])
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument("--config-dir", default=None)
    parser.add_argument("--version", action="version",
                        version="MintLink Remote " + VERSION)
    args = parser.parse_args(argv)

    if args.command != "run":
        cmd = args.command.replace("-", "_")
        try:
            reply = control_request(cmd, args.config_dir)
        except (OSError, ValueError) as exc:
            print("MintLink agent is not running (%s)." % exc, file=sys.stderr)
            return 1
        print(json.dumps(reply, indent=2))
        return 0 if reply.get("ok") else 1

    server = MintLinkServer(config_dir=args.config_dir, port=args.port)
    code, _ = server.pairing.current()
    print("MintLink Remote %s on %s (%s), port %d" % (
        VERSION, config.hostname(), config.local_ip(), args.port))
    print("Fingerprint code: %s" % server.fingerprint)
    print("Pairing code: %s (valid 5 minutes)" % code)
    for warning in server.warnings():
        print("Warning: " + warning)
    server.serve_forever()
    return 0


if __name__ == "__main__":
    sys.exit(main())
