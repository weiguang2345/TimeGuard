package app.timeguard.android;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.widget.*;

public final class App extends Application {
  Data data;
  Engine engine;
  final DeviceUsage device = new DeviceUsage(this);
  Bridge bridge;
  Watcher watcher;
  Keep keep;
  Runnable refresh;
  final Handler ui = new Handler(Looper.getMainLooper());

  @Override
  public void onCreate() {
    super.onCreate();
    data = new Data(this);
    engine = new Engine(this);
    bridge = new Bridge(this);
  }

  private final java.util.concurrent.ExecutorService icons =
      java.util.concurrent.Executors.newSingleThreadExecutor(r -> new Thread(r, "icons"));

  void loadIcon(String pkg, ImageView target) {
    icons.execute(
        () -> {
          try {
            android.graphics.drawable.Drawable icon = getPackageManager().getApplicationIcon(pkg);
            ui.post(() -> target.setImageDrawable(icon));
          } catch (Exception ignored) {
          }
        });
  }

  void changed() {
    if (keep != null) keep.show();
    if (refresh != null) refresh.run();
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  boolean paused() {
    return data.b("enabled", true) && data.b("notificationPause", false);
  }

  boolean wantsNotification() {
    return data.b("enabled", true) && (data.b("keep", false) || data.n("mode", 0) == 2);
  }

  boolean active() {
    return data.b("enabled", true) && !paused();
  }

  boolean useA() {
    return active() && watcher != null && data.n("mode", 0) != 2;
  }

  boolean useS() {
    return active() && data.n("mode", 0) != 1;
  }

  boolean shReady() {
    return useS() && bridge.ready && (useA() || Settings.canDrawOverlays(this));
  }

  String state() {
    if (!active()) return "已暂停";
    if (useA()) return shReady() ? "双通道守护中" : "无障碍守护中";
    if (shReady()) return "Shizuku 守护中";
    return "等待授权";
  }

  void update() {
    engine.reset();
    syncServices();
  }

  void syncServices() {
    if (wantsNotification()) {
      try {
        startForegroundService(new Intent(this, Keep.class));
      } catch (RuntimeException e) {
        engine.error = "常驻服务启动受限，请打开TimeGuard";
      }
    } else stopService(new Intent(this, Keep.class));
    bridge.sync();
    changed();
  }
}
