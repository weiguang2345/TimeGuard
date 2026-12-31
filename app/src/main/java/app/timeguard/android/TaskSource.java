package app.timeguard.android;

import android.content.ComponentName;
import android.os.*;
import java.lang.reflect.*;
import java.util.List;

/**
 * Non-daemon Shizuku user service. Reports the foreground package. Supports a checked user request
 * to stop that package.
 */
public final class TaskSource extends Binder {
  static final String ID = "app.timeguard.android.tasks";
  static final int REGISTER = 1,
      UPDATE = 2,
      QUERY = 3,
      EXEMPT = 4,
      RESTORE = 5,
      RESULT = 6,
      STOP = 9,
      STOP_RESULT = 10;
  private IBinder client;
  private Object manager, listener;
  private Method getTasks, unregister;
  private Object[] args;
  private final HandlerThread thread = new HandlerThread("focus-events");
  private final Handler handler;
  private String last;
  private volatile int ownerUid = -1;

  public TaskSource() {
    attachInterface(null, ID);
    thread.start();
    handler = new Handler(thread.getLooper());
  }

  // Keep one pending stack read. A burst must not keep moving it to
  // the end of the queue. A forced query upgrades a pending callback.
  private boolean queued, forceRead;

  private synchronized void requestRead(boolean force) {
    forceRead |= force;
    if (!queued) queued = handler.post(this::drainReads);
  }

  private void drainReads() {
    boolean force;
    synchronized (this) {
      queued = false;
      force = forceRead;
      forceRead = false;
    }
    publish(force);
  }

  private void start() throws Exception {
    if (listener != null) return;
    boolean modern = Build.VERSION.SDK_INT >= 29;
    String type = modern ? "ActivityTaskManager" : "ActivityManager";
    Class<?> api = Class.forName("android.app.I" + type);
    manager = Class.forName("android.app." + type).getMethod("getService").invoke(null);
    for (Method m : api.getMethods()) {
      if (!m.getName().equals("getTasks")) continue;
      Class<?>[] params = m.getParameterTypes();
      if (params.length == 0 || params[0] != int.class) continue;
      Object[] a = new Object[params.length];
      a[0] = 1;
      boolean ok = true;
      for (int i = 1; i < params.length; i++) {
        if (params[i] == boolean.class) a[i] = false;
        else if (params[i] == int.class) a[i] = 0;
        else ok = false;
      }
      if (ok) {
        getTasks = m;
        args = a;
        break;
      }
    }
    if (getTasks == null || top() == null) throw new IllegalStateException("getTasks");
    Class<?> it = Class.forName("android.app.ITaskStackListener");
    Binder callbacks =
        new Binder() {
          @Override
          protected boolean onTransact(int code, Parcel d, Parcel r, int f) throws RemoteException {
            if (code >= FIRST_CALL_TRANSACTION && code <= LAST_CALL_TRANSACTION) {
              requestRead(false);
              if (r != null) r.writeNoException();
              return true;
            }
            return super.onTransact(code, d, r, f);
          }
        };
    callbacks.attachInterface(null, it.getName());
    Object obs =
        Class.forName(it.getName() + "$Stub")
            .getMethod("asInterface", IBinder.class)
            .invoke(null, callbacks);
    unregister = api.getMethod("unregisterTaskStackListener", it);
    api.getMethod("registerTaskStackListener", it).invoke(manager, obs);
    listener = obs;
  }

  private static Object field(Object obj, String key, Object fallback) {
    try {
      return obj.getClass().getField(key).get(obj);
    } catch (Exception e) {
      return fallback;
    }
  }

  static String packageOf(Object task) {
    Object top = field(task, "topActivity", null);
    return top instanceof ComponentName ? ((ComponentName) top).getPackageName() : null;
  }

  static int userOf(Object task) {
    Object user = field(task, "userId", null);
    if (user instanceof Integer) return (int) user;
    Object activity = field(task, "topActivityInfo", null);
    if (activity instanceof android.content.pm.ActivityInfo) {
      android.content.pm.ApplicationInfo app =
          ((android.content.pm.ActivityInfo) activity).applicationInfo;
      if (app != null && app.uid >= 0) return app.uid / 100000;
    }
    return -1;
  }

  static boolean possibleFront(Object task) {
    return task != null
        && Integer.valueOf(0).equals(field(task, "displayId", 0))
        && !Boolean.FALSE.equals(field(task, "isFocused", null))
        && !Boolean.FALSE.equals(field(task, "isVisible", null));
  }

  static Object chooseFront(List<?> tasks) {
    for (Object t : tasks)
      if (possibleFront(t) && Boolean.TRUE.equals(field(t, "isFocused", null))) return t;
    // Older releases expose only stack order. An ambiguous first entry may
    // trigger a gate, but stop() independently rejects a known focus mismatch.
    return tasks.isEmpty() ? null : tasks.get(0);
  }

  private Object front() throws Exception {
    List<?> list = (List<?>) getTasks.invoke(manager, args);
    if (list.isEmpty() || possibleFront(list.get(0))) return chooseFront(list);
    // Expand the query only on a contradictory event, never on a timer.
    Object[] more = args.clone();
    more[0] = 6;
    return chooseFront((List<?>) getTasks.invoke(manager, more));
  }

  private String top() throws Exception {
    return packageOf(front());
  }

  private boolean authorized(int uid) throws Exception {
    Object pm = Class.forName("android.app.AppGlobals").getMethod("getPackageManager").invoke(null);
    String[] packages =
        (String[])
            Class.forName("android.content.pm.IPackageManager")
                .getMethod("getPackagesForUid", int.class)
                .invoke(pm, uid);
    return packages != null && packages.length == 1 && StopPolicy.SELF.equals(packages[0]);
  }

  private void reply(IBinder token, long seq, String pkg, int status) {
    if (client != token) return;
    Parcel p = Parcel.obtain();
    try {
      p.writeInterfaceToken(ID);
      p.writeLong(seq);
      p.writeString(pkg);
      p.writeInt(status);
      token.transact(STOP_RESULT, p, null, FLAG_ONEWAY);
    } catch (RemoteException ignored) {
    } finally {
      p.recycle();
    }
  }

  // The only control operation is a typed, short-lived request tied to a live client.
  // No shell command, PID, arbitrary Android user, or geometry supplied by the UI.
  private void stop(IBinder token, int caller, long seq, long when, String pkg) {
    if (token == null || token != client || caller != ownerUid || !token.isBinderAlive()) return;
    try {
      if (!StopPolicy.eligible(pkg) || !authorized(caller)) {
        reply(token, seq, pkg, StopPolicy.DENIED);
        return;
      }
      Object am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
      Method stop =
          Class.forName("android.app.IActivityManager")
              .getMethod("forceStopPackage", String.class, int.class);
      Object live = front();
      int user = userOf(live);
      if (!possibleFront(live)
          || !StopPolicy.matches(
              pkg, packageOf(live), user, caller, SystemClock.elapsedRealtime() - when)) {
        reply(token, seq, pkg, StopPolicy.CHANGED);
        publish(true);
        return;
      }
      stop.invoke(am, pkg, user);
      // Check the outcome once the transition settles. Never issue a second stop.
      handler.postDelayed(() -> checkStopped(token, seq, pkg, false), 160);
    } catch (Exception denied) {
      reply(token, seq, pkg, StopPolicy.DENIED);
    }
  }

  private void checkStopped(IBinder token, long seq, String pkg, boolean finalCheck) {
    if (client != token) return;
    String current = null;
    try {
      current = top();
    } catch (Exception ignored) {
    }
    if ((current == null || pkg.equals(current)) && !finalCheck) {
      handler.postDelayed(() -> checkStopped(token, seq, pkg, true), 280);
      return;
    }
    reply(
        token,
        seq,
        pkg,
        current != null && !pkg.equals(current) ? StopPolicy.OK : StopPolicy.UNCONFIRMED);
    publish(true);
  }

  private void publish(boolean force) {
    if (client == null) return;
    Parcel out = Parcel.obtain();
    try {
      long stamp = SystemClock.uptimeMillis();
      String name = top();
      if (name == null || (!force && name.equals(last))) return;
      out.writeInterfaceToken(ID);
      out.writeString(name);
      out.writeLong(stamp);

      client.transact(UPDATE, out, null, FLAG_ONEWAY);
      last = name;
    } catch (Exception ignored) {
    } finally {
      out.recycle();
    }
  }

  // User-initiated battery setting for this application only. Never renew automatically.
  private void power(boolean enable) {
    boolean ok = false;
    try {
      IBinder binder =
          (IBinder)
              Class.forName("android.os.ServiceManager")
                  .getMethod("getService", String.class)
                  .invoke(null, "deviceidle");
      Class<?> api = Class.forName("android.os.IDeviceIdleController");
      Object controller =
          Class.forName("android.os.IDeviceIdleController$Stub")
              .getMethod("asInterface", IBinder.class)
              .invoke(null, binder);
      String operation = enable ? "addPowerSaveWhitelistApp" : "removePowerSaveWhitelistApp";
      api.getMethod(operation, String.class).invoke(controller, "app.timeguard.android");
      ok = true;
    } catch (Exception ignored) {
    }
    Parcel p = Parcel.obtain();
    try {
      p.writeInterfaceToken(ID);
      p.writeInt(ok ? 1 : 0);
      p.writeInt(enable ? 1 : 0);
      client.transact(RESULT, p, null, FLAG_ONEWAY);
    } catch (Exception ignored) {
    } finally {
      p.recycle();
    }
  }

  @Override
  protected boolean onTransact(int code, Parcel in, Parcel reply, int flags)
      throws RemoteException {
    if (code == 16777115) {
      if (listener != null)
        try {
          unregister.invoke(manager, listener);
        } catch (Exception ignored) {
        }
      thread.quitSafely();
      System.exit(0);
      return true;
    }
    int caller = Binder.getCallingUid();
    if (code == STOP) {
      in.enforceInterface(ID);
      IBinder token = in.readStrongBinder();
      long seq = in.readLong(), when = in.readLong();
      String pkg = in.readString();
      if (seq > 0 && StopPolicy.eligible(pkg))
        handler.post(() -> stop(token, caller, seq, when, pkg));
      return true;
    }
    if (code == EXEMPT || code == RESTORE) {
      in.enforceInterface(ID);
      if (caller == ownerUid)
        handler.post(
            () -> {
              if (client != null && caller == ownerUid) power(code == EXEMPT);
            });
      return true;
    }
    if (code == REGISTER || code == QUERY) {
      in.enforceInterface(ID);
      if (code == REGISTER) {
        IBinder ch = in.readStrongBinder();
        handler.post(
            () -> {
              if (ch == null || (client != null && client.isBinderAlive() && ownerUid != caller))
                return;
              ownerUid = caller;
              client = ch;
              try {
                start();
                publish(true);
              } catch (Throwable t) {
                Parcel p = Parcel.obtain();
                try {
                  p.writeInterfaceToken(ID);
                  p.writeString("");
                  p.writeLong(0);
                  ch.transact(UPDATE, p, null, FLAG_ONEWAY);
                } catch (Exception ignored) {
                } finally {
                  p.recycle();
                }
              }
            });
      } else if (caller == ownerUid) requestRead(true);
      return true;
    }
    return super.onTransact(code, in, reply, flags);
  }
}
