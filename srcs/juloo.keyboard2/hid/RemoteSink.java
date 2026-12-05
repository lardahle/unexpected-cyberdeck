package juloo.keyboard2.hid;

/** Where key output goes when the keyboard is driving a remote host instead
    of the local text field. Kept free of API 28 types so [KeyEventHandler]
    can reference it on every supported Android version. */
public interface RemoteSink
{
  /** [android_keycode] is an [android.view.KeyEvent.KEYCODE_*]. Modifier
      keycodes update the HID modifier byte. */
  void key_event(boolean down, int android_keycode);

  /** Type [text] on the host. Characters the host layout can't produce from
      plain HID are dropped (see [HidKeymap.char_to_hid]). */
  void text(String text);

  /** Relative pointer movement, in HID counts. */
  void mouse_move(int dx, int dy);

  /** [button]: 1 = left, 2 = right, 4 = middle. */
  void mouse_button(int button, boolean down);

  /** Wheel notches, positive = up. */
  void mouse_scroll(int notches);
}
