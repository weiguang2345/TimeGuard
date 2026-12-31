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
  int page;
  String query = "";
  final Records history = new Records(this);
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

  static final String[] tabs = {"记录", "应用", "设置"};

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    a = (App) getApplication();
    d = a.data;
    if (state != null) {
      history.follow = state.getBoolean("follow", true);
      history.app = state.getString("app", "");
      history.reason = state.getString("reason", "");
      page = state.getInt("page");
      history.range = state.getInt("range");
      history.date = java.time.LocalDate.ofEpochDay(state.getLong("date"));
    }
    a.syncServices();
    load();
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putInt("page", page);
    b.putBoolean("follow", history.follow);
    b.putString("app", history.app);
    b.putString("reason", history.reason);
    b.putInt("range", history.range);
    b.putLong("date", history.date.toEpochDay());
  }

  @Override
  protected void onResume() {
    super.onResume();
    a.engine.ownWindow();
    a.bridge.sync();
    a.refresh =
        () -> {
          if (page == 0 || page == 2 || page == 4) render(true);
        };
    recent();
    if (history.follow) history.date = java.time.LocalDate.now();
    render(false);
  }

  @Override
  protected void onPause() {
    a.refresh = null;
    super.onPause();
  }

  @Override
  public void onBackPressed() {
    if (page == 4) go(2);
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
          u.flex(head, u.text(page == 0 ? "TimeGuard" : tabs[page], 24, u.ink, true), 0);
      u.pad(name, 0, 11);
      if (page == 0) {
        TextView action = u.tag(history.filtered() ? "筛选中" : "筛选");
        u.pad(action, 5, 10);
        u.tap(action, history::filter);
        head.addView(action);
      }
    }
    if (page == 0) history.show();
    else if (page == 1) apps();
    else if (page == 2) settings();
    else permissions();
    if (page < 3) {
      u.divider(root, 0);
      LinearLayout nav = u.row();
      u.pad(nav, 8, 6);
      root.addView(nav, new LinearLayout.LayoutParams(-1, -2));
      for (int i = 0; i < 3; i++) {
        int k = i;
        LinearLayout item = u.flex(nav, u.col(), 0);
        item.setGravity(Gravity.CENTER);
        u.pad(item, 0, 4);
        item.addView(
            u.navIcon(i == 0 ? 2 : i == 2 ? 3 : 1, i == page),
            new LinearLayout.LayoutParams(u.dp(23), u.dp(23)));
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

  void apps() {
    TextView count = u.add(body, u.sub("已管理 " + d.list("apps").size() + " 个应用"), 8);
    managedCount = count;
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
      Switch sw = new Switch(this);
      sw.setContentDescription(i.name);
      sw.setChecked(d.managed(i.id));
      tile.addView(sw);
      u.tap(tile, sw::toggle);
      sw.setOnCheckedChangeListener(
          (v, on) -> {
            Set<String> apps = d.list("apps");
            if (on) apps.add(i.id);
            else apps.remove(i.id);
            d.p
                .edit()
                .putStringSet("apps", apps)
                .remove("white")
                .putString("label:" + i.id, i.name)
                .apply();
            a.engine.invalidate(i.id);
            if (a.device.enabled()) {
              if (on) a.device.invalidate(false);
              else a.device.forget(i.id);
            }
            managedCount.setText("已管理 " + apps.size() + " 个应用");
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

  TextView managedCount;

  String status() {
    if (!a.active()) return "守护已暂停";
    if (!a.useA() && !a.shReady()) return a.bridge.ready ? "需要悬浮窗权限" : "请开启无障碍或连接 Shizuku";
    if (a.useS() && d.b("shUsed", false) && !a.bridge.ready) return "Shizuku 已断开 · 无障碍仍可用";
    if (d.n("mode", 0) != 2 && d.b("accessUsed", false) && !a.useA()) return "无障碍已断开 · Shizuku 仍可用";
    if (a.wantsNotification()
        && !getSystemService(NotificationManager.class).areNotificationsEnabled())
      return "常驻通知未获授权";
    return "已配置完成";
  }

  void numberDialog(String name, String key, int def, int min, int max) {
    LinearLayout box = u.col();
    u.pad(box, 22, 12);
    EditText field = u.add(box, u.field(name, "" + d.n(key, def), true), 0);
    field.selectAll();
    u.add(box, u.sub("倒计时结束后可确认进入。"), 10);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(name)
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定", null)
            .show();
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              int n = Ui.val(field);
              if (n < min || n > max) {
                field.setError("请输入 " + min + "–" + max + " 秒");
                return;
              }
              d.p.edit().putInt(key, n).apply();
              dialog.dismiss();
              render(true);
            });
  }

  void periods() {
    List<WindowRule> list = d.windows();
    LinearLayout box = u.col();
    u.pad(box, 22, 8);
    u.add(box, u.sub("适用所有受管应用。跨午夜时，星期按开始日计算。点按时段可编辑或删除。"), 4);
    AlertDialog dlg =
        new AlertDialog.Builder(this)
            .setTitle("全局禁用时段")
            .setView(u.scroll(box))
            .setNegativeButton("完成", null)
            .create();
    for (int i = 0; i < list.size(); i++) {
      int idx = i;
      WindowRule r = list.get(i);
      arrow(
          box,
          r.label(),
          r.weekdays(),
          () -> {
            dlg.dismiss();
            period(list, idx);
          });
    }
    if (list.size() < 32)
      u.add(
          box,
          u.btn(
              "添加时段",
              true,
              () -> {
                dlg.dismiss();
                period(list, -1);
              }),
          18);
    dlg.show();
  }

  void period(List<WindowRule> list, int index) {
    WindowRule r = index < 0 ? new WindowRule(127, 1380, 420) : list.get(index);
    LinearLayout box = u.col();
    u.pad(box, 18, 12);
    int[] days = {r.days}, times = {r.start, r.end};
    LinearLayout line = u.add(box, u.row(), 6);
    for (int i = 0; i < 2; i++) {
      int k = i;
      TextView t = u.flex(line, u.btn(WindowRule.clock(times[k]), false, () -> {}), i * 8);
      u.tap(
          t,
          () ->
              new TimePickerDialog(
                      this,
                      (p, h, m) -> {
                        times[k] = h * 60 + m;
                        t.setText(WindowRule.clock(times[k]));
                      },
                      times[k] / 60,
                      times[k] % 60,
                      true)
                  .show());
    }
    u.add(box, u.sub("起止时间可跨午夜，点按星期切换"), 16);
    LinearLayout week = u.add(box, u.row(), 10);
    for (int i = 0; i < 7; i++) {
      int mask = 1 << i;
      TextView t =
          u.flex(week, u.text("一二三四五六日".substring(i, i + 1), 15, u.ink, true), i == 0 ? 0 : 3);
      t.setGravity(Gravity.CENTER);
      u.pad(t, 0, 10);
      Runnable draw =
          () -> {
            boolean yes = (days[0] & mask) != 0;
            t.setBackground(u.box(yes ? u.hero : u.card, 10));
            t.setTextColor(yes ? u.white : u.muted);
            t.setSelected(yes);
          };
      draw.run();
      u.tap(
          t,
          () -> {
            days[0] ^= mask;
            draw.run();
          });
    }
    Runnable commit =
        () -> {
          d.p.edit().putString("windows", WindowRule.encode(list)).apply();
          render(true);
          periods();
        };
    AlertDialog.Builder b =
        new AlertDialog.Builder(this)
            .setTitle(index < 0 ? "添加禁用时段" : "编辑禁用时段")
            .setView(box)
            .setNegativeButton("取消", (v, k) -> periods())
            .setPositiveButton("保存", null);
    if (index >= 0)
      b.setNeutralButton(
          "删除",
          (v, k) -> {
            list.remove(index);
            commit.run();
          });
    AlertDialog dlg = b.show();
    dlg.getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                WindowRule nw = new WindowRule(days[0], times[0], times[1]);
                if (index < 0) list.add(nw);
                else list.set(index, nw);
                dlg.dismiss();
                commit.run();
              } catch (IllegalArgumentException e) {
                a.toast(e.getMessage());
              }
            });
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
    String status = status();
    LinearLayout state = u.add(p, u.line("服务与权限", ""), 14);
    boolean ready = status.equals("已配置完成");
    state.addView(
        u.text(
            ready ? "✓ 已配置完成" : "查看  ›",
            14,
            ready ? (u.dark ? 0xff80dfb7 : 0xff16704a) : u.brand,
            true));
    if (!ready) u.add(p, u.sub(status), 7);
    u.pad(state, 0, 8);
    u.tap(state, () -> go(4));
    heading("全局规则");
    LinearLayout rules = panel();
    String[] modes = {"直接确认", "口算", "冷静期"};
    int[] mode = {d.n("unlock", 1)};
    u.add(rules, u.title("确认方式"), 0);
    choices(
        rules,
        modes,
        mode,
        () -> {
          d.p.edit().putInt("unlock", mode[0]).apply();
          render(true);
        });
    if (mode[0] == 2)
      arrow(rules, "冷静期", d.n("cool", 10) + " 秒", () -> numberDialog("冷静期（秒）", "cool", 10, 1, 600));
    u.add(rules, u.sub("每个应用独立计时。到期前可随时返回，切换应用和熄屏不暂停计时。"), 12);
    arrow(
        rules,
        "全局禁用时段",
        d.windows().isEmpty() ? "未启用" : d.windows().size() + " 个时段 · 可单次跳过",
        this::periods);
    new OptionDialogs(this, panel(), "");
    u.toggle(
        rules,
        "主动结束时强制停止",
        "需要 Shizuku。首次点「我不用了」或「结束使用」会说明风险。返回和切换应用不会停止进程。",
        d.b("stopEnabled", true),
        on -> {
          d.p.edit().putBoolean("stopEnabled", on).remove("stopAccepted").apply();
        });
    heading("使用统计");
    LinearLayout usage = panel();
    boolean enabled = a.device.enabled(), granted = a.device.permitted();
    u.toggle(
        usage,
        "使用 Android 系统统计",
        "仅汇总受管应用的时长和打开次数。历史摘要最多保留 30 天，关闭后清除。授权与否不影响拦截。",
        enabled,
        on -> {
          a.device.configure(on);
          render(true);
          if (on && !a.device.permitted()) usageAccess();
        });
    if (enabled || granted)
      arrow(usage, "使用情况访问权限", granted ? "已授权 · 前往管理" : "未授权 · 当前使用本地记录", this::usageAccess);
    heading("本机数据");
    LinearLayout backup = panel();
    arrow(backup, "导出备份", "应用名单、全局配置和使用记录 · 明文 JSON", () -> Backup.exportFile(this));
    arrow(backup, "恢复备份", "导入前核对记录数量", () -> Backup.importFile(this));
    arrow(backup, "清理记录", "选择日期并预览清理数量", history::clean);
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
    u.add(body, u.sub("TimeGuard  2.3.0   ·   完全离线"), 20);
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
              a.engine.clearFocus();
              a.syncServices();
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

  void usageAccess() {
    try {
      startActivity(
          new Intent(
              Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName())));
    } catch (RuntimeException unsupported) {
      open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
    }
  }

  Intent details() {
    return new Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
  }

  void permissions() {
    u.add(body, u.text("服务与权限", 23, u.ink, true), 8);
    u.add(body, u.sub("识别前台应用，不读取页面文字，不截屏。用途和计时记录只保存在本机。"), 9);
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
    u.add(p, u.sub("连接后可在拦截页主动停止受管应用。仅无障碍模式支持返回桌面和打开多任务界面。"), 8);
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
        "显示剩余时间，可暂停或恢复。仅 Shizuku 模式自动开启。",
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
          a.syncServices();
        });
    boolean exempt = d.exempt();
    arrow(
        keep,
        "Shizuku 辅助保活",
        exempt ? "TimeGuard 已在电池优化例外中 · 可撤销" : "可选 · 仅在后台经常失效时开启",
        () -> {
          if (!a.bridge.ready) {
            a.toast("请先使用双通道模式并连接 Shizuku，或在电池设置中调整");
            return;
          }
          new AlertDialog.Builder(this)
              .setTitle(exempt ? "恢复电池优化？" : "允许 TimeGuard 在待机期间后台运行？")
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
        d.exempt() ? "系统已允许后台运行" : "若出现漏拦，请在列表中为 TimeGuard 选择不优化",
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
    u.add(body, u.btn("完成", true, () -> go(2)), 16);
  }
}
