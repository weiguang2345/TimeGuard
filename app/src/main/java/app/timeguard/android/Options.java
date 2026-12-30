package app.timeguard.android;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** Stable settings format. Run-time state, history and system grants never enter backups. */
final class Options {
  static final String[] FIELDS = {
    "limit", "times", "from", "to", "unlock", "cool", "grace", "pause", "tags", "more", "quick",
    "math", "casual"
  };
  static final int[] MAX = {1440, 9999, 1439, 1439, 2, 600, 3600};
  static final String DEFAULT_TAGS = "办事情\n回消息\n随手打开", DEFAULT_MORE = "未完成\n等回复\n再放松";
  static final String[] LEVELS = {"简单", "中等", "困难", "自定义"};
  static final String[] PRESETS = {"0,1,20,3,1", "1,2,100,15,1", "2,11,199,15,2"};

  static String get(Data d, String key, String id) {
    String def =
        key.equals("tags")
            ? DEFAULT_TAGS
            : key.equals("more")
                ? DEFAULT_MORE
                : key.equals("casual") ? "随手打开" : key.equals("quick") ? "3,5,10" : PRESETS[1];
    String global = d.str(key, def);
    return id.isEmpty() ? global : d.str(key + ":" + id, global);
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
    String[] s = input.split(",", -1);
    if (s.length != 5) throw new IllegalArgumentException("题目配置不完整");
    int[] m = new int[5];
    for (int i = 0; i < 5; i++) m[i] = Integer.parseInt(s[i]);
    if (m[0] >= 0 && m[0] < 3 && !input.equals(PRESETS[m[0]]))
      throw new IllegalArgumentException("预设难度参数不一致");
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
    if (m[0] == 1) {
      List<Policy.Question> list = Gate.pool.get(r.nextInt(4));
      return list.get(r.nextInt(list.size()));
    }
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

  static int index(String field) {
    return Arrays.asList(FIELDS).indexOf(field);
  }

  static Object validate(String field, Object val) {
    int i = index(field);
    if (i < 0) throw new IllegalArgumentException("未知设置项");
    if (i < 7) {
      if (!(val instanceof Integer) || (int) val < (i == 5 ? 1 : 0) || (int) val > MAX[i])
        throw new IllegalArgumentException("规则数值超出范围");
    } else if (i == 7) {
      if (!(val instanceof Boolean)) throw new IllegalArgumentException("暂停设置无效");
    } else {
      if (!(val instanceof String)) throw new IllegalArgumentException("规则文本无效");
      String s = (String) val;
      if (i == 10) return quick(s);
      if (i == 11) {
        math(s);
        return s;
      }
      if (i == 12 && s.length() > 24) throw new IllegalArgumentException("标签过长");
      if (i != 12) return normalizeTags(s);
    }
    return val;
  }

  static final String[] GLOBAL = {
    "tags", "more", "quick", "math", "casual", "global", "remind", "theme", "hide"
  };

  static JSONObject dump(Data d) throws JSONException {
    JSONObject root = new JSONObject().put("format", "TimeGuard").put("version", 1);
    Map<String, ?> map = d.p.getAll();
    JSONObject defaults = new JSONObject();
    for (String k : GLOBAL) if (map.containsKey(k)) defaults.put(k, map.get(k));
    root.put("defaults", defaults);
    JSONArray apps = new JSONArray();
    Set<String> managed = d.list("apps"), white = d.list("white");
    Set<String> ids = new TreeSet<>(managed);
    ids.addAll(white);
    for (String id : ids) {
      JSONObject item = new JSONObject().put("package", id).put("white", white.contains(id));
      for (String f : FIELDS) if (map.containsKey(key(f, id))) item.put(f, map.get(key(f, id)));
      apps.put(item);
    }
    return root.put("apps", apps);
  }

  static class Import {
    Map<String, Object> settings = new HashMap<>();
    Set<String> apps = new HashSet<>(), white = new HashSet<>();
    int skipped;

    void apply(Data d) {
      SharedPreferences.Editor edit = d.p.edit();
      for (String k : GLOBAL) edit.remove(k);
      for (String k : d.p.getAll().keySet()) {
        int i = k.indexOf(':');
        if (i > 0 && index(k.substring(0, i)) >= 0) edit.remove(k);
      }
      for (Map.Entry<String, Object> s : settings.entrySet()) put(edit, s.getKey(), s.getValue());
      edit.putStringSet("apps", apps).putStringSet("white", white).apply();
    }
  }

  static Import parse(String input, Map<String, String> installed) throws Exception {
    if (input.length() > 1048576) throw new IllegalArgumentException("文件过大");
    JSONObject root = new JSONObject(input);
    if (!"TimeGuard".equals(root.getString("format")) || root.getInt("version") != 1)
      throw new IllegalArgumentException("文件版本不兼容");
    Import result = new Import();
    JSONObject defaults = root.getJSONObject("defaults");
    for (String key : GLOBAL) {
      if (!defaults.has(key)) continue;
      Object value = defaults.get(key);
      if (index(key) >= 0) value = validate(key, value);
      else if (key.equals("hide")) {
        if (!(value instanceof Boolean)) throw new IllegalArgumentException("任务卡片设置无效");
      } else if (!(value instanceof Integer)
          || (int) value < 0
          || (int) value > (key.equals("theme") ? 2 : key.equals("remind") ? 60 : 1440))
        throw new IllegalArgumentException("通用规则无效");
      result.settings.put(key, value);
    }
    JSONArray apps = root.getJSONArray("apps");
    if (apps.length() > 3000) throw new IllegalArgumentException("应用过多");
    Set<String> seen = new HashSet<>();
    for (int i = 0; i < apps.length(); i++) {
      JSONObject app = apps.getJSONObject(i);
      String id = app.getString("package");
      if (!seen.add(id) || !(app.get("white") instanceof Boolean))
        throw new IllegalArgumentException("应用配置有误");
      if (!installed.containsKey(id)) {
        result.skipped++;
        continue;
      }
      if (app.getBoolean("white")) result.white.add(id);
      else result.apps.add(id);
      result.settings.put("label:" + id, installed.get(id));
      for (String f : FIELDS)
        if (app.has(f)) result.settings.put(key(f, id), validate(f, app.get(f)));
    }
    if (apps.length() > 0 && result.skipped == apps.length())
      throw new IllegalArgumentException("本机未找到可用的受管应用");
    return result;
  }
}
