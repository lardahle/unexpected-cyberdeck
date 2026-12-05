# Cyberdeck: known limitations and to-do

Recorded, not started. Nothing here is being worked on until it is picked up.

## 1. Suggestion context is phone-side only (biggest issue)

A Bluetooth HID keyboard can't read what is on the receiving device's screen.
The suggestions (the keyboard's own dictionary and the optional predictor) only
know what was typed on the phone, a mirror of about the last 100-200
characters. The mirror drifts from the real text when:

- the cursor is moved with the trackpad or by clicking into another field,
- the text is edited with another keyboard,
- the host auto-edits the text.

The mirror is already reset on Enter, arrow keys and other cursor keys, but
not on trackpad clicks. Risk: tapping a suggestion sends Backspaces plus the new
word, which can delete or replace the wrong text if the mirror is out of date.

Ideas:
- Reset the mirror on a trackpad click or drag.
- Show a "context unsynced" hint when it may have drifted.
- Real fix: receiver-side. A receiver app on the host (see 3) reports the text
  around the cursor back to the phone.

## 2. Emoji and Unicode

- Only works on Linux hosts, via Ctrl+Shift+U in IBus/GTK-style apps.
- Windows (registry option, Alt+X) and macOS (Unicode Hex Input) are
  unsupported. Terminals and some browsers ignore the sequence.
- The timing (20 ms around the combo, 8 ms per hex digit) is untested.
- The "Android host" setting needs the receiver app (see 3).

## 3. Receiver app on the S10+ (common dependency of 1 and 2)

A small keyboard/accessibility app on the receiving Android device could:
handle the Unicode key sequence (emoji, accents), and report the text around
the cursor so suggestions can be correct. Open questions: whether an Android
keyboard sees hardware key events before apps do, and how the phone gets text
back (a second Bluetooth channel). To be investigated once the S10+ runs
LineageOS.

## 4. Typing comfort

More tuning for thumbs: the `a` key reach, a narrower split, letting the
keyboard extend into the navigation strip area. The per-side margin, split gap,
height and nav-strip sliders in HID Remote are the current tools.

## 5. Other open items

- Bluetooth behaviour across Android user switches is untested.
- Latency has not been measured (reported as "some latency").
- Media/power keys need to be added as custom keys (see CYBERDECK.md).
- FUTO predictor: not published or bundled (license questions, see CYBERDECK.md).
