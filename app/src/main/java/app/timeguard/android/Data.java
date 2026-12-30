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

  Data(Context ctx) {
    c = ctx;
    p = ctx.getSharedPreferences("timeguard", 0);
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
    return id != null
        && p.getStringSet("apps", Collections.emptySet()).contains(id)
        && !p.getStringSet("white", Collections.emptySet()).contains(id);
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

  long used(String day, String id) {
    return p.getLong("t:" + day + ":" + id, 0);
  }

  int count(String day, String id) {
    return n("c:" + day + ":" + id, 0);
  }

  long budget(String id) {
    String d = day();
    return Policy.budget(n("limit:" + id, 0), used(d, id), n("global", 0), used(d, "*"));
  }

  static int minute() {
    Calendar t = Calendar.getInstance();
    return t.get(11) * 60 + t.get(12);
  }

  boolean blocked(String id) {
    return Policy.restricted(n("from:" + id, 0), n("to:" + id, 0), minute());
  }

  void enter(String id) {
    String d = day();
    p.edit()
        .putInt("c:" + d + ":" + id, count(d, id) + 1)
        .putInt("c:" + d + ":*", count(d, "*") + 1)
        .apply();
  }

  void charge(String d, String id, long ms, long key) {
    if (ms <= 0) return;
    p.edit()
        .putLong("t:" + d + ":" + id, used(d, id) + ms)
        .putLong("t:" + d + ":*", used(d, "*") + ms)
        .putLong("use:" + key, p.getLong("use:" + key, 0) + ms)
        .apply();
  }

  JSONArray history() {
    try {
      return new JSONArray(str("history", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  long record(String id, String why, int minutes, boolean ext) {
    long t = System.currentTimeMillis();
    try {
      JSONArray a = history();
      SharedPreferences.Editor edit = p.edit();
      while (a.length() >= 500) {
        JSONObject old = a.optJSONObject(0);
        if (old != null) edit.remove("use:" + old.optLong("at"));
        a.remove(0);
      }
      a.put(
          new JSONObject()
              .put("at", t)
              .put("pkg", id)
              .put("why", why)
              .put("casual", !ext && why.equals(Options.get(this, "casual", id)))
              .put("min", minutes)
              .put("ext", ext));
      edit.putString("history", a.toString()).apply();
    } catch (JSONException ignored) {
    }
    return t;
  }

  String ime() {
    String setting =
        Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
    ComponentName n = setting == null ? null : ComponentName.unflattenFromString(setting);
    return n == null ? "" : n.getPackageName();
  }

  static String duration(long ms) {
    if (ms <= 0) return "0 分钟";
    if (ms < 60000) return Math.max(1, ms / 1000) + " 秒";
    long m = ms / 60000;
    return (m >= 60 ? m / 60 + " 小时 " : "") + m % 60 + " 分钟";
  }

  static String clock(int m) {
    return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60);
  }

  boolean exempt() {
    return c.getSystemService(PowerManager.class)
        .isIgnoringBatteryOptimizations(c.getPackageName());
  }
}
