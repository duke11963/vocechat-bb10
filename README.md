# VoceChat for BlackBerry 10 (unofficial)

[中文说明](README.zh.md)

![icon](docs/icon.png)

<p align="center"><img src="docs/demo.gif" width="300" alt="VoceChat BB10 demo"></p>

An unofficial [VoceChat](https://voce.chat/) client for **BlackBerry 10 (Android 4.3 / API 18)**. Plain Java, no AndroidX, no native libraries — sideload the APK and go.

The UI follows the system language: English on English devices, Chinese on Chinese devices.

> Unofficial client. Not affiliated with VoceChat / Privoce.

## Download

- [Latest release](https://github.com/duke11963/vocechat-bb10/releases/latest)
- Current: `v1.7` (`VoceChat-BB10-1.7.apk`, ~52 KB)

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
  <img src="docs/screenshots/voice-send.png" width="240" alt="Recording a voice message">
</p>

Screenshots use a local demo server.

## Features

- Text DMs and group chats
- History with sender and timestamp, unread counts, read receipts
- SSE real-time messages plus a 20-second polling fallback for BB10
- Reconnect and token auto-renew
- Images: thumbnails in chat, tap for full screen, send from the gallery
- Voice messages: tap to play/pause, duration shown; one player at a time
- Record and send voice messages with the Voice button (tap to start, tap Stop to send; AAC/M4A)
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
SHA-256: c87a2a4bdacb87edb8b7b7e05df8d782f98e17735c2e7a2bea20cf17cd87b75d
Signer certificate SHA-256: 48f2af1867cca910c7f071cea914b104786d05d88b35855b8a32ffb6b748e0c7
```

Verified on a real BlackBerry Q10 (v1.7): install, login, text chat, voice recording, sending and playback.

Verify with `apksigner verify --print-certs VoceChat-BB10-1.7.apk`.

## Known limitations

- No system push: keep the app process alive to receive messages; closing the app means offline
- Images and voice messages; other file types cannot be sent/downloaded. Voice playback depends on Android 4.3 codecs (AAC/MP3/AMR/OGG); WebM/Opus from some web clients may not play. Recording is tap-to-start/stop, not hold-to-talk, and requires microphone permission.
- Image size limit: 20 MB per image
- No reactions, pinning, forwarding, or live edit/delete updates
- No foreground service; the system may reclaim a long-backgrounded app (it reconnects when reopened)
- The token is stored in the app-private `SharedPreferences`

## Security

- HTTP servers are supported, but passwords and messages are cleartext over HTTP. Prefer HTTPS on the public internet.
- "Allow self-signed certificate" disables certificate and hostname verification; use it only on a trusted LAN.
- No analytics or tracking SDKs.
- See [PRIVACY.md](PRIVACY.md).

## FAQ

### Do I need the keystore to install or use the app?

No. The keystore is the private signing key used by the publisher to sign releases. End users never need it. The published APK is self-contained: it includes the app code, the bundled CA roots and the public signature certificate. The private key is not in the APK.

### What do I need to use it?

- A BB10 10.3.1+ phone (Q10, Q5, Z10, Z30, Z3, Leap, Classic, Passport, P'9982/P'9983)
- The APK from Releases
- A VoceChat server and account
- Network access to that server

No keystore, source code, Mac, build tools or Google Play Services are required.

### Does the app include a chat server?

No. It is a client only. Enter your own VoceChat server URL at login. Without a server/account, the app stays on the login screen.

### Why does Android warn that the app was built for an older Android / unknown developer?

It targets Android 4.3 (API 18) and is self-signed for sideloading. On a real BB10 device the modern Android "older version" dialog does not appear; the install is a normal sideload. The "unknown developer" warning is expected for any self-signed APK.

### What happens if the keystore is lost?

Existing installed APKs keep working. Future updates must be signed with the same key, otherwise users have to uninstall the old app before installing the new build. Back up `vocc.keystore` and its password.

### Can someone rebuild from source?

Yes. A build made with your own keystore has a different signature and cannot overwrite the official app; install it separately or uninstall the official one first. The published APK remains usable.

### Is this an official VoceChat client?

No. It is an unofficial client, not affiliated with VoceChat / Privoce.

### Where is my data stored?

The server URL and token are in the app-private SharedPreferences; the password is not stored. HTTP servers transmit data in cleartext; prefer HTTPS outside a trusted LAN.

## License & disclaimer

- Code: [MIT](LICENSE)
- Bundled ISRG Root X1/X2 certificates are public Let's Encrypt roots
- "VoceChat" is the name of VoceChat / Privoce; this is an unofficial client with no affiliation
