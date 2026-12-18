#!/usr/bin/env bash
# Build the MintLink Remote receiver .deb and .tar.gz packages
# into ~/workspace/your_files/mint-remote/ (override with $1).
set -euo pipefail

VERSION="1.1.0"
AGENT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="${1:-$HOME/workspace/your_files/mint-remote}"
mkdir -p "$OUT_DIR"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

# --- .deb -------------------------------------------------------------------
ROOT="$WORK/deb"
mkdir -p "$ROOT/DEBIAN" "$ROOT/usr/lib/mintlink" "$ROOT/usr/bin" \
    "$ROOT/usr/share/applications" "$ROOT/usr/lib/systemd/user" \
    "$ROOT/usr/share/icons/hicolor/scalable/apps" \
    "$ROOT/usr/share/doc/mintlink-remote"
cp -r "$AGENT_DIR/mintlink_agent" "$ROOT/usr/lib/mintlink/mintlink_agent"
find "$ROOT/usr/lib/mintlink" -name '__pycache__' -type d -exec rm -rf {} + 2>/dev/null || true
install -m 0755 "$AGENT_DIR/mintlink-agent" "$ROOT/usr/bin/mintlink-agent"
install -m 0755 "$AGENT_DIR/mintlink-gui" "$ROOT/usr/bin/mintlink-gui"
install -m 0644 "$AGENT_DIR/packaging/mintlink.desktop" \
    "$ROOT/usr/share/applications/mintlink.desktop"
install -m 0644 "$AGENT_DIR/packaging/mintlink-agent.desktop" \
    "$ROOT/usr/share/applications/mintlink-agent.desktop"
install -m 0644 "$AGENT_DIR/packaging/mintlink.svg" \
    "$ROOT/usr/share/icons/hicolor/scalable/apps/mintlink.svg"
# System unit points at /usr/bin instead of ~/.local/bin.
sed 's|%h/.local/bin/mintlink-agent|/usr/bin/mintlink-agent|' \
    "$AGENT_DIR/packaging/mintlink.service" > "$ROOT/usr/lib/systemd/user/mintlink.service"
chmod 0644 "$ROOT/usr/lib/systemd/user/mintlink.service"
install -m 0644 "$AGENT_DIR/README.md" "$ROOT/usr/share/doc/mintlink-remote/README.md"

cat > "$ROOT/DEBIAN/control" <<EOF
Package: mintlink-remote
Version: $VERSION
Section: utils
Priority: optional
Architecture: all
Depends: python3, python3-pil, python3-xlib, xdotool, xclip, python3-tk, openssl
Maintainer: Nabinur Islam Roni
Description: MintLink Remote agent for Linux Mint
 Lets your phone on the same Wi-Fi see and control this laptop:
 screen, mouse, keyboard, Bangla text, clipboard, files and quick
 actions. Pairing-code security, TLS, no cloud and no account.
EOF
cat > "$ROOT/DEBIAN/postinst" <<'EOF'
#!/bin/sh
set -e
echo ""
echo "MintLink Remote installed."
echo "Next steps (run as your normal user, not root):"
echo "  systemctl --user enable --now mintlink"
echo "  mintlink-gui"
echo "Then connect from the MintLink app on your phone (same Wi-Fi)."
echo "If your firewall is on: sudo ufw allow 47820/tcp && sudo ufw allow 47821/udp"
echo ""
exit 0
EOF
chmod 0755 "$ROOT/DEBIAN/postinst"
find "$ROOT" -type d -exec chmod 0755 {} +
# Every installed file must be readable by the normal user who runs the
# agent and the status window (v1.0.0 shipped 0660 root files, so the
# window silently failed to open).
find "$ROOT/usr" -type f -exec chmod 0644 {} +
chmod 0755 "$ROOT/usr/bin/mintlink-agent" "$ROOT/usr/bin/mintlink-gui"
dpkg-deb --build --root-owner-group "$ROOT" \
    "$OUT_DIR/mintlink-remote_${VERSION}_all.deb"

# --- source tarball -----------------------------------------------------------
STAGE="$WORK/mintlink-remote-$VERSION"
mkdir -p "$STAGE"
cp -r "$AGENT_DIR/mintlink_agent" "$AGENT_DIR/tests" "$AGENT_DIR/packaging" "$STAGE/"
cp "$AGENT_DIR/mintlink-agent" "$AGENT_DIR/mintlink-gui" \
   "$AGENT_DIR/install.sh" "$AGENT_DIR/uninstall.sh" \
   "$AGENT_DIR/README.md" "$AGENT_DIR/requirements.txt" "$STAGE/"
find "$STAGE" -name '__pycache__' -type d -exec rm -rf {} + 2>/dev/null || true
find "$STAGE" -type d -exec chmod 0755 {} +
find "$STAGE" -type f -exec chmod 0644 {} +
chmod +x "$STAGE/mintlink-agent" "$STAGE/mintlink-gui" \
    "$STAGE/install.sh" "$STAGE/uninstall.sh" "$STAGE/packaging/build-packages.sh"
tar -czf "$OUT_DIR/mintlink-remote-$VERSION.tar.gz" -C "$WORK" \
    "mintlink-remote-$VERSION"

echo "Built:"
ls -l "$OUT_DIR/mintlink-remote_${VERSION}_all.deb" \
      "$OUT_DIR/mintlink-remote-$VERSION.tar.gz"
sha256sum "$OUT_DIR/mintlink-remote_${VERSION}_all.deb" \
          "$OUT_DIR/mintlink-remote-$VERSION.tar.gz"
