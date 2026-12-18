# MintLink Remote — Linux Mint agent (v1.1.0)

The laptop half of MintLink Remote: your phone (same Wi-Fi) sees and
controls this Linux Mint laptop — screen, mouse, keyboard, Bangla text,
clipboard, files, and quick actions. No cloud, no account. The wire
protocol is in `../docs/PROTOCOL.md`.

## Install

Option A — installer script (per-user, recommended):

```sh
./install.sh
```

It installs missing apt packages (`python3-pil python3-xlib xdotool xclip
python3-tk openssl`, sudo only for apt), copies the agent to
`~/.local/share/mintlink`, launchers to `~/.local/bin`, a systemd user
service (`mintlink`) that starts at login, and menu/autostart entries.
Run `./uninstall.sh` to remove it.

Option B — Debian package:

```sh
sudo apt install ./mintlink-remote_1.1.0_all.deb
systemctl --user enable --now mintlink
mintlink-gui
```

## Use

1. Open **MintLink Remote** from the menu. It shows a 6-digit pairing
   code and a fingerprint code.
2. On the phone, open MintLink, choose this laptop (or type its IP),
   check the fingerprint code matches, type the pairing code.
3. After pairing once, the phone connects by itself. The agent window
   can disconnect the phone or remove all paired phones at any time.

CLI: `mintlink-agent status | new-code | disconnect | revoke-all`.

## How it works

- TLS 1.2+ on TCP 47820 with a self-signed certificate generated on first
  run in `~/.config/mintlink/` (key mode 0600). UDP discovery on 47821.
- Pairing code: 5 minutes, single use, 5 wrong tries invalidate it.
  Device tokens are random; only their SHA-256 hashes are stored
  (`~/.config/mintlink/devices.json`, mode 0600).
- Only one phone controls at a time. A second phone is rejected with a
  clear message (it never kicks the connected phone); disconnect from
  the agent window first.
- Screen: X11 root window via python-xlib + Pillow, JPEG, adaptive fps
  (frames are skipped when behind, never queued).
- Input: `xdotool`. Unicode/Bangla text is typed by clipboard paste
  (xclip + Shift+Insert, previous clipboard restored), because
  `xdotool type` cannot reliably produce Bangla conjuncts.
- Files from the phone land in `~/Downloads/MintLink/`; screenshots in
  `~/Pictures/MintLink/`. Downloads to the phone are limited to those
  two folders. Max file size 200 MiB.
- Sleep/restart/shutdown need confirmation on the phone.

## Honest limits

- **X11 only for screen + control.** On a Wayland session the agent still
  runs and says so in the window and to the phone, but screen sharing and
  input need the default X11 (Cinnamon) session.
- Same Wi-Fi only, by design. If the firewall (ufw) is on, allow
  `47820/tcp` and `47821/udp` (the installer offers this).
- Clipboard-paste typing pastes into the focused app; a few apps that
  ignore Shift+Insert may need a manual Ctrl+V (the text is already on
  the clipboard in that case only until it is restored).
- Volume/brightness/media use `pactl`/`brightnessctl`/`playerctl` when
  present, with fallbacks; on unusual hardware an action can report
  failure instead of pretending.

## Develop / test

```sh
python3 -m unittest discover -s tests -v
./packaging/build-packages.sh   # builds .deb + .tar.gz into ../../your_files/mint-remote/
```

Tests inject fake capture/input/clipboard/action backends and run a real
TLS client against the real server on localhost, so they pass without an
X server.
