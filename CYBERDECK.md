# Unexpected Cyberdeck

A fork of [Unexpected Keyboard](https://github.com/Julow/Unexpected-Keyboard)
that turns a phone (Pixel 9 / 10a on GrapheneOS) into a Bluetooth keyboard and
trackpad for a second phone (Galaxy S10+ on LineageOS), plus parametric case
generation for a two-phone clamshell ("cyberdeck").

Everything here is open source. This file lists what the project is built on.

## What's added to upstream

- `srcs/juloo.keyboard2/hid/`: Bluetooth HID device (keyboard + relative
  mouse) over Android's `BluetoothHidDevice` API, a HID keymap, and
  `RemoteActivity` (pairing UI + trackpad).
- `KeyEventHandler`: routes output to the remote host while `RemoteActivity`
  is in the foreground.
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

### Rule for ported code

If code is taken from another project it keeps that project's license header,
and a comment names the repo, file and commit it came from. Bluke is AGPLv3:
combining it with this GPLv3 work is allowed, and the combined parts then also
carry AGPL's network-use clause.

## License

GPLv3, same as upstream. See `LICENSE`.
