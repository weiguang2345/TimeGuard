package app.timeguard.android;

import android.content.*;
import android.os.*;
import android.provider.Settings;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

final class Data {
  final SharedPreferences p;
  final Context c;

  final Journal log;

  Data(Context ctx) {
    c = ctx;
    p = ctx.getSharedPreferences("timeguard", 0);
    if (!b("globalDefaultsV2", false)) {
      SharedPreferences.Editor edit = p.edit();
      for (String key : new String[] {"tags", "more"}) {
        LinkedHashSet<String> labels =
            new LinkedHashSet<>(Options.tags(Options.get(this, key, "")));
        for (String pkg : new TreeSet<>(list("apps"))) {
          for (String value : Options.tags(str(key + ":" + pkg, "")))
            if (labels.size() < 24) labels.add(value);
        }
        edit.putString(key, String.join("\n", labels));
      }
      edit.remove("white").putBoolean("globalDefaultsV2", true).apply();
    }
    // Upgrade only the untouched defaults once. Never repopulate a list
    // that the user cleared, edited or later restored.
    if (!b("purposes220", false)) {
      SharedPreferences.Editor ed = p.edit();
      if (Options.OLD_TAGS.equals(str("tags", ""))) ed.putString("tags", Options.DEFAULT_TAGS);
      ed.putBoolean("purposes220", true).apply();
    }
    log = new Journal(this);
  }

  String str(String k, String v) {
    return p.getString(k, v);
  }

  int n(String k, int v) {
    return p.getInt(k, v);
  }

  boolean b(String k, boolean v) {
    return p.getBoolean(k, v);
  }

  void flag(String k, boolean v) {
    p.edit().putBoolean(k, v).apply();
  }

  Set<String> list(String key) {
    return new HashSet<>(p.getStringSet(key, Collections.emptySet()));
  }

  void set(String key, String id, boolean add) {
    Set<String> s = list(key);
    if (add) s.add(id);
    else s.remove(id);
    p.edit().putStringSet(key, s).apply();
  }

  boolean managed(String id) {
    return id != null && p.getStringSet("apps", Collections.emptySet()).contains(id);
  }

  String label(String id) {
    return str("label:" + id, id);
  }

  static String day(long at) {
    return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(at));
  }

  static String day() {
    return day(System.currentTimeMillis());
  }

  List<WindowRule> windows() {
    return WindowRule.parse(str("windows", ""));
  }

  boolean blocked() {
    return WindowRule.active(windows(), java.time.ZonedDateTime.now());
  }

  JSONArray history() {
    try {
      return new JSONArray(str("history", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  String ime() {
    String setting =
        Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
    ComponentName n = setting == null ? null : ComponentName.unflattenFromString(setting);
    return n == null ? "" : n.getPackageName();
  }

  static String duration(long ms) {
    long sec = Math.max(0, ms / 1000);
    if (ms > 0 && sec == 0) return "不足 1 秒";
    long h = sec / 3600, m = (sec % 3600) / 60;
    return (h > 0 ? h + " 小时 " : "")
        + (m > 0 ? m + " 分 " : "")
        + ((sec % 60 > 0 || sec == 0) ? sec % 60 + " 秒" : "").trim();
  }

  boolean exempt() {
    return c.getSystemService(PowerManager.class)
        .isIgnoringBatteryOptimizations(c.getPackageName());
  }
}
