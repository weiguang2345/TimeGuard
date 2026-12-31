package app.timeguard.android;

import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import rikka.shizuku.Shizuku;

final class Bridge implements ServiceConnection {
  final App a;
  final Shizuku.UserServiceArgs args;
  boolean bound, ready, unsupported;
  IBinder remote, token;
  String info = "未连接", lastError = "";
  int failures;
  final Runnable timeout = this::onTimeout;

  void onTimeout() {
    if (bound && !ready) {
      release();
      report("连接超时");
      reconnect();
      a.changed();
    }
  }

  void report(String reason) {
    info = reason;
    lastError = reason;
    if (failures == 0 && a.useS())
      a.toast("Shizuku " + reason + (a.useA() ? "，继续使用无障碍" : "，请检查服务"));
  }

  void reconnect() {
    a.ui.removeCallbacks(retry);
    if (!a.useS() || !granted() || unsupported || failures >= 4) return;
    int delay = new int[] {1500, 4500, 12000, 30000}[failures++];
    info = "正在等待重连";
    a.ui.postDelayed(retry, delay);
  }

  int generation;
  final Runnable retry = this::sync;

  Bridge(App a) {
    this.a = a;
    args =
        new Shizuku.UserServiceArgs(new ComponentName(a, TaskSource.class))
            .daemon(false)
            .processNameSuffix("window")
            .version(230)
            .tag("timeguard-window");
    Shizuku.addBinderReceivedListenerSticky(
        () ->
            a.ui.post(
                () -> {
                  unsupported = false;
                  failures = 0;
                  sync();
                }));
    Shizuku.addBinderDeadListener(() -> a.ui.post(() -> lost("连接中断")));
    Shizuku.addRequestPermissionResultListener((code, result) -> a.ui.post(this::sync));
  }

  boolean granted() {
    try {
      return Shizuku.pingBinder()
          && !Shizuku.isPreV11()
          && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
    } catch (Throwable t) {
      return false;
    }
  }

  void authorize() {
    try {
      if (!Shizuku.pingBinder()) {
        a.toast("请先启动 Shizuku");
        return;
      }
      if (!granted()) Shizuku.requestPermission(31);
      else {
        unsupported = false;
        failures = 0;
        release();
        sync();
        a.toast("正在重新连接");
      }
    } catch (Throwable t) {
      a.toast("请在 Shizuku 中检查授权");
    }
  }

  void sync() {
    if (!a.useS() || !granted()) {
      release();
      info = !a.useS() ? "未启用" : Shizuku.pingBinder() ? "尚未授权" : "未连接";
      a.changed();
      return;
    }
    if (bound || unsupported) return;
    try {
      info = "连接中";
      bound = true;
      a.ui.removeCallbacks(retry);
      a.ui.postDelayed(timeout, 8000);
      Shizuku.bindUserService(args, this);
    } catch (Throwable t) {
      bound = false;
      a.ui.removeCallbacks(timeout);
      report("服务不可用");
      reconnect();
    }
    a.changed();
  }

  void release() {
    a.ui.removeCallbacks(timeout);
    a.ui.removeCallbacks(retry);
    boolean was = bound;
    generation++;
    bound = false;
    ready = false;
    remote = null;
    token = null;
    a.engine.stopChannelLost();
    if (was)
      try {
        Shizuku.unbindUserService(args, this, true);
      } catch (Throwable ignored) {
      }
  }

  void lost(String reason) {
    boolean was = bound;
    generation++;
    ready = false;
    remote = null;
    token = null;
    a.engine.stopChannelLost();
    bound = false;
    a.ui.removeCallbacks(timeout);
    if (was && a.useS()) report(reason);
    else info = reason;
    if (!a.useA()) a.engine.clearFocus();
    if (was) reconnect();
    a.changed();
  }

  void send(int code, IBinder callback) {
    if (remote == null) return;
    Parcel p = Parcel.obtain();
    try {
      p.writeInterfaceToken(TaskSource.ID);
      if (callback != null) p.writeStrongBinder(callback);
      remote.transact(code, p, null, IBinder.FLAG_ONEWAY);
    } catch (Exception e) {
      lost("连接中断");
    } finally {
      p.recycle();
    }
  }

  boolean stopPackage(String pkg, long request) {
    if (!a.shReady()
        || remote == null
        || token == null
        || !StopPolicy.eligible(pkg)
        || !a.data.managed(pkg)
        || !a.data.b("stopAccepted", false)
        || !a.data.b("stopEnabled", true)) return false;
    Parcel p = Parcel.obtain();
    try {
      p.writeInterfaceToken(TaskSource.ID);
      p.writeStrongBinder(token);
      p.writeLong(request);
      p.writeLong(SystemClock.elapsedRealtime());
      p.writeString(pkg);
      return remote.transact(TaskSource.STOP, p, null, IBinder.FLAG_ONEWAY);
    } catch (Exception failure) {
      return false;
    } finally {
      p.recycle();
    }
  }

  // Let the current event attach the overlay before requesting a second
  // opinion. Collapse requests already queued on the same UI turn.
  private boolean queryPending;

  void query() {
    if (!ready || queryPending) return;
    queryPending = true;
    a.ui.post(
        () -> {
          queryPending = false;
          if (ready && a.useS()) send(TaskSource.QUERY, null);
        });
  }

  @Override
  public void onServiceConnected(ComponentName name, IBinder b) {
    if (!bound || !a.useS()) return;
    remote = b;
    int epoch = ++generation;
    try {
      b.linkToDeath(
          () ->
              a.ui.post(
                  () -> {
                    if (epoch == generation) lost("辅助服务已断开");
                  }),
          0);
    } catch (RemoteException e) {
      lost("辅助服务已断开");
      return;
    }
    send(
        TaskSource.REGISTER,
        token =
            new Binder() {
              @Override
              protected boolean onTransact(int code, Parcel p, Parcel r, int flags)
                  throws RemoteException {
                if (code == TaskSource.STOP_RESULT) {
                  p.enforceInterface(TaskSource.ID);
                  long seq = p.readLong();
                  String target = p.readString();
                  int status = p.readInt();
                  a.ui.post(
                      () -> {
                        if (epoch == generation) a.engine.stopResult(seq, target, status);
                      });
                  return true;
                }
                if (code == TaskSource.RESULT) {
                  p.enforceInterface(TaskSource.ID);
                  boolean ok = p.readInt() != 0, enable = p.readInt() != 0;
                  a.ui.postDelayed(
                      () -> {
                        if (epoch != generation) return;
                        a.toast(
                            ok && a.data.exempt() == enable
                                ? (enable ? "TimeGuard 已加入电池优化例外" : "已恢复系统电池优化")
                                : "系统未允许，请到电池设置中手动调整");
                        a.changed();
                      },
                      500);
                  return true;
                }
                if (code != TaskSource.UPDATE) return super.onTransact(code, p, r, flags);
                p.enforceInterface(TaskSource.ID);
                String pkg = p.readString();
                long when = p.readLong();

                a.ui.post(
                    () -> {
                      if (epoch != generation || !a.useS()) return;
                      if (pkg == null || pkg.isEmpty()) {
                        unsupported = true;
                        release();
                        report("系统不支持任务监听");
                        a.changed();
                        return;
                      }
                      if (!ready) {
                        ready = true;
                        a.data.flag("shUsed", true);
                        failures = 0;
                        lastError = "";
                        a.ui.removeCallbacks(timeout);
                        info = "任务监听已连接";
                        a.changed();
                      }
                      if (a.shReady()) a.engine.event(pkg, when, true);
                    });
                return true;
              }
            });
  }

  @Override
  public void onServiceDisconnected(ComponentName name) {
    if (bound && remote != null) lost("等待重连");
  }
}
