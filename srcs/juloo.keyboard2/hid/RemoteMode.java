package juloo.keyboard2.hid;

/** Global switch. While [sink] is non-null, [KeyEventHandler] sends output to
    it instead of the focused local [InputConnection]. [RemoteActivity] sets it
    while it is in the foreground so the phone's normal typing is never
    hijacked. */
public final class RemoteMode
{
  public static volatile RemoteSink sink = null;

  private RemoteMode() {}
}
