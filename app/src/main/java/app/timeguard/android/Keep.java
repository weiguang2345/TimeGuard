package app.timeguard.android;

import android.app.*;
import android.content.*;
import android.os.*;

public final class Keep extends Service {
  App app;

  static PendingIntent open(Context c) {
    return PendingIntent.getActivity(
        c,
        0,
        new Intent(c, Main.class),
        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }

  @Override
  public void onCreate() {
    super.onCreate();
    app = (App) getApplication();
    app.keep = this;
    NotificationManager n = getSystemService(NotificationManager.class);
    n.createNotificationChannel(
        new NotificationChannel("guard", "运行状态", NotificationManager.IMPORTANCE_LOW));
    show();
  }

  PendingIntent toggle() {
    return PendingIntent.getService(
        this,
        app.paused() ? 12 : 11,
        new Intent(this, Keep.class).setAction(app.paused() ? "resume" : "pause"),
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  void show() {
    Usage active = app.engine.run;
    boolean counting =
        active != null
            && active.away < 0
            && app.active()
            && active.remaining(SystemClock.elapsedRealtime()) > 0;
    Notification.Builder builder =
        new Notification.Builder(this, "guard")
            .setSmallIcon(R.drawable.status)
            .setContentTitle("TimeGuard · " + (counting ? "剩余时间" : app.state()))
            .setContentText(
                app.paused() ? "守护已暂停，点按恢复或打开设置" : counting ? "计时中 · 点按查看记录" : "点按查看应用和规则")
            .addAction(
                new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, R.drawable.status),
                        app.paused() ? "恢复守护" : "暂停守护",
                        toggle())
                    .build())
            .setContentIntent(open(this))
            .setOngoing(true)
            .setOnlyAlertOnce(true);
    if (counting)
      builder
          .setWhen(System.currentTimeMillis() + active.remaining(SystemClock.elapsedRealtime()))
          .setUsesChronometer(true)
          .setChronometerCountDown(true);
    startForeground(8, builder.build());
    app.engine.lastNotification = counting ? active.uid : "";
  }

  @Override
  public int onStartCommand(Intent i, int flags, int start) {
    if (!app.wantsNotification()) {
      stopSelf();
      return START_NOT_STICKY;
    }
    if (i != null && ("pause".equals(i.getAction()) || "resume".equals(i.getAction()))) {
      app.data.flag("notificationPause", "pause".equals(i.getAction()));
      app.engine.reset();
    }
    app.bridge.sync();
    show();
    return START_STICKY;
  }

  @Override
  public IBinder onBind(Intent i) {
    return null;
  }

  @Override
  public void onDestroy() {
    app.keep = null;
    super.onDestroy();
  }
}
