# Twinbuzz — Plan

## Context
The goal is to mirror notifications between two Android phones within about a second, over any network (the phones are not on the same Wi-Fi), using **one app**, **fully free**, and with **nothing installed on the PC**.
No free single app does this over the internet (KDE Connect needs the same network; Join is paid). So we build a small personal app, Twinbuzz, and let **GitHub Actions** compile it in the cloud.

Project folder: `D:\Twinbuzz` (outside D:\Ofoq). The first step after approval is to copy this plan to `D:\Twinbuzz\PLAN.md`.

## How it works
```
Phone A: notification posted
  → NotiListenerService captures it (app, title, text)
  → encrypted on the phone (AES-256-GCM, key from the pairing code)
  → HTTPS POST to ntfy.sh/<secret topic>        (free, no account)
Phone B: foreground service holds an open stream to ntfy.sh/<topic>/json
  → receives it within about 1 s → decrypts → ignores its own messages → shows a local notification
```
It works in both directions: both phones run the same app and are both sender and receiver.

## Features (v1)
- **Pairing:** "Create code" shows a 12-character code such as `K7QM-X2PD-9WFA`; "Enter code" on the other phone. From the code we derive:
  - topic = first 32 hex characters of SHA-256("topic:"+code), so the code itself never goes to the server
  - key = PBKDF2-SHA256(code, fixed salt, 100k iterations) → AES-256-GCM
- **Message format:** base64(iv ‖ ciphertext) of JSON `{from: deviceId, pkg, appLabel, title, text, postTime}`. ntfy.sh only sees scrambled data.
- **Filters:** skip Twinbuzz itself, ongoing notifications (music, downloads, calls in progress), group summaries, and empty notifications. Drop duplicates (same key and text within 10 s). Per-app on/off list, built from the apps seen posting notifications, so no QUERY_ALL_PACKAGES permission is needed.
- **Receiving:** foreground service (`specialUse` type) with a small "Twinbuzz connected" notification; reconnects with backoff. It stores the last ntfy message id and reconnects with `?since=<id>`, so messages sent while offline still arrive (ntfy keeps them about 12 h).
- **Shown as:** "📱 WhatsApp — Ahmed: hi" on the "Mirrored" channel. Tapping opens that app on the receiving phone if it's installed.
- **Settings:** master on/off, app list, device name, server URL (default `https://ntfy.sh`, swappable for a self-hosted server later), Unpair, "Send test notification" button.
- **Reliability:** restarts after reboot (BootReceiver); prompts for battery-optimization exemption and the POST_NOTIFICATIONS permission (Android 13+); sends that fail while offline are queued and retried with WorkManager.

**Not in v1:** reply buttons, images, dismissing a notification on both phones, more than 2 phones (the design allows more later).

## Tech
- Kotlin, minSdk 26 (Android 8), targetSdk 34, plain Android views with Material components (small and simple).
- Libraries: OkHttp (streaming), WorkManager, AndroidX core. No Firebase, no Google services.
- Package `com.twinbuzz.app`.

## Files (D:\Twinbuzz)
```
PLAN.md
settings.gradle.kts, build.gradle.kts, gradle.properties
app/build.gradle.kts, app/src/main/AndroidManifest.xml
app/src/main/java/com/twinbuzz/app/
  MainActivity.kt        status, permissions, settings, test button
  PairActivity.kt        create / enter code
  Pairing.kt             code generation, topic + key derivation
  Crypto.kt              AES-GCM encrypt/decrypt
  NotiListenerService.kt capture + filter + send
  Sender.kt              POST to ntfy + WorkManager retry
  ReceiverService.kt     foreground stream, decrypt, show
  BootReceiver.kt, Prefs.kt, Filters.kt
app/src/main/res/...     layouts, strings, icon (vector)
app/src/test/...         unit tests: crypto round-trip, topic derivation, filters, dedupe
.github/workflows/build.yml
.gitignore               (ignores secrets/ and build output)
secrets/                 keystore, local only, never committed
```

## Cloud build (nothing installed on the PC)
- `build.yml` runs on every push to `main`: setup-java 17 → android-actions/setup-android → gradle/actions/setup-gradle (Gradle 8.9, no wrapper jar needed) → `gradle testDebugUnitTest assembleRelease` → publish `Twinbuzz.apk` to a GitHub Release named "latest".
- **Signing:** every build must use the same key, or updates fail with "app not installed". I generate the keystore once with `keytool` (it ships with the Java 17 already on the PC, so nothing new is installed) into `D:\Twinbuzz\secrets\`. You paste 4 values into the repo's Settings → Secrets (KEYSTORE_B64, KEYSTORE_PASS, KEY_ALIAS, KEY_PASS). The keystore never enters the repo.
- **Repo:** you create an empty **private** repo `twinbuzz` on github.com; I push with the Git already installed and signed in. A build uses about 5 of the 2,000 free minutes per month.

## Steps
1. Copy the plan to `D:\Twinbuzz\PLAN.md`, then scaffold the project and workflow.
2. Pairing + crypto + unit tests.
3. Listener + filters + sender.
4. Receiver service + display + catch-up after offline.
5. Settings, app list, battery/boot handling.
6. Generate the keystore; you add the secrets and create the repo; I push and check the Actions run is green.
I explain each push before doing it.

## Verification
- **CI:** unit tests pass and the APK builds (checked in the Actions log).
- **On the phones** (you, with me guiding):
  1. Install the APK on both phones from Releases (signed in to GitHub in the phone browser) and allow unknown sources.
  2. Grant notification access, notifications and unrestricted battery use; pair with the code.
  3. "Send test notification" → it appears on the other phone in about 1 s, and in the other direction too.
  4. A real WhatsApp/SMS message mirrors; music and download notifications don't.
  5. Put phone B in airplane mode, send 2 notifications, turn airplane mode off → both arrive.
  6. Reboot a phone → it reconnects on its own.
  7. Leave it overnight → still connected; check battery use.

## Risks
- ntfy.sh's free tier has per-IP rate and daily limits. That's fine for normal use; a self-hosted ntfy server (one Docker container) removes them if needed.
- Xiaomi, Huawei and Samsung kill background apps. Set Twinbuzz to "Unrestricted" battery use, and on Xiaomi also enable Autostart.
- The always-on stream uses a little battery (ntfy's own app works the same way and stays light).

## Undo
Delete `D:\Twinbuzz` and the GitHub repo, and uninstall the app from both phones.
