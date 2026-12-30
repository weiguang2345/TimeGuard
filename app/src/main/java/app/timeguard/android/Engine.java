package app.timeguard.android;

import android.accessibilityservice.AccessibilityService;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import java.util.*;

/** Main looper owns both channels. Only one window and one billable segment can exist. */
final class Engine {
  final App a;
  final Data d;
  final Handler h;
  final Policy.Order order = new Policy.Order();
  final HashMap<String, Run> sessions = new HashMap<>();
  final PowerManager power;
  final KeyguardManager keys;
  final Set<String> temporary =
      new HashSet<>(
          Arrays.asList(
              "android",
              "com.android.systemui",
              "com.android.permissioncontroller",
              "com.google.android.permissioncontroller",
              "com.android.packageinstaller",
              "com.vivo.permissionmanager",
              "com.android.providers.media.module",
              "com.google.android.providers.media.module"));
  String ime, foreground = "", pending = "", error = "", lastScreen = "", day = Data.day();
  long since, received, draw = -1, events, shows, rev, stale;
  boolean sleeping;
  Gate gate;
  Run run;

  static class Run {
    long left, away = -1, key, warn;
    boolean warned;
  }

  final Runnable tick = this::evaluate;
  final Runnable exit =
      () -> {
        if (!pending.isEmpty()) {
          String s = pending;
          pending = "";
          move(s);
        }
      };
  final Runnable focus = this::restore;

  void restore() {
    if (!sleeping && a.active() && !lastScreen.isEmpty() && order.pkg.isEmpty())
      event(lastScreen, SystemClock.uptimeMillis(), false);
  }

  Engine(App app) {
    a = app;
    d = a.data;
    h = a.ui;
    ime = d.ime();
    power = a.getSystemService(PowerManager.class);
    keys = a.getSystemService(KeyguardManager.class);
    IntentFilter f = new IntentFilter();
    for (String s :
        new String[] {
          Intent.ACTION_SCREEN_OFF,
          Intent.ACTION_SCREEN_ON,
          Intent.ACTION_USER_PRESENT,
          Intent.ACTION_TIME_CHANGED,
          Intent.ACTION_TIMEZONE_CHANGED,
          Intent.ACTION_DATE_CHANGED,
          Intent.ACTION_INPUT_METHOD_CHANGED
        }) f.addAction(s);
    BroadcastReceiver r =
        new BroadcastReceiver() {
          @Override
          public void onReceive(Context c, Intent i) {
            String action = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
              sleeping = true;
              lastScreen = foreground;
              reset();
            } else if (Intent.ACTION_USER_PRESENT.equals(action)
                || Intent.ACTION_SCREEN_ON.equals(action)) {
              if (!keys.isKeyguardLocked()) {
                sleeping = false;
                a.bridge.query();
                h.removeCallbacks(focus);
                h.postDelayed(focus, 170);
              }
            } else if (Intent.ACTION_INPUT_METHOD_CHANGED.equals(action)) ime = d.ime();
            else if (!sleeping && !foreground.isEmpty()) evaluate();
          }
        };
    if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
    else a.registerReceiver(r, f);
  }

  void event(String pkg, long time, boolean fromShizuku) {
    if (!a.active()
        || (!a.useA() && !a.shReady())
        || pkg == null
        || pkg.isEmpty()
        || temporary.contains(pkg)
        || pkg.equals(ime)) return;
    if (!power.isInteractive() || keys.isKeyguardLocked()) return;
    sleeping = false;
    long now = SystemClock.uptimeMillis();
    if (time <= 0 || time > now) time = now;
    if (time < order.last) {
      stale++;
      return;
    }
    events++;
    if (pkg.equals(a.getPackageName()) && gate != null && !fromShizuku) return;
    if (pkg.equals(foreground)) {
      h.removeCallbacks(exit);
      pending = "";
      order.accept(pkg, time, false);
      return;
    }
    if (!order.accept(pkg, time, false)) return;
    h.removeCallbacks(exit);
    pending = "";
    if (!d.managed(pkg) && gate != null) {
      // Verify an apparent exit. Never delay showing a managed target.
      pending = pkg;
      h.postDelayed(exit, 105);
      if (!fromShizuku) a.bridge.query();
      return;
    }
    received = now;
    move(pkg);
  }

  void checkpoint() {
    if (run == null) return;
    long now = SystemClock.elapsedRealtime();
    long ms = Math.max(0, Math.min(run.left, now - since));
    d.charge(day, foreground, ms, run.key);
    run.left -= ms;
    since = now;
  }

  void move(String id) {
    checkpoint();
    if (run != null) run.away = SystemClock.elapsedRealtime();
    run = null;
    h.removeCallbacks(tick);
    hide();
    foreground = id;
    rev++;
    if (!d.managed(id)) return;
    String nowDay = Data.day();
    if (!day.equals(nowDay)) {
      sessions.clear();
      day = nowDay;
    }
    Run old = sessions.get(id);
    if (old != null
        && Policy.resume(
            old.left,
            SystemClock.elapsedRealtime() - old.away,
            d.b("pause:" + id, false) ? 86400 : d.n("grace:" + id, 30))) {
      run = old;
      since = SystemClock.elapsedRealtime();
    } else if (old != null && old.left > 0) sessions.remove(id);
    evaluate();
  }

  void reset() {
    h.removeCallbacks(exit);
    h.removeCallbacks(focus);
    pending = "";
    move("");
    order.pkg = "";
    order.last = SystemClock.uptimeMillis() - 1;
  }

  void rehost() {
    if (!a.useA() && !a.shReady()) {
      reset();
      return;
    }
    if (gate != null) {
      hide();
      evaluate();
    }
    a.bridge.query();
  }

  void hide() {
    if (gate != null) {
      Gate old = gate;
      gate = null;
      old.remove();
    }
  }

  String reason() {
    String id = foreground;
    if (d.blocked(id)) return "当前为禁用时段，" + Data.clock(d.n("to:" + id, 0)) + " 后可用";
    if (d.budget(id) <= 0) return "今天的使用额度已用完";
    int max = d.n("times:" + id, 0);
    if (max > 0 && d.count(Data.day(), id) >= max && run == null) return "今天的打开次数已用完";
    return "";
  }

  void evaluate() {
    h.removeCallbacks(tick);
    if (!a.active() || !d.managed(foreground) || sleeping || (!a.useA() && !a.shReady())) {
      hide();
      return;
    }
    checkpoint();
    String today = Data.day();
    if (!today.equals(day)) {
      day = today;
      sessions.clear();
      run = null;
      hide();
    }
    String why = reason();
    long wait = Long.MAX_VALUE;
    if (run != null && why.isEmpty() && run.left > 0) {
      hide();
      if (!run.warned && run.warn > 0 && run.left <= run.warn) {
        run.warned = true;
        a.toast("TimeGuard · " + d.label(foreground) + " 还剩 " + Data.duration(run.left + 999));
      }
      wait = Math.min(60000, Math.min(run.left, d.budget(foreground)));
      if (!run.warned && run.warn > 0) wait = Math.min(wait, run.left - run.warn);
    } else {
      boolean ext = sessions.containsKey(foreground) && sessions.get(foreground).left <= 0;
      if (run != null) {
        run = null;
        why = reason();
      }
      if (!why.isEmpty()) {
        sessions.remove(foreground);
        ext = false;
      }
      if (gate == null || !gate.block.equals(why)) {
        hide();
        try {
          gate = new Gate(this, foreground, why, ext);
          gate.show();
          shows++;
          error = "";
        } catch (RuntimeException ex) {
          hide();
          error = "拦截窗失败 · " + ex.getClass().getSimpleName();
          if (retryRev != rev) {
            retryRev = rev;
            h.postDelayed(tick, 180);
          } else a.toast("TimeGuard 无法显示，请检查悬浮窗或无障碍权限");
          return;
        }
      }
    }
    Calendar cal = Calendar.getInstance();
    int current = cal.get(11) * 60 + cal.get(12);
    int start = d.n("from:" + foreground, 0), end = d.n("to:" + foreground, 0);
    int delta = 1440 - current;
    if (start != end) {
      if (start > current) delta = Math.min(delta, start - current);
      if (end > current) delta = Math.min(delta, end - current);
    }
    wait = Math.min(wait, delta * 60000L - cal.get(13) * 1000L - cal.get(14) + 15);
    h.postDelayed(tick, Math.max(25, wait));
  }

  long samples, totalDraw, maxDraw;

  void sample(long elapsed) {
    if (elapsed < 0) return;
    draw = elapsed;
    totalDraw += draw;
    samples++;
    maxDraw = Math.max(maxDraw, draw);
  }

  void clearStats() {
    draw = -1;
    samples = totalDraw = maxDraw = events = shows = stale = 0;
  }

  String timing() {
    if (samples == 0) return "暂无样本";
    return String.format(
        Locale.CHINA,
        "最近 %d ms    平均 %.1f ms    最慢 %d ms",
        draw,
        totalDraw / (double) samples,
        maxDraw);
  }

  long retryRev = -1, drawRev = -1;

  void allow(Gate source, String why, int minutes, boolean extension) {
    if (source != gate || !foreground.equals(source.id) || !pending.isEmpty()) return;
    if (!reason().isEmpty()) {
      evaluate();
      return;
    }
    Run r = new Run();
    r.left = Math.min(minutes * Policy.MIN, d.budget(foreground));
    r.warn = Policy.reminder(r.left, d.n("remind", 5));
    if (!extension) d.enter(foreground);
    r.key = d.record(foreground, why, minutes, extension);
    sessions.put(foreground, r);
    run = r;
    since = SystemClock.elapsedRealtime();
    hide();
    evaluate();
  }

  void home() {
    boolean ok = false;
    if (a.useA()) ok = a.watcher.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
    if (!ok)
      try {
        a.startActivity(
            new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      } catch (RuntimeException e) {
        a.toast("请使用系统手势返回桌面");
      }
    // Wait for a real application switch before removing the overlay.
    if (a.bridge.ready) h.postDelayed(a.bridge::query, 200);
  }
}
