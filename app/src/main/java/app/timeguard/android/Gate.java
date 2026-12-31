package app.timeguard.android;

import android.content.*;
import android.graphics.PixelFormat;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;

final class Gate extends Ui {
  final Engine engine;
  final String id, block;
  final boolean ext;
  final WindowManager wm;
  final LinearLayout root;
  final ScrollView sc;
  final int mode;

  final Random random = new Random();
  EditText purpose, mins, answer;
  LinearLayout step2, step3;
  TextView go, message;
  Policy.Question q;
  int[] math;
  int done;
  TextView prompt;
  long until;
  boolean attached;
  TextView home;
  ScrollView warning;
  boolean closing;
  long request;
  Runnable backRegistration;
  final Runnable closeTimeout = this::timedOut;
  TextView repeat, summary, counts, headline;
  private long displayedAt;
  private boolean interacted;

  static String ago(long now, long at) {
    if (at <= 0 || at > now) return "";
    long delta = (now - at) / 1000;
    if (delta < 60) return "刚刚";
    if (delta < 3600) return (delta / 60) + " 分钟前";
    if (delta < 86400) return (delta / 3600) + " 小时前";
    return (delta / 86400) + " 天前";
  }

  Journal.Today today;
  int loadSerial;
  final ReflectionPrompt.Motif motif;
  final String question;

  void loadToday() {
    final int serial = ++loadSerial;
    d.log.today(
        id,
        values -> {
          if (!attached || engine.gate != this || serial != loadSerial) return;
          today = values;
          if (values == null) {
            summary.setText("今日统计暂不可用");
            repeat.setText("");
            return;
          }
          java.time.LocalDate day = DeviceUsage.date(values.from);
          boolean enabled = engine.a.device.enabled();
          showUsage(values, null, !enabled);
          if (!enabled) return;
          engine.a.device.query(
              day,
              1,
              true,
              report -> {
                if (!attached || engine.gate != this || serial != loadSerial) return;
                showUsage(values, report, true);
              });
        });
  }

  void showUsage(Journal.Today local, DeviceUsage.Report report, boolean complete) {
    DeviceUsage.Metric m = report == null ? null : report.get(DeviceUsage.date(local.from), id);
    boolean system = m != null && (m.used > 0 || local.used == 0);
    long used = system ? m.used : local.used;
    boolean measured = m != null && m.hasEvents;
    int visits = measured ? m.visits : local.visits;
    long last = report == null ? 0 : report.previous(id);
    last = Math.max(last, local.lastExit);
    long now = System.currentTimeMillis();
    String age = ago(now, last);
    summary.setText("今日 " + Data.duration(used).replace(" ", "") + " · " + (system ? "系统" : "本地"));
    counts.setText("打开 " + (measured ? "" : "约 ") + visits + " 次   解锁 " + local.opens + " 次");
    lastUse.setText(age.isEmpty() ? "" : "上次使用 · " + age);
    lastUse.setVisibility(age.isEmpty() ? View.GONE : View.VISIBLE);
    updateCount();
    if (complete
        && loadSerial == 1
        && !interacted
        && purpose != null
        && purpose.length() == 0
        && !ext
        && block.isEmpty()
        && !closing
        && !showingRisk()
        && SystemClock.uptimeMillis() - displayedAt < 600) {
      String next =
          engine.deck.mixed(
              question,
              used,
              visits,
              age.isEmpty() ? -1 : now - last,
              local.extensions,
              local.reasons.getOrDefault(local.top, 0),
              java.time.LocalTime.now().getHour());
      if (!question.equals(next)) headline.setText(next);
    }
  }

  TextView lastUse;

  void updateCount() {
    if (today == null) return;
    String selected = purpose == null || ext ? "" : purpose.getText().toString().trim();
    if (!selected.isEmpty()) {
      repeat.setText("今天用这个理由打开 " + today.reasons.getOrDefault(selected, 0) + " 次");
    } else if (!today.top.isEmpty()) {
      String label = today.top;
      if (label.codePointCount(0, label.length()) > 12)
        label = label.substring(0, label.offsetByCodePoints(0, 12)) + "…";
      repeat.setText("最常用「" + label + "」  " + today.reasons.get(today.top) + " 次");
    } else {
      repeat.setText(today.opens == 0 ? "今天还没有解锁记录" : "今天还没有记录用途");
    }
  }

  void overview(LinearLayout body) {
    int accent = dark ? motif.nightInk : motif.ink;
    LinearLayout band = add(body, row(), 14);
    band.setBackground(box(dark ? motif.nightBg : motif.bg, 16));
    pad(band, 14, 12);
    LinearLayout lines = flex(band, col(), 0);
    summary = add(lines, text("今日使用  ·  读取中", 16, ink, true), 0);
    counts = add(lines, text("", 14, ink, false), 5);
    repeat = add(lines, text("", 13, accent, false), 5);
    repeat.setSingleLine();
    repeat.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
    lp.leftMargin = dp(6);
    band.addView(new ReflectionPrompt(c, motif, accent), lp);
  }

  Gate(Engine e, String id, String reason, boolean ext) {
    super(e.a.useA() ? e.a.watcher : e.a, e.d);
    engine = e;
    this.id = id;
    block = reason;
    this.ext = ext;
    wm = c.getSystemService(WindowManager.class);
    mode = d.n("unlock", 1);
    motif = e.deck.motif();
    question = block.isEmpty() ? e.deck.question(ext) : "先休息一下";
    root =
        new LinearLayout(c) {
          @Override
          public boolean dispatchTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) interacted = true;
            return super.dispatchTouchEvent(ev);
          }

          @Override
          public boolean dispatchKeyEvent(KeyEvent ev) {
            interacted = true;
            if (ev.getKeyCode() != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(ev);
            if (ev.getAction() == KeyEvent.ACTION_UP && !ev.isCanceled()) back();
            return true;
          }
        };
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(bg);
    root.setFitsSystemWindows(true);
    LinearLayout body = col();
    pad(body, 20, 25);
    sc = scroll(body);
    root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout top = add(body, row(), 0);
    // The system may load a large drawable from another APK. Draw the guard first.
    ImageView icon = new ImageView(c);
    LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(40), dp(40));
    iconLp.rightMargin = dp(12);
    top.addView(icon, iconLp);
    icon.setImageResource(R.mipmap.mark);
    e.a.loadIcon(id, icon);
    LinearLayout info = flex(top, col(), 0);
    add(info, tag(ext ? "TimeGuard  ·  时间到了" : "TimeGuard"), 0);
    TextView appName = add(info, title(d.label(id)), 3);
    appName.setSingleLine();
    appName.setEllipsize(TextUtils.TruncateAt.END);
    lastUse = sub("");
    lastUse.setMaxWidth(dp(130));
    top.addView(lastUse, new LinearLayout.LayoutParams(-2, -2));
    lastUse.setVisibility(View.GONE);
    headline = add(body, text(question, 21, ink, true), 17);
    overview(body);
    if (!block.isEmpty()) {
      add(body, sub(block), 10);
      add(body, btn("本次跳过", false, () -> e.skip(this)), 24);
    } else if (ext && e.expired != null) {
      add(body, title("「" + e.expired.original + "」"), 14);
      add(
          body,
          sub("本段计划 " + e.expired.minutes + " 分钟    实际 " + Data.duration(e.expired.total)),
          9);
    }
    if (block.isEmpty()) build(body);
    home =
        btn(
            ext ? "结束使用" : "我不用了",
            false,
            () -> {
              if (e.gate != this || closing) return;
              if (showingRisk()) resetAction();
              else e.finishByChoice(this, false);
            });
    LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
    hp.setMargins(dp(20), dp(6), dp(20), dp(16));
    root.addView(home, hp);
    root.setFocusableInTouchMode(true);
  }

  void build(LinearLayout body) {
    LinearLayout first = add(body, panel(), 20);
    add(first, tag(ext ? "加时理由" : "使用目的"), 0);
    purpose = field("输入或选择用途", "", false);
    String key = ext ? "more" : "tags";
    List<String> tags = Options.tags(Options.get(d, key, id));
    LinearLayout chips = strip(first);
    Runnable display =
        () -> {
          chips.removeAllViews();
          for (String s : tags)
            chip(
                chips,
                s,
                () -> {
                  purpose.setText(s);
                  purpose.setSelection(s.length());
                });
          chips.setVisibility(tags.isEmpty() ? View.GONE : View.VISIBLE);
        };
    display.run();
    LinearLayout input = add(first, row(), 9);
    flex(input, purpose, 0);
    TextView plus =
        btn(
            "＋",
            false,
            () -> {
              String value = purpose.getText().toString().trim();
              if (value.isEmpty()
                  || value.contains("\n")
                  || value.contains("\r")
                  || value.length() > 24
                  || tags.size() >= 24
                  || tags.contains(value)) {
                engine.a.toast("请输入不重复的标签，最多 24 字、24 项");
                return;
              }
              tags.add(value);
              String target = key;
              d.p.edit().putString(target, String.join("\n", tags)).apply();
              display.run();
              engine.a.toast("已添加到全局标签");
              chips.post(
                  () -> ((HorizontalScrollView) chips.getParent()).fullScroll(View.FOCUS_RIGHT));
            });
    plus.setContentDescription("保存为常用标签");
    LinearLayout.LayoutParams plusParams = new LinearLayout.LayoutParams(dp(46), -2);
    plusParams.leftMargin = dp(8);
    input.addView(plus, plusParams);
    step2 = add(body, panel(), 12);
    add(step2, tag("使用时长"), 0);
    LinearLayout times = strip(step2);
    mins = field("自定义时长（分钟）", "", true);
    for (String n : Options.get(d, "quick", id).split(","))
      chip(
          times,
          n + " 分钟",
          () -> {
            mins.setText(n);
            if (mode == 1) focusAnswer();
          });
    add(step2, mins, 9);
    step3 = add(body, panel(), 15);
    if (mode == 1) math = Options.displayedMath(Options.get(d, "math", id));
    answer = field("填写答案", "", true);
    if (mode == 1) {
      prompt = add(step3, title(""), 0);
      nextQuestion();
      add(step3, answer, 10);
      answer.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
      answer.setOnEditorActionListener(
          (v, action, ev) -> {
            if (ev != null) {
              int k = ev.getKeyCode();
              if (k != KeyEvent.KEYCODE_ENTER && k != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
              if (ev.getAction() != KeyEvent.ACTION_DOWN || ev.getRepeatCount() != 0) return true;
            } else if (action != EditorInfo.IME_ACTION_DONE
                && action != EditorInfo.IME_ACTION_GO
                && action != EditorInfo.IME_NULL
                && action != EditorInfo.IME_ACTION_NEXT
                && action != EditorInfo.IME_ACTION_SEND) return false;
            submit();
            return true;
          });
    } else if (mode == 2) add(step3, tag("冷静期"), 0);
    message = add(step3, sub(""), 6);
    mins.setImeOptions(mode == 1 ? EditorInfo.IME_ACTION_NEXT : EditorInfo.IME_ACTION_DONE);
    mins.setOnEditorActionListener(
        (v, action, ev) -> {
          if (ev != null && ev.getAction() != KeyEvent.ACTION_DOWN) return true;
          if (mode == 1 && step3.getVisibility() == 0) {
            focusAnswer();
            return true;
          }
          if (mode == 0 && valid()) {
            submit();
            return true;
          }
          return false;
        });
    go = add(body, btn("", true, this::submit), 14);
    watch(
        purpose,
        () -> {
          updateCount();
          refresh();
        });
    watch(mins, this::refresh);
    watch(answer, this::refresh);
    refresh();
  }

  LinearLayout strip(LinearLayout p) {
    HorizontalScrollView hsv = add(p, new HorizontalScrollView(c), 10);
    hsv.setHorizontalScrollBarEnabled(false);
    hsv.setHorizontalFadingEdgeEnabled(true);
    hsv.setFadingEdgeLength(dp(14));
    LinearLayout line = row();
    hsv.addView(line, new FrameLayout.LayoutParams(-2, -2));
    return line;
  }

  void chip(LinearLayout line, String s, Runnable action) {
    TextView t = btn(s, false, action);
    pad(t, 15, 9);
    t.setMinHeight(dp(42));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.leftMargin = dp(line.getChildCount() == 0 ? 0 : 8);
    line.addView(t, lp);
  }

  void focusAnswer() {
    answer.post(
        () -> {
          if (!attached || engine.gate != this || step3.getVisibility() != 0) return;
          answer.requestFocus();
          c.getSystemService(InputMethodManager.class)
              .showSoftInput(answer, InputMethodManager.SHOW_IMPLICIT);
        });
  }

  void nextQuestion() {
    q = Options.question(math, random);
    prompt.setText(
        (math[4] > 1 ? (done + 1) + " / " + math[4] + "     " : "") + q.label + "  =  ?");
  }

  void submit() {
    if (engine.gate != this || closing || showingRisk()) return;
    if (!valid()) {
      if (mode == 1) {
        message.setText("答案不正确，请重试");
        answer.selectAll();
      }
      return;
    }
    if (mode == 1 && done + 1 < math[4]) {
      done++;
      nextQuestion();
      answer.setText("");
      focusAnswer();
      return;
    }
    engine.allow(this, purpose.getText().toString().trim(), val(mins), ext);
  }

  boolean valid() {
    return !purpose.getText().toString().trim().isEmpty()
        && val(mins) >= 1
        && val(mins) <= 1440
        && (mode == 0
            || mode == 1 && val(answer) == q.answer
            || mode == 2 && until > 0 && SystemClock.elapsedRealtime() >= until);
  }

  final Runnable clock = this::refresh;

  void refresh() {
    boolean one = !purpose.getText().toString().trim().isEmpty(),
        two = one && val(mins) >= 1 && val(mins) <= 1440;
    boolean reveal =
        one && step2.getVisibility() != View.VISIBLE || two && go.getVisibility() != View.VISIBLE;
    step2.setVisibility(one ? 0 : 8);
    step3.setVisibility(two && mode != 0 ? 0 : 8);
    go.setVisibility(two ? 0 : 8);
    engine.h.removeCallbacks(clock);
    if (!two) until = 0;
    if (mode == 2 && two) {
      long now = SystemClock.elapsedRealtime();
      if (until == 0) until = now + 1000L * d.n("cool", 10);
      long sec = (until - now + 999) / 1000;
      message.setText(sec > 0 ? "深呼吸，等待 " + sec + " 秒" : "可以继续了");
      if (sec > 0) engine.h.postDelayed(clock, Math.min(1000, until - now));
    }
    if (mode == 1) {
      String s = answer.getText().toString();
      message.setText(
          val(answer) == q.answer ? "按回车继续" : ("" + q.answer).startsWith(s) ? "" : "再算一次");
    }
    go.setText(mode == 1 && done + 1 < math[4] ? "下一题" : ext ? "申请加时" : "开始计时");
    go.setEnabled(valid());
    go.setAlpha(valid() ? 1f : .48f);
    if (reveal) sc.post(() -> sc.smoothScrollTo(0, sc.getChildAt(0).getHeight()));
  }

  String idleLabel() {
    return ext ? "结束使用" : "我不用了";
  }

  boolean showingRisk() {
    return warning != null && warning.getVisibility() == View.VISIBLE;
  }

  void warn() {
    if (closing || showingRisk()) return;
    try {
      c.getSystemService(InputMethodManager.class)
          .hideSoftInputFromWindow(root.getWindowToken(), 0);
    } catch (RuntimeException ignored) {
    }
    if (warning == null) {
      LinearLayout box = col();
      pad(box, 24, 32);
      add(box, tag("TimeGuard  ·  首次使用"), 4);
      add(box, text("启用一键停止？", 24, ink, true), 20);
      add(box, title(d.label(id)), 20);
      add(box, text("这会停止此应用的全部窗口和后台服务。未保存内容可能丢失，播放、下载和消息提醒也可能中断。", 16, ink, false), 14);
      add(box, sub("启用后，所有受管应用的「我不用了」和「结束使用」都会直接尝试停止对应应用。返回手势只回桌面。你可在设置中关闭此功能。"), 14);
      add(
          box,
          btn(
              "启用并停止当前应用",
              true,
              () -> {
                if (showingRisk() && !closing) engine.finishByChoice(this, true);
              }),
          26);
      add(
          box,
          btn(
              "仅返回桌面",
              false,
              () -> {
                if (engine.stoppable(this)) engine.home();
              }),
          10);
      warning = scroll(box);
      root.addView(warning, 1, new LinearLayout.LayoutParams(-1, 0, 1));
    }
    sc.setVisibility(View.GONE);
    warning.setVisibility(View.VISIBLE);
    home.setText("取消");
  }

  void resetAction() {
    engine.h.removeCallbacks(closeTimeout);
    request = 0;
    closing = false;
    if (warning != null) warning.setVisibility(View.GONE);
    sc.setVisibility(View.VISIBLE);
    home.setEnabled(true);
    home.setText(idleLabel());
  }

  void waiting(long seq) {
    resetAction();
    request = seq;
    closing = true;
    home.setEnabled(false);
    home.setText("正在停止…");
    engine.h.postDelayed(closeTimeout, 2000);
  }

  private void timedOut() {
    if (engine.gate == this && closing) engine.stopResult(request, id, StopPolicy.UNCONFIRMED);
  }

  void back() {
    if (engine.gate == this && !closing) engine.backToHome();
  }

  void show() {
    int type =
        engine.a.useA()
            ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            : WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
    WindowManager.LayoutParams lp =
        new WindowManager.LayoutParams(
            -1,
            -1,
            type,
            WindowManager.LayoutParams.FLAG_SECURE
                | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.OPAQUE);
    lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
    lp.setTitle("TimeGuard · 使用确认");
    wm.addView(root, lp);
    attached = true;
    displayedAt = SystemClock.uptimeMillis();
    loadToday();
    if (Build.VERSION.SDK_INT >= 33) backRegistration = BackApi.install(root, this::back);
  }

  private static final class BackApi {
    static Runnable install(View root, Runnable callback) {
      try {
        android.window.OnBackInvokedDispatcher dispatcher = root.findOnBackInvokedDispatcher();
        if (dispatcher != null) {
          android.window.OnBackInvokedCallback back = callback::run;
          dispatcher.registerOnBackInvokedCallback(
              android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, back);
          return () -> dispatcher.unregisterOnBackInvokedCallback(back);
        }
      } catch (RuntimeException ignored) {
      }
      return null;
    }
  }

  void remove() {
    if (backRegistration != null)
      try {
        backRegistration.run();
      } catch (RuntimeException ignored) {
      }
    backRegistration = null;
    engine.h.removeCallbacks(closeTimeout);
    engine.h.removeCallbacks(clock);
    if (attached)
      try {
        c.getSystemService(InputMethodManager.class)
            .hideSoftInputFromWindow(root.getWindowToken(), 0);
      } catch (RuntimeException ignored) {
      } finally {
        try {
          wm.removeViewImmediate(root);
        } catch (RuntimeException ignored) {
        }
        attached = false;
      }
  }
}
