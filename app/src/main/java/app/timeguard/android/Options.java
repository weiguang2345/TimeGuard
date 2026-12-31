package app.timeguard.android;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** Stable settings format. Back up preferences and usage, never runtime state or system grants. */
final class Options {
  static final String OLD_TAGS = "办事情\n回消息\n随手打开";
  static final String DEFAULT_TAGS = OLD_TAGS + "\n查资料\n处理工作\n看教程\n联系家人\n发动态\n放松一下",
      DEFAULT_MORE = "未完成\n等回复\n再放松";
  static final String[] LEVELS = {"简单", "中等", "困难", "自定义"};

  // Stored IDs are part of the backup format. Never use them as array offsets.
  static String preset(int id) {
    switch (id) {
      case 0:
        return "0,1,20,3,1";
      case 1:
        return "1,2,100,15,1";
      case 2:
        return "2,11,199,15,2";
      default:
        throw new IllegalArgumentException("未知预设难度");
    }
  }

  static String levelName(int id) {
    switch (id) {
      case 0:
        return LEVELS[0];
      case 1:
        return LEVELS[1];
      case 2:
        return LEVELS[2];
      case 3:
        return LEVELS[3];
      default:
        throw new IllegalArgumentException("未知口算难度");
    }
  }

  // A corrupted local setting must not prevent a gate from appearing.
  // Imports and writes always use the strict parser below.
  static int[] displayedMath(String raw) {
    try {
      return math(raw);
    } catch (IllegalArgumentException invalid) {
      return math(preset(1));
    }
  }

  static String get(Data d, String key, String id) {
    String def =
        key.equals("tags")
            ? DEFAULT_TAGS
            : key.equals("more")
                ? DEFAULT_MORE
                : key.equals("casual") ? "随手打开" : key.equals("quick") ? "3,5,10" : preset(1);
    String global = d.str(key, def);
    return global;
  }

  static List<String> tags(String value) {
    return value.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(value.split("\n")));
  }

  static String normalizeTags(String value) {
    List<String> all = tags(value);
    if (all.size() > 24) throw new IllegalArgumentException("最多 24 个标签");
    Set<String> checked = new LinkedHashSet<>();
    for (String label : all) {
      String s = label.trim();
      if (s.isEmpty() || s.length() > 24 || s.contains("\r"))
        throw new IllegalArgumentException("每个标签需为 1–24 个字符");
      if (!checked.add(s)) throw new IllegalArgumentException("标签不能重复");
    }
    return String.join("\n", checked);
  }

  static String quick(String input) {
    String[] numbers = input.trim().split("[,，、\\s]+");
    LinkedHashSet<String> out = new LinkedHashSet<>();
    try {
      for (String s : numbers) {
        int n = Integer.parseInt(s);
        if (n < 1 || n > 1440) throw new NumberFormatException();
        out.add("" + n);
      }
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("每项需为 1–1440 分钟");
    }
    if (out.size() > 9 || out.isEmpty()) throw new IllegalArgumentException("可设置 1–9 个快捷时长");
    return String.join(",", out);
  }

  static int[] math(String input) {
    if (input == null || input.length() > 64) throw new IllegalArgumentException("口算配置无效");
    String[] s = input.split(",", -1);
    if (s.length != 5) throw new IllegalArgumentException("题目配置不完整");
    int[] m = new int[5];
    for (int i = 0; i < 5; i++) m[i] = Integer.parseInt(s[i]);
    if (m[0] != 3 && !input.equals(preset(m[0]))) throw new IllegalArgumentException("预设难度参数不一致");
    if (m[0] < 0
        || m[0] > 3
        || m[1] < 1
        || m[2] > 300
        || m[1] >= m[2]
        || m[3] < 1
        || m[3] > 15
        || m[4] < 1
        || m[4] > 10) throw new IllegalArgumentException("数字范围 1–300，下限须小于上限。请选择运算符，题量为 1–10 道");
    if ((m[3] & 8) != 0 && m[2] < 2 * m[1]) throw new IllegalArgumentException("整除需要上限至少为下限的两倍");
    return m;
  }

  static Policy.Question question(int[] m, Random r) {
    if (m[0] == 1) return Policy.medium(r);
    int lo = m[1], hi = m[2], mask = m[3];
    int k = r.nextInt(Integer.bitCount(mask)), op = 0;
    while ((mask & (1 << op)) == 0 || k-- > 0) op++;
    int x = lo + r.nextInt(hi - lo + 1), y = lo + r.nextInt(hi - lo + 1);
    switch (op) {
      case 0:
        return new Policy.Question(x, "+", y, x + y);
      case 1:
        if (x == y) y = x == hi ? lo : hi;
        return new Policy.Question(Math.max(x, y), "−", Math.min(x, y), Math.abs(x - y));
      case 2:
        return new Policy.Question(x, "×", y, x * y);
      default:
        int div = lo + r.nextInt(hi / 2 - lo + 1), q = 2 + r.nextInt(hi / div - 1);
        return new Policy.Question(q * div, "÷", div, q);
    }
  }

  static String key(String field, String pkg) {
    return pkg.isEmpty() ? field : field + ":" + pkg;
  }

  static void put(SharedPreferences.Editor e, String k, Object v) {
    if (v instanceof Integer) e.putInt(k, (Integer) v);
    else if (v instanceof String) e.putString(k, (String) v);
    else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
    else if (v == null) e.remove(k);
    else throw new IllegalArgumentException("未知配置类型");
  }

  static final String[] GLOBAL = {
    "tags", "more", "casual", "math", "quick", "unlock", "cool", "windows", "hide", "theme"
  };

  static JSONObject dump(Data d) throws JSONException {
    JSONObject root = new JSONObject().put("format", "TimeGuard").put("version", 2);
    JSONObject defaults = new JSONObject();
    Map<String, ?> map = d.p.getAll();
    for (String k : GLOBAL) if (map.containsKey(k)) defaults.put(k, map.get(k));
    JSONArray ids = new JSONArray();
    for (String pkg : new TreeSet<>(d.list("apps")))
      if (d.managed(pkg)) ids.put(new JSONObject().put("package", pkg));
    JSONArray records = new JSONArray();
    for (Journal.Row row : d.log.read(0, Long.MAX_VALUE)) records.put(row.json());
    return root.put("defaults", defaults).put("apps", ids).put("records", records);
  }

  static class Import {
    final Set<String> apps = new HashSet<>();
    final Map<String, Object> settings = new HashMap<>();
    List<Journal.Row> rows;
    int skipped;

    void apply(Data d) {
      if (rows != null) d.log.replace(rows);
      SharedPreferences.Editor e = d.p.edit();
      for (String key : GLOBAL) e.remove(key);
      for (Map.Entry<String, Object> item : settings.entrySet())
        put(e, item.getKey(), item.getValue());
      e.remove("grace").putStringSet("apps", apps).remove("white").apply();
    }
  }

  static Import parse(String text, Map<String, String> installed) throws Exception {
    JSONObject root = new JSONObject(text);
    int v = root.getInt("version");
    if (!"TimeGuard".equals(root.getString("format")) || (v != 1 && v != 2))
      throw new JSONException("version");
    Import out = new Import();
    JSONObject def = root.getJSONObject("defaults");
    for (String key : GLOBAL) {
      if (!def.has(key)) continue;
      Object value = def.get(key);
      switch (key) {
        case "tags":
        case "more":
          value = normalizeTags((String) value);
          break;
        case "quick":
          value = quick((String) value);
          break;
        case "math":
          math((String) value);
          break;
        case "windows":
          WindowRule.parse((String) value);
          break;
        case "casual":
          if (((String) value).length() > 24) throw new IllegalArgumentException();
          break;
        case "hide":
          if (!(value instanceof Boolean)) throw new IllegalArgumentException();
          break;
        default:
          int n = (Integer) value;
          if (n < ("cool".equals(key) ? 1 : 0) || n > ("cool".equals(key) ? 600 : 2))
            throw new IllegalArgumentException();
      }
      out.settings.put(key, value);
    }
    JSONArray ids = root.getJSONArray("apps");
    Set<String> known = new HashSet<>();
    for (int i = 0; i < ids.length(); i++) {
      JSONObject app = ids.getJSONObject(i);
      if (app.optBoolean("white")) continue;
      String id = app.getString("package");
      if (!known.add(id)) throw new IllegalArgumentException();
      if (!installed.containsKey(id)) {
        out.skipped++;
        continue;
      }
      out.apps.add(id);
      out.settings.put("label:" + id, installed.get(id));
    }
    if (!known.isEmpty() && out.apps.isEmpty())
      throw new IllegalArgumentException("missing packages");
    if (v == 2) {
      JSONArray rows = root.getJSONArray("records");
      out.rows = new ArrayList<>();
      Set<String> seen = new HashSet<>();
      for (int i = 0; i < rows.length(); i++) {
        Journal.Row row = new Journal.Row(rows.getJSONObject(i));
        if (!seen.add(row.id)) throw new IllegalArgumentException();
        out.rows.add(row);
      }
    }
    return out;
  }
}
