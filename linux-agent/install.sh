#!/usr/bin/env bash
# MintLink Remote — install the Linux Mint agent for the current user.
# Safe to run again: it updates the installed copy in place.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SHARE_DIR="$HOME/.local/share/mintlink"
BIN_DIR="$HOME/.local/bin"
UNIT_DIR="$HOME/.config/systemd/user"
AUTOSTART_DIR="$HOME/.config/autostart"
APPS_DIR="$HOME/.local/share/applications"
ICON_DIR="$HOME/.local/share/icons/hicolor/scalable/apps"
APT_DEPS=(python3 python3-pil python3-xlib xdotool xclip python3-tk openssl)

echo "MintLink Remote installer"
echo "This installs the laptop agent for your user only."
echo "sudo is used only to install missing system packages with apt."
echo

# 1. System packages -------------------------------------------------------
missing=()
for pkg in "${APT_DEPS[@]}"; do
    if ! dpkg -s "$pkg" >/dev/null 2>&1; then
        missing+=("$pkg")
    fi
done
if ((${#missing[@]} > 0)); then
    echo "Installing missing packages: ${missing[*]}"
    sudo apt-get update
    sudo apt-get install -y "${missing[@]}"
else
    echo "All system packages are already installed."
fi

# 2. Agent files -----------------------------------------------------------
mkdir -p "$SHARE_DIR" "$BIN_DIR" "$UNIT_DIR" "$AUTOSTART_DIR" "$APPS_DIR" "$ICON_DIR"
rm -rf "$SHARE_DIR/mintlink_agent"
cp -r "$SCRIPT_DIR/mintlink_agent" "$SHARE_DIR/mintlink_agent"
find "$SHARE_DIR/mintlink_agent" -name '__pycache__' -type d -exec rm -rf {} + 2>/dev/null || true
install -m 0755 "$SCRIPT_DIR/mintlink-agent" "$BIN_DIR/mintlink-agent"
install -m 0755 "$SCRIPT_DIR/mintlink-gui" "$BIN_DIR/mintlink-gui"
install -m 0644 "$SCRIPT_DIR/packaging/mintlink.service" "$UNIT_DIR/mintlink.service"
install -m 0644 "$SCRIPT_DIR/packaging/mintlink.desktop" "$APPS_DIR/mintlink.desktop"
install -m 0644 "$SCRIPT_DIR/packaging/mintlink-agent.desktop" \
    "$AUTOSTART_DIR/mintlink-agent.desktop"
install -m 0644 "$SCRIPT_DIR/packaging/mintlink.svg" "$ICON_DIR/mintlink.svg"
mkdir -p "$HOME/Downloads/MintLink" "$HOME/Pictures/MintLink"

# 3. Start now and at login --------------------------------------------------
if command -v systemctl >/dev/null 2>&1; then
    systemctl --user daemon-reload || true
    if systemctl --user enable --now mintlink; then
        echo "Agent started, and it will start at login."
    else
        echo "Could not start the agent with systemd."
        echo "Start it by hand with: $BIN_DIR/mintlink-agent"
    fi
else
    echo "systemd not found. Start the agent by hand: $BIN_DIR/mintlink-agent"
fi

# 4. Firewall ----------------------------------------------------------------
if command -v ufw >/dev/null 2>&1 && sudo -n ufw status 2>/dev/null | grep -q "Status: active"; then
    echo
    echo "Your firewall (ufw) is on. MintLink needs ports 47820/tcp and"
    echo "47821/udp open on your home Wi-Fi so your phone can connect."
    read -r -p "Open those two ports now? [y/N] " answer
    if [[ "$answer" =~ ^[Yy]$ ]]; then
        sudo ufw allow 47820/tcp
        sudo ufw allow 47821/udp
        echo "Ports opened."
    else
        echo "Ports not opened. If the phone cannot connect, run:"
        echo "  sudo ufw allow 47820/tcp && sudo ufw allow 47821/udp"
    fi
fi

echo
echo "Done. Open \"MintLink Remote\" from the menu to see your pairing code,"
echo "then connect from the MintLink app on your phone (same Wi-Fi)."
