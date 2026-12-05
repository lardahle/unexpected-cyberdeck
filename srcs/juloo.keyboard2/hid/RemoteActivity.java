package juloo.keyboard2.hid;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Phone-as-keyboard screen. Hosts a focused (dummy) EditText so Unexpected
    Keyboard stays up, plus a trackpad. While resumed, [RemoteMode.sink] is set
    so everything typed goes to the paired host instead of the dummy field.
    UI is built in code to keep the fork's diff out of res/. */
public class RemoteActivity extends Activity implements BtHid.StateListener
{
  BtHid _hid;
  /** Set before launching another screen from here, so coming back does not
      pop the keyboard up over the thing the user came back to. */
  boolean _skip_ime_once = false;
  TextView _status;
  ListView _list;
  EditText _input;
  final List<BluetoothDevice> _bonded = new ArrayList<BluetoothDevice>();

  @Override
  protected void onCreate(Bundle b)
  {
    super.onCreate(b);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    // targetSdk 35+ draws edge-to-edge: without this the status line sits under
    // the status bar / cutout and the keyboard covers the bottom of the layout.
    root.setOnApplyWindowInsetsListener((v, insets) -> {
      int il, it, ir, ib;
      if (Build.VERSION.SDK_INT >= 30)
      {
        android.graphics.Insets i = insets.getInsets(
            android.view.WindowInsets.Type.systemBars()
            | android.view.WindowInsets.Type.displayCutout()
            | android.view.WindowInsets.Type.ime());
        il = i.left; it = i.top; ir = i.right; ib = i.bottom;
      }
      else
      {
        il = insets.getSystemWindowInsetLeft();
        it = insets.getSystemWindowInsetTop();
        ir = insets.getSystemWindowInsetRight();
        ib = insets.getSystemWindowInsetBottom();
      }
      v.setPadding(il, it, ir, ib);
      return insets;
    });

    _status = new TextView(this);
    _status.setPadding(24, 24, 24, 12);
    _status.setTextSize(18f);
    _status.setText("Starting…");
    root.addView(_status);

    Button disc = new Button(this);
    disc.setText("Make discoverable (pair from host)");
    disc.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v)
      {
        Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
        i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
        _skip_ime_once = true;
        startActivity(i);
      }
    });
    root.addView(disc);

    // This screen is the home app of the dedicated keyboard user, so it needs its
    // own way to reach everything else (press Back once to hide the keyboard).
    LinearLayout bar = new LinearLayout(this);
    bar.addView(button("Dictionaries", v ->
          startActivity(new Intent(this, juloo.keyboard2.dict.DictionariesActivity.class))));
    bar.addView(button("Keyboard settings", v ->
          startActivity(new Intent(this, juloo.keyboard2.SettingsActivity.class))));
    bar.addView(button("Other apps…", v -> show_app_list()));
    bar.addView(button("Refresh", v -> refresh_bonded()));
    root.addView(bar);

    // Keyboard size (read by Config while in remote mode)
    root.addView(slider("Keyboard height %", "remote_keyboard_height", 40, 100, 70));
    root.addView(slider("Split gap", "remote_split_gap", 3, 12, 5));
    // Move each half inward (dp of margin on that side)
    root.addView(slider("Left margin dp", "remote_margin_left", 0, 300, 28));
    root.addView(slider("Right margin dp", "remote_margin_right", 0, 300, 28));
    root.addView(unicode_spinner());
    // The system's nav strip (back chevron / keyboard switcher) under the
    // keyboard: lower it to let the keys extend underneath. Unverified on device.
    root.addView(slider("Keep clear of nav strip %", "remote_nav_inset", 0, 100, 100));

    _list = new ListView(this);
    _list.setOnItemClickListener((p, v, pos, id) -> {
      if (_hid == null || pos >= _bonded.size()) return;
      android.util.Log.i(BtHid.TAG, "list tap: connect to " + _bonded.get(pos).getAddress());
      _hid.connect(_bonded.get(pos));
    });
    _list.setMinimumHeight((int)(120 * getResources().getDisplayMetrics().density));
    root.addView(_list, new LinearLayout.LayoutParams(-1, 0, 1f));

    _input = new EditText(this);
    _input.setHint("Keyboard focus (typing goes to host)");
    // Plain text: a password or no-suggestions type makes the keyboard hide its
    // suggestion bar (CandidatesView.should_show).
    _input.setInputType(InputType.TYPE_CLASS_TEXT);
    _input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NONE
        | android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
        | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    // Voice typing: the voice IME (e.g. FUTO Voice Input) commits recognized text
    // into this dummy field. Forward it to the host. Unexpected Keyboard itself
    // also writes here (a local mirror for suggestions), so only forward while
    // another IME is the active one.
    _input.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
      public void onTextChanged(CharSequence s, int a, int b, int c) {}
      public void afterTextChanged(android.text.Editable e)
      {
        if (e.length() == 0 || RemoteMode.sink == null || own_ime_active())
          return;
        RemoteMode.sink.text(e.toString());
        e.clear();
      }
    });
    root.addView(_input);

    root.addView(new Trackpad(this), new LinearLayout.LayoutParams(-1, 0, 1f));
    setContentView(root);
    root.requestApplyInsets();

    if (needs_permission())
      requestPermissions(new String[] {
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_ADVERTISE // needed for "discoverable"
      }, 1);
    else
      start_hid();
  }

  /** A labeled slider that stores an int in the keyboard's shared prefs. */
  View slider(String label, final String key, final int min, int max, int def)
  {
    final android.content.SharedPreferences prefs =
      juloo.keyboard2.DirectBootAwarePreferences.get_shared_preferences(this);
    LinearLayout row = new LinearLayout(this);
    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
    final TextView t = new TextView(this);
    t.setPadding(24, 0, 24, 0);
    t.setMinWidth((int)(160 * getResources().getDisplayMetrics().density));
    int cur = prefs.getInt(key, def);
    t.setText(label + ": " + cur);
    final String lab = label;
    android.widget.SeekBar sb = new android.widget.SeekBar(this);
    sb.setMax(max - min);
    sb.setProgress(cur - min);
    sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
      public void onProgressChanged(android.widget.SeekBar s, int p, boolean user)
      {
        t.setText(lab + ": " + (p + min));
        if (user)
          prefs.edit().putInt(key, p + min).apply();
      }
      public void onStartTrackingTouch(android.widget.SeekBar s) {}
      public void onStopTrackingTouch(android.widget.SeekBar s) {}
    });
    row.addView(t);
    row.addView(sb, new LinearLayout.LayoutParams(0, -2, 1f));
    return row;
  }

  /** How to type emoji and other characters plain HID can't send. */
  View unicode_spinner()
  {
    final android.content.SharedPreferences prefs =
      juloo.keyboard2.DirectBootAwarePreferences.get_shared_preferences(this);
    final String[] values = { "linux", "android", "off" };
    String[] labels = {
      "Linux host: Ctrl+Shift+U (GTK/IBus)",
      "Android host: receiver keyboard (same keys)",
      "Off: drop emoji and accents",
    };
    LinearLayout row = new LinearLayout(this);
    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
    TextView t = new TextView(this);
    t.setText("Emoji / Unicode");
    t.setPadding(24, 0, 24, 0);
    row.addView(t);
    android.widget.Spinner sp = new android.widget.Spinner(this);
    sp.setAdapter(new ArrayAdapter<String>(this,
          android.R.layout.simple_spinner_dropdown_item, labels));
    String cur = prefs.getString("remote_unicode", "linux");
    for (int i = 0; i < values.length; i++)
      if (values[i].equals(cur)) sp.setSelection(i);
    sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
      public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id)
      {
        prefs.edit().putString("remote_unicode", values[pos]).apply();
      }
      public void onNothingSelected(android.widget.AdapterView<?> p) {}
    });
    row.addView(sp, new LinearLayout.LayoutParams(0, -2, 1f));
    return row;
  }

  Button button(String label, View.OnClickListener l)
  {
    Button b = new Button(this);
    b.setText(label);
    b.setOnClickListener(l);
    b.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
    return b;
  }

  void show_app_list()
  {
    android.content.pm.PackageManager pm = getPackageManager();
    Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    final List<android.content.pm.ResolveInfo> apps = pm.queryIntentActivities(q, 0);
    apps.removeIf(r -> r.activityInfo.packageName.equals(getPackageName())
        && r.activityInfo.name.equals(RemoteActivity.class.getName()));
    final String[] names = new String[apps.size()];
    for (int i = 0; i < names.length; i++)
      names[i] = apps.get(i).loadLabel(pm).toString();
    new android.app.AlertDialog.Builder(this)
      .setTitle("Open app")
      .setItems(names, (d, i) -> {
        android.content.pm.ActivityInfo a = apps.get(i).activityInfo;
        // Not through [startActivity] above: coming back from another app, the
        // user probably wants the keyboard.
        super.startActivity(new Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(a.packageName, a.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      })
      .show();
  }

  boolean own_ime_active()
  {
    String cur = android.provider.Settings.Secure.getString(
        getContentResolver(), android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
    return cur == null || cur.startsWith(getPackageName() + "/");
  }

  boolean needs_permission()
  {
    return Build.VERSION.SDK_INT >= 31 && (checkSelfPermission(
        Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        || checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
        != PackageManager.PERMISSION_GRANTED);
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] perms, int[] res)
  {
    boolean ok = res.length > 0;
    for (int r : res)
      ok &= (r == PackageManager.PERMISSION_GRANTED);
    if (ok)
      start_hid();
    else
      _status.setText("Bluetooth permissions denied");
  }

  void start_hid()
  {
    if (Build.VERSION.SDK_INT < 28)
    {
      _status.setText("Needs Android 9+");
      return;
    }
    _hid = new BtHid(this);
    _hid.start(this);
    refresh_bonded();
    _status.setText("Starting…");
  }

  @SuppressWarnings("MissingPermission")
  void refresh_bonded()
  {
    _bonded.clear();
    List<String> names = new ArrayList<String>();
    BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
    if (a == null)
      android.util.Log.w(BtHid.TAG, "refresh_bonded: no adapter");
    else
    {
      java.util.Set<BluetoothDevice> bonded;
      try { bonded = a.getBondedDevices(); }
      catch (SecurityException e)
      {
        android.util.Log.w(BtHid.TAG, "refresh_bonded: no BLUETOOTH_CONNECT permission", e);
        bonded = null;
      }
      android.util.Log.i(BtHid.TAG, "refresh_bonded: adapter enabled=" + a.isEnabled()
          + " bonded=" + (bonded == null ? "null" : bonded.size()));
      if (bonded != null)
        for (BluetoothDevice d : bonded)
        {
          android.util.Log.i(BtHid.TAG, "  bonded: " + d.getName() + " " + d.getAddress()
              + " type=" + d.getType() + " bondState=" + d.getBondState());
          _bonded.add(d);
          names.add(d.getName() + "  " + d.getAddress());
        }
    }
    if (names.isEmpty())
      names.add("(no paired devices: pair from the host's Bluetooth settings, then Refresh)");
    _list.setAdapter(new ArrayAdapter<String>(this,
          android.R.layout.simple_list_item_1, names));
  }

  @Override
  public void state_changed(final boolean registered, final BluetoothDevice host)
  {
    runOnUiThread(new Runnable() {
      @SuppressWarnings("MissingPermission")
      public void run()
      {
        _status.setText(!registered ? "HID not registered"
            : host == null ? "Ready – pair/connect from host"
            : "Connected: " + host.getName());
        refresh_bonded();
      }
    });
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (_hid != null)
    {
      RemoteMode.sink = _hid;
      _hid.ensure_registered();
      _hid.reconnect_last();
    }
    refresh_bonded();
    _input.requestFocus();
    if (_skip_ime_once)
    {
      _skip_ime_once = false;
      return;
    }
    InputMethodManager imm =
      (InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
    imm.showSoftInput(_input, 0);
  }

  @Override
  public void startActivity(Intent i)
  {
    _skip_ime_once = true;
    super.startActivity(i);
  }

  @Override
  protected void onPause()
  {
    RemoteMode.sink = null; // Never hijack normal typing outside this screen
    super.onPause();
  }

  @Override
  protected void onDestroy()
  {
    if (_hid != null)
      _hid.stop();
    super.onDestroy();
  }

  /** One finger: move. Tap: left click. Two fingers: scroll. Two-finger tap:
      right click. */
  class Trackpad extends View
  {
    float _lx, _ly, _down_x, _down_y;
    long _down_t;
    boolean _moved, _two;
    static final float SPEED = 1.6f;
    static final int TAP_MS = 220;
    static final float TAP_SLOP = 12f;

    Trackpad(Context c)
    {
      super(c);
      setBackgroundColor(0xFF222222);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e)
    {
      BtHid h = _hid;
      if (h == null) return true;
      switch (e.getActionMasked())
      {
        case MotionEvent.ACTION_DOWN:
          _lx = _down_x = e.getX();
          _ly = _down_y = e.getY();
          _down_t = e.getEventTime();
          _moved = false;
          _two = false;
          break;
        case MotionEvent.ACTION_POINTER_DOWN:
          _two = true;
          _ly = avg_y(e);
          break;
        case MotionEvent.ACTION_MOVE:
          if (e.getPointerCount() >= 2)
          {
            float y = avg_y(e);
            int d = (int)((y - _ly) / 20f);
            if (d != 0) { h.mouse_scroll(-d); _ly = y; _moved = true; }
          }
          else if (!_two)
          {
            float dx = e.getX() - _lx, dy = e.getY() - _ly;
            _lx = e.getX(); _ly = e.getY();
            if (Math.abs(e.getX() - _down_x) + Math.abs(e.getY() - _down_y) > TAP_SLOP)
              _moved = true;
            h.mouse_move(Math.round(dx * SPEED), Math.round(dy * SPEED));
          }
          break;
        case MotionEvent.ACTION_UP:
          if (!_moved && e.getEventTime() - _down_t < TAP_MS)
          {
            int btn = _two ? 2 : 1;
            h.mouse_button(btn, true);
            h.mouse_button(btn, false);
          }
          break;
      }
      return true;
    }

    float avg_y(MotionEvent e)
    {
      float s = 0;
      for (int i = 0; i < e.getPointerCount(); i++) s += e.getY(i);
      return s / e.getPointerCount();
    }
  }
}
