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
  // Only run is billable. Parked grants have a fixed deadline and no scheduled callbacks.
  final Map<String, Usage> grants = new HashMap<>();
  final int boot;
  boolean restoring;
  final Set<String> invalidDuringLoad = new HashSet<>();
  String skipWindow = "";
  Usage run, expired;
  Gate gate;
  final ReflectionPrompt.Deck deck = new ReflectionPrompt.Deck();
  long stopSerial;
  String justStopped = "";
  long ignoreUntil;
  final Runnable settle = this::settled;

  void settled() {
    justStopped = "";
    a.bridge.query();
  }

  boolean stoppable(Gate source) {
    return source != null
        && source == gate
        && !source.closing
        && a.active()
        && !sleeping
        && source.id.equals(foreground)
        && pending.isEmpty()
        && d.managed(source.id)
        && power.isInteractive()
        && !keys.isKeyguardLocked();
  }

  // An explicit button click is the only way to arrive here. Back never calls this method.
  void finishByChoice(Gate source, boolean acceptedNow) {
    if (!stoppable(source)) return;
    if (!d.b("stopEnabled", true) || !a.shReady()) {
      if (d.b("stopEnabled", true)) a.toast("Shizuku 未连接，仅返回桌面");
      home();
      return;
    }
    if (!StopPolicy.eligible(source.id)
        || source.id.equals(ime)
        || temporary.contains(source.id)
        || protectedApp(source.id)) {
      a.toast("此应用不执行强制停止，仅返回桌面");
      home();
      return;
    }
    if (!d.b("stopAccepted", false)) {
      if (!acceptedNow || !source.showingRisk()) {
        source.warn();
        return;
      }
      d.flag("stopAccepted", true);
    }
    long request = ++stopSerial;
    decline();
    source.waiting(request);
    if (!a.bridge.stopPackage(source.id, request))
      stopResult(request, source.id, StopPolicy.DENIED);
  }

  boolean protectedApp(String pkg) {
    try {
      android.telecom.TelecomManager telecom =
          a.getSystemService(android.telecom.TelecomManager.class);
      if (telecom != null && pkg.equals(telecom.getDefaultDialerPackage())) return true;
      if (pkg.equals(android.provider.Telephony.Sms.getDefaultSmsPackage(a))) return true;
      for (android.content.pm.ResolveInfo info :
          a.getPackageManager()
              .queryIntentActivities(
                  new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)) {
        if (info.activityInfo != null && pkg.equals(info.activityInfo.packageName)) return true;
      }
    } catch (RuntimeException unavailable) {
      return true;
    }
    return false;
  }

  void stopChannelLost() {
    if (gate == null) return;
    if (gate.closing) stopResult(gate.request, gate.id, StopPolicy.UNCONFIRMED);
    else gate.resetAction();
  }

  void stopResult(long request, String pkg, int status) {
    if (gate == null
        || !gate.closing
        || gate.request != request
        || !gate.id.equals(pkg)
        || !foreground.equals(pkg)) return;
    gate.resetAction();
    if (status == StopPolicy.OK) {
      clearFocus();
      justStopped = pkg;
      ignoreUntil = SystemClock.elapsedRealtime() + 320;
      h.removeCallbacks(settle);
      h.postDelayed(settle, 320);
      return;
    }
    if (!pending.isEmpty()) return;
    if (status == StopPolicy.CHANGED) {
      a.toast("前台应用已变化，未执行停止");
      a.bridge.query();
      return;
    }
    a.toast(status == StopPolicy.DENIED ? "系统未允许停止，已尝试返回桌面" : "未确认停止结果，请在多任务界面检查");
    if (status == StopPolicy.DENIED) home();
  }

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
    boot = Journal.bootNumber(a);
    if (a.active() && d.b("hasGrants", false)) {
      restoring = true;
      d.log.run(
          () -> {
            Map<String, Usage> saved = new HashMap<>();
            try {
              saved.putAll(d.log.resumeGrants(boot, SystemClock.elapsedRealtime()));
            } finally {
              h.post(() -> finishRestore(saved));
            }
          });
    }
    power = a.getSystemService(PowerManager.class);
    keys = a.getSystemService(KeyguardManager.class);
    IntentFilter f = new IntentFilter();
    for (String s :
        new String[] {
          Intent.ACTION_SCREEN_OFF,
          Intent.ACTION_SCREEN_ON,
          Intent.ACTION_USER_PRESENT,
          Intent.ACTION_CONFIGURATION_CHANGED,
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
            } else if (Intent.ACTION_CONFIGURATION_CHANGED.equals(action)) {
              if (!sleeping && a.shReady() && d.managed(foreground)) {
                a.bridge.query();
              }
            } else if (Intent.ACTION_INPUT_METHOD_CHANGED.equals(action)) ime = d.ime();
            else if (!sleeping && !foreground.isEmpty()) {
              evaluate();
              if (gate != null) gate.loadToday();
            }
          }
        };
    if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
    else a.registerReceiver(r, f);
  }

  void finishRestore(Map<String, Usage> saved) {
    if (!restoring) return;
    restoring = false;
    long now = SystemClock.elapsedRealtime();
    for (Usage u : saved.values()) {
      if (d.managed(u.pkg) && !invalidDuringLoad.contains(u.pkg) && u.returnable(now))
        grants.put(u.pkg, u);
    }
    invalidDuringLoad.clear();
    if (grants.isEmpty()) d.flag("hasGrants", false);
    if (a.active() && !sleeping && d.managed(foreground)) move(foreground, now);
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
    // A late accessibility callback can describe the closing window. Ask for
    // fresh evidence, but never discard a verified immediate reopen.
    if (!fromShizuku
        && pkg.equals(justStopped)
        && SystemClock.elapsedRealtime() < ignoreUntil
        && a.shReady()) {
      a.bridge.query();
      return;
    }
    if (fromShizuku && pkg.equals(justStopped)) {
      justStopped = "";
      h.removeCallbacks(settle);
    }
    if (pkg.equals(a.getPackageName()) && gate != null && !fromShizuku) return;
    if (!fromShizuku
        && d.managed(pkg)
        && (!pkg.equals(foreground) || !pending.isEmpty())
        && a.shReady()) a.bridge.query();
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
    run = null;

    foreground = id;
    skipWindow = "";
    skipped = false;
    declined = false;
    expired = null;
    attempts = 0;
    if (!target) {
      hide();
      updateNotification();
      return;
    }
    if (restoring) {
      hide();
      return;
    }
    Usage saved = grants.get(id);
    if (saved != null) {
      long at = Math.max(saved.away, stamp);
      // A delayed return event may precede the deadline even if the main
      // looper processes it later. evaluate() still enforces the deadline now.
      if (at <= now && saved.returnable(at)) {
        run = saved;
        run.enter(at);
        skipWindow = run.skipWindow;
      } else {
        grants.remove(id);
        d.log.revoke(id);
      }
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
    restoring = false;
    justStopped = "";
    h.removeCallbacks(settle);
    grants.clear();
    invalidDuringLoad.clear();
    d.flag("hasGrants", false);
    d.log.revoke(null);
    run = null;
  }

  void invalidate(String id) {
    if (restoring) invalidDuringLoad.add(id);
    if (run != null && run.pkg.equals(id)) {
      run.leave(SystemClock.elapsedRealtime());
      save();
      run = null;
      updateNotification();
    }
    grants.remove(id);
    d.log.revoke(id);
    if (id.equals(foreground)) evaluate();
  }

  void rehost() {
    if (!a.useA() && !a.shReady()) {
      clearFocus();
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
    if (restoring
        || !a.active()
        || !d.managed(foreground)
        || sleeping
        || (!a.useA() && !a.shReady())) {
      hide();
      return;
    }
    long now = SystemClock.elapsedRealtime();
    java.time.ZonedDateTime local = java.time.ZonedDateTime.now();
    List<WindowRule> rules = d.windows();
    String occurrence = WindowRule.occurrence(rules, local);
    skipped = !occurrence.isEmpty() && occurrence.equals(skipWindow);
    boolean blocked = !occurrence.isEmpty() && !skipped;
    long wait = WindowRule.next(rules, local);
    if (run != null) {
      long before = run.total;
      run.checkpoint(now);
      if (before != run.total) save();
      if (run.remaining(now) == 0) {
        expired = run;
        skipWindow = "";
        grants.remove(foreground);
        d.log.revoke(foreground);
        run = null;
        skipped = false;
        blocked = WindowRule.active(rules, local);
      } else if (blocked) {
        grants.remove(foreground);
        d.log.revoke(foreground);
        skipWindow = "";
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
        || source.closing
        || source.showingRisk()
        || source.block.isEmpty()
        || !source.id.equals(foreground)
        || !pending.isEmpty()) return;
    skipWindow = WindowRule.occurrence(d.windows(), java.time.ZonedDateTime.now());
    evaluate();
  }

  void allow(Gate source, String why, int minutes, boolean extension) {
    if (source != gate
        || source.closing
        || source.showingRisk()
        || !source.id.equals(foreground)
        || !pending.isEmpty()
        || !source.block.isEmpty()
        || !a.active()
        || !d.managed(foreground)) return;
    String active = WindowRule.occurrence(d.windows(), java.time.ZonedDateTime.now());
    skipped = !active.isEmpty() && active.equals(skipWindow);
    if (!active.isEmpty() && !skipped) {
      evaluate();
      return;
    }
    if (expired != null && expired.endedAt != 0) {
      expired.endedAt = 0;
      d.log.save(expired, Journal.OPEN);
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
    run.skipWindow = skipped ? skipWindow : "";
    grants.values().removeIf(u -> u.remaining(previous) == 0);
    grants.put(foreground, run);
    if (!d.b("hasGrants", false)) d.flag("hasGrants", true);
    d.log.grant(run, boot);
    hide();
    evaluate();
  }

  void decline() {
    if (gate != null
        && gate.ext
        && expired != null
        && !expired.extension
        && expired.endedAt == 0
        && foreground.equals(gate.id)) {
      expired.endedAt = System.currentTimeMillis();
      d.log.save(expired, Journal.OPEN);
      return;
    }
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
  }

  void home() {
    decline();
    backToHome();
  }

  void backToHome() {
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
