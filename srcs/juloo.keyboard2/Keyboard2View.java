package juloo.keyboard2;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Color;
import juloo.keyboard2.hid.RemoteMode;
import juloo.keyboard2.hid.RemoteSink;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.inputmethodservice.InputMethodService;
import android.os.Build.VERSION;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import java.util.Arrays;
import java.util.List;

public class Keyboard2View extends View
  implements View.OnTouchListener, Pointers.IPointerEventHandler
{
  private KeyboardData _keyboard;

  /** The key holding the shift key is used to set shift state from
      autocapitalisation. */
  private KeyboardData.Key _shift_key;

  /** Used to add fake pointers. */
  private KeyboardData.Key _compose_key;

  private Pointers _pointers;

  private Pointers.Modifiers _mods;

  private static int _currentWhat = 0;

  private Config _config;

  private float _keyWidth;
  private float _mainLabelSize;
  private float _subLabelSize;
  private float _marginRight;
  private float _marginLeft;
  private float _marginBottom;
  private int _insets_left = 0;
  private int _insets_right = 0;
  private int _insets_bottom = 0;

  private Theme _theme;
  private Theme.Computed _tc;

  private static RectF _tmpRect = new RectF();

  enum Vertical
  {
    TOP,
    CENTER,
    BOTTOM
  }

  public Keyboard2View(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    _theme = new Theme(getContext(), attrs);
    _config = Config.globalConfig();
    _pointers = new Pointers(this, _config);
    refresh_navigation_bar(context);
    setOnTouchListener(this);
    int layout_id = (attrs == null) ? 0 :
      attrs.getAttributeResourceValue(null, "layout", 0);
    if (layout_id == 0)
      reset();
    else
      setKeyboard(KeyboardData.load(getResources(), layout_id));
  }

  private Window getParentWindow(Context context)
  {
    if (context instanceof InputMethodService)
      return ((InputMethodService)context).getWindow().getWindow();
    if (context instanceof ContextWrapper)
      return getParentWindow(((ContextWrapper)context).getBaseContext());
    return null;
  }

  public void refresh_navigation_bar(Context context)
  {
    if (VERSION.SDK_INT < 21)
      return;
    // The intermediate Window is a [Dialog].
    Window w = getParentWindow(context);
    w.setNavigationBarColor(_theme.colorNavBar);
    if (VERSION.SDK_INT < 26)
      return;
    int uiFlags = getSystemUiVisibility();
    if (_theme.isLightNavBar)
      uiFlags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    else
      uiFlags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    setSystemUiVisibility(uiFlags);
  }

  public void setKeyboard(KeyboardData kw)
  {
    _keyboard = kw;
    compute_trackpad_zone();
    _shift_key = _keyboard.findKeyWithValue(KeyValue.SHIFT);
    _compose_key = _keyboard.findKeyWithValue(KeyValue.COMPOSE);
    KeyModifier.set_modmap(_keyboard.modmap);
    reset();
  }

  public void reset()
  {
    _mods = Pointers.Modifiers.EMPTY;
    _pointers.clear();
    requestLayout();
    invalidate();
  }

  void set_fake_ptr_latched(KeyboardData.Key key, KeyValue kv, boolean latched,
      boolean lock)
  {
    if (_keyboard == null || key == null)
      return;
    _pointers.set_fake_pointer_state(key, kv, latched, lock);
  }

  /** Called by auto-capitalisation. */
  public void set_shift_state(boolean latched, boolean lock)
  {
    set_fake_ptr_latched(_shift_key, KeyValue.SHIFT, latched, lock);
  }

  /** Called from [KeyEventHandler]. */
  public void set_compose_pending(boolean pending)
  {
    set_fake_ptr_latched(_compose_key, KeyValue.COMPOSE, pending, false);
  }

  /** Called from [Keybard2.onUpdateSelection].  */
  public void set_selection_state(boolean selection_state)
  {
    if (_config.editor_config.selection_mode_enabled)
      set_fake_ptr_latched(KeyboardData.Key.EMPTY,
          KeyValue.SELECTION_MODE, selection_state, true);
  }

  public KeyValue modifyKey(KeyValue k, Pointers.Modifiers mods)
  {
    return KeyModifier.modify(k, mods);
  }

  public void onPointerDown(KeyValue k, boolean isSwipe)
  {
    updateFlags();
    _config.handler.key_down(k, isSwipe);
    invalidate();
    vibrate();
  }

  public void onPointerUp(KeyValue k, Pointers.Modifiers mods)
  {
    // [key_up] must be called before [updateFlags]. The latter might disable
    // flags.
    _config.handler.key_up(k, mods);
    updateFlags();
    invalidate();
  }

  public void onPointerHold(KeyValue k, Pointers.Modifiers mods,
      VibratorCompat.Mode vibration_mode)
  {
    _config.handler.key_up(k, mods);
    updateFlags();
    VibratorCompat.vibrate(this, _config, vibration_mode);
  }

  public void onPointerFlagsChanged(boolean shouldVibrate)
  {
    updateFlags();
    invalidate();
    if (shouldVibrate)
      vibrate();
  }

  private void updateFlags()
  {
    _mods = _pointers.getModifiers();
    _config.handler.mods_changed(_mods);
  }

  @Override
  public boolean onTouch(View v, MotionEvent event)
  {
    int p;
    switch (event.getActionMasked())
    {
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_POINTER_UP:
        if (trackpad_up(event.getPointerId(event.getActionIndex()), event.getEventTime()))
          break;
        _pointers.onTouchUp(event.getPointerId(event.getActionIndex()));
        break;
      case MotionEvent.ACTION_DOWN:
      case MotionEvent.ACTION_POINTER_DOWN:
        p = event.getActionIndex();
        float tx = event.getX(p);
        float ty = event.getY(p);
        if (trackpad_down(event.getPointerId(p), tx, ty, event.getEventTime()))
          break;
        KeyboardData.Key key = getKeyAtPosition(tx, ty);
        if (key != null)
          _pointers.onTouchDown(tx, ty, event.getPointerId(p), key);
        break;
      case MotionEvent.ACTION_MOVE:
        trackpad_move(event);
        for (p = 0; p < event.getPointerCount(); p++)
          if (!is_trackpad_pointer(event.getPointerId(p)))
            _pointers.onTouchMove(event.getX(p), event.getY(p), event.getPointerId(p));
        break;
      case MotionEvent.ACTION_CANCEL:
        _tp_id1 = _tp_id2 = -1;
        _pointers.onTouchCancel();
        break;
      default:
        return (false);
    }
    return (true);
  }

  // --- Remote-mode trackpad: the empty middle of the split layout ---

  /** Zone in layout key-width units, [_tp_x0 >= _tp_x1] when there is none. */
  private float _tp_x0 = 0, _tp_x1 = 0;
  private int _tp_id1 = -1, _tp_id2 = -1;
  private float _tp_lx, _tp_ly, _tp_dx, _tp_dy, _tp_rx, _tp_ry, _tp_scroll_y;
  private long _tp_t;
  private boolean _tp_moved, _tp_two, _tp_drag;
  private long _tp_last_tap_up = -1000;
  private static final long TP_DRAG_WINDOW_MS = 300;
  private Paint _tp_paint = null;
  private static final float TP_SPEED = 1.5f;
  private static final long TP_TAP_MS = 220;

  /** The zone is the part of the gap every row has in common. *Requires remote
      mode*: the keyboard must have been split without middle keys. */
  private void compute_trackpad_zone()
  {
    _tp_x0 = _tp_x1 = 0;
    _tp_id1 = _tp_id2 = -1;
    if (RemoteMode.sink == null)
      return;
    float s = 0, e = Float.MAX_VALUE;
    for (KeyboardData.Row r : _keyboard.rows)
    {
      if (r.keys.size() < 2)
        continue;
      float x = 0, gap_start = 0, gap = 0;
      for (KeyboardData.Key k : r.keys)
      {
        if (k.shift > gap) { gap = k.shift; gap_start = x; }
        x += k.shift + k.width;
      }
      if (gap < 3f)
        return; // A row without a gap (numeric or special layout): no trackpad
      s = Math.max(s, gap_start);
      e = Math.min(e, gap_start + gap);
    }
    if (e - s >= 2f)
    {
      _tp_x0 = s;
      _tp_x1 = e;
    }
  }

  private float tp_left() { return _marginLeft + _tp_x0 * _keyWidth; }
  private float tp_right() { return _marginLeft + _tp_x1 * _keyWidth; }
  private float tp_bottom()
  {
    float y = _config.marginTop;
    for (KeyboardData.Row r : _keyboard.rows)
      y += (r.shift + r.height) * _tc.row_height;
    return y;
  }

  private boolean tp_active()
  {
    return _tp_x1 > _tp_x0 && RemoteMode.sink != null;
  }

  private boolean is_trackpad_pointer(int id)
  {
    return id == _tp_id1 || id == _tp_id2;
  }

  private boolean trackpad_down(int id, float x, float y, long t)
  {
    if (!tp_active() || x < tp_left() || x > tp_right()
        || y < _config.marginTop || y > tp_bottom())
      return false;
    if (_tp_id1 == -1)
    {
      _tp_id1 = id;
      _tp_lx = _tp_dx = x;
      _tp_ly = _tp_dy = y;
      _tp_t = t;
      _tp_moved = _tp_two = false;
      _tp_rx = _tp_ry = 0;
      // Tap, then touch down again quickly and move: drag (button held)
      _tp_drag = t - _tp_last_tap_up < TP_DRAG_WINDOW_MS;
      if (_tp_drag && RemoteMode.sink != null)
        RemoteMode.sink.mouse_button(1, true);
    }
    else if (_tp_id2 == -1)
    {
      _tp_id2 = id;
      _tp_two = true;
      _tp_scroll_y = y;
    }
    return true;
  }

  private void trackpad_move(MotionEvent e)
  {
    RemoteSink sink = RemoteMode.sink;
    if (sink == null || _tp_id1 == -1)
      return;
    int i1 = e.findPointerIndex(_tp_id1);
    if (i1 < 0)
      return;
    float density = getContext().getResources().getDisplayMetrics().density;
    if (_tp_id2 != -1)
    {
      // Two fingers: scroll
      int i2 = e.findPointerIndex(_tp_id2);
      if (i2 < 0)
        return;
      float y = (e.getY(i1) + e.getY(i2)) / 2;
      int notches = (int)((y - _tp_scroll_y) / (14 * density));
      if (notches != 0)
      {
        sink.mouse_scroll(-notches);
        _tp_scroll_y += notches * 14 * density;
        _tp_moved = true;
      }
      return;
    }
    float x = e.getX(i1), y = e.getY(i1);
    float dx = x - _tp_lx, dy = y - _tp_ly;
    _tp_lx = x;
    _tp_ly = y;
    if (Math.abs(x - _tp_dx) + Math.abs(y - _tp_dy) > 12 * density)
      _tp_moved = true;
    // Light acceleration for fast swipes; keep the fractional remainder
    float speed = TP_SPEED + Math.min((float)Math.hypot(dx, dy) / (12 * density), 1.5f);
    _tp_rx += dx * speed;
    _tp_ry += dy * speed;
    int mx = (int)_tp_rx, my = (int)_tp_ry;
    _tp_rx -= mx;
    _tp_ry -= my;
    if (mx != 0 || my != 0)
      sink.mouse_move(mx, my);
  }

  /** Returns whether the pointer belonged to the trackpad. A tap is a left
      click, a two-finger tap a right click. */
  private boolean trackpad_up(int id, long t)
  {
    if (!is_trackpad_pointer(id))
      return false;
    if (id == _tp_id2)
    {
      _tp_id2 = -1;
      return true;
    }
    // First finger lifted: end of gesture
    RemoteSink sink = RemoteMode.sink;
    boolean tap = !_tp_moved && t - _tp_t < TP_TAP_MS;
    boolean two = _tp_two;
    boolean drag = _tp_drag;
    _tp_id1 = _tp_id2 = -1;
    _tp_drag = false;
    if (drag)
    {
      if (sink != null)
        sink.mouse_button(1, false);
      _tp_last_tap_up = -1000;
      return true;
    }
    if (tap && sink != null)
    {
      int btn = two ? 2 : 1;
      sink.mouse_button(btn, true);
      sink.mouse_button(btn, false);
    }
    _tp_last_tap_up = (tap && !two) ? t : -1000;
    return true;
  }

  private void draw_trackpad(Canvas canvas)
  {
    if (!tp_active())
      return;
    if (_tp_paint == null)
      _tp_paint = new Paint();
    // Same color as the keys but dimmer, so the surface reads as inert
    _tp_paint.setColor(_theme.colorKey);
    _tp_paint.setAlpha(110);
    float r = _tc.row_height * 0.2f;
    _tmpRect.set(tp_left() + _tc.horizontal_margin, _config.marginTop + _tc.vertical_margin,
        tp_right() - _tc.horizontal_margin, tp_bottom() - _tc.vertical_margin);
    canvas.drawRoundRect(_tmpRect, r, r, _tp_paint);
    // Connection state, dim text with contrast against the block color
    int c = _theme.colorKey;
    boolean light = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 > 128;
    _tp_paint.setColor(light ? Color.BLACK : Color.WHITE);
    _tp_paint.setAlpha(150);
    _tp_paint.setTextAlign(Paint.Align.CENTER);
    _tp_paint.setTextSize(_tc.row_height * 0.3f);
    canvas.drawText(RemoteMode.connected ? "connected" : "not connected",
        _tmpRect.centerX(), _tmpRect.centerY(), _tp_paint);
  }

  private KeyboardData.Row getRowAtPosition(float ty)
  {
    float y = _config.marginTop;
    if (ty < y)
      return null;
    for (KeyboardData.Row row : _keyboard.rows)
    {
      y += (row.shift + row.height) * _tc.row_height;
      if (ty < y)
        return row;
    }
    return null;
  }

  private KeyboardData.Key getKeyAtPosition(float tx, float ty)
  {
    KeyboardData.Row row = getRowAtPosition(ty);
    float x = _marginLeft;
    if (row == null || tx < x)
      return null;
    for (KeyboardData.Key key : row.keys)
    {
      float xLeft = x + key.shift * _keyWidth;
      float xRight = xLeft + key.width * _keyWidth;
      if (tx < xLeft)
        return null;
      if (tx < xRight)
        return key;
      x = xRight;
    }
    return null;
  }

  private void vibrate()
  {
    VibratorCompat.vibrate(this, _config, VibratorCompat.Mode.TAP);
  }

  @Override
  public void onMeasure(int wSpec, int hSpec)
  {
    DisplayMetrics dm = getContext().getResources().getDisplayMetrics();
    int width = dm.widthPixels;
    _marginLeft = Math.max(_config.horizontal_margin_left, _insets_left);
    _marginRight = Math.max(_config.horizontal_margin_right, _insets_right);
    _marginBottom = _config.margin_bottom
      + _insets_bottom * _config.remote_nav_inset_pct / 100;
    _keyWidth = (width - _marginLeft - _marginRight) / _keyboard.keysWidth;
    _tc = new Theme.Computed(_theme, _config, _keyWidth, _keyboard);
    // Compute the size of labels based on the width or the height of keys. The
    // margin around keys is taken into account. Keys normal aspect ratio is
    // assumed to be 3/2 for a 10 columns layout. It's generally more, the
    // width computation is useful when the keyboard is unusually high.
    float labelBaseSize = Math.min(
        _tc.row_height - _tc.vertical_margin,
        (width / 10 - _tc.horizontal_margin) * 3/2
        ) * _config.characterSize;
    _mainLabelSize = labelBaseSize * _config.labelTextSize;
    _subLabelSize = labelBaseSize * _config.sublabelTextSize;
    int height =
      (int)(_tc.row_height * _keyboard.keysHeight
          + _config.marginTop + _marginBottom);
    setMeasuredDimension(width, height);
  }

  Rect _cached_exclusion_rect = new Rect();
  List<Rect> _cached_exclusion_rects = Arrays.asList(_cached_exclusion_rect);
  @Override
  public void onLayout(boolean changed, int left, int top, int right, int bottom)
  {
    if (!changed)
      return;
    // Since SDK 30, this is done automatically:
    // https://android.googlesource.com/platform/frameworks/base/+/android11-release/core/java/android/inputmethodservice/InputMethodService.java#852
    if (VERSION.SDK_INT == 29)
    {
      // Disable the back-gesture on the keyboard area
      _cached_exclusion_rect.set(
          left + (int)_marginLeft,
          top + (int)_config.marginTop,
          right - (int)_marginRight,
          bottom - (int)_marginBottom);
      setSystemGestureExclusionRects(_cached_exclusion_rects);
    }
  }

  @Override
  public WindowInsets onApplyWindowInsets(WindowInsets wi)
  {
    // LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS is set in [Keyboard2#updateSoftInputWindowLayoutParams] for SDK_INT >= 35.
    if (VERSION.SDK_INT < 35)
      return wi;
    int insets_types =
      WindowInsets.Type.systemBars()
      | WindowInsets.Type.displayCutout();
    Insets insets = wi.getInsets(insets_types);
    _insets_left = insets.left;
    _insets_right = insets.right;
    _insets_bottom = insets.bottom;
    return WindowInsets.CONSUMED;
  }

  /** Horizontal and vertical position of the 9 indexes. */
  static final Paint.Align[] LABEL_POSITION_H = new Paint.Align[]{
    Paint.Align.CENTER, Paint.Align.LEFT, Paint.Align.RIGHT, Paint.Align.LEFT,
    Paint.Align.RIGHT, Paint.Align.LEFT, Paint.Align.RIGHT,
    Paint.Align.CENTER, Paint.Align.CENTER
  };

  static final Vertical[] LABEL_POSITION_V = new Vertical[]{
    Vertical.CENTER, Vertical.TOP, Vertical.TOP, Vertical.BOTTOM,
    Vertical.BOTTOM, Vertical.CENTER, Vertical.CENTER, Vertical.TOP,
    Vertical.BOTTOM
  };

  @Override
  protected void onDraw(Canvas canvas)
  {
    if (_tc.keyboard_background_paint != null)
    {
      canvas.drawRect(
              0,
              0,
              getWidth(),
              getHeight(),
              _tc.keyboard_background_paint);
    }

    draw_trackpad(canvas);

    float y = _tc.margin_top;
    for (KeyboardData.Row row : _keyboard.rows)
    {
      y += row.shift * _tc.row_height;
      float x = _marginLeft + _tc.margin_left;
      float keyH = row.height * _tc.row_height - _tc.vertical_margin;
      for (KeyboardData.Key k : row.keys)
      {
        x += k.shift * _keyWidth;
        float keyW = _keyWidth * k.width - _tc.horizontal_margin;
        boolean isKeyDown = _pointers.isKeyDown(k);
        Theme.Computed.Key tc_key;
        if (isKeyDown)
          tc_key = _tc.key_activated;
        else
          switch (k.role)
          {
            case Action: tc_key = _tc.key_action; break;
            case Space_bar: tc_key = _tc.key_space_bar; break;
            case Suggestion: tc_key = _tc.key_suggestion; break;
            default:
            case Normal: tc_key = _tc.key; break;
          }
        drawKeyFrame(canvas, x, y, keyW, keyH, tc_key);
        if (k.keys[0] != null)
          drawLabel(canvas, k.keys[0], keyW / 2f + x, y, keyH, isKeyDown, tc_key);
        for (int i = 1; i < 9; i++)
        {
          if (k.keys[i] != null)
            drawSubLabel(canvas, k.keys[i], x, y, keyW, keyH, i, isKeyDown, tc_key);
        }
        drawIndication(canvas, k, x, y, keyW, keyH, _tc);
        x += _keyWidth * k.width;
      }
      y += row.height * _tc.row_height;
    }
  }

  @Override
  public void onAttachedToWindow()
  {
    super.onAttachedToWindow();
    RemoteMode.on_state_changed = this::postInvalidate;
  }

  @Override
  public void onDetachedFromWindow()
  {
    super.onDetachedFromWindow();
    RemoteMode.on_state_changed = null;
  }

  /** Draw borders and background of the key. */
  void drawKeyFrame(Canvas canvas, float x, float y, float keyW, float keyH,
      Theme.Computed.Key tc)
  {
    float r = tc.border_radius;
    float w = tc.border_width;
    float padding = w / 2.f;
    _tmpRect.set(x + padding, y + padding, x + keyW - padding, y + keyH - padding);
    canvas.drawRoundRect(_tmpRect, r, r, tc.bg_paint);
    if (w > 0.f)
    {
      float overlap = r - r * 0.85f + w; // sin(45°)
      drawBorder(canvas, x, y, x + overlap, y + keyH, tc.border_left_paint, tc);
      drawBorder(canvas, x + keyW - overlap, y, x + keyW, y + keyH, tc.border_right_paint, tc);
      drawBorder(canvas, x, y, x + keyW, y + overlap, tc.border_top_paint, tc);
      drawBorder(canvas, x, y + keyH - overlap, x + keyW, y + keyH, tc.border_bottom_paint, tc);
    }
  }

  /** Clip to draw a border at a time. This allows to call [drawRoundRect]
      several time with the same parameters but a different Paint. */
  void drawBorder(Canvas canvas, float clipl, float clipt, float clipr,
      float clipb, Paint paint, Theme.Computed.Key tc)
  {
    float r = tc.border_radius;
    canvas.save();
    canvas.clipRect(clipl, clipt, clipr, clipb);
    canvas.drawRoundRect(_tmpRect, r, r, paint);
    canvas.restore();
  }

  private int labelColor(KeyValue k, boolean isKeyDown, boolean sublabel)
  {
    if (isKeyDown)
    {
      int flags = _pointers.getKeyFlags(k);
      if (flags != -1)
      {
        if ((flags & Pointers.FLAG_P_LOCKED) != 0)
          return _theme.lockedColor;
        return _theme.activatedColor;
      }
      return _theme.pressedColor;
    }
    if (k.hasFlagsAny(KeyValue.FLAG_SECONDARY | KeyValue.FLAG_GREYED))
    {
      if (k.hasFlagsAny(KeyValue.FLAG_GREYED))
        return _theme.greyedLabelColor;
      return _theme.secondaryLabelColor;
    }
    return sublabel ? _theme.subLabelColor : _theme.labelColor;
  }

  private void drawLabel(Canvas canvas, KeyValue kv, float x, float y,
      float keyH, boolean isKeyDown, Theme.Computed.Key tc)
  {
    kv = modifyKey(kv, _mods);
    if (kv == null)
      return;
    float textSize = scaleTextSize(kv, true);
    Paint p = tc.label_paint(kv.hasFlagsAny(KeyValue.FLAG_KEY_FONT), labelColor(kv, isKeyDown, false), textSize);
    canvas.drawText(kv.getString(), x, (keyH - p.ascent() - p.descent()) / 2f + y, p);
  }

  private void drawSubLabel(Canvas canvas, KeyValue kv, float x, float y,
      float keyW, float keyH, int sub_index, boolean isKeyDown,
      Theme.Computed.Key tc)
  {
    Paint.Align a = LABEL_POSITION_H[sub_index];
    Vertical v = LABEL_POSITION_V[sub_index];
    kv = modifyKey(kv, _mods);
    if (kv == null)
      return;
    float textSize = scaleTextSize(kv, false);
    Paint p = tc.sublabel_paint(kv.hasFlagsAny(KeyValue.FLAG_KEY_FONT), labelColor(kv, isKeyDown, true), textSize, a);
    float subPadding = _config.keyPadding;
    if (v == Vertical.CENTER)
      y += (keyH - p.ascent() - p.descent()) / 2f;
    else
      y += (v == Vertical.TOP) ? subPadding - p.ascent() : keyH - subPadding - p.descent();
    if (a == Paint.Align.CENTER)
      x += keyW / 2f;
    else
      x += (a == Paint.Align.LEFT) ? subPadding : keyW - subPadding;
    String label = kv.getString();
    int label_len = label.length();
    // Limit the label of string keys to 3 characters
    if (label_len > 3 && kv.getKind() == KeyValue.Kind.String)
      label_len = 3;
    canvas.drawText(label, 0, label_len, x, y, p);
  }

  private void drawIndication(Canvas canvas, KeyboardData.Key k, float x,
      float y, float keyW, float keyH, Theme.Computed tc)
  {
    if (k.indication == null || k.indication.equals(""))
      return;
    Paint p = tc.indication_paint;
    p.setTextSize(_subLabelSize);
    canvas.drawText(k.indication, 0, k.indication.length(),
        x + keyW / 2f, (keyH - p.ascent() - p.descent()) * 4/5 + y, p);
  }

  private float scaleTextSize(KeyValue k, boolean main_label)
  {
    float smaller_font = k.hasFlagsAny(KeyValue.FLAG_SMALLER_FONT) ? 0.75f : 1.f;
    float label_size = main_label ? _mainLabelSize : _subLabelSize;
    return label_size * smaller_font;
  }
}
