# Changelog

## v1.5

- Bilingual UI: follows the system language (English on English devices, Chinese on Chinese devices).
- English README with screenshots; Chinese README kept as README.zh.md.

## v1.4

- Built-in image file browser (choose "文件浏览" after tapping 图片), so BB10 does not depend on the system gallery picker.
- File browser starts at `/sdcard` or BB10 shared folders and supports navigating directories.

## v1.3

- Send images: pick from the system gallery, upload via `/resource/file/prepare` + multipart `/resource/file/upload`, and send as a `vocechat/file` message.

## v1.2

- Fixed history messages not appearing: `/history` returns bare `ChatMessage` objects without the SSE `type:"chat"` field.
- Image messages: thumbnails in chat and a full-screen viewer.
- Refresh button and 20-second polling fallback for SSE buffering on BB10.

## v1.1

- Handle Android 4.3's `no authentication challenges found` exception for 401 responses.
- Friendlier login errors (401/404/423).
- IPv4 literals default to HTTP; domains default to HTTPS.

## v1.0

- Initial Android client for BB10 / API 18: login, contacts/groups, text chats, history, unread counts, SSE, token renew, self-signed certificate option.
- API 18 compatible: TLS 1.2 enabled, ISRG Root X1/X2 bundled, v1-only APK signing.
