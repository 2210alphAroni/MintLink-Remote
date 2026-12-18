# MintLink Remote — Wire Protocol v1

Product: **MintLink Remote** · Android package `com.roni.mintlink` · Version 1.0.0
Transport: TLS 1.2+ over TCP, port **47820**. Discovery: UDP broadcast, port **47821**.
Same-Wi-Fi (LAN) only by design. No cloud, no account, no internet relay.

## Framing

Every message on the TLS stream is one frame:

```
[4 bytes: payload length, big-endian unsigned][payload]
```

Payload byte 0 is the frame type:

| Type | Meaning | Rest of payload |
|------|---------|-----------------|
| `J` | JSON control message | UTF-8 JSON object, always has `"t"` (message type) |
| `V` | Video frame (server → phone) | 2-byte BE header length, JSON header `{"w":..,"h":..,"seq":..,"ts":..}`, then JPEG bytes |
| `D` | File data chunk (either direction) | Raw bytes belonging to the current `file_begin` transfer |

Maximum frame payload: 16 MiB. Receivers must drop the connection on a larger
announced length.

## Discovery (UDP 47821)

Phone broadcasts `MINTLINK_DISCOVER_V1`. Agent replies (unicast) with JSON:
`{"app":"mintlink","name":"<hostname>","port":47820,"version":"1.0.0"}`.
Manual IP entry is always available as a fallback.

## Security model

1. On first run the agent generates a self-signed TLS certificate with
   `openssl` in `~/.config/mintlink/` (private key mode 0600).
2. The agent window shows a **6-digit pairing code** (valid 5 minutes,
   single use, max 5 wrong attempts then it is invalidated) and a short
   **fingerprint code** (first 8 hex chars of the SHA-256 of the cert DER,
   grouped `XXXX-XXXX`).
3. Phone connects over TLS, shows the fingerprint code it received; the user
   confirms it matches the laptop screen and types the pairing code.
4. On success the agent issues a random 32-byte **device token**. The agent
   stores only the SHA-256 hash of the token. The phone stores the token and
   pins the certificate fingerprint; later connections verify the pin and
   authenticate with the token. No pairing code is needed again.
5. The laptop can disconnect the phone at any time and revoke all paired
   phones (tokens deleted). Unauthenticated connections can only send
   `hello`, `pair`, and `auth`; everything else is rejected.
6. Dangerous actions (`sleep`, `restart`, `shutdown`) require
   `"confirm": true` in the message, which the phone only sends after the
   user confirms in a dialog.

## Messages

### Handshake (unauthenticated)

- → `{"t":"hello","device":"<phone name>","app":"1.0.0"}`
- ← `{"t":"hello_ok","name":"<hostname>","version":"1.0.0","session":"x11"|"wayland"|"unknown","screen":{"w":1920,"h":1080},"fingerprint":"AB12-CD34","warnings":[...]}`
- → `{"t":"pair","code":"123456","device":"<phone name>"}`
- ← `{"t":"pair_ok","token":"<base64url>"}` or `{"t":"error","code":"bad_code"|"code_expired"|"too_many_attempts","message":"..."}`
- → `{"t":"auth","token":"...","device":"<phone name>"}`
- ← `{"t":"auth_ok","screen":{...},"session":"x11"}` or error `bad_token`

### Control (authenticated only)

- `{"t":"stream","on":true,"quality":70,"fps":15,"scale":0.75}` — start/stop
  video. `scale` is a fraction of native width (0.4–1.0), `quality` JPEG
  30–92, `fps` 1–30. Agent adapts: if capture/encode falls behind it skips
  frames instead of queueing.
- `{"t":"pointer","action":"move|down|up|click|dblclick|rightclick|middleclick","x":0.5,"y":0.5}`
  — normalized coordinates (0–1 of the real screen).
- `{"t":"pointer_rel","dx":12,"dy":-4}` — relative move in native pixels.
- `{"t":"scroll","dy":-3}` — wheel clicks, negative = up. Optional `x`,`y`
  normalized position to move to first.
- `{"t":"key","key":"ctrl+c"}` — xdotool keysym combo. Agent validates
  against a strict pattern; anything else is rejected.
- `{"t":"text","text":"..."}` — type Unicode text (Bangla included).
- `{"t":"clipboard_set","text":"..."}` / `{"t":"clipboard_get"}` →
  `{"t":"clipboard","text":"..."}`
- `{"t":"action","name":"terminal|browser|files|screenshot|volume_up|volume_down|mute|brightness_up|brightness_down|media_play|media_next|media_prev|lock|sleep|restart|shutdown","confirm":true}`
  → `{"t":"action_result","name":"...","ok":true,"message":"..."}`
- `{"t":"ping","ts":123}` → `{"t":"pong","ts":123}`
- `{"t":"bye"}` — phone disconnects cleanly.

### File transfer

Either direction, one transfer at a time per direction:

- `{"t":"file_begin","id":"<uuid>","name":"photo.jpg","size":12345}` then `D`
  frames, then `{"t":"file_end","id":"<uuid>"}`
- Receiver replies `{"t":"file_saved","id":"...","name":"...","path":"~/Downloads/MintLink/photo.jpg"}`
  or `{"t":"file_error","id":"...","message":"..."}`
- Phone → laptop files land in `~/Downloads/MintLink/` (name sanitised,
  collisions get ` (1)`, ` (2)` suffixes). Max file size 200 MiB.
- Laptop → phone: `{"t":"list_shared"}` → `{"t":"shared_files","files":[{"name":"...","size":123}]}`
  listing `~/Downloads/MintLink/` and `~/Pictures/MintLink/` (screenshots).
  `{"t":"download","name":"..."}` makes the agent send that file with the
  same `file_begin`/`D`/`file_end` sequence. Names with path separators are
  rejected.
- Screenshot action saves `~/Pictures/MintLink/screenshot-YYYYMMDD-HHMMSS.png`
  and also sends the PNG to the phone as a file transfer.

### Server notices

- `{"t":"status","connected":"<device name>"|null,"session":"x11","warnings":[...]}`
- `{"t":"error","code":"...","message":"..."}` — human-readable message,
  never a stack trace.
- `{"t":"kicked","reason":"Disconnected from the laptop"}` then close.
