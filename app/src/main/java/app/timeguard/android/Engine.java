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
  String ime, foreground = "", pending = "", error = "", lastScreen = "";
  boolean sleeping, skipped, declined;
  int attempts;
  Usage run, expired;
  Gate gate;
  long previous;
  String lastNotification = "";

  void updateNotification() {
    if (a.keep == null) return;
    String running = run != null && run.away < 0 ? run.uid : "";
    if (!lastNotification.equals(running)) {
      lastNotification = running;
      a.keep.show();
    }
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
              clearFocus();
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
    if (!d.managed(pkg)
        && !d.managed(foreground)
        && gate == null
        && run == null
        && order.pkg.equals(pkg)) return;
    if (!power.isInteractive() || keys.isKeyguardLocked()) return;
    sleeping = false;
    long now = SystemClock.uptimeMillis();
    if (time <= 0 || time > now) time = now;
    if (time < order.last) return;
    if (pkg.equals(a.getPackageName()) && gate != null && !fromShizuku) return;
    if (pkg.equals(foreground)) {
      h.removeCallbacks(exit);
      pending = "";
      order.accept(pkg, time, false);
      if (d.managed(pkg)
          && ((run == null && gate == null)
              || (run != null && run.remaining(SystemClock.elapsedRealtime()) == 0))) evaluate();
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
    move(pkg, Math.max(0, SystemClock.elapsedRealtime() - (now - time)));
  }

  void save() {
    if (run != null) d.log.save(run, run.extension ? Journal.EXTEND : Journal.OPEN);
  }

  void move(String id) {
    move(id, SystemClock.elapsedRealtime());
  }

  void move(String id, long reported) {
    long now = SystemClock.elapsedRealtime();
    long stamp = Math.min(now, Math.max(previous, reported));
    previous = stamp;
    boolean target = d.managed(id);
    if (run != null && run.away < 0) {
      stamp = Math.max(stamp, run.since);
      run.leave(stamp);
      save();
    }
    h.removeCallbacks(tick);
    foreground = id;
    skipped = false;
    declined = false;
    expired = null;
    attempts = 0;
    if (!target) {
      hide();
      updateNotification();
      return;
    }
    if (run != null) {
      if (run.pkg.equals(id) && run.returnable(stamp, d.n("grace", 30))) {
        run.enter(stamp);
        skipped = run.skipped;
      } else run = null;
    }
    evaluate();
  }

  void ownWindow() {
    h.removeCallbacks(exit);
    pending = "";
    String id = a.getPackageName();
    order.accept(id, SystemClock.uptimeMillis(), false);
    if (!id.equals(foreground)) move(id);
  }

  void clearFocus() {
    h.removeCallbacks(exit);
    h.removeCallbacks(focus);
    pending = "";
    move("");
    order.pkg = "";
    order.last = SystemClock.uptimeMillis() - 1;
  }

  void reset() {
    clearFocus();
    lastScreen = "";
    run = null;
  }

  void invalidate(String id) {
    if (run != null && run.pkg.equals(id)) run = null;
    if (id.equals(foreground)) evaluate();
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
    Gate old = gate;
    gate = null;
    if (old != null) old.remove();
  }

  void evaluate() {
    h.removeCallbacks(tick);
    if (!a.active() || !d.managed(foreground) || sleeping || (!a.useA() && !a.shReady())) {
      hide();
      return;
    }
    long now = SystemClock.elapsedRealtime();
    java.time.ZonedDateTime local = java.time.ZonedDateTime.now();
    List<WindowRule> rules = d.windows();
    boolean blocked = WindowRule.active(rules, local) && !skipped;
    long wait = WindowRule.next(rules, local);
    if (run != null) {
      run.checkpoint(now);
      save();
      if (run.remaining(now) == 0) {
        expired = run;
        run = null;
        skipped = false;
        blocked = WindowRule.active(rules, local);
      } else if (blocked) {
        run = null;
      } else {
        hide();
        updateNotification();
        // No per-second timer. Keep a bounded recovery checkpoint during active use only.
        wait = Math.min(wait, Math.min(30000, run.remaining(now)));
        h.postDelayed(tick, Math.max(1, wait - (SystemClock.elapsedRealtime() - now)));
        return;
      }
    }
    updateNotification();
    String reason = blocked ? "当前是全局禁用时段。跳过后，仍需确认本次用途和时长。" : "";
    if (gate == null
        || !gate.id.equals(foreground)
        || !gate.block.equals(reason)
        || gate.ext != (expired != null)) {
      Gate old = gate;
      try {
        Gate next = new Gate(this, foreground, reason, expired != null);
        gate = next;
        next.show();
        attempts = 0;
        error = "";
        if (old != null) old.remove();
      } catch (RuntimeException ex) {
        if (gate != old) hide();
        gate = old;
        if (attempts++ < 2) {
          h.postDelayed(tick, attempts * 100L);
        } else {
          hide();
          a.toast("TimeGuard 无法显示，请检查服务权限");
        }
        return;
      }
    }
    if (wait != Long.MAX_VALUE)
      h.postDelayed(tick, Math.max(1, wait - (SystemClock.elapsedRealtime() - now)));
  }

  void skip(Gate source) {
    if (source != gate
        || source.block.isEmpty()
        || !source.id.equals(foreground)
        || !pending.isEmpty()) return;
    skipped = true;
    evaluate();
  }

  void allow(Gate source, String why, int minutes, boolean extension) {
    if (source != gate
        || !source.id.equals(foreground)
        || !pending.isEmpty()
        || !source.block.isEmpty()
        || !a.active()
        || !d.managed(foreground)) return;
    if (d.blocked() && !skipped) {
      evaluate();
      return;
    }
    String original = expired == null ? why : expired.original;

    run =
        new Usage(
            foreground,
            why,
            minutes,
            extension,
            original,
            skipped,
            SystemClock.elapsedRealtime(),
            System.currentTimeMillis());
    expired = null;
    declined = false;
    previous = run.started;
    hide();
    evaluate();
  }

  void home() {
    if (gate != null && !declined && !gate.ext && foreground.equals(gate.id)) {
      declined = true;
      d.log.save(
          new Usage(
              foreground,
              "主动放弃",
              0,
              false,
              "",
              skipped,
              SystemClock.elapsedRealtime(),
              System.currentTimeMillis()),
          Journal.DECLINE);
    }
    boolean ok = false;
    if (a.useA())
      try {
        ok = a.watcher.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
      } catch (RuntimeException ignored) {
      }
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
