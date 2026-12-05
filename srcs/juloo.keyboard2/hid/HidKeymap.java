package juloo.keyboard2.hid;

import android.view.KeyEvent;

/** Android keycodes / chars to USB HID keyboard usages (US layout host). */
public final class HidKeymap
{
  public static final int SHIFT = 0x100;

  /** HID modifier bit for a modifier keycode, or 0. */
  public static int modifier_bit(int kc)
  {
    switch (kc)
    {
      case KeyEvent.KEYCODE_CTRL_LEFT: return 0x01;
      case KeyEvent.KEYCODE_SHIFT_LEFT: return 0x02;
      case KeyEvent.KEYCODE_ALT_LEFT: return 0x04;
      case KeyEvent.KEYCODE_META_LEFT: return 0x08;
      case KeyEvent.KEYCODE_CTRL_RIGHT: return 0x10;
      case KeyEvent.KEYCODE_SHIFT_RIGHT: return 0x20;
      case KeyEvent.KEYCODE_ALT_RIGHT: return 0x40;
      case KeyEvent.KEYCODE_META_RIGHT: return 0x80;
      default: return 0;
    }
  }

  /** Bit in the Consumer Control report (see [BtHid]) for volume/media
      keycodes, or 0. Bit order must match the report descriptor. */
  public static int consumer_bit(int kc)
  {
    switch (kc)
    {
      case KeyEvent.KEYCODE_VOLUME_UP: return 0x01;
      case KeyEvent.KEYCODE_VOLUME_DOWN: return 0x02;
      case KeyEvent.KEYCODE_VOLUME_MUTE: return 0x04;
      case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
      case KeyEvent.KEYCODE_MEDIA_PLAY:
      case KeyEvent.KEYCODE_MEDIA_PAUSE: return 0x08;
      case KeyEvent.KEYCODE_MEDIA_NEXT: return 0x10;
      case KeyEvent.KEYCODE_MEDIA_PREVIOUS: return 0x20;
      case KeyEvent.KEYCODE_MEDIA_STOP: return 0x40;
      default: return 0;
    }
  }

  /** Bit in the System Control report for power keycodes, or 0. */
  public static int system_bit(int kc)
  {
    switch (kc)
    {
      case KeyEvent.KEYCODE_POWER: return 0x01; // Power Down
      case KeyEvent.KEYCODE_SLEEP: return 0x02;
      case KeyEvent.KEYCODE_WAKEUP: return 0x04;
      default: return 0;
    }
  }

  /** HID usage (keyboard page 0x07) for a non-modifier keycode, or 0. */
  public static int usage(int kc)
  {
    if (kc >= KeyEvent.KEYCODE_A && kc <= KeyEvent.KEYCODE_Z)
      return 0x04 + (kc - KeyEvent.KEYCODE_A);
    if (kc >= KeyEvent.KEYCODE_1 && kc <= KeyEvent.KEYCODE_9)
      return 0x1E + (kc - KeyEvent.KEYCODE_1);
    if (kc == KeyEvent.KEYCODE_0) return 0x27;
    if (kc >= KeyEvent.KEYCODE_F1 && kc <= KeyEvent.KEYCODE_F12)
      return 0x3A + (kc - KeyEvent.KEYCODE_F1);
    switch (kc)
    {
      case KeyEvent.KEYCODE_ENTER: return 0x28;
      case KeyEvent.KEYCODE_ESCAPE: return 0x29;
      case KeyEvent.KEYCODE_DEL: return 0x2A; // Backspace
      case KeyEvent.KEYCODE_TAB: return 0x2B;
      case KeyEvent.KEYCODE_SPACE: return 0x2C;
      case KeyEvent.KEYCODE_MINUS: return 0x2D;
      case KeyEvent.KEYCODE_EQUALS: return 0x2E;
      case KeyEvent.KEYCODE_LEFT_BRACKET: return 0x2F;
      case KeyEvent.KEYCODE_RIGHT_BRACKET: return 0x30;
      case KeyEvent.KEYCODE_BACKSLASH: return 0x31;
      case KeyEvent.KEYCODE_SEMICOLON: return 0x33;
      case KeyEvent.KEYCODE_APOSTROPHE: return 0x34;
      case KeyEvent.KEYCODE_GRAVE: return 0x35;
      case KeyEvent.KEYCODE_COMMA: return 0x36;
      case KeyEvent.KEYCODE_PERIOD: return 0x37;
      case KeyEvent.KEYCODE_SLASH: return 0x38;
      case KeyEvent.KEYCODE_CAPS_LOCK: return 0x39;
      case KeyEvent.KEYCODE_SYSRQ: return 0x46;
      case KeyEvent.KEYCODE_SCROLL_LOCK: return 0x47;
      case KeyEvent.KEYCODE_BREAK: return 0x48;
      case KeyEvent.KEYCODE_INSERT: return 0x49;
      case KeyEvent.KEYCODE_MOVE_HOME: return 0x4A;
      case KeyEvent.KEYCODE_PAGE_UP: return 0x4B;
      case KeyEvent.KEYCODE_FORWARD_DEL: return 0x4C;
      case KeyEvent.KEYCODE_MOVE_END: return 0x4D;
      case KeyEvent.KEYCODE_PAGE_DOWN: return 0x4E;
      case KeyEvent.KEYCODE_DPAD_RIGHT: return 0x4F;
      case KeyEvent.KEYCODE_DPAD_LEFT: return 0x50;
      case KeyEvent.KEYCODE_DPAD_DOWN: return 0x51;
      case KeyEvent.KEYCODE_DPAD_UP: return 0x52;
      case KeyEvent.KEYCODE_MENU: return 0x65; // Application
      default: return 0;
    }
  }

  private static final String SHIFTED_DIGITS = ")!@#$%^&*(";

  /** HID usage for [c] on a US layout, OR'ed with [SHIFT] if shift is needed.
      Returns -1 if [c] can't be typed. */
  public static int char_to_hid(char c)
  {
    if (c >= 'a' && c <= 'z') return 0x04 + (c - 'a');
    if (c >= 'A' && c <= 'Z') return (0x04 + (c - 'A')) | SHIFT;
    if (c >= '1' && c <= '9') return 0x1E + (c - '1');
    if (c == '0') return 0x27;
    int i = SHIFTED_DIGITS.indexOf(c);
    if (i >= 0) return (i == 0 ? 0x27 : 0x1E + (i - 1)) | SHIFT;
    switch (c)
    {
      case '\n': return 0x28;
      case '\t': return 0x2B;
      case ' ': return 0x2C;
      case '-': return 0x2D;
      case '_': return 0x2D | SHIFT;
      case '=': return 0x2E;
      case '+': return 0x2E | SHIFT;
      case '[': return 0x2F;
      case '{': return 0x2F | SHIFT;
      case ']': return 0x30;
      case '}': return 0x30 | SHIFT;
      case '\\': return 0x31;
      case '|': return 0x31 | SHIFT;
      case ';': return 0x33;
      case ':': return 0x33 | SHIFT;
      case '\'': return 0x34;
      case '"': return 0x34 | SHIFT;
      case '`': return 0x35;
      case '~': return 0x35 | SHIFT;
      case ',': return 0x36;
      case '<': return 0x36 | SHIFT;
      case '.': return 0x37;
      case '>': return 0x37 | SHIFT;
      case '/': return 0x38;
      case '?': return 0x38 | SHIFT;
      default: return -1;
    }
  }

  /** Typographic characters that voice input and autocorrect produce, mapped
      to ASCII so plain HID can type them. Everything else is left alone. */
  public static String asciify(String s)
  {
    StringBuilder b = null;
    for (int i = 0; i < s.length(); i++)
    {
      char c = s.charAt(i);
      String r = null;
      switch (c)
      {
        case '\u2018': case '\u2019': case '\u02BC': r = "'"; break;
        case '\u201C': case '\u201D': r = "\""; break;
        case '\u2013': case '\u2014': r = "-"; break;
        case '\u2026': r = "..."; break;
        case '\u00A0': r = " "; break;
      }
      if (r != null && b == null)
        b = new StringBuilder(s.substring(0, i));
      if (b != null)
        b.append(r != null ? r : String.valueOf(c));
    }
    return b == null ? s : b.toString();
  }

  private HidKeymap() {}
}
