package app.timeguard.android;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import app.timeguard.android.Journal.Row;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;

final class Records {
  final Main m;
  LocalDate date = LocalDate.now();
  boolean follow = true;
  int range, shown = 24;
  String app = "", reason = "";

  Records(Main m) {
    this.m = m;
  }

  boolean filtered() {
    return !follow || !app.isEmpty() || !reason.isEmpty();
  }

  static String time(long at) {
    return DateTimeFormatter.ofPattern("HH:mm:ss")
        .format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
  }

  static String clock(long ms) {
    long n = ms / 1000;
    return String.format(Locale.ROOT, "%d:%02d:%02d", n / 3600, (n / 60) % 60, n % 60);
  }

  static class Stats {
    int days, opened, ext, declined, casual, visits, ended;
    boolean system, mixed, estimated;
    final Map<String, long[]> localMs = new HashMap<>();
    final Map<String, int[]> localVisits = new HashMap<>();
    long total;
    LocalDate start;
    long[] edge, daily;
    final List<Row> entries = new ArrayList<>();
    final Map<String, Long> apps = new LinkedHashMap<>(), reasons = new LinkedHashMap<>();
    final Map<String, String> labels = new HashMap<>();
    final List<List<float[]>> strips = new ArrayList<>();

    Stats(LocalDate end, int count) {
      days = count;
      start = end.minusDays(days - 1);
      edge = new long[days + 1];
      daily = new long[days];
      for (int i = 0; i <= days; i++) {
        edge[i] = Journal.midnight(start.plusDays(i));
        strips.add(new ArrayList<>());
      }
    }

    void add(Row row) {
      long used = row.used(edge[0], edge[days]);
      if (row.endedAt >= edge[0] && row.endedAt < edge[days]) ended++;
      boolean starts = row.at >= edge[0] && row.at < edge[days];
      if (!starts && used == 0) return;
      entries.add(row);
      int[] hits = localVisits.computeIfAbsent(row.pkg, k -> new int[days]);
      for (int i = 0; i < days; i++) {
        int n = row.visits(edge[i], edge[i + 1]);
        hits[i] += n;
        visits += n;
      }
      if (starts) {
        if (row.kind == Journal.DECLINE) declined++;
        else {
          if (row.kind == Journal.EXTEND) ext++;
          else {
            opened++;
            if (row.casual) casual++;
          }
          String text = row.why.trim();
          reasons.put(text, reasons.getOrDefault(text, 0L) + 1);
        }
      }
      if (row.kind == Journal.DECLINE) return;
      long[] perApp = localMs.computeIfAbsent(row.pkg, k -> new long[days]);
      total += used;
      apps.put(row.pkg, apps.getOrDefault(row.pkg, 0L) + used);
      labels.put(row.pkg, row.name);
      for (long[] p : row.spans)
        for (int i = 0; i < days; i++) {
          long t = Usage.overlap(p[0], p[1], edge[i], edge[i + 1]);
          if (t == 0) continue;
          daily[i] += t;
          perApp[i] += t;
          float len = edge[i + 1] - edge[i];
          if (days <= 7)
            strips
                .get(i)
                .add(
                    new float[] {
                      Math.max(0, p[0] - edge[i]) / len,
                      Math.min(p[1] - edge[i], edge[i + 1] - edge[i]) / len
                    });
        }
    }

    // Replace one app/day at a time. Neither add two sources for one day,
    // nor assign system-wide usage to any specific intention.
    void merge(DeviceUsage.Report report, Map<String, String> managed) {
      Set<String> all = new HashSet<>(localVisits.keySet());
      all.addAll(managed.keySet());
      visits = 0;
      for (String pkg : all) {
        int[] counts = localVisits.get(pkg);
        long[] times = localMs.get(pkg);
        for (int i = 0; i < days; i++) {
          long local = times == null ? 0 : times[i];
          int n = counts == null ? 0 : counts[i];
          DeviceUsage.Metric metric =
              report == null || !managed.containsKey(pkg)
                  ? null
                  : report.get(start.plusDays(i), pkg);
          if (metric != null && (metric.used > 0 || local == 0)) {
            long diff = metric.used - local;
            daily[i] += diff;
            total += diff;
            system = true;
            apps.put(pkg, apps.getOrDefault(pkg, 0L) + diff);
            labels.put(pkg, managed.get(pkg));
          } else if (local > 0) mixed = true;
          if (metric != null && metric.hasEvents) visits += metric.visits;
          else {
            visits += n;
            if (n > 0 || local > 0 || metric != null) estimated = true;
          }
        }
      }
    }

    String origin() {
      return system ? (mixed ? "系统 + 本地" : "系统时长") : "本地时长";
    }
  }

  void filter() {
    Ui u = m.u;
    LinearLayout box = u.col();
    u.pad(box, 20, 10);
    LocalDate[] pick = {date};
    TextView dateBtn = u.add(box, u.btn("截至 " + date, false, () -> {}), 4);
    u.tap(
        dateBtn,
        () -> {
          DatePickerDialog dlg =
              new DatePickerDialog(
                  m,
                  (v, y, mo, day) -> {
                    pick[0] = LocalDate.of(y, mo + 1, day);
                    dateBtn.setText("截至 " + pick[0]);
                  },
                  pick[0].getYear(),
                  pick[0].getMonthValue() - 1,
                  pick[0].getDayOfMonth());
          dlg.getDatePicker().setMaxDate(System.currentTimeMillis());
          dlg.show();
        });
    u.add(box, u.sub("按所选日期查看当天、近 7 天或近 30 天"), 8);
    EditText name = u.add(box, u.field("应用名称或包名", app, false), 14);
    EditText why = u.add(box, u.field("用途或加时理由", reason, false), 10);
    new AlertDialog.Builder(m)
        .setTitle("筛选记录")
        .setView(box)
        .setNegativeButton("取消", null)
        .setNeutralButton(
            "重置",
            (v, n) -> {
              follow = true;
              date = LocalDate.now();
              app = reason = "";
              shown = 24;
              m.go(0);
            })
        .setPositiveButton(
            "应用",
            (v, n) -> {
              date = pick[0];
              follow = date.equals(LocalDate.now());
              app = name.getText().toString().trim();
              reason = why.getText().toString().trim();
              shown = 24;
              m.go(0);
            })
        .show();
  }

  void clean() {
    LocalDate now = LocalDate.now();
    DatePickerDialog dlg =
        new DatePickerDialog(
            m,
            (p, y, mo, d) -> previewClean(LocalDate.of(y, mo + 1, d)),
            now.getYear(),
            now.getMonthValue() - 1,
            now.getDayOfMonth());
    dlg.setTitle("清理所选日期之前的记录");
    dlg.getDatePicker().setMaxDate(System.currentTimeMillis());
    dlg.show();
  }

  void previewClean(LocalDate cutoff) {
    Journal j = m.d.log;
    String where = "finish < ? AND uid NOT IN (SELECT uid FROM grants WHERE boot=? AND deadline>?)";
    String[] args = {
      "" + Journal.midnight(cutoff),
      "" + m.a.engine.boot,
      "" + android.os.SystemClock.elapsedRealtime()
    };
    j.run(
        () -> {
          long count =
              android.database.DatabaseUtils.longForQuery(
                  j.getReadableDatabase(), "SELECT COUNT(*) FROM entries WHERE " + where, args);
          j.ui.post(
              () -> {
                if (m.isDestroyed() || m.isFinishing()) return;
                if (count == 0) {
                  m.a.toast("这个日期之前没有可清理的记录");
                  return;
                }
                new AlertDialog.Builder(m)
                    .setTitle("删除 " + count + " 条记录？")
                    .setMessage("将删除 " + cutoff + " 之前结束的记录，保留跨日未结束的记录。请先确认已备份。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton(
                        "删除",
                        (v, x) ->
                            j.run(
                                () -> {
                                  int removed =
                                      j.getWritableDatabase().delete("entries", where, args);
                                  m.a.device.invalidate(true);
                                  j.ui.post(() -> m.a.toast("已清理 " + removed + " 条记录"));
                                }))
                    .show();
              });
        });
  }

  void show() {
    Ui u = m.u;
    LinearLayout tabs = u.add(m.body, u.row(), 4);
    for (int i = 0; i < 3; i++) {
      int k = i;
      boolean on = k == range;
      LinearLayout col = u.flex(tabs, u.col(), 0);
      TextView t =
          u.add(
              col,
              u.text(
                  (follow
                          ? new String[] {"今日", "本周", "本月"}
                          : new String[] {"当日", "近 7 天", "近 30 天"})
                      [i],
                  16,
                  on ? u.ink : u.muted,
                  on),
              0);
      t.setGravity(Gravity.CENTER);
      u.pad(t, 0, 11);
      View line = new View(m);
      line.setBackgroundColor(on ? u.ink : u.card);
      col.addView(line, new LinearLayout.LayoutParams(-1, u.dp(2)));
      u.tap(
          col,
          () -> {
            range = k;
            shown = 24;
            m.go(0);
          });
    }
    if (!m.status().equals("已配置完成")) {
      TextView note = u.add(m.body, u.tag(m.status() + "  ›"), 12);
      u.pad(note, 0, 5);
      u.tap(note, () -> m.go(m.a.active() ? 4 : 2));
    }
    if (filtered())
      u.add(
          m.body,
          u.sub(
              "截至 "
                  + date
                  + (app.isEmpty() ? "" : "  ·  " + app)
                  + (reason.isEmpty() ? "" : "  ·  " + reason)),
          12);
    LinearLayout slot = u.add(m.body, u.col(), 0);
    int count = new int[] {1, 7, 30}[range];
    Stats stats = new Stats(date, count);
    String name = app.toLowerCase(Locale.ROOT), why = reason.toLowerCase(Locale.ROOT);
    Journal j = m.d.log;
    j.run(
        () -> {
          for (Row r : j.read(stats.edge[0], stats.edge[count]))
            if ((r.name + " " + r.pkg).toLowerCase(Locale.ROOT).contains(name)
                && r.why.toLowerCase(Locale.ROOT).contains(why)) stats.add(r);
          j.ui.post(
              () -> {
                if (m.isDestroyed() || m.page != 0 || m.u != u) return;
                Map<String, String> managed = new LinkedHashMap<>();
                for (String pkg : m.d.list("apps")) {
                  String label = m.d.label(pkg);
                  if ((label + " " + pkg).toLowerCase(Locale.ROOT).contains(name))
                    managed.put(pkg, label);
                }
                Consumer<DeviceUsage.Report> display =
                    report -> {
                      if (m.isDestroyed() || m.page != 0 || m.u != u) return;
                      stats.merge(report, managed);
                      slot.removeAllViews();
                      draw(slot, stats);
                    };
                if (why.isEmpty() && m.a.device.enabled() && !managed.isEmpty()) {
                  u.add(slot, u.sub("正在汇总使用记录…"), 18);
                  m.a.device.query(stats.start, count, false, display);
                } else display.accept(null);
              });
        });
  }

  void draw(LinearLayout slot, Stats s) {
    Ui u = m.u;
    LinearLayout numbers = u.add(slot, u.row(), 20);
    String[] labels = {s.origin(), s.estimated ? "打开（估）" : "打开", "解锁", "加时"};
    String[] vals = {clock(s.total), "" + s.visits, "" + s.opened, "" + s.ext};
    for (int i = 0; i < 4; i++) {
      LinearLayout c = u.flex(numbers, u.col(), i == 0 ? 0 : 4);
      if (i == 0) ((LinearLayout.LayoutParams) c.getLayoutParams()).weight = 1.85f;
      u.add(c, u.sub(labels[i]), 0);
      TextView num = u.add(c, u.text(vals[i], 24, u.ink, false), 6);
      num.setSingleLine();
      num.setAutoSizeTextTypeUniformWithConfiguration(
          12, 25, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
      num.setHeight(u.dp(34));
      num.setGravity(Gravity.CENTER_VERTICAL);
    }
    if (s.days == 1) {
      LinearLayout progress = u.add(slot, u.col(), 12);
      progress.setBackground(u.box(u.card, 14));
      u.pad(progress, 14, 12);
      u.add(progress, u.tag(follow ? "今日自律" : "当日自律"), 0);
      u.add(
          progress,
          u.text(
              "主动放弃 "
                  + s.declined
                  + " 次   ·   随手打开 "
                  + s.casual
                  + " 次   ·   按计划结束 "
                  + s.ended
                  + " 次",
              13,
              u.ink,
              false),
          6);
      u.tap(
          progress,
          () ->
              new AlertDialog.Builder(m)
                  .setTitle("统计说明")
                  .setMessage(
                      "打开按应用进入前台估算，同一应用切换页面会合并。解锁只统计新计划。加时和有效期内返回不增加解锁次数。\n\n"
                          + "主动放弃统计开始前点「我不用了」的次数。随手打开来自指定用途。按计划结束统计首次到期时主动选择结束且没有加时的次数。\n\n"
                          + "系统用量可能包含确认前台时间。时间轴、理由和计划明细只使用 TimeGuard 本地记录。")
                  .setPositiveButton("知道了", null)
                  .show());
    }
    if (s.system && s.days != 30) u.add(slot, u.sub("下方时间轴仅显示已放行的前台片段"), 11);
    if (s.days > 1) u.add(slot, u.sub("最近 " + s.days + " 天    " + s.start + "  —  " + date), 15);
    Chart chart = new Chart(u, s);
    u.add(slot, chart, 13).getLayoutParams().height =
        u.dp(s.days == 1 ? 62 : s.days == 7 ? 208 : 162);
    if (s.days > 1) {
      chart.setOnTouchListener(
          new View.OnTouchListener() {
            float x, y;

            public boolean onTouch(View view, MotionEvent event) {
              if (event.getAction() == MotionEvent.ACTION_DOWN) {
                x = event.getX();
                y = event.getY();
                return true;
              }
              if (event.getAction() != MotionEvent.ACTION_UP
                  || Math.abs(event.getY() - y) > u.dp(12)
                  || Math.abs(event.getX() - x) > u.dp(12)) return true;
              int which =
                  s.days == 7
                      ? (int) ((y - u.dp(5)) / u.dp(26))
                      : 6 * (int) (y / u.dp(28)) + Math.min(5, (int) (x * 6 / view.getWidth()));
              if (which >= 0 && which < s.days) {
                date = s.start.plusDays(which);
                follow = date.equals(LocalDate.now());
                range = 0;
                shown = 24;
                m.go(0);
              }
              return true;
            }
          });
    }
    if (s.days > 1 || s.entries.isEmpty() && s.total > 0) ranking(slot, s, true);
    if (s.entries.isEmpty()) {
      if (s.total > 0) {
        u.add(slot, u.sub("此期间没有本地计划记录"), 15);
        return;
      }
      u.add(slot, u.title(filtered() ? "没有符合条件的记录" : "还没有使用记录"), 26);
      if (!filtered() && m.d.list("apps").isEmpty()) {
        u.add(slot, u.sub("先选择想要管理的应用。下一次打开它时，写下理由，选好时长。"), 10);
        u.add(slot, u.btn("选择应用", true, () -> m.go(1)), 18);
      } else u.add(slot, u.sub("试试选择其他日期或调整筛选条件。"), 10);
      return;
    }
    if (s.days > 1) ranking(slot, s, false);

    if (s.days > 1) u.add(slot, u.title("使用记录"), 25);
    int shownNow = 0;
    for (Row r : s.entries) {
      if (++shownNow > shown) break;
      LinearLayout tile = u.add(slot, u.col(), 10);
      tile.setBackground(u.box(u.card, 9));
      u.pad(tile, 14, 13);
      LinearLayout line = u.add(tile, u.row(), 0);
      line.addView(u.sub(time(Math.max(s.edge[0], r.at)).substring(0, 5) + "    "));
      TextView appName = u.flex(line, u.text(r.name, 16, u.ink, true), 0);
      appName.setSingleLine();
      appName.setEllipsize(android.text.TextUtils.TruncateAt.END);
      String tag = r.kind == Journal.EXTEND ? "加时  " : r.kind == Journal.DECLINE ? "已放弃" : "";
      line.addView(
          u.text(
              tag
                  + (r.kind == Journal.DECLINE
                      ? ""
                      : Data.duration(r.used(s.edge[0], s.edge[s.days]))),
              13,
              r.kind == 0 ? u.muted : u.brand,
              true));
      if (r.kind != Journal.DECLINE) u.add(tile, u.text("「" + r.why + "」", 15, u.ink, false), 8);
      if (s.days > 1 || r.skipped || r.legacy)
        u.add(
            tile,
            u.sub(
                (s.days > 1
                        ? Instant.ofEpochMilli(r.at).atZone(ZoneId.systemDefault()).toLocalDate()
                            + "  "
                        : "")
                    + (r.skipped ? "跳过禁用时段  " : "")
                    + (r.legacy ? "旧版记录" : "")),
            6);
      u.tap(tile, () -> detail(r));
    }
    if (s.entries.size() > shown)
      u.add(
          slot,
          u.btn(
              "显示更多",
              false,
              () -> {
                shown += 24;
                int offset = m.scroll.getScrollY();
                slot.removeAllViews();
                draw(slot, s);
                m.scroll.post(() -> m.scroll.scrollTo(0, offset));
              }),
          12);
    if (s.days == 1) ranking(slot, s, true);
    if (s.days > 1 && s.opened > 0)
      u.add(
          slot,
          u.sub("随手打开 " + s.casual + " 次 · 占 " + Math.round(s.casual * 100f / s.opened) + "%"),
          14);
  }

  void detail(Row r) {
    DateTimeFormatter f =
        DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    String msg = "「" + r.why + "」\n\n" + f.format(Instant.ofEpochMilli(r.at));
    if (r.kind != Journal.DECLINE)
      msg +=
          (r.legacy
                  ? "  开始\n旧版未保存离开时间，时间轴为估算"
                  : "  开始\n" + f.format(Instant.ofEpochMilli(r.finish())) + "  结束")
              + "\n\n计划 "
              + r.min
              + " 分钟\n实际 "
              + Data.duration(r.used(0, Long.MAX_VALUE))
              + (r.kind == Journal.EXTEND ? "\n本次为加时" : "")
              + (r.skipped ? "\n已跳过一次全局禁用" : "");
    new AlertDialog.Builder(m)
        .setTitle(r.name)
        .setMessage(msg)
        .setPositiveButton("知道了", null)
        .show();
  }

  void ranking(LinearLayout slot, Stats s, boolean apps) {
    Map<String, Long> map = apps ? s.apps : s.reasons;
    if (map.isEmpty()) return;
    Ui u = m.u;
    List<String> order = new ArrayList<>(map.keySet());
    order.sort((x, y) -> Long.compare(map.get(y), map.get(x)));
    u.add(slot, u.title(apps ? "应用排行" : "理由墙"), 23);
    LinearLayout group = u.add(slot, u.col(), 4);
    for (String key : order) {
      long n = map.get(key);
      LinearLayout line = u.add(group, u.row(), 8);
      u.pad(line, 0, 5);
      u.flex(line, u.text(apps ? s.labels.get(key) : "「" + key + "」", 15, u.ink, false), 0);
      line.addView(u.sub(apps ? Data.duration(n) : n + " 次"));
      u.tap(
          line,
          () -> {
            if (apps) app = key;
            else reason = key;
            shown = 24;
            m.go(0);
          });
      if (group.getChildCount() == 6 && order.size() > 6) {
        TextView more = u.add(group, u.tag("查看全部 " + order.size() + " 项"), 10);
        u.tap(
            more,
            () -> {
              String[] items = new String[order.size()];
              for (int i = 0; i < order.size(); i++) {
                String k = order.get(i);
                items[i] =
                    (apps ? s.labels.get(k) : k)
                        + "    "
                        + (apps ? Data.duration(map.get(k)) : map.get(k) + " 次");
              }
              new AlertDialog.Builder(m)
                  .setTitle(apps ? "应用排行" : "理由墙")
                  .setItems(
                      items,
                      (v, i) -> {
                        if (apps) app = order.get(i);
                        else reason = order.get(i);
                        m.go(0);
                      })
                  .show();
            });
        break;
      }
    }
  }

  static final class Chart extends View {
    final Stats s;
    final Ui u;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Chart(Ui u, Stats s) {
      super(u.c);
      this.u = u;
      this.s = s;
      setContentDescription(s.days == 30 ? "近 30 天使用热力图" : "按前台使用片段绘制的时间轴");
    }

    protected void onDraw(Canvas c) {
      float w = getWidth();
      p.setTextSize(u.dp(11));
      p.setTextAlign(Paint.Align.CENTER);
      if (s.days == 30) {
        long max = 1;
        for (long n : s.daily) max = Math.max(max, n);
        for (int i = 0; i < 30; i++) {
          float a = w / 6, x = (i % 6) * a, y = u.dp(28) * (i / 6);
          int k = (int) (212 * Math.sqrt(s.daily[i] / (double) max));
          p.setColor(u.dark ? 0xff2b3038 : 0xffeceef1);
          c.drawRoundRect(x + 2, y, x + a - 2, y + u.dp(24), 5, 5, p);
          p.setColor(u.ink);
          p.setAlpha(k);
          c.drawRoundRect(x + 2, y, x + a - 2, y + u.dp(24), 5, 5, p);
          p.setColor(k > 122 ? u.bg : u.ink);
          LocalDate day = s.start.plusDays(i);
          c.drawText(
              (day.getDayOfMonth() == 1 ? day.getMonthValue() + "/" : "") + day.getDayOfMonth(),
              x + a / 2,
              y + u.dp(16),
              p);
        }
        p.setColor(u.muted);
        c.drawText("点日期查看详情 · " + (u.dark ? "颜色越亮" : "颜色越深") + "，使用越久", w / 2, u.dp(157), p);
        return;
      }
      float left = s.days == 1 ? 0 : u.dp(44), span = w - left;
      for (int i = 0; i < s.days; i++) {
        float top = u.dp(9 + 26 * i), height = u.dp(s.days == 1 ? 29 : 18);
        p.setColor(u.dark ? 0xff30353b : 0xffe7e9ec);
        c.drawRect(left, top, w, top + height, p);
        p.setColor(u.ink);
        for (float[] mark : s.strips.get(i)) {
          float a = left + mark[0] * span, b = left + mark[1] * span;
          c.drawRect(
              Math.min(w - 1, a), top, Math.max(a + Math.max(1, u.dp(.8f)), b), top + height, p);
        }
        p.setColor(u.muted);
        if (s.days == 7)
          c.drawText(
              s.start.plusDays(i).format(DateTimeFormatter.ofPattern("M/d")),
              left / 2 - u.dp(4),
              top + u.dp(13),
              p);
        long now = System.currentTimeMillis();
        if (s.days == 1 && s.edge[i] <= now && now < s.edge[i + 1]) {
          float x = span * (now - s.edge[i]) / (s.edge[i + 1] - s.edge[i]);
          Path tri = new Path();
          tri.moveTo(x, top - 2);
          tri.lineTo(x - u.dp(4), 0);
          tri.lineTo(x + u.dp(4), 0);
          tri.close();
          p.setColor(u.brand);
          c.drawPath(tri, p);
        }
      }
      p.setColor(u.muted);
      for (int hour = 3; hour < 24; hour += 3)
        c.drawText("" + hour, left + hour * span / 24, getHeight() - u.dp(4), p);
    }
  }
}
