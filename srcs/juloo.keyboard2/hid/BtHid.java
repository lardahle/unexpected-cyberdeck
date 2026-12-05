package juloo.keyboard2.hid;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.util.Log;
import java.util.concurrent.Executor;

/** Makes this phone look like a Bluetooth keyboard + relative mouse to a host
    (Bluetooth Classic HID device profile, Android 9+, no root).

    Usage: [start], pair from the *host's* Bluetooth settings (the phone must be
    discoverable), then [connect] or let the host connect, then set
    [RemoteMode.sink] to this object. */
@TargetApi(28)
@SuppressLint("MissingPermission") // BLUETOOTH_CONNECT is checked by RemoteActivity
public final class BtHid implements RemoteSink
{
  static final String TAG = "BtHid";
  static final int ID_KEYBOARD = 1;
  static final int ID_MOUSE = 2;
  static final int ID_CONSUMER = 3;
  static final int ID_SYSTEM = 4;

  /** Report ID 1: boot-style keyboard (8 bytes, no ID in payload).
      Report ID 2: 3 buttons, relative X/Y, wheel (4 bytes). */
  static final byte[] DESCRIPTOR = {
    // Keyboard
    0x05, 0x01, 0x09, 0x06, (byte)0xA1, 0x01, (byte)0x85, ID_KEYBOARD,
    0x05, 0x07, 0x19, (byte)0xE0, 0x29, (byte)0xE7, 0x15, 0x00, 0x25, 0x01,
    0x75, 0x01, (byte)0x95, 0x08, (byte)0x81, 0x02,       // modifiers
    (byte)0x95, 0x01, 0x75, 0x08, (byte)0x81, 0x01,       // reserved
    (byte)0x95, 0x05, 0x75, 0x01, 0x05, 0x08, 0x19, 0x01, 0x29, 0x05,
    (byte)0x91, 0x02,                                     // LEDs out
    (byte)0x95, 0x01, 0x75, 0x03, (byte)0x91, 0x01,       // LED padding
    (byte)0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65,
    0x05, 0x07, 0x19, 0x00, 0x29, 0x65, (byte)0x81, 0x00, // 6 keys
    (byte)0xC0,
    // Mouse
    0x05, 0x01, 0x09, 0x02, (byte)0xA1, 0x01, (byte)0x85, ID_MOUSE,
    0x09, 0x01, (byte)0xA1, 0x00,
    0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01,
    (byte)0x95, 0x03, 0x75, 0x01, (byte)0x81, 0x02,       // buttons
    (byte)0x95, 0x01, 0x75, 0x05, (byte)0x81, 0x03,       // padding
    0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38,
    0x15, (byte)0x81, 0x25, 0x7F, 0x75, 0x08, (byte)0x95, 0x03,
    (byte)0x81, 0x06,                                     // x, y, wheel
    (byte)0xC0, (byte)0xC0,
    // Consumer Control (report ID 3): vol up/down, mute, play/pause, next, prev, stop
    0x05, 0x0C, 0x09, 0x01, (byte)0xA1, 0x01, (byte)0x85, ID_CONSUMER,
    0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte)0x95, 0x07,
    0x09, (byte)0xE9, 0x09, (byte)0xEA, 0x09, (byte)0xE2, 0x09, (byte)0xCD,
    0x09, (byte)0xB5, 0x09, (byte)0xB6, 0x09, (byte)0xB7, (byte)0x81, 0x02,
    (byte)0x95, 0x01, 0x75, 0x01, (byte)0x81, 0x03,
    (byte)0xC0,
    // System Control (report ID 4): power down, sleep, wake up
    0x05, 0x01, 0x09, (byte)0x80, (byte)0xA1, 0x01, (byte)0x85, ID_SYSTEM,
    0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte)0x95, 0x03,
    0x09, (byte)0x81, 0x09, (byte)0x82, 0x09, (byte)0x83, (byte)0x81, 0x02,
    (byte)0x95, 0x05, 0x75, 0x01, (byte)0x81, 0x03,
    (byte)0xC0
  };

  public interface StateListener
  {
    /** [host] is null when disconnected. */
    void state_changed(boolean registered, BluetoothDevice host);
  }

  final Executor _exec = Runnable::run;
  BluetoothAdapter _adapter;
  BluetoothHidDevice _hid;
  BluetoothDevice _host = null;
  boolean _registered = false;
  /** Address with a connect() in flight (state CONNECTING), to ignore repeated taps. */
  String _connecting = null;
  StateListener _listener;
  android.content.SharedPreferences _prefs;
  android.content.SharedPreferences _cfg;
  BluetoothHidDeviceAppSdpSettings _sdp;
  final android.os.Handler _main = new android.os.Handler(android.os.Looper.getMainLooper());
  int _reg_attempts = 0;
  boolean _stopped = false;
  static final String PREF_LAST_HOST = "last_host";

  // Keyboard state
  int _mods = 0;
  final int[] _down = new int[6];
  int _mouse_buttons = 0;
  int _consumer = 0;
  int _system = 0;
  /** Key and text output run here, in order, so that a Unicode sequence can
      pause between steps without blocking the UI thread. */
  final java.util.concurrent.ExecutorService _worker =
    java.util.concurrent.Executors.newSingleThreadExecutor();

  public BtHid(StateListener l)
  {
    _listener = l;
  }

  public void start(Context ctx)
  {
    BluetoothManager bm =
      (BluetoothManager)ctx.getSystemService(Context.BLUETOOTH_SERVICE);
    _prefs = ctx.getSharedPreferences("hid_remote", Context.MODE_PRIVATE);
    // The keyboard's own preferences, where HID Remote's settings live
    _cfg = juloo.keyboard2.DirectBootAwarePreferences.get_shared_preferences(ctx);
    _adapter = bm.getAdapter();
    if (_adapter == null)
    {
      Log.e(TAG, "start: no BluetoothAdapter");
      return;
    }
    boolean ok = _adapter.getProfileProxy(ctx, _profile_listener,
        BluetoothProfile.HID_DEVICE);
    Log.i(TAG, "start: getProfileProxy(HID_DEVICE) -> " + ok
        + " (adapter enabled=" + _adapter.isEnabled() + ")");
  }

  /** Register (again) with the Bluetooth stack if the registration was lost.
      The stack drops it on its own now and then, for instance when a host
      disconnects, and nothing else would re-register until a relaunch. */
  public void ensure_registered()
  {
    _reg_attempts = 0;
    if (_hid != null && !_registered && !_stopped)
      register_app();
  }

  void register_app()
  {
    if (_hid == null || _registered || _stopped || _sdp == null)
      return;
    boolean ok = _hid.registerApp(_sdp, null, null, _exec, _callback);
    Log.i(TAG, "registerApp -> " + ok + " (attempt " + _reg_attempts + ")");
    // The stack refuses when the app is not in the foreground (screen off, app
    // started by adb): try again shortly, and again on resume.
    if (!ok && _reg_attempts < 6)
    {
      int delay = Math.min(1000 * (++_reg_attempts), 5000);
      _main.postDelayed(() -> register_app(), delay);
    }
  }

  public void stop()
  {
    _stopped = true;
    _worker.shutdownNow();
    _main.removeCallbacksAndMessages(null);
    if (_hid != null)
    {
      try { _hid.unregisterApp(); } catch (Exception e) {}
      if (_adapter != null)
        _adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, _hid);
      _hid = null;
    }
    _registered = false;
    _host = null;
  }

  public boolean is_connected() { return _host != null; }

  /** Connect to the host that was last connected, if any. Safe to call often:
      [connect] ignores a device that is connecting or connected. */
  public void reconnect_last()
  {
    if (_adapter == null || _prefs == null || _host != null)
      return;
    String addr = _prefs.getString(PREF_LAST_HOST, null);
    if (addr == null || !BluetoothAdapter.checkBluetoothAddress(addr))
      return;
    Log.i(TAG, "reconnect_last: " + addr);
    connect(_adapter.getRemoteDevice(addr));
  }

  public void connect(BluetoothDevice d)
  {
    if (d.equals(_host) || d.getAddress().equals(_connecting))
    {
      Log.i(TAG, "connect(" + d.getAddress() + ") ignored: already "
          + (d.equals(_host) ? "connected" : "connecting"));
      return;
    }
    if (_hid != null && _registered)
    {
      _connecting = d.getAddress();
      boolean ok = _hid.connect(d);
      if (!ok)
        _connecting = null;
      Log.i(TAG, "connect(" + d.getAddress() + ") -> " + ok);
    }
    else
      Log.w(TAG, "connect(" + d.getAddress() + ") ignored: hid="
          + (_hid != null) + " registered=" + _registered);
  }

  final BluetoothProfile.ServiceListener _profile_listener =
    new BluetoothProfile.ServiceListener()
    {
      @Override
      public void onServiceConnected(int profile, BluetoothProfile proxy)
      {
        if (profile != BluetoothProfile.HID_DEVICE)
          return;
        Log.i(TAG, "onServiceConnected: HID_DEVICE proxy");
        _hid = (BluetoothHidDevice)proxy;
        _sdp =
          new BluetoothHidDeviceAppSdpSettings("Unexpected HID",
              "Keyboard + trackpad", "Unexpected Keyboard HID fork",
              BluetoothHidDevice.SUBCLASS1_COMBO, DESCRIPTOR);
        register_app();
      }

      @Override
      public void onServiceDisconnected(int profile)
      {
        Log.w(TAG, "onServiceDisconnected");
        _hid = null;
        _registered = false;
        _host = null;
        notify_state();
      }
    };

  final BluetoothHidDevice.Callback _callback =
    new BluetoothHidDevice.Callback()
    {
      @Override
      public void onGetReport(BluetoothDevice d, byte type, byte id, int size)
      {
        Log.d(TAG, "onGetReport type=" + type + " id=" + id);
        // Host polling a report we don't keep; answer with an empty one
        _hid.reportError(d, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ);
      }

      @Override
      public void onAppStatusChanged(BluetoothDevice pluggedDevice,
          boolean registered)
      {
        Log.i(TAG, "onAppStatusChanged registered=" + registered
            + " plugged=" + (pluggedDevice == null ? "none"
              : pluggedDevice.getAddress()));
        _registered = registered;
        notify_state();
        if (registered)
        {
          _reg_attempts = 0;
          reconnect_last();
        }
        else if (!_stopped && _reg_attempts < 6)
        {
          // Registration lost: retry with a growing delay
          int delay = 1000 * (++_reg_attempts);
          Log.w(TAG, "registration lost, retrying in " + delay + " ms");
          _main.postDelayed(() -> register_app(), Math.min(delay, 5000));
        }
      }

      @Override
      public void onConnectionStateChanged(BluetoothDevice device, int state)
      {
        Log.i(TAG, "onConnectionStateChanged " + device.getAddress()
            + " state=" + state);
        if (state != BluetoothProfile.STATE_CONNECTING
            && device.getAddress().equals(_connecting))
          _connecting = null;
        if (state == BluetoothProfile.STATE_CONNECTED)
        {
          _host = device;
          if (_prefs != null)
            _prefs.edit().putString(PREF_LAST_HOST, device.getAddress()).apply();
        }
        else if (device.equals(_host))
          _host = null;
        // Don't leave keys stuck on the host after a reconnect
        _mods = 0;
        java.util.Arrays.fill(_down, 0);
        _mouse_buttons = 0;
        _consumer = _system = 0;
        notify_state();
      }
    };

  void notify_state()
  {
    RemoteMode.set_connected(_host != null);
    if (_listener != null)
      _listener.state_changed(_registered, _host);
  }

  // --- Keyboard ---

  synchronized void send_keyboard()
  {
    if (_hid == null || _host == null)
      return;
    byte[] r = new byte[8];
    r[0] = (byte)_mods;
    for (int i = 0; i < 6; i++)
      r[2 + i] = (byte)_down[i];
    if (!_hid.sendReport(_host, ID_KEYBOARD, r))
      Log.w(TAG, "sendReport(keyboard) failed");
  }

  @Override
  public void key_event(final boolean down, final int android_keycode)
  {
    run_ordered(() -> key_event_now(down, android_keycode));
  }

  @Override
  public void text(final String text)
  {
    run_ordered(() -> text_now(text));
  }

  void run_ordered(Runnable r)
  {
    try { _worker.execute(r); }
    catch (java.util.concurrent.RejectedExecutionException e) {}
  }

  synchronized void key_event_now(boolean down, int android_keycode)
  {
    int m = HidKeymap.modifier_bit(android_keycode);
    if (m != 0)
    {
      _mods = down ? (_mods | m) : (_mods & ~m);
      send_keyboard();
      return;
    }
    int cb = HidKeymap.consumer_bit(android_keycode);
    if (cb != 0)
    {
      _consumer = down ? (_consumer | cb) : (_consumer & ~cb);
      send_small(ID_CONSUMER, _consumer);
      return;
    }
    int sb = HidKeymap.system_bit(android_keycode);
    if (sb != 0)
    {
      _system = down ? (_system | sb) : (_system & ~sb);
      send_small(ID_SYSTEM, _system);
      return;
    }
    int u = HidKeymap.usage(android_keycode);
    if (u == 0)
    {
      Log.w(TAG, "No HID usage for keycode " + android_keycode);
      return;
    }
    set_usage(u, down);
    send_keyboard();
  }

  void send_small(int id, int bits)
  {
    if (_hid == null || _host == null)
      return;
    if (!_hid.sendReport(_host, id, new byte[] { (byte)bits }))
      Log.w(TAG, "sendReport(" + id + ") failed");
  }

  void set_usage(int u, boolean down)
  {
    int free = -1;
    for (int i = 0; i < 6; i++)
    {
      if (_down[i] == u)
      {
        if (!down) _down[i] = 0;
        return;
      }
      if (_down[i] == 0 && free < 0) free = i;
    }
    if (down && free >= 0)
      _down[free] = u;
  }

  /** How to type characters a plain HID keyboard can't: "off" drops them,
      "linux" and "android" type Ctrl+Shift+U, the hex code, then Space (GTK/IBus
      and Qt/IBus on Linux; a small receiver keyboard on the Android host
      implements the same sequence). */
  String unicode_mode()
  {
    return _cfg == null ? "off" : _cfg.getString("remote_unicode", "linux");
  }

  static void pause(long ms)
  {
    try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
  }

  /** The steps are paced, input method frameworks drop keys that arrive faster
      than a human could type them. */
  void type_unicode_locked(int cp)
  {
    int saved_mods = _mods;
    _mods = 0x03; // Ctrl + Shift
    send_keyboard();
    set_usage(0x18, true); // u
    send_keyboard();
    set_usage(0x18, false);
    send_keyboard();
    _mods = saved_mods;
    send_keyboard();
    pause(20);
    for (char c : Integer.toHexString(cp).toCharArray())
    {
      int usage = HidKeymap.char_to_hid(c) & 0xFF;
      set_usage(usage, true);
      send_keyboard();
      set_usage(usage, false);
      send_keyboard();
      pause(8);
    }
    set_usage(0x2C, true); // Space commits the character
    send_keyboard();
    set_usage(0x2C, false);
    send_keyboard();
    pause(20);
  }

  synchronized void text_now(String text)
  {
    text = HidKeymap.asciify(text);
    int saved_mods = _mods;
    for (int i = 0; i < text.length(); )
    {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);
      int h = cp < 0x10000 ? HidKeymap.char_to_hid((char)cp) : -1;
      if (h < 0)
      {
        if (!unicode_mode().equals("off"))
          type_unicode_locked(cp);
        else
          Log.w(TAG, "Dropping untypeable char U+" + Integer.toHexString(cp));
        continue;
      }
      int usage = h & 0xFF;
      boolean shift = (h & HidKeymap.SHIFT) != 0;
      _mods = shift ? (saved_mods | 0x02) : (saved_mods & ~0x02);
      set_usage(usage, true);
      send_keyboard();
      set_usage(usage, false);
      send_keyboard();
    }
    _mods = saved_mods;
    send_keyboard();
  }

  // --- Mouse ---

  synchronized void send_mouse(int dx, int dy, int wheel)
  {
    if (_hid == null || _host == null)
      return;
    byte[] r = new byte[4];
    r[0] = (byte)_mouse_buttons;
    r[1] = (byte)clamp(dx);
    r[2] = (byte)clamp(dy);
    r[3] = (byte)clamp(wheel);
    _hid.sendReport(_host, ID_MOUSE, r);
  }

  static int clamp(int v) { return Math.max(-127, Math.min(127, v)); }

  /** Moves larger than a report can hold are split. */
  public void mouse_move(int dx, int dy)
  {
    while (dx != 0 || dy != 0)
    {
      int sx = clamp(dx), sy = clamp(dy);
      send_mouse(sx, sy, 0);
      dx -= sx;
      dy -= sy;
    }
  }

  public void mouse_scroll(int d) { send_mouse(0, 0, d); }

  /** [button]: 1 = left, 2 = right, 4 = middle. */
  public synchronized void mouse_button(int button, boolean down)
  {
    _mouse_buttons = down ? (_mouse_buttons | button) : (_mouse_buttons & ~button);
    send_mouse(0, 0, 0);
  }
}
