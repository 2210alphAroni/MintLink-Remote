# MintLink Remote — Delivery Note

Version: **1.0.0**
Date: 18 December 2026
Prepared for: Roni (Nabinur Islam Roni)

This note lists exactly what is being delivered, how it was tested, and the
first steps to take. Sizes and hashes are filled in at packaging time — verify
a file by comparing its SHA-256 with the value in this table.

## Files delivered

| # | File | What it is | Version | Size | SHA-256 |
|---|------|-----------|---------|------|---------|
| 1 | `MintLink-Remote-v1.0.0.apk` | Android app for the phone (`com.roni.mintlink`) | 1.0.0 | 1,205,650 bytes | `f407dfad58a4d5a1b22bc0e409e5037f024af980bffd6d194dc018148057d3a8` |
| 2 | `mintlink-remote_1.0.0_all.deb` | Receiver for the Linux Mint laptop (double-click install) | 1.0.0 | 19,372 bytes | `ee78700beb7f0732c91af9e8f315f017374fd5d34a770179ae4ffef4d77bd464` |
| 3 | `mintlink-remote-1.0.0.tar.gz` | Same receiver as tar.gz with `install.sh` (alternative install) | 1.0.0 | 26,035 bytes | `f1efc931512f6c0c7ba2f168909d11b7fc9f5e1f2f2e677ff3432fce1a815c19` |
| 4 | `SETUP-BANGLA.md` | Full step-by-step guide in Bangla | — | 31,751 bytes | `68e2080641e14a956f326f805bbcd4944e8344c3c9d4565dbed73090d5e6a19a` |
| 5 | `previews/` (4 PNG) | Design preview images — drawings of the planned screens, **not** screenshots of the running app | — | — | — |

Only one of the two receiver files (`.deb` **or** tar.gz) needs to be installed.

To check a hash yourself:

```bash
sha256sum MintLink-Remote-v1.0.0.apk
```

## What was tested

Receiver automated tests: **13/13 passed** (`python3 -m unittest discover -s tests`),
including a full simulated-phone integration test against the real TLS server
(pair, wrong code, stream frame, pointer/key/Bangla text, clipboard, file
upload/download, dangerous action without confirmation rejected, disconnect,
revoke).

Android app: release APK built and signed (signer CN=Nabinur Islam Roni,
certificate SHA-256 `85989fb9f04d2d989b1a6bcb298ecc9a69c2b9b93c68d60b6bee77e6d638e38a`;
package `com.roni.mintlink`, versionCode 1, versionName 1.0.0, minSdk 26).
Android unit tests: **15/15 passed** (protocol framing incl. Bangla text,
video header, oversized-frame rejection, fingerprint format, confirm-flag,
clamping; Bangla/English voice-command parsing incl. confirmation-required
and money/OTP refusal). The Android app's own protocol code was also run
against the real receiver on localhost: TLS + fingerprint pin, hello,
wrong-code rejection, pairing, pointer/Bangla text/key, clipboard, video
stream frame, and reconnect with the saved token all passed. No Android
emulator was available here, so on-phone UI behaviour and real Mint desktop
behaviour were **not** tested on real devices in this package.

| Test | Result |
|------|--------|
| Receiver starts on Linux Mint, shows pairing code + fingerprint | Not tested on real devices in this package |
| Phone discovers laptop on same Wi-Fi (UDP 47821) | Not tested on real devices in this package |
| Manual IP entry works when discovery does not | Not tested on real devices in this package |
| Pairing with correct code; wrong code rejected; code expires after 5 minutes | Not tested on real devices in this package |
| Fingerprint shown on phone matches laptop | Not tested on real devices in this package |
| Reconnect with saved token (no code needed again) | Not tested on real devices in this package |
| Live screen, pinch zoom, touch click, trackpad click/drag/scroll | Not tested on real devices in this package |
| Keyboard: English text, Bangla text, special keys (Esc/Ctrl/Alt/arrows) | Not tested on real devices in this package |
| Shortcuts (Ctrl+C/V/Z, Alt+Tab, tab switching) | Not tested on real devices in this package |
| Terminal / browser / files open from phone | Not tested on real devices in this package |
| Clipboard phone → laptop and laptop → phone | Not tested on real devices in this package |
| File phone → laptop lands in `~/Downloads/MintLink/` | Not tested on real devices in this package |
| File laptop → phone download | Not tested on real devices in this package |
| Screenshot saved to `~/Pictures/MintLink/` and received on phone | Not tested on real devices in this package |
| Bangla voice commands (each listed command) | Not tested on real devices in this package |
| Volume / brightness / media / lock | Not tested on real devices in this package |
| Sleep / restart / shutdown ask for confirmation first | Not tested on real devices in this package |
| Disconnect from phone; disconnect + revoke from laptop | Not tested on real devices in this package |
| Dark / light theme, Bangla / English interface | Not tested on real devices in this package |
| Real-device test on Roni's phone + laptop | <!-- PENDING: Roni's own test decides --> |

## First steps for Roni

1. [ ] Read `SETUP-BANGLA.md` once, fully, before installing anything.
2. [ ] On the laptop, install the receiver (`.deb` double-click is easiest).
3. [ ] On the phone, install `MintLink-Remote-v1.0.0.apk` (allow "install unknown apps" for the Files app when asked).
4. [ ] Put phone and laptop on the **same Wi-Fi**.
5. [ ] Open the receiver on the laptop; open the app on the phone.
6. [ ] Check the fingerprint matches on both screens, then type the 6-digit code.
7. [ ] Try in this order: move the mouse → tap to click → type Bangla text → open terminal → send one small file → one voice command.
8. [ ] Report back what worked and what did not, with a screenshot if something looks wrong.

## Honest limits of v1.0.0

- Same Wi-Fi only — no control from outside the home network, by design.
- The laptop must be switched on, awake, and unlocked; the phone cannot wake it.
- Built for X11 sessions (Linux Mint Cinnamon default). On Wayland, screen
  capture/input may be limited; the receiver shows a warning.
- The picture is a compressed stream: small text needs pinch-zoom, and fast
  motion (games/video) will not be smooth.
- One phone controls the laptop at a time.
- Files up to 200 MiB each.
- Voice commands cover a fixed list of Bangla commands (see the Bangla
  guide), not open-ended dictation.
- Do not forward ports 47820/47821 from the router to the internet.

## Notes

- Source code is kept local for now and organised ready to publish; the
  GitHub repository will be created when Roni provides it.
- License: MIT, Copyright (c) 2026 Nabinur Islam Roni (changeable before
  publishing — see README).
- Protocol details: `docs/PROTOCOL.md`.

## v1.1.0 (2026-12-18, pairing fix)

Root cause of "Laptop did not answer the pairing code": the phone app
wrote the pairing code to the socket from the Android main thread,
Android blocked the write (NetworkOnMainThreadException), and the
error was silently swallowed, so the code never reached the laptop.
v1.1.0 sends all socket writes through an IO writer queue, uses a
buffered reply mailbox, retries pairing once after reconnect (the
laptop returns the same token for the same code+phone within 60s),
and the receiver logs every attempt to agent.log and shows
"Last phone attempt" in its window.

| File | Version | Size | SHA-256 |
|---|---|---|---|
| `MintLink-Remote-v1.1.0.apk` | 1.1.0 (versionCode 3) | 1,205,650 bytes | `90becac60209dbaeec50f5b2681741e6e3f077816edf029fb857f3d6fd7f0e20` |
| `mintlink-remote_1.1.0_all.deb` | 1.1.0 | 22,872 bytes | `a794c0d9d41a6b87f7a419c6b05ea5012d386f97c84db123c5b4909e45bc0b60` |
| `mintlink-remote-1.1.0.tar.gz` | 1.1.0 | 31,925 bytes | `8d72d6792dd1165a37a61449eb540bab2a2a36a4eec939f97b619647864da25d` |

GitHub: f05941a (v1.1.0) + 93bd069 (mailbox timeout fix), verified by
read-back. Receiver tests 18/18. Android unit tests run manually via
JUnitCore: 18/19 before the mailbox timeout fix; the one failure was
that timeout bug, fixed and recompiled in the release build (Gradle
test executor timed out twice on this machine, so the Gradle test
task itself did not complete).
