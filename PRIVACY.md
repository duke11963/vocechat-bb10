# Privacy

- The app does not contain analytics, advertising, or tracking SDKs.
- The server URL, email, access token, and refresh token are stored in the app's private `SharedPreferences` on the device. The password is not stored.
- Messages, images, and account data are sent only to the VoceChat server you configure.
- Logins and messages are transmitted according to the server URL you enter. If you use `http://`, traffic is unencrypted; prefer HTTPS outside a trusted network.
- The optional "allow self-signed certificates" switch disables TLS certificate and hostname verification and should only be used on a trusted network.
- File/image downloads are fetched from the configured VoceChat server. The app caches a small number of decoded images in memory; it does not send them anywhere else.
