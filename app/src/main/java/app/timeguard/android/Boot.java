package app.timeguard.android;

import android.content.*;

public final class Boot extends BroadcastReceiver {
  @Override
  public void onReceive(Context c, Intent i) {
    if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())
        || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction()))
      ((App) c.getApplicationContext()).update();
  }
}
