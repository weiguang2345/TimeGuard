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
  TextView home, tasks;
  ScrollView warning;
  boolean closing;
  long request;
  Runnable backRegistration;
  final Runnable closeTimeout = this::timedOut;
  TextView repeat;
  Map<String, Integer> counts = Collections.emptyMap();

  void updateCount() {
    if (repeat == null) return;
    int n = counts.getOrDefault(purpose.getText().toString().trim(), 0);
    repeat.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
    if (n > 0) repeat.setText("今天已用这个理由打开 " + n + " 次");
  }

  Gate(Engine e, String id, String reason, boolean ext) {
    super(e.a.useA() ? e.a.watcher : e.a, e.d);
    engine = e;
    this.id = id;
    block = reason;
    this.ext = ext;
    wm = c.getSystemService(WindowManager.class);
    mode = d.n("unlock", 1);
    root =
        new LinearLayout(c) {
          @Override
          public boolean dispatchKeyEvent(KeyEvent ev) {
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
    add(info, tag("TimeGuard"), 0);
    add(info, title(d.label(id)), 3);
    add(body, text(!block.isEmpty() ? "先休息一下" : ext ? "时间到了" : "这次想做什么？", 24, ink, true), 26);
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
    tasks = btn("多任务", false, () -> e.recents(this));
    tasks.setVisibility(engine.a.useA() ? View.VISIBLE : View.GONE);
    tasks.setTextSize(13);
    tasks.setContentDescription("打开系统多任务界面管理小窗");
    top.addView(tasks, new LinearLayout.LayoutParams(-2, -2));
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
    if (!ext) {
      repeat = add(first, sub(""), 8);
      repeat.setVisibility(View.GONE);
      d.log.repeat(
          id,
          values -> {
            if (engine.gate == this) {
              counts = values;
              updateCount();
            }
          });
    }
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
    math = Options.math(Options.get(d, "math", id));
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
    watch(purpose, this::refresh);
    watch(mins, this::refresh);
    watch(answer, this::refresh);
    refresh();
  }

  LinearLayout strip(LinearLayout p) {
    HorizontalScrollView hsv = add(p, new HorizontalScrollView(c), 10);
    hsv.setHorizontalScrollBarEnabled(false);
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
    updateCount();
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
