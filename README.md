<p align="center">
  <img src="docs/icon.png" alt="MIDI Squirrel icon: a red squirrel holding a MIDI cable" width="320">
</p>

# MIDI Squirrel

**CC to SysEx mapper and MIDI hub for Android.**

Android app that works as a MIDI host and bridge. It listens to MIDI controllers, can turn their CC messages into custom SysEx for another device (e.g. to control a guitar multi-effects pedal from a knob controller), and passes everything else through unchanged. It runs on phones and tablets, and headless on an Android TV box: plug the devices in, and the box bridges them from boot, with no screen needed.

## Features

### Bridge
*   **MIDI host and hub:** by default every connected USB or Bluetooth MIDI device is bridged to every other one ("Any connected device" on both sides). Or pick a specific source and target device.
*   **Hot-plug:** devices join and leave a running bridge when plugged in or out; a replugged device is recognised again.
*   **Echo protection:** a device never gets its own messages back, and an identical message echoed back by a device within 50 ms is dropped, so MIDI-thru devices don't loop.
*   **Reverse routing** (Home option "Also pass target → source"): optional pass-through from the target back to the source(s).
*   **Per-device filters:** for each device choose whether it sends into or receives from the bridge, and which message types it may send: notes, CC, program change, pitch bend / aftertouch, clock / transport, SysEx.
*   **Panic:** one button sends sustain off, All Sound Off and All Notes Off on all 16 channels to every device. Notes held by a device that is unplugged, or when the bridge stops, are released automatically.
*   **Low latency:** MIDI is routed on its own high-priority thread, never through the UI.

### Controls: CC to SysEx
*   **Pages of on-screen controls** on a grid (8 × 3 to start with; set columns and rows in **Setup**). A new page has 8 knobs; add, move, duplicate and delete controls, leaving empty cells to group them. Add, rename, reorder and delete pages.
*   **Control types:** each control can be a **knob**, a **slider**, a **toggle switch**, a **button**, a **select box** (the chosen option, OK opens the list) or a **select list** (the options shown in the cell). Choose the type in the control's settings.
*   **MIDI learn:** move a control on your controller to map it; the CC and its MIDI channel are learned.
*   **CC to SysEx:** a mapped CC moves its control and sends the control's SysEx instead of the CC. A control without SysEx lets the CC pass through.
    *   **Knob / slider:** the CC value (scaled or clamped, see below).
    *   **Toggle switch:** sends its "on" or "off" value. It either follows the CC (64 and up = on) or flips on each press of a momentary footswitch ("Each press flips it").
    *   **Button:** a CC above 0 presses it and sends the press value; optionally the release (CC 0) sends the release value. A button may send a fixed SysEx without a value (e.g. tap tempo).
    *   **Select box / list:** each option has a name and a value; the chosen option's value is sent. The CC picks the option with that value, or is spread evenly over the options ("Spread 0–127 over the options").
*   **SysEx templates:** hex bytes with placeholders: `vv` = the value as one byte (0–127), `vl vh` = the value as two 7-bit bytes, low byte first (0–16383, e.g. Zoom `F0 52 00 6E 31 03 02 vl vh F7`). The settings screen explains what is wrong with an invalid template.
*   **Range and scaling:** each knob and slider has a Min/Max (up to 16383, Min > Max inverts it), an offset for the displayed value, and an option to scale the controller's 0–127 onto Min–Max instead of clamping it.
*   **On-screen control:** use a control by touch or with the remote to send its SysEx. Move to a control and the help line says what OK and the arrows do.
*   **Colours:** each control has one of 16 colours; it sits on a light panel tinted with that colour, so controls are easy to tell apart on a TV.
*   **Remembered positions:** control values are kept between restarts. Optionally, every control with a SysEx (except buttons) sends its value to a device when it connects, so the device matches the controls. A config can also carry a fixed SysEx that is sent first ("SysEx sent before the values" in Setup), e.g. a Zoom pedal's editor-mode message `F0 52 00 <id> 50 F7`, which the pedal needs before it accepts live parameter changes.

### Configs
*   **Named configs:** save, load and delete. An "Unsaved changes" hint shows when pages or controls differ from the saved file.
*   **Export and import:** through Android's file picker (phones), or straight to and from a USB stick (TV boxes, where the file picker can't be used with a remote). On the stick, configs are in `Android/data/barsikbarbosik.midisquirrel/files`. Imports are checked and never overwrite an existing config.

### Headless / TV box
*   **Auto-connect:** a background service keeps the bridge running, reconnects devices when they are plugged in, starts at boot and comes back by itself after an app update.
*   **Open the app after boot** (optional), e.g. to see the status on a TV.
*   **TV remote friendly:** everything works with the D-pad and OK. On control pages, CH+/CH−, Page Up/Down, L1/R1 or media next/previous switch pages.
*   **Status at a glance:** a status strip with activity lights on every screen, mirrored in the notification.
*   **Made for a TV screen:** every screen fits a 720p TV without scrolling: navigation on the left (Home, Controls, Devices, Setup, and Panic while the bridge runs), a live MIDI monitor on Home, and a help line at the bottom that explains whatever is selected.

## Status

Work in progress. Builds of every commit are published on the [GitHub Releases page](https://github.com/Barsik-Barbosik/MIDI-Mapper/releases). The version (`1.0.<n>`, n = number of commits) is shown at the bottom of the Setup screen.

## Requirements

A device with USB host (OTG) support. Emulators have no MIDI hardware. Each release has two APKs:

| Android version | APK | MIDI devices |
|---|---|---|
| 6.0 and later | `MIDI-Squirrel.apk` | USB and Bluetooth |
| 5.0 and 5.1 | `MIDI-Squirrel_Android5.apk` | USB only |

Android 5 has no MIDI support of its own, so its APK talks to USB MIDI devices directly. It uses the first MIDI port of a device with several. So far it has been tested on one Android 5.1 TV box.

## How to Use

1.  Download the APK for your Android version (see Requirements) from the [GitHub Releases page](https://github.com/Barsik-Barbosik/MIDI-Mapper/releases) and install it. Newer builds install over it and keep configs and settings.
2.  Connect your MIDI devices (USB OTG adapter or hub, or Bluetooth MIDI). On Android 5 the app asks for access to each USB device: tick "Use by default for this USB device", so the access is kept after a reboot.
3.  Open MIDI Squirrel. On **Home**, leave From and To on "Any connected device" to bridge everything, or pick devices, then press **Connect**. Incoming messages show in the MIDI monitor on the right.
4.  Open **Controls** and press **Configure**. OK (or tap) on an empty **+** cell adds a control; OK on a control opens its menu: **Settings**, **Learn CC**, **Move**, **Duplicate**, **Delete**.
5.  To map a controller knob: choose **Learn CC**, then move the control on your controller.
6.  In **Settings** choose the control's type, enter the SysEx template (e.g. `F0 ... vv F7`), its values or options, channel and colour, and save.
7.  **Move**: the arrows move the control to another cell (swapping with a control there), OK ends. With touch you can also long-press and drag it.
8.  Moving the mapped control now sends the SysEx to the target. Press **Save** (next to Configure, or in Setup) to keep the changes.

Not sure what something does? Move to it with the remote (or touch it): the line at the bottom of the screen explains it.

### Running headless on a TV box

1.  Install the APK and open the app once (Android only starts an app at boot after it has been opened at least once).
2.  Choose the devices (or keep "Any connected device") and switch **Auto-connect** on (Home).
3.  Optionally switch on **Open the app after boot**. On Android 10 and later this needs the "Display over other apps" permission; if the box has no settings screen for it, grant it with adb: `adb shell appops set barsikbarbosik.midisquirrel SYSTEM_ALERT_WINDOW allow`. Android 5 needs no permission for this.

The box then bridges the devices from power-on, without a screen.

On an Android 5 box, answer the USB access prompts (ticking "Use by default") while a screen is still attached. Other USB devices, such as a memory stick, may also make it offer to open MIDI Squirrel.

Some boxes go to sleep after a while and reboot when woken. The bridge comes back by itself after the reboot, but to keep the box awake longer, raise its sleep timeout, e.g. to 8 hours: `adb shell settings put system screen_off_timeout 28800000`.

## Building from Source

1.  Clone the repository: `git clone https://github.com/Barsik-Barbosik/MIDI-Mapper.git`
2.  Open the project in Android Studio and let Gradle sync, or build from the command line with JDK 17: `./gradlew assembleRelease` (APK in `app/build/outputs/apk/release/`), and `./gradlew assembleAndroid5` for the Android 5 APK (`app/build/outputs/apk/android5/`). The release build is R8-optimized and signed with the debug key; use it on a TV box, where the debug build (`assembleDebug`) is several times slower.
3.  Unit tests: `./gradlew testDebugUnitTest`. CI runs them before every build.
4.  CI (`.github/workflows/android-build.yml`) publishes both release APKs for every push to `master`. It signs with the key from the `DEBUG_KEYSTORE_BASE64` secret (the base64 of the developer's `~/.android/debug.keystore`), so CI and local builds share one signature and install over each other. Without the secret, CI signs with a throwaway key and its APK can't update an installed app.

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.
