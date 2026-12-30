package app.timeguard.android;

import android.content.ComponentName;
import android.os.*;
import java.lang.reflect.*;
import java.util.List;

/**
 * Non-daemon Shizuku user service. Only a top package identifier is returned. No screen content,
 * file access, package control or arbitrary command interface.
 */
public final class TaskSource extends Binder {
  static final String ID = "app.timeguard.android.tasks";
  static final int REGISTER = 1, UPDATE = 2, QUERY = 3, EXEMPT = 4, RESTORE = 5, RESULT = 6;
  private IBinder client;
  private Object manager, listener;
  private Method getTasks, unregister;
  private Object[] args;
  private final HandlerThread thread = new HandlerThread("focus-events");
  private final Handler handler;
  private String last = "";

  public TaskSource() {
    attachInterface(null, ID);
    thread.start();
    handler = new Handler(thread.getLooper());
  }

  private final Runnable read = () -> publish(false);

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
              handler.removeCallbacks(read);
              handler.post(read);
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

  private String top() throws Exception {
    List<?> tasks = (List<?>) getTasks.invoke(manager, args);
    if (tasks.isEmpty()) return null;
    Object task = tasks.get(0);
    ComponentName name = (ComponentName) task.getClass().getField("topActivity").get(task);
    return name == null ? null : name.getPackageName();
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
    if (code == EXEMPT || code == RESTORE) {
      in.enforceInterface(ID);
      if (client != null) handler.post(() -> power(code == EXEMPT));
      return true;
    }
    if (code == REGISTER || code == QUERY) {
      in.enforceInterface(ID);
      if (code == REGISTER) {
        IBinder ch = in.readStrongBinder();
        handler.post(
            () -> {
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
      } else handler.post(() -> publish(true));
      return true;
    }
    return super.onTransact(code, in, reply, flags);
  }
}
