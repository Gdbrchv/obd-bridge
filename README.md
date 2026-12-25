# OBD Bridge

A tiny Android app that makes the OBD adapter **plug-and-work** on the phone, with no app
to remember to start. It forwards the USB adapter to a TCP port, which the car-check tool
(`obd-inspect`, running in Termux on the same phone) reads as `socket://127.0.0.1:2000`.

This is a separate project from `obd-inspect`; the only link is that port contract. The
bridge never interprets the bytes — it only shuttles them between USB and TCP — so the
read-only guarantee stays entirely in `obd-inspect`.

## What it does

- **Auto-launches when the adapter is plugged in.** The manifest claims the WeAct adapter
  (USB VID `0x0483` / PID `0x5740`). Plug it in and Android opens this app; tick
  **"use by default for this USB device"** once, and every later plug-in is zero-tap.
- **Bridges USB ↔ TCP.** It opens the adapter as a USB CDC serial device and runs a
  foreground service with a TCP server on `127.0.0.1:2000`, passing raw bytes both ways.
- **Stays alive** while the screen is off (foreground service with a notification).

## Get the APK

No Android tools needed on your PC. Every push builds the APK in GitHub Actions:

1. Open the repo's **Actions** tab → the latest **build** run.
2. Download the **`obd-bridge-apk`** artifact (a zip) and unzip `app-debug.apk`.
3. Copy it to the phone and tap it to install (allow "install unknown apps" for your
   file manager / browser the first time).

## One-time setup on the phone

1. Install the APK (above).
2. Plug in the adapter. When Android asks which app to open for the device, pick
   **OBD Bridge** and tick **"use by default for this USB device"**, then **OK** the USB
   permission. From now on, plugging the adapter in starts the bridge with no taps.
3. Make sure the car-check server is running (in Termux):
   `python -m obd_inspect ui --adapter socket://127.0.0.1:2000 --no-browser`
   — set this up with **Termux:Boot** so it starts on boot and is always ready.

Then: plug in → the bridge auto-starts → open the car-check page → read.

## Build locally (optional)

With Android Studio: open this folder and press Run. From the command line you need a
JDK 17 and the Android SDK, then `gradle assembleDebug` (same as CI).
