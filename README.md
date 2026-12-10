# Twinbuzz

Mirrors notifications between two Android phones over any network, usually within about a second.
Free: it uses the public [ntfy.sh](https://ntfy.sh) relay, and everything is end-to-end encrypted with your pair code.

## Install (on each phone)
1. Open this repo's **Releases** page in the phone browser (signed in to GitHub) and download `Twinbuzz.apk`.
2. Open it and allow "Install unknown apps" for your browser if asked.

## Set up (on each phone)
1. Open Twinbuzz and tap **Grant notification access**, then turn on Twinbuzz.
   - If Android says **"Restricted setting"**: Settings → Apps → Twinbuzz → ⋮ (top right) → **Allow restricted settings**, then try again.
2. Tap **Allow showing notifications**.
3. Tap **Allow unrestricted battery**. On Xiaomi also enable **Autostart**; on Samsung set the battery mode to **Unrestricted**.

## Pair
- Phone 1: **Create pair code** → note the code (for example `K7QM-X2PD-9WFA`).
- Phone 2: **Enter pair code** → type it.
- On either phone, tap **Send test notification**: it should appear on the other one.

## Options
- **Choose apps to forward**: untick noisy apps (apps show up after their first notification).
- **Device name**: shown as "from …" on the other phone.
- **Server**: defaults to `https://ntfy.sh`. Point both phones at your own ntfy server if you hit the free limits.

## How it works
Notification → encrypted on the phone (AES-256-GCM, key derived from the pair code) → POST to `ntfy.sh/<topic derived from the code>` → the other phone holds an open stream to that topic → decrypts → shows it.
Ongoing notifications (music, downloads), group summaries and Twinbuzz's own notifications are never forwarded.

## Build
GitHub Actions builds the app on every push to `main` (`.github/workflows/build.yml`) and publishes the APK as a Release.
For updates to install over older versions, set these repo secrets once: `KEYSTORE_B64`, `KEYSTORE_PASS`, `KEY_ALIAS`, `KEY_PASS`.
