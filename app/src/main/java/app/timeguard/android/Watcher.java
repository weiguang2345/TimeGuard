package app.timeguard.android;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.view.accessibility.AccessibilityEvent;

public final class Watcher extends AccessibilityService {
  App a;

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    a = (App) getApplication();
    a.watcher = this;
    a.data.flag("accessUsed", true);
    a.bridge.sync();
    a.engine.rehost();
    a.changed();
  }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent e) {
    if (a == null
        || !a.useA()
        || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        || e.getPackageName() == null) return;
    String id = e.getPackageName().toString();
    if (id.equals(getPackageName()) && a.engine.gate != null) return;
    a.engine.event(id, e.getEventTime(), false);
  }

  @Override
  public void onInterrupt() {}

  @Override
  public boolean onUnbind(Intent intent) {
    if (a != null && a.watcher == this) {
      a.watcher = null;
      a.engine.rehost();
      a.changed();
    }
    return super.onUnbind(intent);
  }
}
