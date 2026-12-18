#!/usr/bin/env bash
# MintLink Remote — remove the per-user install made by install.sh.
set -euo pipefail

SHARE_DIR="$HOME/.local/share/mintlink"
BIN_DIR="$HOME/.local/bin"

if command -v systemctl >/dev/null 2>&1; then
    systemctl --user disable --now mintlink 2>/dev/null || true
fi
rm -f "$HOME/.config/systemd/user/mintlink.service"
rm -f "$HOME/.config/autostart/mintlink-agent.desktop"
rm -f "$HOME/.local/share/applications/mintlink.desktop"
rm -f "$HOME/.local/share/icons/hicolor/scalable/apps/mintlink.svg"
rm -f "$BIN_DIR/mintlink-agent" "$BIN_DIR/mintlink-gui"
rm -rf "$SHARE_DIR"
if command -v systemctl >/dev/null 2>&1; then
    systemctl --user daemon-reload || true
fi
echo "MintLink Remote agent removed."
echo "Your files in ~/Downloads/MintLink and ~/Pictures/MintLink were kept."

read -r -p "Also remove pairing data and the certificate in ~/.config/mintlink? [y/N] " answer
if [[ "$answer" =~ ^[Yy]$ ]]; then
    rm -rf "$HOME/.config/mintlink"
    echo "Pairing data removed. Phones will have to pair again."
else
    echo "Pairing data kept in ~/.config/mintlink."
fi
