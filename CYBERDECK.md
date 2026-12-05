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
- Emoji and other non-ASCII characters can't travel as plain HID key codes.
  HID Remote's "Emoji / Unicode" setting types them as Ctrl+Shift+U, the hex
  code and Space, which GTK and IBus apps on a Linux host turn into the
  character. The steps are paced because input methods drop keys that arrive
  faster than a person types. For an Android host the same key sequence is meant
  to be handled by a small receiver keyboard on that device (not written yet;
  whether an Android keyboard sees hardware key events first is unverified).
  Windows and macOS hosts are not supported.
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

### Optional predictor app (separate repo, separate license)

`srcs/juloo.keyboard2/predict/PredictorClient.java` lets the keyboard ask an
installed companion app for smarter suggestions (typo correction and next-word
prediction). Nothing here depends on it: without it the keyboard uses its own
dictionary. The contract (a bound `Messenger` service, action
`juloo.keyboard2.action.PREDICT`, signature permission
`juloo.keyboard2.permission.USE_PREDICTOR`, and the client only binds a service
signed with its own key) is documented in the client's header comment.

The companion that implements it, in the sibling repository
`unexpected-cyberdeck-predict`, runs FUTO Keyboard's language model and is
under FUTO's own license, so it is a separate project and APK. This repo
contains none of its code. That separation (two programs exchanging plain text
over IPC) is what lets this repo stay GPLv3; see the
[GPL FAQ on aggregates](https://www.gnu.org/licenses/gpl-faq.html#MereAggregation)
(I am not a lawyer).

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

## Pairing and re-pairing (Linux host with BlueZ)

Tested with a Linux PC as the host. Re-pair after any change to the HID
descriptor (new report types), since hosts cache it.

Symptoms of the usual failure ("can't connect", "passkey cancelled",
"incorrect passkey"): a **stale bond on one side**. If you removed the phone on
the host but the phone still has the old link key, it keeps reconnecting and
the host rejects it. Remove the bond on **both** sides, then pair once:

1. Host: `bluetoothctl remove <phone MAC>` (only that device).
2. Phone: Settings > Connected devices > gear next to the host > Forget.
   (`adb shell dumpsys bluetooth_manager | grep -A2 "Bonded devices"` should
   show none for it.)
3. Host: open a pairing window with an agent that answers the prompts:
   `agent NoInputNoOutput`, `default-agent` (send it twice: the first can race
   agent registration and print "No agent is registered"), `pairable on`,
   `discoverable-timeout 0`, `discoverable on`. Confirm the passkey on both
   sides, and authorize service `00001124` (HID) only. Deny the others
   (`111e` HFP, `110d` A2DP): this app is a keyboard/mouse, not an audio device.
4. Phone: Pair new device > the host > Pair. One clean attempt.
5. Close the window: `discoverable off`, `pairable off`, end the agent.
6. In HID Remote, tap the host in the list once.

Gotchas:
- A `bluetoothctl` agent lives only as long as its process. A timeout that
  kills it mid-pairing leaves you with an unanswered prompt.
- Overlapping retries make the two passkeys belong to different attempts.
- The phone isn't "Trusted" on the host, so each reconnect needs an agent to
  authorize HID again. `bluetoothctl trust <phone MAC>` avoids that.
- Android's own "Connect" button only starts HFP/A2DP, never HID. Connect from
  HID Remote (it also reconnects to the last host on launch).
- The host may list the phone under its Bluetooth name (it can be unexpected).
- Bluetooth behaviour across Android user switches is untested.

Recipe contributed from the phone-setup session's notes (they also hold two
unverified helper scripts, `bt-pair-window.sh` and `bt-auto-answer.sh`, that
were syntax-checked but not run end to end, so they are not included here).

## License

GPLv3, same as upstream. See `LICENSE`.
