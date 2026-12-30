package app.timeguard.android;

import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

class Ui {
  final Context c;
  final Data d;
  final boolean dark;
  final int bg, card, ink, muted, mint, brand, hero, white = 0xffffffff;

  Ui(Context c, Data data) {
    this.c = c;
    d = data;
    int theme = d.n("theme", 0);
    dark = theme == 2 || (theme == 0 && (c.getResources().getConfiguration().uiMode & 48) == 32);
    bg = dark ? 0xff121316 : white;
    card = dark ? 0xff212329 : 0xfff3f5f8;
    ink = dark ? 0xfff0f2f6 : 0xff191c22;
    muted = dark ? 0xffb3b9c6 : 0xff656b76;
    brand = dark ? 0xffabc8ff : 0xff2456aa;
    mint = dark ? 0xff263758 : 0xffeaf1ff;
    hero = dark ? 0xff365ea7 : 0xff285ac0;
  }

  int dp(float v) {
    return Math.round(c.getResources().getDisplayMetrics().density * v);
  }

  GradientDrawable box(int color, int radius) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(radius));
    return g;
  }

  LinearLayout col() {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(LinearLayout.VERTICAL);
    return l;
  }

  LinearLayout row() {
    LinearLayout l = new LinearLayout(c);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  void pad(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  LinearLayout panel() {
    LinearLayout v = col();

    pad(v, 0, 4);
    return v;
  }

  <T extends View> T add(LinearLayout l, T v, int top) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.topMargin = dp(top);
    l.addView(v, p);
    return v;
  }

  <T extends View> T flex(LinearLayout l, T v, int gap) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
    p.leftMargin = dp(gap);
    l.addView(v, p);
    return v;
  }

  TextView text(String s, int size, int color, boolean bold) {
    TextView t = new TextView(c);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setIncludeFontPadding(false);
    t.setLineSpacing(dp(2), 1);
    if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return t;
  }

  TextView title(String s) {
    return text(s, 17, ink, true);
  }

  TextView sub(String s) {
    return text(s, 13, muted, false);
  }

  TextView tag(String s) {
    TextView t = text(s, 14, brand, true);

    return t;
  }

  void tap(View v, Runnable r) {
    v.setClickable(true);
    v.setFocusable(true);
    v.setOnClickListener(x -> r.run());
    v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x201961c9), null, box(white, 18)));
  }

  TextView btn(String s, boolean primary, Runnable r) {
    TextView t = text(s, 15, primary ? white : brand, true);
    t.setGravity(Gravity.CENTER);
    t.setBackground(box(primary ? hero : card, 12));
    pad(t, 8, 11);
    t.setMinHeight(dp(46));
    tap(t, r);
    return t;
  }

  EditText field(String hint, String value, boolean num) {
    EditText e = new EditText(c);
    e.setSingleLine(true);
    e.setTextSize(16);
    e.setTextColor(ink);
    e.setHintTextColor(muted);
    e.setBackground(box(card, 10));
    pad(e, 14, 12);
    e.setMinHeight(dp(46));
    e.setInputType(
        num
            ? InputType.TYPE_CLASS_NUMBER
            : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(num ? 5 : 90)});
    e.setHint(hint);
    e.setContentDescription(hint);
    e.setText(value);
    return e;
  }

  static int val(EditText e) {
    try {
      return Integer.parseInt(e.getText().toString().trim());
    } catch (Exception ex) {
      return -1;
    }
  }

  void watch(EditText e, Runnable action) {
    e.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int n, int a) {}

          public void onTextChanged(CharSequence s, int st, int before, int n) {}

          public void afterTextChanged(Editable s) {
            action.run();
          }
        });
  }

  ScrollView scroll(LinearLayout body) {
    ScrollView v = new ScrollView(c);
    v.setVerticalScrollBarEnabled(false);
    v.addView(body, new FrameLayout.LayoutParams(-1, -2));
    return v;
  }

  void icon(LinearLayout l, String pkg, int size) {
    ImageView v = new ImageView(c);
    try {
      v.setImageDrawable(c.getPackageManager().getApplicationIcon(pkg));
    } catch (Exception ignored) {
      v.setImageResource(R.mipmap.mark);
    }
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(size), dp(size));
    params.rightMargin = dp(12);
    l.addView(v, params);
  }

  LinearLayout line(String name, String note) {
    LinearLayout r = row(), t = flex(r, col(), 0);
    add(t, text(name, 16, ink, true), 0);
    if (!note.isEmpty()) add(t, sub(note), 5);
    return r;
  }

  void toggle(
      LinearLayout p,
      String name,
      String note,
      boolean enabled,
      java.util.function.Consumer<Boolean> cb) {
    LinearLayout l = add(p, line(name, note), 14);
    Switch sw = new Switch(c);
    sw.setChecked(enabled);
    sw.setThumbTintList(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
            new int[] {brand, muted}));
    sw.setTrackTintList(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
            new int[] {(brand & 0xffffff) | 0x55000000, 0x40808898}));
    sw.setContentDescription(name);
    l.addView(sw);
    sw.setOnCheckedChangeListener((v, b) -> cb.accept(b));
    tap(l, sw::toggle);
  }

  void divider(LinearLayout parent, int margin) {
    View v = new View(c);
    v.setBackgroundColor(dark ? 0xff30333a : 0xffe7e9ee);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.6f)));
    p.topMargin = dp(margin);
    parent.addView(v, p);
  }

  View navIcon(int n, boolean active) {
    return new View(c) {
      @Override
      protected void onDraw(Canvas canvas) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(active ? brand : muted);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(1.8f);
        p.setStyle(Paint.Style.STROKE);
        canvas.scale(getWidth() / 24f, getHeight() / 24f);
        if (n == 0) {
          canvas.drawCircle(12, 12, 9, p);
          canvas.drawLine(12, 6.8f, 12, 12, p);
          canvas.drawLine(12, 12, 15.5f, 14, p);
        } else if (n == 1) {
          for (int j : new int[] {3, 13})
            for (int k : new int[] {3, 13}) canvas.drawRoundRect(j, k, j + 7, k + 7, 1.6f, 1.6f, p);
        } else if (n == 2) {
          canvas.drawLine(4, 20, 4, 12, p);
          canvas.drawLine(11.5f, 20, 11.5f, 4, p);
          canvas.drawLine(19, 20, 19, 8, p);
        } else {
          for (int j : new int[] {6, 12, 18}) {
            float x = j == 12 ? 15 : 9;
            canvas.drawLine(3, j, x - 2, j, p);
            canvas.drawLine(x + 2, j, 21, j, p);
            canvas.drawCircle(x, j, 2, p);
          }
        }
      }
    };
  }
}
