# Unexpected Cyberdeck

A fork of [Unexpected Keyboard](https://github.com/Julow/Unexpected-Keyboard)
that turns a phone (Pixel 9 / 10a on GrapheneOS) into a Bluetooth keyboard and
trackpad for a second phone (Galaxy S10+ on LineageOS), plus parametric case
generation for a two-phone clamshell ("cyberdeck").

Everything here is open source. This file lists what the project is built on.

## What's added to upstream

- `srcs/juloo.keyboard2/hid/`: Bluetooth HID device (keyboard + relative
  mouse) over Android's `BluetoothHidDevice` API, a HID keymap, and
  `RemoteActivity` (pairing UI, connect list, fallback trackpad).
- Remote mode, active only while `RemoteActivity` is in the foreground
  (`RemoteMode.sink`), touching these upstream files:
  - `KeyEventHandler`: output goes to the host instead of the local field;
    cursor moves and Ctrl shortcuts are sent as keys. Typed text and plain
    Backspace are also mirrored into the dummy field so upstream's suggestions
    and autocorrect work; any cursor-moving key resets the mirror.
  - `EditorConfig`: Enter is always plain Enter.
  - `Config`: about 94% screen-height keyboard (the `94`), landscape split
    layout always on, autocapitalisation off.
  - `LayoutLandscapeModifier`: no middle keys, the empty middle is the trackpad.
  - `Keyboard2View`: trackpad in that middle (drag = move, tap = click,
    two-finger drag = scroll, two-finger tap = right click) and a
    connected/not-connected label.
- Voice typing: upstream's mic key switches to a voice IME; text it commits
  into the dummy field is forwarded to the host by `RemoteActivity`.
- Media/power keys: a Consumer Control (volume, mute, play/pause, next,
  previous, stop) and a System Control (power, sleep, wake) HID report. Put
  keys on the keyboard with Unexpected Keyboard's custom key syntax, for
  example `🔊:keyevent:24` (volume up), `🔉:keyevent:25`, `🔇:keyevent:164`,
  `⏯:keyevent:85`, `⏭:keyevent:87`, `⏮:keyevent:88`, `💤:keyevent:223` (sleep).
  Key syntax: [Possible-key-values](doc/Possible-key-values.md). **Changing
  the HID descriptor means the host must forget and re-pair the phone.**
- Trackpad: tap, then touch again within 300 ms and move to drag.
- `case/`: case generation (not started).

## Credits and sources

| What | Source | License |
|---|---|---|
| Keyboard, swipe layouts, everything not under `hid/` | [Julow/Unexpected-Keyboard](https://github.com/Julow/Unexpected-Keyboard) | GPLv3 |
| Bluetooth HID API | [`BluetoothHidDevice`](https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice), Android docs | - |
| HID report descriptor and key usages | [USB HID Usage Tables](https://usb.org/document-library/hid-usage-tables-15) (keyboard page 0x07, generic desktop 0x01) | - |
| Prior art studied (no code copied yet): registration and connection handling, gamepad and consumer-control reports | [arnav-kr/Bluke](https://github.com/arnav-kr/Bluke), also on [F-Droid](https://f-droid.org/packages/dev.arnv.bluke/) | AGPLv3 |
| Prior art: USB-gadget HID from Android (needs root, not used here) | [Arian04/android-hid-client](https://www.github.com/Arian04/android-hid-client) | see repo |
| Target device support | [LineageOS wiki: Galaxy S10+ (beyond2lte)](https://wiki.lineageos.org/devices/beyond2lte/) | - |
| TPU on the Prusa MMU3 is unsupported (case design constraint) | [Prusa forum: TPU on MMU3](https://forum.prusa3d.com/forum/original-prusa-i3-mmu3-hardware-firmware-and-software-help/tpu-on-mmu3) | - |

### FUTO projects (used as separate apps, not merged)

[FUTO Voice Input](https://github.com/futo-org/voice-input) (speech to text)
works with this keyboard as a separate app through Android's voice IME API
([FUTO's compatibility list](https://github.com/futo-org/voice-input#keyboard-support)
names Unexpected Keyboard). No FUTO code is in this repository.
[FUTO Keyboard](https://github.com/futo-org/android-keyboard) is not used: its
[FUTO Source First License 1.1](https://github.com/futo-org/android-keyboard/blob/master/LICENSE.md)
allows modification and distribution only for non-commercial purposes, which
can't be combined with GPLv3. Autocomplete comes from upstream's own
dictionary-based suggestions.

### Rule for ported code

If code is taken from another project it keeps that project's license header,
and a comment names the repo, file and commit it came from. Bluke is AGPLv3:
combining it with this GPLv3 work is allowed, and the combined parts then also
carry AGPL's network-use clause.

## License

GPLv3, same as upstream. See `LICENSE`.
