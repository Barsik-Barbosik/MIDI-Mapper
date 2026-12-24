# Changelog

Versions are `1.0.<number of commits>`, as shown at the bottom of Setup. Newest first.

## Unreleased

### Changed
- On a phone a new config starts with a 4×5 grid.
- The Panic button is always shown: in the left rail, or in the bottom bar in portrait. A phone on its side
  gets a more compact rail.
- On a phone, Home shows the squirrel instead of the app name.

### Fixed
- In portrait the MIDI monitor fills the rest of the Home screen.
- In portrait the bottom bar highlights the whole tile, like the left rail.

## 1.0.63 (2026-12-23)

### Added
- Controls sit on a grid with gaps. Columns and rows are set in Setup (8×3 by default).
- Configure mode: OK on an empty cell adds a control; OK on a control opens Settings, Learn CC, Move, Duplicate
  and Delete.
- Save, and adding, renaming, moving and deleting pages, on the Controls screen.
- An icon for each control type.
- The squirrel at the top of the left rail.
- Android 5 build (`MIDI-Squirrel_Android5.apk`) with its own USB MIDI support.

### Changed
- The app is now called MIDI Squirrel, with a squirrel icon.
- New package name, `barsikbarbosik.midisquirrel`: it installs next to the old app, not over it.
- New pages start with 8 knobs instead of 20. Existing pages are laid out on the grid.
- Learn CC is in the control's menu instead of holding OK.
- The status shows "Monitoring" when only one device is connected.
- Up and Down stay inside the page instead of jumping to the rail.

## 1.0.54 (2026-12-22)

### Added
- Control types: slider, toggle switch, button, select box and select list, besides the knob.
- A new "light synth" look for the controls.

### Changed
- New app icon and clearer texts.
- Configs saved by earlier versions no longer load.

## 1.0.52 (2026-12-21)

### Added
- "Any connected device" for source and target; Any to Any works as a hub.
- Status card, and an option to open the app after boot.
- TV remote controls, panic button, per-device filters and scaling of incoming CC values.
- MIDI channel in mappings and two-byte SysEx values.
- Several pages and configs; export and import.
- Values are remembered and can be sent again when a device connects, with an optional SysEx sent first.
- TV screen layout with a navigation rail, status strip and help line.

### Changed
- Smaller, faster release build, signed with a fixed key.

## 1.0.46 (2026-12-20)

### Added
- Headless mode: a background service that connects automatically.
- A user interface that works with a TV remote.

## 1.0.45 (2026-12-19)

### Added
- Optional reverse routing (target to source).

### Fixed
- SysEx and message framing, reconnecting and replugging.

## Earlier (November 2025)

- MIDI bridge between a source and a target device, with a message monitor.
- On-screen knobs that send custom SysEx, with CC learning, colours and offset.
- Saving and loading of settings.
