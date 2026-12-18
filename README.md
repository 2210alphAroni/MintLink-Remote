# MintLink Remote

Control your Linux Mint laptop fully from your Android phone on the same Wi-Fi — live screen, mouse, keyboard (including Bangla text), terminal, apps, clipboard, files, and Bangla voice commands. No cloud, no account, no internet relay.

**Version 1.0.0** · Android package `com.roni.mintlink`

MintLink Remote was built for a laptop with many broken keys: the phone becomes the screen viewer, mouse, and keyboard, so every part of the laptop stays usable from one place.

## Features

- **Live screen** — see the laptop desktop on the phone, with pinch-to-zoom and pan.
- **Mouse, two ways** — touch directly where you want to click, or use trackpad mode with left / middle / right click, double-click, drag, and scroll.
- **Full keyboard** — type English and Bangla (Unicode) text from the phone, plus special keys for broken laptop keys: Esc, Tab, Ctrl, Alt, Super, arrows, Home/End, PgUp/PgDn, Delete, and function keys.
- **Shortcuts** — one-tap combinations such as Ctrl+C, Ctrl+V, Ctrl+Z, Alt+Tab, and workspace switching.
- **Apps, windows, and tabs** — open the terminal, browser, and file manager; switch windows and browser tabs from the phone.
- **Clipboard both ways** — copy on the phone, paste on the laptop, and the reverse.
- **File transfer** — send files from phone to laptop and bring files back (up to 200 MiB per file).
- **Screenshot** — capture the laptop screen; it is saved on the laptop and sent to the phone.
- **Bangla voice commands** — say what to do in Bangla (for example, open the terminal, take a screenshot, raise the volume) instead of tapping.
- **System controls** — volume, brightness, media play/pause/next/previous, lock, and — only after an explicit confirmation dialog — sleep, restart, or shut down.
- **Light and dark themes**, English and Bangla interface, adjustable stream quality.

## How it works

Two pieces, both on your own Wi-Fi network:

```mermaid
flowchart LR
    subgraph Phone["Android phone — MintLink app"]
        A[Screen view · mouse · keyboard<br/>voice · clipboard · files]
    end
    subgraph Laptop["Linux Mint laptop — MintLink receiver"]
        B[Screen capture · input injection<br/>actions · file folders]
    end
    A <-->|"TLS 1.2+ over TCP, port 47820<br/>same Wi-Fi only"| B
    A -.->|"Discovery: UDP broadcast, port 47821"| B
```

1. The **receiver** runs on the laptop. It shows a pairing code and streams the screen.
2. The **app** on the phone finds the laptop on the same Wi-Fi (or you type its IP address manually).
3. After pairing once, the phone reconnects with a stored device token — no code needed again.
4. Everything travels directly between phone and laptop. Nothing leaves your home network, and no server in between ever sees your screen, keystrokes, or files.

The full wire format is documented in [docs/PROTOCOL.md](docs/PROTOCOL.md).

## Security model, in plain words

- **Pairing code.** The laptop shows a 6-digit code that works for 5 minutes, can be used once, and dies after 5 wrong guesses. Only someone who can see the laptop screen can pair a phone.
- **Fingerprint check.** The laptop also shows a short fingerprint code (like `AB12-CD34`). The phone shows the fingerprint it received; you confirm the two match before typing the pairing code. This proves the phone is talking to your laptop and not to something pretending to be it.
- **Encrypted connection.** All traffic runs over TLS 1.2 or newer, so other devices on the same Wi-Fi cannot read your screen or keystrokes.
- **Token, stored safely.** After pairing, the laptop gives the phone a random device token. The laptop keeps only a one-way hash of it, never the token itself. The phone pins the laptop's certificate fingerprint and checks it on every connection.
- **You stay in control.** The laptop window shows when a phone is connected. You can disconnect the phone at any time, or revoke all paired phones so every token stops working immediately.
- **LAN only.** The receiver is designed for your own Wi-Fi. Do not forward its ports (47820/47821) from your router to the internet.
- **Dangerous actions ask first.** Sleep, restart, and shutdown only run after you confirm in a dialog on the phone.

## Requirements

- A laptop running **Linux Mint** (X11 session recommended — see *Honest limits*), connected to Wi-Fi.
- An **Android phone** on the **same Wi-Fi network** as the laptop.
- For building from source: JDK 17 and the Android SDK (app), Python 3 (receiver).

## Install

### 1. Receiver on the laptop

**Option A — `.deb` package:** double-click `mintlink-remote_1.0.0_all.deb` and choose *Install Package*, or from a terminal:

```bash
sudo apt install ./mintlink-remote_1.0.0_all.deb
```

**Option B — tar.gz:** extract and run the installer:

```bash
tar -xzf mintlink-remote-1.0.0.tar.gz
cd mintlink-remote-1.0.0
./install.sh
```

Then open **MintLink** from the Mint menu. The receiver window shows the laptop name, a 6-digit pairing code, and the fingerprint code. Keep this window open while pairing.

> If the firewall (ufw) is on, allow the two ports on your home network:
>
> ```bash
> sudo ufw allow 47820/tcp
> sudo ufw allow 47821/udp
> ```

### 2. App on the phone

Copy `MintLink-Remote-v1.0.0.apk` to the phone and open it. Android will ask to allow installing from that app (Files, browser, etc.) — allow it for this install. The app needs no account and no internet access for the remote control itself.

A full step-by-step guide in Bangla is in [docs/SETUP-BANGLA.md](docs/SETUP-BANGLA.md).

## Pairing

1. Make sure the phone and laptop are on the **same Wi-Fi**.
2. Open the receiver on the laptop; note the **6-digit code** and the **fingerprint** (for example `AB12-CD34`).
3. Open the MintLink app. Your laptop should appear in the list; if it does not, tap *Enter IP manually* and type the laptop's IP address (shown in the receiver window).
4. Check that the fingerprint on the phone **matches** the laptop exactly. If it does not match, stop — do not enter the code.
5. Type the 6-digit pairing code. The laptop screen appears on the phone.

Next time, just open the app and tap your laptop — pairing is remembered until you revoke it on the laptop.

## Usage summary

| Task | How |
|---|---|
| Look closer | Pinch to zoom, drag with two fingers to pan |
| Click | Tap the screen (touch mode), or move in trackpad mode and use the mouse buttons |
| Right-click / double-click | Long-press, or the dedicated buttons in the mouse bar |
| Scroll | Two-finger swipe, or the scroll control in trackpad mode |
| Type | Open the keyboard panel; Bangla and English both work |
| Broken laptop keys | Special-keys row: Esc, Tab, Ctrl, Alt, Super, arrows, F-keys |
| Copy / paste across devices | Clipboard panel: *Send to laptop* / *Get from laptop* |
| Send a file to the laptop | Files panel → pick a file; it lands in `~/Downloads/MintLink/` |
| Bring a file to the phone | Files panel → choose from the laptop's shared folders |
| Screenshot | Actions panel → Screenshot (saved to `~/Pictures/MintLink/` and sent to the phone) |
| Voice command | Tap the microphone and speak in Bangla |
| Disconnect | Disconnect button in the app, or from the receiver window on the laptop |

## Repository layout

```
mint-remote/
├── android/        Android app (com.roni.mintlink)
├── linux-agent/    Linux Mint receiver
├── docs/
│   ├── PROTOCOL.md       Wire protocol v1
│   ├── SETUP-BANGLA.md   Step-by-step user guide in Bangla
│   ├── DELIVERY.md       Delivery note for each release
│   └── previews/         Design preview images
├── README.md
└── LICENSE
```

## Build from source

### Android app

With internet access (Gradle downloads its dependencies once):

```bash
cd android
./gradlew assembleRelease
```

The APK is written to `android/app/build/outputs/apk/release/`. For a debug build, use `./gradlew assembleDebug`.

If dependencies are already cached on the machine, an offline build works too:

```bash
cd android
./gradlew --offline assembleRelease
```

### Receiver from source

```bash
cd linux-agent
./mintlink-agent run        # see linux-agent/README.md for all commands
```


## Troubleshooting

- **Laptop not found:** confirm both devices are on the same Wi-Fi (not mobile data, not a guest network, not a VPN). Try manual IP entry. Check the firewall rules above.
- **Pairing code rejected:** codes expire after 5 minutes and after 5 wrong attempts. Generate a fresh code in the receiver window and try again.
- **Fingerprint mismatch:** do not pair. Restart the receiver, confirm you selected your own laptop, and compare again.
- **Black or frozen screen:** the laptop may be locked, asleep, or on a Wayland session (see limits). Wake and unlock it, then reconnect.
- **Laggy picture:** lower the stream quality/scale in the app settings, or move closer to the router. The receiver skips frames rather than letting delay build up.
- **IP address changed:** routers reassign addresses. Use discovery again, or give the laptop a fixed/reserved IP in the router settings.

## Honest limits

- **Same Wi-Fi only.** There is no internet/remote access by design; outside the home network the app cannot reach the laptop.
- **The laptop must be on and awake.** A switched-off, sleeping, or locked laptop cannot be controlled; the phone cannot wake it in v1.0.0.
- **Wayland sessions are limited.** Screen capture and input injection are built for X11. On Wayland, parts of the control may not work; the receiver reports the session type and warnings. Linux Mint's default Cinnamon session is X11.
- **Picture is a compressed stream**, not a perfect mirror: fine text may need pinch-zoom, and fast motion (games, video) will not be smooth. This is a control tool, not a game-streaming tool.
- **One phone at a time** controls the laptop in v1.0.0.
- **File size cap:** 200 MiB per file.
- Voice commands recognise a fixed set of Bangla commands (listed in the Bangla guide); they are not open-ended dictation. Typing long Bangla text works through the phone keyboard.

## License

MIT — see [LICENSE](LICENSE). Copyright (c) 2026 Nabinur Islam Roni.

> The MIT license is the standard choice for publishing on GitHub, so anyone may use and modify the code with the copyright notice kept. If you prefer to keep all rights reserved instead, replace the `LICENSE` file before publishing the repository.
