package juloo.keyboard2.predict;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import java.util.function.Consumer;
import juloo.keyboard2.suggestions.Predictor;

/** Client for an optional suggestion-provider app (for example the "Cyberdeck
    Predictor" companion). Nothing in this repository depends on it being
    installed: without it, [request] does nothing.

    Contract, shared with the provider:
    - Bind the service handling action [ACTION]. It is protected by the
      signature permission [PERMISSION], and this client only binds a service
      whose package is signed with the same key as this app, so another app
      can't impersonate the provider and receive what is typed.
    - Send a Message with what = [MSG_SUGGEST], replyTo, and a Bundle with
      "seq" (int), "context" (String), "partial" (String).
    - The reply has what = [MSG_SUGGEST] and a Bundle with "seq" (echoed) and
      "suggestions" (String[], best first).
    Text typed is sent to that app and nowhere else. */
public final class PredictorClient implements Predictor, ServiceConnection
{
  static final String TAG = "CyberdeckClient";
  public static final String ACTION = "juloo.keyboard2.action.PREDICT";
  public static final String PERMISSION = "juloo.keyboard2.permission.USE_PREDICTOR";
  static final int MSG_SUGGEST = 1;
  /** Don't look for the provider more often than this. */
  static final long REBIND_INTERVAL_MS = 30_000;

  final Context _ctx;
  final Messenger _reply;
  Messenger _service = null;
  long _last_bind_attempt = -REBIND_INTERVAL_MS;

  int _seq = 0;
  boolean _in_flight = false;
  /** Newest request that couldn't be sent yet because one is in flight. */
  Bundle _pending = null;
  Consumer<String[]> _cb = null;

  public PredictorClient(Context ctx)
  {
    _ctx = ctx;
    _reply = new Messenger(new Handler(Looper.getMainLooper(), this::on_reply));
    bind();
  }

  public void close()
  {
    try { _ctx.unbindService(this); } catch (IllegalArgumentException e) {}
    _service = null;
  }

  void bind()
  {
    _last_bind_attempt = SystemClock.elapsedRealtime();
    PackageManager pm = _ctx.getPackageManager();
    Intent i = new Intent(ACTION);
    for (ResolveInfo ri : pm.queryIntentServices(i, 0))
    {
      String pkg = ri.serviceInfo.packageName;
      if (pm.checkSignatures(_ctx.getPackageName(), pkg)
          != PackageManager.SIGNATURE_MATCH)
        continue;
      i.setComponent(new ComponentName(pkg, ri.serviceInfo.name));
      boolean ok = _ctx.bindService(i, this, Context.BIND_AUTO_CREATE);
      Log.i(TAG, "bind " + pkg + " -> " + ok);
      return;
    }
    Log.i(TAG, "no signature-matching provider found");
  }

  @Override
  public void onServiceConnected(ComponentName n, IBinder b)
  {
    Log.i(TAG, "connected");
    _service = new Messenger(b);
    _in_flight = false;
    send_pending();
  }

  @Override
  public void onServiceDisconnected(ComponentName n)
  {
    _service = null;
    _in_flight = false;
  }

  @Override
  public void request(String context, String partial, Consumer<String[]> cb)
  {
    Log.d(TAG, "request seq=" + (_seq + 1) + " context_len=" + context.length()
        + " partial_len=" + partial.length() + " connected=" + (_service != null));
    if (_service == null)
    {
      if (SystemClock.elapsedRealtime() - _last_bind_attempt > REBIND_INTERVAL_MS)
        bind();
      return;
    }
    Bundle b = new Bundle();
    b.putInt("seq", ++_seq);
    b.putString("context", context);
    b.putString("partial", partial);
    _cb = cb;
    _pending = b; // Only the newest request matters
    if (!_in_flight)
      send_pending();
  }

  void send_pending()
  {
    if (_pending == null || _service == null)
      return;
    Message m = Message.obtain(null, MSG_SUGGEST);
    m.setData(_pending);
    m.replyTo = _reply;
    _pending = null;
    try
    {
      _service.send(m);
      _in_flight = true;
    }
    catch (RemoteException e)
    {
      _service = null;
      _in_flight = false;
    }
  }

  boolean on_reply(Message m)
  {
    _in_flight = false;
    Bundle b = m.getData();
    if (m.what == MSG_SUGGEST && b != null && b.getInt("seq") == _seq
        && _cb != null)
    {
      String[] s = b.getStringArray("suggestions");
      Log.d(TAG, "reply seq=" + _seq + " count=" + (s == null ? -1 : s.length));
      if (s != null)
        _cb.accept(s);
    }
    send_pending(); // A newer request arrived while this one ran
    return true;
  }
}
