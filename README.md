# VoceChat for BlackBerry 10 (unofficial)

[中文说明](README.zh.md)

![icon](docs/icon.png)

An unofficial [VoceChat](https://voce.chat/) client for **BlackBerry 10 (Android 4.3 / API 18)**. Plain Java, no AndroidX, no native libraries — sideload the APK and go.

The UI follows the system language: English on English devices, Chinese on Chinese devices.

> Unofficial client. Not affiliated with VoceChat / Privoce.

## Download

- [Latest release](https://github.com/duke11963/vocechat-bb10/releases/latest)
- Current: `v1.6` (`VoceChat-BB10-1.6.apk`, ~50 KB)

Checksums are in [`SHA256SUMS.txt`](SHA256SUMS.txt).

## Screenshots

<p align="center">
  <img src="docs/screenshots/login.png" width="240" alt="Login">
  <img src="docs/screenshots/conversations.png" width="240" alt="Conversations">
  <img src="docs/screenshots/chat.png" width="240" alt="Chat">
</p>
<p align="center">
  <img src="docs/screenshots/image.png" width="240" alt="Full-screen image">
  <img src="docs/screenshots/image-source.png" width="240" alt="Choose image source">
  <img src="docs/screenshots/voice.png" width="240" alt="Voice message">
</p>

Screenshots use a local demo server.

## Features

- Text DMs and group chats
- History with sender and timestamp, unread counts, read receipts
- SSE real-time messages plus a 20-second polling fallback for BB10
- Reconnect and token auto-renew
- Images: thumbnails in chat, tap for full screen, send from the gallery
- Voice messages: tap to play/pause, duration shown; one player at a time
- Built-in image file browser, independent of the BB10 Android gallery picker
- UI follows the system language (English / Chinese)
- Optional self-signed certificate mode for trusted LANs

## Compatibility

| Device | Support |
|---|---|
| BB10 10.3.1+ (Q10 / Q5 / Z10 / Z30 / Z3 / Leap / Classic / Passport / P'9982 / P'9983) | ✅ |
| BB10 10.2.x and older | ❌ (API 17 or lower) |
| BlackBerry OS 7 and older (Bold / Curve / Torch) | ❌ (no Android runtime) |
| PlayBook | ❌ (Android player too old; `.bar` only) |
| Android-based BlackBerry (KEYone / KEY2 / Motion / Priv / Aurora) | Works in theory, but the official VoceChat app is a better choice |

## Install

1. Copy the APK to the phone.
2. Open it in **File Manager** and install.
3. Open VoceChat and enter your server URL, email, and password.

Server URL rules:

- Private addresses and IPv4 literals default to `http://` when no scheme is given
- Domain names default to `https://`
- Write `http://` or `https://` explicitly to force a scheme

Examples: `192.168.1.10:3009`, `https://chat.example.com`

## Build

Requirements:

- JDK 8+
- Android SDK: `platforms/android-18/android.jar`
- `build-tools` (`aapt`, `d8`, `zipalign`, `apksigner`)

```sh
cd app
KS_PASS='your-keystore-password' sh build.sh
```

If the keystore is missing, the script creates `app/vocc.keystore` using `KS_PASS`. **Never commit the keystore or its password.** Official updates must be signed with the same key.

API compatibility check (after building):

```sh
sh lint.sh
```

## Verification

Current release APK:

```
SHA-256: 613963b7f8f9c8d10a0f97c8d8bcc98368f1304f170a5f78471f9b60af96cae9
Signer certificate SHA-256: 48f2af1867cca910c7f071cea914b104786d05d88b35855b8a32ffb6b748e0c7
```

Verify with `apksigner verify --print-certs VoceChat-BB10-1.6.apk`.

## Known limitations

- No system push: keep the app process alive to receive messages; closing the app means offline
- Images and voice playback; other file types cannot be sent/downloaded. Voice codec support depends on Android 4.3 (AAC/MP3/AMR/OGG); WebM/Opus from some web clients may not play. The app cannot record/send voice yet.
- Image size limit: 20 MB per image
- No reactions, pinning, forwarding, or live edit/delete updates
- No foreground service; the system may reclaim a long-backgrounded app (it reconnects when reopened)
- The token is stored in the app-private `SharedPreferences`

## Security

- HTTP servers are supported, but passwords and messages are cleartext over HTTP. Prefer HTTPS on the public internet.
- "Allow self-signed certificate" disables certificate and hostname verification; use it only on a trusted LAN.
- No analytics or tracking SDKs.
- See [PRIVACY.md](PRIVACY.md).

## License & disclaimer

- Code: [MIT](LICENSE)
- Bundled ISRG Root X1/X2 certificates are public Let's Encrypt roots
- "VoceChat" is the name of VoceChat / Privoce; this is an unofficial client with no affiliation
