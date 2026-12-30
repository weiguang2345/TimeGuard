package app.timeguard.android;

import static org.junit.Assert.*;

import android.os.*;
import android.view.*;
import android.widget.*;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(
    sdk = {26, 30, 35},
    application = App.class,
    qualifiers = "w390dp-h844dp-xxhdpi")
public class GuardTest {
  private Main main;
  private App app;
  private Engine e;
  private final String pkg = "org.example.focus";

  @Before
  public void setUp() {
    main = Robolectric.buildActivity(Main.class).setup().get();
    app = (App) main.getApplication();
    e = app.engine;
    app.data.set("apps", pkg, true);
    app.data.p.edit().putString("label:" + pkg, "示例应用").apply();
  }

  @Test
  public void pages() {
    main.selected = pkg;
    for (int theme : new int[] {1, 2}) {
      app.data.p.edit().putInt("theme", theme).apply();
      for (int p = 0; p < 6; p++) {
        main.go(p);
        main.root.measure(
            View.MeasureSpec.makeMeasureSpec(1170, 1073741824),
            View.MeasureSpec.makeMeasureSpec(2532, 1073741824));
        main.root.layout(0, 0, 1170, 2532);
        assertTrue(main.body.getChildCount() > 1);
      }
    }
  }

  private void attach() {
    Watcher w = Robolectric.buildService(Watcher.class).create().get();
    w.onServiceConnected();
    assertTrue(app.useA());
  }

  private void emit(String id) {
    e.event(id, SystemClock.uptimeMillis(), false);
  }

  @Test
  public void duplicatesAndSwitch() {
    attach();
    emit(pkg);
    assertNotNull(e.error, e.gate);
    Gate first = e.gate;
    emit("com.android.systemui");
    emit(pkg);
    assertSame(first, e.gate);
    emit("example.launcher");
    emit(pkg);
    org.robolectric.shadows.ShadowLooper.getShadowMainLooper().idleFor(Duration.ofMillis(160));
    assertSame(first, e.gate);
    emit("example.launcher");
    org.robolectric.shadows.ShadowLooper.getShadowMainLooper().idleFor(Duration.ofMillis(160));
    assertNull(e.gate);
  }

  @Test
  public void grantAndExpire() {
    attach();
    emit(pkg);
    Gate g = e.gate;
    assertNotNull(e.error, g);
    assertFalse(g.valid());
    g.purpose.setText("学习");
    g.mins.setText("1");
    g.answer.setText("" + g.q.answer);
    assertTrue(g.valid());
    g.go.performClick();
    assertNull(e.gate);
    assertNotNull(e.run);
    assertEquals(1, app.data.count(Data.day(), pkg));
    org.robolectric.shadows.ShadowLooper.getShadowMainLooper().idleFor(Duration.ofSeconds(61));
    assertNotNull(e.gate);
    assertTrue(e.gate.ext);
    assertEquals(60000L, app.data.used(Data.day(), pkg));
  }

  @Test
  public void whitelistAndCaps() {
    attach();
    app.data.set("white", pkg, true);
    emit(pkg);
    assertNull(e.gate);
    emit("launcher");
    app.data.set("white", pkg, false);
    app.data.p.edit().putInt("times:" + pkg, 1).apply();
    app.data.enter(pkg);
    emit(pkg);
    assertNotNull(e.gate);
    assertFalse(e.gate.block.isEmpty());
  }

  @Test
  public void coolDownAndReentry() {
    app.data.p.edit().putInt("unlock:" + pkg, 2).putInt("cool:" + pkg, 3).apply();
    attach();
    emit(pkg);
    Gate first = e.gate;
    first.purpose.setText("学习");
    first.mins.setText("5");
    assertFalse(first.valid());
    advance(3100);
    assertTrue(first.valid());
    first.go.performClick();
    advance(1200);
    emit("launcher");
    advance(25000);
    emit(pkg);
    assertNull(e.gate);
    assertNotNull(e.run);
    emit("launcher");
    advance(31000);
    emit(pkg);
    assertNotNull(e.gate);
    assertTrue(app.data.used(Data.day(), pkg) < 5000);
  }

  @Test
  public void disableAndReenable() {
    attach();
    emit(pkg);
    assertNotNull(e.gate);
    app.data.flag("enabled", false);
    app.update();
    assertNull(e.gate);
    emit(pkg);
    assertNull(e.gate);
    app.data.flag("enabled", true);
    app.update();
    emit(pkg);
    assertNotNull(e.gate);
    app.bridge.lost("disconnected");
    assertNotNull(e.gate);
  }

  @Test
  public void capDuringSession() {
    app.data.p.edit().putInt("global", 1).putInt("unlock:" + pkg, 0).apply();
    attach();
    emit(pkg);
    Gate first = e.gate;
    first.purpose.setText("办事");
    first.mins.setText("10");
    first.go.performClick();
    advance(61000);
    assertEquals(60000L, app.data.used(Data.day(), "*"));
    assertNotNull(e.gate);
    assertFalse(e.gate.block.isEmpty());
    assertNull(e.run);
  }

  private void advance(long ms) {
    org.robolectric.shadows.ShadowLooper.getShadowMainLooper().idleFor(Duration.ofMillis(ms));
  }

  @Test
  public void imeAndPhysicalEnter() {
    app.data.p.edit().putString("math", "3,2,30,15,2").apply();
    attach();
    emit(pkg);
    Gate g = e.gate;
    g.purpose.setText("取资料");
    g.mins.setText("7");
    g.answer.setText("0");
    g.answer.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    assertSame(g, e.gate);
    assertEquals(0, g.done);
    g.answer.setText("" + g.q.answer);
    g.answer.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    assertSame(g, e.gate);
    assertEquals(1, g.done);
    g.answer.setText("" + g.q.answer);
    g.answer.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
    g.answer.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
    assertNull(e.gate);
    assertEquals(1, app.data.count(Data.day(), pkg));
  }

  @Test
  public void finalImeSubmitsOnce() {
    attach();
    emit(pkg);
    Gate g = e.gate;
    g.purpose.setText("回消息");
    g.mins.setText("3");
    g.answer.setText("" + g.q.answer);
    g.answer.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    g.submit();
    assertNull(e.gate);
    assertEquals(1, app.data.history().length());
  }

  private TextView text(View v, String key) {
    if (v instanceof TextView && ((TextView) v).getText().toString().equals(key))
      return (TextView) v;
    if (v instanceof ViewGroup) {
      ViewGroup parent = (ViewGroup) v;
      for (int i = 0; i < parent.getChildCount(); i++) {
        TextView found = text(parent.getChildAt(i), key);
        if (found != null) return found;
      }
    }
    return null;
  }

  private boolean visible(View v) {
    while (v != null) {
      if (v.getVisibility() != View.VISIBLE) return false;
      v = v.getParent() instanceof View ? (View) v.getParent() : null;
    }
    return true;
  }

  @Test
  public void inactiveCooldownNeverBlocksSave() {
    main.selected = pkg;
    main.go(5);
    TextView label = text(main.body, "冷静期（秒）");
    assertNotNull(label);
    assertFalse(visible(label));
    text(main.body, "冷静期").performClick();
    assertTrue(visible(label));
    ((EditText) ((ViewGroup) label.getParent()).getChildAt(1)).setText("");
    text(main.body, "直接确认").performClick();
    assertFalse(visible(label));
    text(main.body, "保存并管理").performClick();
    assertEquals(0, app.data.n("unlock:" + pkg, -1));
    assertEquals(1, main.page);
  }

  @Test
  public void preferencesRoundTrip() throws Exception {
    Data d = app.data;
    d.p
        .edit()
        .putString("tags", "读书\n出行")
        .putString("tags:" + pkg, "阅读\n学习")
        .putString("quick", "2,7,15")
        .putInt("limit:" + pkg, 45)
        .putString("math", "3,1,35,5,4")
        .putString("history", "[{\"private\":true}]")
        .putBoolean("enabled", false)
        .apply();
    String json = Options.dump(d).toString();
    assertFalse(json.contains("history"));
    assertFalse(json.contains("private"));
    assertFalse(json.contains("enabled"));
    d.p.edit().clear().apply();
    Options.parse(json, java.util.Collections.singletonMap(pkg, "读书")).apply(d);
    assertEquals("阅读\n学习", Options.get(d, "tags", pkg));
    assertEquals("读书\n出行", Options.get(d, "tags", "other"));
    assertEquals("2,7,15", Options.get(d, "quick", pkg));
    assertEquals(45, d.n("limit:" + pkg, 0));
    assertTrue(d.managed(pkg));
    assertTrue(app.active());
    try {
      Options.parse(json.replace("45", "9000"), java.util.Collections.singletonMap(pkg, "读书"));
      fail("invalid limit");
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(45, d.n("limit:" + pkg, 0));
    try {
      Options.parse(json, java.util.Collections.emptyMap());
      fail("missing packages");
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void batchAndInlineLabels() {
    java.util.Map<String, String> ids = new java.util.HashMap<>();
    ids.put(pkg, "测试");
    ids.put("org.example.other", "其他");
    java.util.Map<String, Object> r = new java.util.HashMap<>();
    r.put("limit", 50);
    r.put("tags", "学习\n回家");
    r.put("quick", "4,8,12");
    main.saveRules(ids, r);
    assertEquals(50, app.data.n("limit:org.example.other", 0));
    assertTrue(app.data.managed(pkg));
    attach();
    emit(pkg);
    Gate g = e.gate;
    assertNotNull(text(g.root, "4 分钟"));
    g.purpose.setText("专注");
    text(g.root, "＋").performClick();
    assertEquals("学习\n回家\n专注", Options.get(app.data, "tags", pkg));
    assertEquals("学习\n回家", Options.get(app.data, "tags", "org.example.other"));
    text(g.root, "学习").performClick();
    assertEquals("学习", g.purpose.getText().toString());
  }

  @Test
  public void statisticsAndQuickPause() {
    e.sample(10);
    e.sample(20);
    e.sample(120);
    assertEquals(3, e.samples);
    assertEquals(150, e.totalDraw);
    assertEquals(120, e.maxDraw);
    e.clearStats();
    assertEquals(0, e.samples);
    assertEquals(0, e.maxDraw);
    attach();
    app.data.flag("keep", true);
    Keep service = Robolectric.buildService(Keep.class).create().get();
    service.onStartCommand(new android.content.Intent("pause"), 0, 1);
    assertFalse(app.active());
    emit(pkg);
    assertNull(e.gate);
    service.onStartCommand(new android.content.Intent("resume"), 0, 2);
    assertTrue(app.active());
    emit(pkg);
    assertNotNull(e.gate);
  }

  @Test
  public void operationsAndRanges() {
    java.util.Random r = new java.util.Random(1);
    for (String s :
        new String[] {
          "0,1,20,3,1", "1,2,100,15,1", "2,11,199,15,2", "3,2,17,8,10", "3,2,300,4,10"
        }) {
      int[] m = Options.math(s);
      for (int i = 0; i < 250; i++) {
        Policy.Question q = Options.question(m, r);
        String[] f = q.label.split(" ");
        int x = Integer.parseInt(f[0]), y = Integer.parseInt(f[2]);
        assertTrue(x >= m[1] && x <= m[2]);
        assertTrue(y >= m[1] && y <= m[2]);
        assertTrue(q.answer > 0);
        if (f[1].equals("÷")) assertEquals(x, y * q.answer);
        if (m[3] == 4) assertEquals(x * y, q.answer);
      }
    }
    assertEquals("5,9,15", Options.quick("5，9 15,9"));
    try {
      Options.math("3,8,10,8,1");
      fail();
    } catch (IllegalArgumentException ok) {
    }
  }

  @Test
  public void editorRetainsDraftWhenResumed() {
    main.selected = pkg;
    main.go(5);
    TextView label = text(main.body, "时长上限（分钟）");
    EditText field = (EditText) ((ViewGroup) label.getParent()).getChildAt(1);
    field.setText("42");
    main.onPause();
    main.onResume();
    text(main.body, "保存并管理").performClick();
    assertEquals(42, app.data.n("limit:" + pkg, -1));
  }

  @Test
  public void cooldownAfterDirectModeHasRealDeadline() {
    main.selected = pkg;
    main.go(5);
    text(main.body, "直接确认").performClick();
    assertNull(text(main.body, "口算难度与题量"));
    text(main.body, "冷静期").performClick();
    TextView label = text(main.body, "冷静期（秒）");
    ((EditText) ((ViewGroup) label.getParent()).getChildAt(1)).setText("3");
    text(main.body, "保存并管理").performClick();
    attach();
    emit(pkg);
    Gate g = e.gate;
    g.purpose.setText("查路线");
    g.mins.setText("7");
    advance(2500);
    g.submit();
    assertSame(g, e.gate);
    advance(600);
    g.submit();
    assertNull(e.gate);
  }

  @Test
  public void switchBetweenTwoTargetsDropsStaleSubmit() {
    String second = "org.example.reader";
    app.data.set("apps", second, true);
    attach();
    emit(pkg);
    Gate first = e.gate;
    first.purpose.setText("查路线");
    first.mins.setText("3");
    first.answer.setText("" + first.q.answer);
    emit(second);
    Gate next = e.gate;
    assertNotNull(next);
    assertNotSame(first, next);
    first.submit();
    assertSame(next, e.gate);
    assertEquals(0, app.data.history().length());
    assertEquals(second, next.id);
  }
}
