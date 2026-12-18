# MintLink Remote — Android app

Native Kotlin + Jetpack Compose client for the MintLink receiver.
Package `com.roni.mintlink`, version 1.1.0. See `../docs/PROTOCOL.md`
for the wire protocol and `../docs/SETUP-BANGLA.md` for the user guide.

## Build

With internet access (Gradle downloads dependencies once):

```bash
./gradlew assembleRelease
```

The release signing keystore is read from
`../../backups/mint-remote-keystore/` (outside the source tree, never
committed). Without it, use `./gradlew assembleDebug`.

Unit tests (protocol framing, voice-command parsing):

```bash
./gradlew testDebugUnitTest
```

## Layout

```
app/src/main/java/com/roni/mintlink/
├── MainActivity.kt        entry point, navigation, notices
├── net/Protocol.kt        wire protocol v1 framing + messages (pure JVM)
├── net/MintLinkClient.kt  TLS client, discovery, pairing, file transfer
├── data/SettingsStore.kt  settings + Keystore-encrypted device token
├── voice/VoiceCommands.kt Bangla/English voice-command parsing (pure JVM)
└── ui/                    theme, original line icons, strings (EN/BN),
                           home/pairing, remote screen, panels
```
