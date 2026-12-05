package juloo.keyboard2.hid;

/** Global switch. While [sink] is non-null, [KeyEventHandler] sends output to
    it instead of the focused local [InputConnection]. [RemoteActivity] sets it
    while it is in the foreground so the phone's normal typing is never
    hijacked. */
public final class RemoteMode
{
  public static volatile RemoteSink sink = null;

  /** Whether a host is connected. Shown on the trackpad since the activity's
      status line is hidden behind the full-height keyboard. */
  public static volatile boolean connected = false;
  /** Set by the keyboard view to redraw when [connected] changes. */
  public static volatile Runnable on_state_changed = null;

  public static void set_connected(boolean c)
  {
    connected = c;
    Runnable r = on_state_changed;
    if (r != null)
      r.run();
  }

  private RemoteMode() {}
}
