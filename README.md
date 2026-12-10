# Twinbuzz

Mirrors notifications between your Android phones, and to your Windows PC, over any network, usually within a second.
You can reply from any device: the buttons of the original notification (Reply, Mark as read…) work on the copy too.
Free: it uses the public [ntfy.sh](https://ntfy.sh) relay, and everything is end-to-end encrypted.

## Install (each phone)
Open this repo's **Releases** page on the phone (signed in to GitHub), download `Twinbuzz.apk`, open it.

## Set up (each phone)
Open Twinbuzz and tap **Allow** on each step.
- **Read notifications**: if Android says "Restricted setting", go to Settings → Apps → Twinbuzz → ⋮ → **Allow restricted settings**, then try again.
- **Run in the background**: on Xiaomi also enable Autostart; on Samsung set battery to Unrestricted.

## Pair
Phone 1: **Show my QR code**. Phone 2: **Scan a QR code**. Both show "Paired with …".
No camera? Tap **Type a code instead** and type the code shown under the QR.

## More devices
Any paired phone: **Add a device** → show or scan a QR code. Every device in the group gets every phone's notifications.
**Devices** lists the group. Each device has a switch: off means this phone stops sending its notifications there (instantly, no re-pairing). Long-press a device to remove it from the whole group (the group gets a new key, so it can no longer read anything).

## Choose apps
**Apps** lists every app installed on the phone; switch off the ones you don't want forwarded.

## Windows
Download `Twinbuzz.exe` from the same Release and run it (Windows 10/11, no install). SmartScreen warns because the exe isn't signed: **More info → Run anyway**.
It shows a QR code: scan it from a phone (Add a device → Scan). Notifications appear as Windows notifications with the app's icon, grouped per app, with the same buttons and a reply box.
It lives in the tray (pause, start with Windows, quit) and starts with Windows by default. Data: `%APPDATA%\Twinbuzz` and `%LOCALAPPDATA%\Twinbuzz`.

## How it works
Notification → encrypted on the phone (AES-256-GCM, key from the pairing code) → `ntfy.sh/<topic derived from the code>` → the twin holds an open stream to that topic → decrypts → shows it with the original app's icon.
Buttons on the copy send the press back; the original phone presses the same button on the real notification.
App icons are sent once per app; ongoing notifications (music, downloads) and Twinbuzz's own are never forwarded.

## Build
GitHub Actions builds on every push to `main` and publishes `Twinbuzz.apk` and `Twinbuzz.exe` as a Release.
Repo secrets for signing: `KEYSTORE_B64`, `KEYSTORE_PASS`, `KEY_ALIAS`, `KEY_PASS`.

## Licences
Libraries: AndroidX, Material Components, OkHttp, ZXing, zxing-android-embedded (Apache 2.0). Windows: QRCoder, SkiaSharp, Windows Community Toolkit notifications (MIT). Font: Unbounded (SIL OFL 1.1, see `licenses/`).
