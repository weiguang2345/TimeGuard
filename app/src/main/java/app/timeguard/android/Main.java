package app.timeguard.android;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.text.*;
import java.util.*;
import org.json.*;

public final class Main extends Activity {
  App a;
  Data d;
  Ui u;
  int page, range, shown = 30, ruleMode;
  boolean picking;
  final LinkedHashMap<String, String> batch = new LinkedHashMap<>();
  TextView batchButton;
  String selected, query = "";
  LinearLayout body, root;
  ScrollView scroll;
  List<Item> catalog;

  static final class Item {
    String name, id;

    Item(String name, String id) {
      this.name = name;
      this.id = id;
    }
  }

  static final String[] tabs = {"今日", "应用", "记录", "设置"};

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    a = (App) getApplication();
    d = a.data;
    if (state != null) {
      page = state.getInt("page");
      selected = state.getString("id");
      ArrayList<String> ids = state.getStringArrayList("batchIds"),
          labels = state.getStringArrayList("batchLabels");
      if (ids != null && labels != null && ids.size() == labels.size()) {
        picking = true;
        for (int i = 0; i < ids.size(); i++) batch.put(ids.get(i), labels.get(i));
      }
    } else if (!d.b("seen", false)) {
      page = 0;
      d.flag("seen", true);
    }
    a.update();
    load();
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putInt("page", page);
    b.putString("id", selected);
    if (picking) {
      b.putStringArrayList("batchIds", new ArrayList<>(batch.keySet()));
      b.putStringArrayList("batchLabels", new ArrayList<>(batch.values()));
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (a.engine.gate != null) a.engine.reset();
    a.refresh =
        () -> {
          if (page == 0 || page == 4) render(true);
        };
    a.bridge.sync();
    recent();
    // Reusing a live rule editor preserves edits across Home and screen locks.
    if (page != 5 || root == null) render(false);
  }

  @Override
  protected void onPause() {
    a.refresh = null;
    super.onPause();
  }

  @Override
  public void onBackPressed() {
    if (page == 1 && picking) {
      batch.clear();
      picking = false;
      go(1);
    } else if (page == 5) go(1);
    else if (page == 4) go(3);
    else if (page != 0) go(0);
    else super.onBackPressed();
  }

  void recent() {
    try {
      for (ActivityManager.AppTask task : getSystemService(ActivityManager.class).getAppTasks())
        task.setExcludeFromRecents(d.b("hide", false));
    } catch (RuntimeException ex) {
      a.toast("系统不支持隐藏任务卡片");
    }
  }

  void load() {
    new Thread(
            () -> {
              ArrayList<Item> out = new ArrayList<>();
              PackageManager pm = getPackageManager();
              Set<String> seen = new HashSet<>();
              seen.addAll(
                  Arrays.asList(
                      getPackageName(),
                      "cn.zhijing.guard",
                      "com.android.settings",
                      "com.android.systemui",
                      "com.android.phone",
                      "com.android.dialer",
                      "com.google.android.dialer",
                      "moe.shizuku.privileged.api",
                      d.ime()));
              for (ResolveInfo i :
                  pm.queryIntentActivities(
                      new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0))
                seen.add(i.activityInfo.packageName);
              for (ResolveInfo i :
                  pm.queryIntentActivities(
                      new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                String id = i.activityInfo.packageName;
                if (seen.add(id)) out.add(new Item(i.loadLabel(pm).toString(), id));
              }
              Collator cn = Collator.getInstance(Locale.CHINA);
              out.sort((x, y) -> cn.compare(x.name, y.name));
              runOnUiThread(
                  () -> {
                    catalog = out;
                    if (page == 1 && !isDestroyed()) render(false);
                  });
            },
            "catalog")
        .start();
  }

  void go(int p) {
    if (p != 1 && p != 5) {
      picking = false;
      batch.clear();
    }
    page = p;
    render(false);
  }

  void render(boolean keep) {
    if (isFinishing() || isDestroyed()) return;
    int offset = keep && scroll != null ? scroll.getScrollY() : 0;
    u = new Ui(this, d);
    Window w = getWindow();
    w.setStatusBarColor(u.bg);
    w.setNavigationBarColor(u.bg);
    w.getDecorView()
        .setSystemUiVisibility(
            u.dark
                ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    root = u.col();
    root.setBackgroundColor(u.bg);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i.consumeSystemWindowInsets();
        });
    body = u.col();
    body.setPadding(u.dp(21), u.dp(12), u.dp(21), u.dp(32));
    scroll = u.scroll(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout head = u.add(body, u.row(), 0);
    if (page > 3) {
      TextView t = u.text("‹  返回", 16, u.brand, true);
      u.pad(t, 4, 10);
      u.tap(t, this::onBackPressed);
      head.addView(t);
    } else {
      TextView name =
          u.flex(head, u.text(page == 0 ? "TimeGuard" : tabs[page], 23, u.ink, true), 0);
      u.pad(name, 0, 11);
      if (page == 1) {
        TextView action = u.text(picking ? "取消" : "批量设置", 15, u.brand, true);
        u.pad(action, 4, 12);
        u.tap(
            action,
            () -> {
              picking = !picking;
              batch.clear();
              render(false);
            });
        head.addView(action);
      }
    }
    switch (page) {
      case 0:
        today();
        break;
      case 1:
        apps();
        break;
      case 2:
        history();
        break;
      case 3:
        settings();
        break;
      case 4:
        permissions();
        break;
      case 5:
        edit();
        break;
    }
    if (page == 1 && picking) {
      LinearLayout actions = u.col();
      u.pad(actions, 20, 12);
      batchButton =
          u.add(
              actions,
              u.btn(
                  "",
                  true,
                  () -> {
                    if (batch.isEmpty()) return;
                    selected = batch.keySet().iterator().next();
                    go(5);
                  }),
              0);
      updateBatch();
      root.addView(actions, new LinearLayout.LayoutParams(-1, -2));
    } else if (page < 4) {
      u.divider(root, 0);
      LinearLayout nav = u.row();
      u.pad(nav, 8, 6);
      root.addView(nav, new LinearLayout.LayoutParams(-1, -2));
      for (int i = 0; i < 4; i++) {
        int k = i;
        LinearLayout item = u.flex(nav, u.col(), 0);
        item.setGravity(Gravity.CENTER);
        u.pad(item, 0, 4);
        item.addView(u.navIcon(i, i == page), new LinearLayout.LayoutParams(u.dp(23), u.dp(23)));
        TextView t = u.text(tabs[i], 12, k == page ? u.brand : u.muted, k == page);
        t.setGravity(Gravity.CENTER);
        u.add(item, t, 3);
        item.setSelected(k == page);
        u.tap(item, () -> go(k));
      }
    }
    setContentView(root);
    if (offset > 0) scroll.post(() -> scroll.scrollTo(0, offset));
  }

  LinearLayout panel() {
    return u.add(body, u.panel(), 10);
  }

  void heading(String s) {
    u.divider(body, 18);
    u.add(body, u.tag(s), 18);
  }

  void arrow(LinearLayout p, String name, String note, Runnable cb) {
    LinearLayout l = u.add(p, u.line(name, note), 10);
    u.pad(l, 0, 6);
    l.addView(u.text("  ›", 23, u.brand, true));
    u.tap(l, cb);
  }

  void today() {
    String day = Data.day();
    long used = d.used(day, "*");
    int cap = d.n("global", 0);
    LinearLayout live = panel();
    LinearLayout status = u.add(live, u.row(), 0);
    View dot = new View(this);
    dot.setBackground(u.box(a.useA() || a.shReady() ? 0xff249461 : 0xffbd7622, 6));
    status.addView(dot, new LinearLayout.LayoutParams(u.dp(9), u.dp(9)));
    u.flex(status, u.text(a.state(), 16, u.ink, true), 10);
    status.addView(u.text("服务与权限  ›", 14, u.brand, true));
    u.pad(status, 0, 10);
    u.tap(status, () -> go(4));
    if (!a.useA() && !a.shReady())
      u.add(live, u.sub(a.active() ? "先开启无障碍服务，再选择要管理的应用。" : "前往设置可重新启用守护。"), 4);
    heading("今日使用");
    LinearLayout stats = u.add(body, u.row(), 14);
    String[] labels = {"受管时长", "放行次数", "剩余额度"};
    String[] numbers = {
      Data.duration(used),
      d.count(day, "*") + " 次",
      cap == 0 ? "不限" : Data.duration(Math.max(0, cap * 60000L - used))
    };
    for (int i = 0; i < 3; i++) {
      LinearLayout part = u.flex(stats, u.col(), i == 0 ? 0 : 6);
      u.add(part, u.sub(labels[i]), 0);
      u.add(part, u.text(numbers[i], numbers[i].length() > 6 ? 15 : 19, u.ink, true), 7);
    }
    if (cap > 0) bar(body, used / (60000f * cap));
    heading("受管应用");
    ArrayList<String> ids = new ArrayList<>(d.list("apps"));
    ids.sort((x, y) -> Long.compare(d.used(day, y), d.used(day, x)));
    if (ids.isEmpty()) {
      LinearLayout empty = panel();
      u.add(empty, u.sub("还没有添加应用。添加后，打开它时会先询问用途和时长。"), 3);
      u.add(empty, u.btn("添加应用", true, () -> go(1)), 16);
    } else {
      for (String id : ids) {
        LinearLayout tile = panel();
        LinearLayout r = u.add(tile, u.row(), 0);
        u.icon(r, id, 38);
        int limit = d.n("limit:" + id, 0);
        u.flex(
            r,
            u.line(d.label(id), Data.duration(d.used(day, id)) + "  ·  " + d.count(day, id) + " 次"),
            0);
        r.addView(u.tag(limit > 0 ? limit + " 分钟" : "规则  ›"));
        u.tap(
            tile,
            () -> {
              selected = id;
              go(5);
            });
        if (limit > 0) bar(tile, d.used(day, id) / (limit * 60000f));
      }
      u.add(body, u.btn("管理应用", false, () -> go(1)), 15);
    }
  }

  void bar(LinearLayout l, float ratio) {
    FrameLayout track = new FrameLayout(this);
    track.setBackground(u.box(u.card, 6));
    View fill = new View(this);
    fill.setBackground(u.box(u.brand, 6));
    track.addView(fill, new FrameLayout.LayoutParams(0, -1));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, u.dp(6));
    lp.topMargin = u.dp(10);
    l.addView(track, lp);
    track.addOnLayoutChangeListener(
        (v, x, y, r, b, px, py, pr, pb) -> {
          int width = (int) ((r - x) * Math.min(1f, ratio));
          if (fill.getLayoutParams().width != width) {
            fill.getLayoutParams().width = width;
            fill.requestLayout();
          }
        });
  }

  void updateBatch() {
    if (batchButton == null) return;
    batchButton.setText("设置规则（已选 " + batch.size() + " 个）");
    batchButton.setEnabled(!batch.isEmpty());
    batchButton.setAlpha(batch.isEmpty() ? .55f : 1f);
  }

  void apps() {
    u.add(body, u.sub(picking ? "选择应用后统一设置，首个选中的应用提供初始值。" : "点按应用设置规则或加入白名单。"), 9);
    EditText e = u.add(body, u.field("搜索应用名称或包名", query, false), 16);
    e.setBackground(u.box(u.card, 10));
    LinearLayout results = u.add(body, u.col(), 2);
    u.watch(
        e,
        () -> {
          query = e.getText().toString();
          items(results, 50);
        });
    items(results, 50);
  }

  void items(LinearLayout results, int max) {
    results.removeAllViews();
    if (catalog == null) {
      u.add(results, u.sub("正在读取可启动应用…"), 20);
      return;
    }
    List<Item> sorted = new ArrayList<>(catalog);
    sorted.sort((x, y) -> Boolean.compare(d.managed(y.id), d.managed(x.id)));
    String key = query.trim().toLowerCase(Locale.ROOT);
    int count = 0;
    Set<String> white = d.list("white");
    for (Item i : sorted) {
      if (!(i.name + " " + i.id).toLowerCase(Locale.ROOT).contains(key)) continue;
      if (++count > max) {
        u.add(results, u.btn("加载更多", false, () -> items(results, max + 50)), 12);
        break;
      }
      LinearLayout tile = u.add(results, u.row(), 9);
      u.pad(tile, 0, 9);
      u.icon(tile, i.id, 38);
      LinearLayout txt = u.flex(tile, u.col(), 0);
      u.add(txt, u.text(i.name, 16, u.ink, true), 0);
      TextView p = u.add(txt, u.sub(i.id), 4);
      p.setSingleLine();
      p.setEllipsize(TextUtils.TruncateAt.END);
      if (picking) {
        CheckBox checked = new CheckBox(this);
        checked.setContentDescription(i.name);
        checked.setChecked(batch.containsKey(i.id));
        tile.addView(checked);
        checked.setOnCheckedChangeListener(
            (v, on) -> {
              if (on) batch.put(i.id, i.name);
              else batch.remove(i.id);
              updateBatch();
            });
        u.tap(tile, checked::toggle);
        continue;
      }
      tile.addView(
          u.tag(d.managed(i.id) ? "  已管理  ›" : white.contains(i.id) ? "  白名单  ›" : "  ＋ 添加"));
      u.tap(
          tile,
          () -> {
            selected = i.id;
            d.p.edit().putString("label:" + i.id, i.name).apply();
            go(5);
          });
    }
    if (count == 0) u.add(results, u.sub("没有匹配的应用"), 18);
  }

  EditText number(LinearLayout p, String label, int value) {
    LinearLayout r = u.add(p, u.row(), 12);
    u.flex(r, u.text(label, 14, u.ink, false), 0);
    EditText e = u.field(label, "" + value, true);
    e.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    e.setSelectAllOnFocus(true);
    r.addView(e, new LinearLayout.LayoutParams(u.dp(90), -2));
    return e;
  }

  void choices(LinearLayout p, String[] names, int[] index, Runnable onChange) {
    LinearLayout line = u.add(p, u.row(), 12);
    TextView[] list = new TextView[names.length];
    Runnable draw =
        () -> {
          for (int j = 0; j < names.length; j++) {
            list[j].setBackground(u.box(index[0] == j ? u.hero : u.card, 13));
            list[j].setTextColor(index[0] == j ? u.white : u.muted);
          }
        };
    for (int i = 0; i < names.length; i++) {
      int k = i;
      list[i] =
          u.flex(
              line,
              u.btn(
                  names[i],
                  false,
                  () -> {
                    index[0] = k;
                    draw.run();
                    onChange.run();
                  }),
              i == 0 ? 0 : 5);
    }
    draw.run();
  }

  void edit() {
    String id = selected;
    LinearLayout t = u.add(body, u.row(), 10);
    if (picking)
      u.flex(
          t,
          u.line("批量设置 · " + batch.size() + " 个应用", "初始值来自 " + batch.get(id) + "，保存时统一替换所选应用规则。"),
          0);
    else {
      u.icon(t, id, 40);
      u.flex(t, u.line(d.label(id), id), 0);
    }
    u.divider(body, 18);
    LinearLayout p = panel();
    u.add(p, u.title("每日限制"), 0);
    u.add(p, u.sub("填 0 表示不限制。返回宽限为 0 时每次重新确认。"), 6);
    EditText limit = number(p, "时长上限（分钟）", d.n("limit:" + id, 0));
    EditText times = number(p, "打开次数上限", d.n("times:" + id, 0));
    LinearLayout graceBox = u.add(p, u.col(), 0);
    EditText grace = number(graceBox, "返回宽限（秒）", d.n("grace:" + id, 30));
    boolean[] pause = {d.b("pause:" + id, false)};
    u.toggle(
        p,
        "离开后暂停计时",
        "开启后当天返回可续用剩余时间，忽略返回宽限。进程重启后重新确认。",
        pause[0],
        on -> {
          pause[0] = on;
          graceBox.setVisibility(on ? View.GONE : View.VISIBLE);
        });
    graceBox.setVisibility(pause[0] ? View.GONE : View.VISIBLE);
    u.divider(body, 18);
    LinearLayout period = panel();
    u.add(period, u.title("禁用时段"), 0);
    u.add(period, u.sub("起止相同表示关闭，支持跨午夜。"), 6);
    int[] span = {d.n("from:" + id, 0), d.n("to:" + id, 0)};
    LinearLayout row = u.add(period, u.row(), 12);
    for (int i = 0; i < 2; i++) {
      int j = i;
      String prefix = i == 0 ? "从  " : "至  ";
      TextView btn = u.flex(row, u.btn(prefix + Data.clock(span[i]), false, () -> {}), i * 8);
      u.tap(
          btn,
          () ->
              new TimePickerDialog(
                      this,
                      (v, h, m) -> {
                        span[j] = h * 60 + m;
                        btn.setText(prefix + Data.clock(span[j]));
                      },
                      span[j] / 60,
                      span[j] % 60,
                      true)
                  .show());
    }
    u.divider(body, 18);
    LinearLayout confirm = panel();
    u.add(confirm, u.title("确认方式"), 0);
    int[] unlock = {d.n("unlock:" + id, 1)};
    ruleMode = unlock[0];
    LinearLayout coolRow = u.col();
    LinearLayout extra = u.col();
    OptionDialogs options = new OptionDialogs(this, extra, id);
    Runnable toggle =
        () -> {
          ruleMode = unlock[0];
          coolRow.setVisibility(ruleMode == 2 ? View.VISIBLE : View.GONE);
          options.refresh();
        };
    choices(confirm, new String[] {"直接确认", "口算", "冷静期"}, unlock, toggle);
    u.add(confirm, coolRow, 0);
    EditText cool = number(coolRow, "冷静期（秒）", d.n("cool:" + id, 10));
    u.add(confirm, extra, 3);
    toggle.run();
    u.add(
        body,
        u.btn(
            picking ? "应用到 " + batch.size() + " 个应用" : "保存并管理",
            true,
            () -> {
              int l = Ui.val(limit),
                  n = Ui.val(times),
                  g = pause[0] ? d.n("grace:" + id, 30) : Ui.val(grace);
              int seconds = unlock[0] == 2 ? Ui.val(cool) : d.n("cool:" + id, 10);
              if (l < 0 || l > 1440 || n < 0 || n > 9999 || g < 0 || g > 3600) {
                a.toast("分钟 0–1440，次数 0–9999，宽限 0–3600");
                return;
              }
              if (unlock[0] == 2 && (seconds < 1 || seconds > 600)) {
                cool.setError("请填写 1–600 秒");
                return;
              }
              Map<String, String> targets =
                  picking ? new LinkedHashMap<>(batch) : Collections.singletonMap(id, d.label(id));
              Runnable save =
                  () -> {
                    Map<String, Object> rules = new HashMap<>(options.draft);
                    rules.put("limit", l);
                    rules.put("times", n);
                    rules.put("grace", g);
                    rules.put("pause", pause[0]);
                    rules.put("from", span[0]);
                    rules.put("to", span[1]);
                    rules.put("unlock", unlock[0]);
                    if (unlock[0] == 2) rules.put("cool", seconds);
                    saveRules(targets, rules);
                    a.toast("已保存");
                    picking = false;
                    batch.clear();
                    go(1);
                  };
              if (!picking) save.run();
              else
                new AlertDialog.Builder(this)
                    .setTitle("统一替换所选规则？")
                    .setMessage("所选 " + targets.size() + " 个应用将启用同一套规则，并移出白名单。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("应用", (dlg, w) -> save.run())
                    .show();
            }),
        18);
    if (!picking) {
      u.add(body, u.btn("加入白名单", false, () -> manage(id, false, true)), 9);
      if (d.managed(id) || d.list("white").contains(id))
        u.add(body, u.btn("移出列表", false, () -> manage(id, false, false)), 9);
    }
  }

  void saveRules(Map<String, String> targets, Map<String, Object> rules) {
    SharedPreferences.Editor editor = d.p.edit();
    Set<String> managed = d.list("apps"), white = d.list("white");
    for (Map.Entry<String, String> entry : targets.entrySet()) {
      String id = entry.getKey();
      managed.add(id);
      white.remove(id);
      editor.putString("label:" + id, entry.getValue());
      for (String f : Options.FIELDS) {
        if (f.equals("cool") && !rules.containsKey(f)) continue;
        Options.put(editor, Options.key(f, id), rules.get(f));
      }
      a.engine.sessions.remove(id);
    }
    editor.putStringSet("apps", managed).putStringSet("white", white).apply();
  }

  void manage(String id, boolean on, boolean white) {
    d.set("apps", id, on);
    d.set("white", id, white);
    a.engine.sessions.remove(id);
    a.toast("已保存");
    go(1);
  }

  void history() {
    LinearLayout p = panel();
    u.add(p, u.title("最近 7 天"), 0);
    Calendar cal = Calendar.getInstance();
    cal.add(5, -6);
    long max = 60000;
    long[] times = new long[7];
    String[] names = new String[7];
    for (int i = 0; i < 7; i++) {
      times[i] = d.used(Data.day(cal.getTimeInMillis()), "*");
      max = Math.max(times[i], max);
      names[i] = new SimpleDateFormat("M/d", Locale.CHINA).format(cal.getTime());
      cal.add(5, 1);
    }
    LinearLayout chart = u.add(p, u.row(), 16);
    for (int i = 0; i < 7; i++) {
      LinearLayout column = u.flex(chart, u.col(), 0);
      column.setGravity(Gravity.CENTER);
      TextView t = u.text("" + times[i] / 60000, 11, u.muted, false);
      column.addView(t);
      FrameLayout rack = new FrameLayout(this);
      column.addView(rack, new LinearLayout.LayoutParams(u.dp(19), u.dp(80)));
      View fill = new View(this);
      fill.setBackground(u.box(i == 6 ? u.brand : u.mint, 6));
      rack.addView(
          fill, new FrameLayout.LayoutParams(-1, u.dp(3 + 75f * times[i] / max), Gravity.BOTTOM));
      column.addView(u.text(names[i], 10, u.muted, false));
    }
    u.add(p, u.sub("单位为分钟，按前台实际使用时长统计。"), 10);
    LinearLayout filters = u.add(body, u.row(), 18);
    String[] labels = {"今日", "本周", "全部"};
    for (int i = 0; i < 3; i++) {
      int k = i;
      u.flex(
          filters,
          u.btn(
              labels[i],
              range == i,
              () -> {
                range = k;
                shown = 30;
                render(true);
              }),
          i == 0 ? 0 : 6);
    }
    Calendar base = Calendar.getInstance();
    base.set(11, 0);
    base.set(12, 0);
    base.set(13, 0);
    base.set(14, 0);
    if (range == 1) base.add(5, -((base.get(7) + 5) % 7));
    long min = range == 2 ? 0 : base.getTimeInMillis();
    JSONArray list = d.history();
    int total = 0, casual = 0;
    long spent = 0;
    TextView stats = u.add(body, u.sub(""), 14);
    for (int i = list.length() - 1; i >= 0; i--) {
      JSONObject obj = list.optJSONObject(i);
      if (obj == null || obj.optLong("at") < min) continue;
      long at = obj.optLong("at"), used = d.p.getLong("use:" + at, 0);
      spent += used;
      total++;
      if (obj.optBoolean("casual", false)) casual++;
      if (total > shown) continue;
      LinearLayout tile = panel();
      String atText = new SimpleDateFormat("MM/dd  HH:mm", Locale.CHINA).format(new Date(at));
      u.add(tile, u.tag(atText + "   ·   " + (obj.optBoolean("ext") ? "加时" : "放行")), 0);
      u.add(tile, u.title(d.label(obj.optString("pkg"))), 6);
      u.add(
          tile,
          u.sub(
              obj.optString("why")
                  + "\n计划 "
                  + obj.optInt("min")
                  + " 分钟   ·   实际 "
                  + Data.duration(used)),
          6);
    }
    stats.setText(
        total == 0
            ? "还没有使用记录"
            : total
                + " 条记录  ·  "
                + Data.duration(spent)
                + "  ·  随手打开 "
                + casual * 100 / total
                + "%");
    if (total > shown)
      u.add(
          body,
          u.btn(
              "更多记录",
              false,
              () -> {
                shown += 30;
                render(true);
              }),
          10);
    u.add(body, u.sub("本机最多保留 500 条明细。"), 16);
  }

  void settings() {
    LinearLayout p = panel();
    u.toggle(
        p,
        "启用守护",
        "关闭后暂停所有拦截",
        a.active(),
        on -> {
          d.flag("notificationPause", false);
          d.flag("enabled", on);
          a.update();
          render(true);
        });
    arrow(p, "服务与权限", a.state() + "  ·  " + a.bridge.info, () -> go(4));
    heading("默认拦截规则");
    new OptionDialogs(this, panel(), "");
    u.divider(body, 18);
    LinearLayout rules = panel();
    u.add(rules, u.title("通用规则"), 0);
    EditText daily = number(rules, "每日总额度（分钟）", d.n("global", 0));
    EditText reminder = number(rules, "提前提醒（分钟）", d.n("remind", 5));
    u.add(rules, u.sub("填 0 关闭。提前量不超过单次可用时间的三分之一，向下取整。"), 8);
    u.add(
        rules,
        u.btn(
            "保存通用规则",
            false,
            () -> {
              int g = Ui.val(daily), r = Ui.val(reminder);
              if (g < 0 || g > 1440 || r < 0 || r > 60) {
                a.toast("总额度 0–1440，提醒 0–60");
                return;
              }
              d.p.edit().putInt("global", g).putInt("remind", r).apply();
              a.toast("规则已保存");
            }),
        12);
    heading("配置备份");
    LinearLayout backup = panel();
    arrow(backup, "导出配置", "保存规则、标签和外观到本地 JSON 文件", () -> Backup.exportFile(this));
    arrow(backup, "导入配置", "检查文件后再确认替换，不影响使用记录", () -> Backup.importFile(this));
    u.divider(body, 18);
    LinearLayout look = panel();
    u.add(look, u.title("外观与隐私"), 0);
    arrow(
        look,
        "外观",
        new String[] {"跟随系统", "浅色", "深色"}[d.n("theme", 0)],
        () -> choose("外观", "theme", new String[] {"跟随系统", "浅色", "深色"}));
    u.toggle(
        look,
        "隐藏最近任务卡片",
        "部分系统需要保留卡片才能锁定后台",
        d.b("hide", false),
        on -> {
          d.flag("hide", on);
          recent();
        });
    arrow(
        look,
        "清空记录",
        "清除本机使用明细及累计额度",
        () ->
            new AlertDialog.Builder(this)
                .setTitle("清空全部使用记录？")
                .setMessage("当天用量与次数也会清零，应用规则保留。")
                .setNegativeButton("取消", null)
                .setPositiveButton(
                    "清空",
                    (v, i) -> {
                      SharedPreferences.Editor edit = d.p.edit().remove("history");
                      for (String k : d.p.getAll().keySet())
                        if (k.startsWith("t:") || k.startsWith("c:") || k.startsWith("use:"))
                          edit.remove(k);
                      edit.apply();
                      a.engine.sessions.clear();
                      a.toast("已清空");
                    })
                .show());
    u.add(body, u.sub("TimeGuard  1.1.0   ·   完全离线"), 20);
  }

  void choose(String title, String key, String[] opts) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setSingleChoiceItems(
            opts,
            d.n(key, 0),
            (v, i) -> {
              if (key.equals("mode") && i == 2 && Build.VERSION.SDK_INT >= 33)
                requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 21);
              if (key.equals("mode") && i != 2 && !d.b("keep", false))
                d.flag("notificationPause", false);
              d.p.edit().putInt(key, i).apply();
              v.dismiss();
              a.update();
              render(true);
            })
        .show();
  }

  @Override
  protected void onActivityResult(int request, int result, Intent intent) {
    super.onActivityResult(request, result, intent);
    if (result == RESULT_OK && intent != null && intent.getData() != null)
      Backup.handle(this, request, intent.getData());
  }

  void open(Intent i) {
    try {
      startActivity(i);
    } catch (Exception ex) {
      a.toast("此系统没有对应入口，请进入系统设置手动开启");
    }
  }

  Intent details() {
    return new Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
  }

  void permissions() {
    u.add(body, u.text("服务与权限", 23, u.ink, true), 8);
    u.add(body, u.sub("TimeGuard仅识别前台应用的包名，不读取页面文字，不截屏。用途和计时记录只保存在本机。"), 9);
    LinearLayout p = panel();
    u.add(p, u.tag(a.state()), 0);
    String[] opts = {"自动双通道（推荐）", "仅无障碍", "仅 Shizuku（需悬浮窗）"};
    arrow(p, "检测模式", opts[d.n("mode", 0)], () -> choose("检测模式", "mode", opts));
    arrow(
        p,
        "1   无障碍服务",
        a.watcher == null ? "建议开启 · 选择「TimeGuard」并确认" : "服务已连接",
        () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    arrow(p, "2   Shizuku 增强", a.bridge.info + " · 点按授权或重连", a.bridge::authorize);
    arrow(
        p,
        "3   悬浮窗",
        Settings.canDrawOverlays(this) ? "已允许" : "无障碍不可用时，Shizuku 模式需要此权限",
        () ->
            open(
                new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()))));
    LinearLayout keep = panel();
    u.add(keep, u.title("后台运行"), 0);
    u.toggle(
        keep,
        "常驻状态通知",
        "可在通知栏暂停或恢复守护。仅 Shizuku 模式自动开启。",
        d.b("keep", false) || d.n("mode", 0) == 2,
        on -> {
          if (d.n("mode", 0) == 2 && !on) {
            a.toast("请先切换检测模式");
            render(true);
            return;
          }
          if (on && Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 21);
          if (!on) d.flag("notificationPause", false);
          d.flag("keep", on);
          a.update();
        });
    boolean exempt = d.exempt();
    arrow(
        keep,
        "Shizuku 辅助保活",
        exempt ? "TimeGuard已在电池优化例外中 · 可撤销" : "可选 · 仅在后台经常失效时开启",
        () -> {
          if (!a.bridge.ready) {
            a.toast("请先使用双通道模式并连接 Shizuku，或在电池设置中调整");
            return;
          }
          new AlertDialog.Builder(this)
              .setTitle(exempt ? "恢复电池优化？" : "允许TimeGuard在待机期间后台运行？")
              .setMessage(
                  exempt
                      ? "通过 Shizuku 将 TimeGuard 从系统电池优化例外列表移除。"
                      : "仅将 TimeGuard 加入系统电池优化例外，可能增加待机耗电。该设置持续有效，随时可在此处或系统设置撤销。厂商仍可能暂停后台应用。")
              .setNegativeButton("取消", null)
              .setPositiveButton(
                  exempt ? "恢复" : "允许",
                  (v, i) -> a.bridge.send(exempt ? TaskSource.RESTORE : TaskSource.EXEMPT, null))
              .show();
        });
    arrow(
        keep,
        "电池优化",
        d.exempt() ? "系统已允许后台运行" : "若出现漏拦，请在列表中为TimeGuard选择不优化",
        () -> open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
    String make = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.ROOT);
    String hint =
        make.matches(".*(vivo|iqoo).*")
            ? "OriginOS · 允许自启动，在电池设置中允许后台高耗电。若清理后失效，请关闭隐藏并锁定任务卡片。"
            : make.matches(".*(xiaomi|redmi|poco).*")
                ? "HyperOS / MIUI · 允许自启动，将省电策略设为无限制。"
                : make.matches(".*(oppo|realme|oneplus).*")
                    ? "ColorOS · 允许自启动、后台活动，按需锁定任务卡片。"
                    : make.matches(".*(honor|huawei).*")
                        ? "MagicOS / EMUI · 在启动管理中手动允许自启动和后台活动。"
                        : "允许自启动和后台活动。若系统会休眠应用，请将 TimeGuard 从休眠列表移除。";
    arrow(keep, Build.MANUFACTURER + " · 应用详情", hint, () -> open(details()));
    u.add(keep, u.sub("无线调试启动的 Shizuku 在手机重启后通常需要重新启动。双通道模式可在已授权的无障碍服务上继续运行。"), 12);
    Engine e = a.engine;
    LinearLayout debug = panel();
    u.add(debug, u.title("本次运行诊断"), 0);
    u.add(
        debug,
        u.sub(
            "有效事件 "
                + e.events
                + "    显示 "
                + e.shows
                + "    过期 "
                + e.stale
                + "\n拦截延迟（"
                + e.samples
                + " 次）\n"
                + e.timing()
                + "\n从接收事件到首次预绘制，不含系统分发耗时。"),
        10);
    if (!e.error.isEmpty()) u.add(debug, u.sub(e.error), 8);
    if (!a.bridge.lastError.isEmpty()) u.add(debug, u.sub("Shizuku · " + a.bridge.lastError), 8);
    u.add(
        debug,
        u.btn(
            "重置统计",
            false,
            () -> {
              e.clearStats();
              render(true);
            }),
        12);
    u.add(
        debug,
        u.btn(
            "刷新状态",
            false,
            () -> {
              a.bridge.sync();
              render(true);
            }),
        12);
    u.add(body, u.btn("选择要管理的应用", true, () -> go(1)), 18);
  }
}
