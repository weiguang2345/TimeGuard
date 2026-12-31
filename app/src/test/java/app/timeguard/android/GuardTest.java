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

    for (int theme : new int[] {1, 2}) {
      app.data.p.edit().putInt("theme", theme).apply();
      for (int p : new int[] {0, 1, 2, 4}) {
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
    assertEquals(1, rows().size());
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
    assertEquals(1, rows().size());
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
    assertEquals(0, rows().size());
    assertEquals(second, next.id);
  }

  java.util.List<Journal.Row> rows() {
    try {
      return app.data
          .log
          .worker
          .submit(() -> app.data.log.read(0, Long.MAX_VALUE))
          .get(10, java.util.concurrent.TimeUnit.SECONDS);
    } catch (Exception ex) {
      throw new AssertionError(ex);
    }
  }

  @After
  public void teardown() {
    e.reset();
    rows();
    app.device.worker.shutdownNow();
    app.data.log.worker.shutdown();
    app.data.log.close();
  }

  void begin(int min) {
    app.data.p.edit().putInt("unlock", 0).apply();
    attach();
    emit(pkg);
    enter(min);
  }

  void enter(int min) {
    Gate g = e.gate;
    assertNotNull(g);
    g.purpose.setText("查路线");
    g.mins.setText("" + min);
    g.submit();
    assertNull(e.gate);
  }

  @Test
  public void exactDeadlineAcrossAbsence() {
    begin(5);
    advance(120000);
    emit("launcher");
    advance(20000);
    emit(pkg);
    assertNull(e.gate);
    assertEquals(160000, e.run.remaining(SystemClock.elapsedRealtime()));
    assertEquals(120000, e.run.total);
    advance(159999);
    assertNull(e.gate);
    advance(1);
    assertTrue(e.gate.ext);
    assertNull(e.run);
    assertEquals(280000, rows().get(0).used(0, Long.MAX_VALUE));
    assertEquals(2, rows().get(0).spans.length);
  }

  @Test
  public void thirtySecondsAwayDoesNotCancelGrant() {
    begin(5);
    advance(12000);
    emit("launcher");
    advance(18000);
    emit("browser");
    advance(12000);
    emit(pkg);
    assertNull(e.gate);
    assertEquals(258000, e.run.remaining(SystemClock.elapsedRealtime()));
    assertEquals(12000, rows().get(0).used(0, Long.MAX_VALUE));
  }

  @Test
  public void expiresOffscreenWithoutOverlay() {
    begin(1);
    advance(52000);
    emit("browser");
    advance(10000);
    assertNull(e.gate);
    emit(pkg);
    assertNotNull(e.gate);
    assertFalse(e.gate.ext);
    assertEquals(52000, rows().get(0).used(0, Long.MAX_VALUE));
  }

  @Test
  public void systemDialogsDoNotRestartTimer() {
    begin(1);
    advance(10000);
    emit("com.android.systemui");
    emit(pkg);
    advance(49999);
    assertNull(e.gate);
    advance(1);
    assertTrue(e.gate.ext);
  }

  @Test
  public void zeroGraceAndStaleRules() {
    app.data
        .p
        .edit()
        .putInt("grace", 0)
        .putInt("global", 1)
        .putInt("times:" + pkg, 1)
        .putBoolean("pause:" + pkg, true)
        .putInt("unlock:" + pkg, 2)
        .apply();
    begin(5);
    advance(75000);
    assertNull(e.gate);
    emit("launcher");
    emit(pkg);
    assertNull(e.gate);
    assertEquals(225000, e.run.remaining(SystemClock.elapsedRealtime()));
    emit("launcher");
    advance(225000);
    emit(pkg);
    assertNotNull(e.gate);
    assertEquals(0, e.gate.mode);
  }

  @Test
  public void unlimitedExtensionRetainsOriginal() {
    begin(1);
    advance(60000);
    assertTrue(e.gate.ext);
    for (int i = 0; i < 2; i++) {
      assertEquals("查路线", e.expired.original);
      e.gate.purpose.setText("等待回复");
      e.gate.mins.setText("1");
      e.gate.submit();
      advance(60000);
      assertTrue(e.gate.ext);
    }
    assertEquals(3, rows().size());
  }

  @Test
  public void globalWindowSkipOnce() {
    int m = java.time.LocalTime.now().toSecondOfDay() / 60;
    app.data
        .p
        .edit()
        .putString("windows", "127," + m + "," + (m + 3) % 1440)
        .putInt("unlock", 0)
        .apply();
    attach();
    emit(pkg);
    Gate block = e.gate;
    assertFalse(block.block.isEmpty());
    e.skip(block);
    assertNotSame(block, e.gate);
    enter(3);
    advance(1000);
    emit("launcher");
    advance(31000);
    emit(pkg);
    assertNull(e.gate);
    assertTrue(e.run.skipped);
    assertTrue(rows().get(0).skipped);
    app.data.p.edit().putString("windows", "127," + m + "," + (m + 5) % 1440).apply();
    e.evaluate();
    assertFalse(e.gate.block.isEmpty());
  }

  @Test
  public void durationAndMidnight() {
    assertEquals("1 分 59 秒", Data.duration(119000));
    java.time.LocalDate day = java.time.LocalDate.now();
    long midnight = Journal.midnight(day);
    Usage run = new Usage(pkg, "学习", 5, false, "学习", false, 0, midnight - 30000);
    run.checkpoint(300000);
    Journal.Row r = new Journal.Row(run, app.data, 0);
    Records.Stats first = new Records.Stats(day.minusDays(1), 1),
        second = new Records.Stats(day, 1);
    first.add(r);
    second.add(r);
    assertEquals(30000, first.total);
    assertEquals(270000, second.total);
    assertEquals(1, first.opened + second.opened);
  }

  @Test
  public void inactiveCooldownIsHidden() {
    main.go(2);
    assertNull(text(main.body, "冷静期（秒）"));
    assertNotNull(text(main.body, "口算难度与题量"));
    text(main.body, "冷静期").performClick();
    assertNull(text(main.body, "口算难度与题量"));
    assertNotNull(text(main.body, "10 秒"));
    text(main.body, "直接确认").performClick();
    assertNull(text(main.body, "10 秒"));
    assertEquals(0, app.data.n("unlock", -1));
  }

  @Test
  public void actualCooldown() {
    app.data.p.edit().putInt("unlock", 2).putInt("cool", 3).apply();
    attach();
    emit(pkg);
    Gate g = e.gate;
    g.purpose.setText("学习");
    g.mins.setText("4");
    advance(2999);
    g.submit();
    assertSame(g, e.gate);
    advance(1);
    g.submit();
    assertNull(e.gate);
  }

  @Test
  public void fullBackup() throws Exception {
    begin(2);
    advance(19000);
    emit("launcher");
    rows();
    Data d = app.data;
    d.p.edit().putString("tags", "学习").putString("windows", "1,100,200").apply();
    String text = Options.dump(d).toString();
    assertFalse(text.contains("notificationPause"));
    Options.Import backup = Options.parse(text, java.util.Collections.singletonMap(pkg, "示例应用"));
    d.log.replace(java.util.Collections.emptyList());
    d.set("apps", pkg, false);
    backup.apply(d);
    assertTrue(d.managed(pkg));
    assertEquals(19000, rows().get(0).used(0, Long.MAX_VALUE));
    assertEquals(1, d.windows().size());
    assertEquals("学习", Options.get(d, "tags", pkg));
    try {
      Options.parse(
          text.replace("1,100,200", "1,100,100"), java.util.Collections.singletonMap(pkg, "示例应用"));
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(1, rows().size());
  }

  @Test
  public void legacyMigration() throws Exception {
    rows();
    Data d = app.data;
    long start = System.currentTimeMillis() - 119000;
    org.json.JSONObject old =
        new org.json.JSONObject()
            .put("at", start)
            .put("why", "看消息")
            .put("pkg", pkg)
            .put("min", 2)
            .put("ext", false);
    d.p
        .edit()
        .putString("history", new org.json.JSONArray().put(old).toString())
        .putLong("use:" + start, 119000L)
        .putBoolean("migrated2", false)
        .apply();
    d.log.migrate();
    d.log.migrate();
    assertEquals(1, rows().size());
    assertTrue(rows().get(0).legacy);
    assertEquals(119000, rows().get(0).used(0, Long.MAX_VALUE));
  }

  @Test
  public void declineOnce() {
    attach();
    emit(pkg);
    e.home();
    e.home();
    assertEquals(1, rows().size());
    assertEquals(Journal.DECLINE, rows().get(0).kind);
  }

  @Test
  public void fallbackAndPause() {
    attach();
    emit(pkg);
    Gate g = e.gate;
    app.bridge.lost("test");
    assertSame(g, e.gate);
    app.data.flag("keep", true);
    Keep k = Robolectric.buildService(Keep.class).create().get();
    k.onStartCommand(new android.content.Intent("pause"), 0, 1);
    assertNull(e.gate);
    k.onStartCommand(new android.content.Intent("resume"), 0, 2);
    emit(pkg);
    assertNotNull(e.gate);
  }

  @Test
  public void sessionReturnsFromTimeGuardWithoutStaleForeground() {
    begin(1);
    advance(10000);
    e.ownWindow();
    advance(4000);
    emit(pkg);
    assertNull(e.gate);
    advance(46000);
    assertTrue(e.gate.ext);
    assertEquals(56000, e.expired.total);
  }

  @Test
  public void multipleBackgroundIntervalsAreNotCharged() {
    begin(3);
    advance(21000);
    emit("home");
    advance(13000);
    emit(pkg);
    advance(20000);
    emit("browser");
    advance(18000);
    emit(pkg);
    advance(108000);
    assertTrue(e.gate.ext);
    assertEquals(149000, e.expired.total);
    assertEquals(3, rows().get(0).spans.length);
  }

  @Test
  public void notificationFollowsForeground() {
    app.data.flag("keep", true);
    Keep service = Robolectric.buildService(Keep.class).create().get();
    begin(2);
    assertEquals(e.run.uid, e.lastNotification);
    advance(5000);
    emit("browser");
    assertTrue(e.lastNotification.isEmpty());
    advance(2000);
    emit(pkg);
    assertEquals(e.run.uid, e.lastNotification);
    service.onDestroy();
  }

  @Test
  public void inlineAndRepeatLabels() {
    begin(2);
    advance(2000);
    emit("home");
    advance(31000);
    emit(pkg);
    assertNull(e.gate);
    emit("home");
    advance(88000);
    emit(pkg);
    Gate g = e.gate;
    rows();
    advance(1);
    g.purpose.setText("查路线");
    assertEquals(View.VISIBLE, g.repeat.getVisibility());
    g.purpose.setText("测试用途");
    text(g.root, "＋").performClick();
    assertTrue(Options.tags(Options.get(app.data, "tags", "another")).contains("测试用途"));
  }

  @Test
  public void scheduleAppliesDuringUse() {
    begin(5);
    advance(15000);
    int n = java.time.LocalTime.now().toSecondOfDay() / 60;
    app.data.p.edit().putString("windows", "127," + n + "," + (n + 15) % 1440).apply();
    e.evaluate();
    assertNull(e.run);
    assertFalse(e.gate.block.isEmpty());
    e.skip(e.gate);
    enter(2);
    assertTrue(e.run.skipped);
    assertEquals(2, rows().size());
  }

  @Test
  public void v1ConfigurationIgnoresRemovedCaps() throws Exception {
    org.json.JSONObject root =
        new org.json.JSONObject()
            .put("format", "TimeGuard")
            .put("version", 1)
            .put("defaults", new org.json.JSONObject().put("global", 3).put("quick", "1,2,3"))
            .put(
                "apps",
                new org.json.JSONArray()
                    .put(
                        new org.json.JSONObject()
                            .put("package", pkg)
                            .put("white", false)
                            .put("limit", 1)));
    begin(5);
    advance(8000);
    emit("browser");
    rows();
    Data d = app.data;
    Options.parse(root.toString(), java.util.Collections.singletonMap(pkg, "示例应用")).apply(d);
    assertEquals(1, rows().size());
    assertEquals("1,2,3", Options.get(d, "quick", pkg));
    assertFalse(d.p.contains("global"));
  }

  @Test
  public void independentGrantsHaveFixedDeadlines() {
    String b = "org.example.reader";
    app.data.set("apps", b, true);
    begin(5);
    Usage one = e.run;
    advance(60000);
    emit("launcher");
    emit(b);
    assertNotNull(e.gate);
    emit(pkg);
    assertSame(one, e.run);
    emit(b);
    enter(10);
    Usage two = e.run;
    advance(60000);
    emit(pkg);
    assertSame(one, e.run);
    assertNull(e.gate);
    assertEquals(
        one.started + 300000 - SystemClock.elapsedRealtime(),
        one.remaining(SystemClock.elapsedRealtime()));
    advance(60000);
    emit("launcher");
    advance(29000);
    emit(pkg);
    assertSame(one, e.run);
    emit(b);
    assertSame(two, e.run);
    advance(121000);
    assertNull(e.gate);
    assertEquals(
        two.started + 600000 - SystemClock.elapsedRealtime(),
        two.remaining(SystemClock.elapsedRealtime()));
    emit(pkg);
    assertNotNull(e.gate);
    assertFalse(e.gate.ext);
    assertEquals(120000, one.total);
    assertEquals(181000, two.total);
    emit(b);
    assertSame(two, e.run);
    assertEquals(2, rows().size());
  }

  @Test
  public void storedGrantExpiresOnRebootOrAtItsDeadline() {
    begin(5);
    Usage u = e.run;
    advance(18000);
    emit("launcher");
    app.data.log.grant(u, 27);
    rows();
    advance(100000);
    long now = SystemClock.elapsedRealtime();
    Usage restored = app.data.log.resumeGrants(27, now).get(pkg);
    assertNotNull(restored);
    assertEquals(u.uid, restored.uid);
    assertEquals(18000, restored.total);
    assertEquals(182000, restored.remaining(now));
    restored.enter(now);
    restored.leave(now + 2000);
    assertEquals(20000, restored.total);
    assertTrue(app.data.log.resumeGrants(28, now).isEmpty());
    app.data.log.grant(u, 27);
    rows();
    assertTrue(app.data.log.resumeGrants(27, u.deadline).isEmpty());
  }

  @Test
  public void disconnectKeepsTimeButResetRevokesIt() {
    begin(5);
    Usage first = e.run;
    advance(8000);
    app.watcher.onUnbind(new android.content.Intent());
    advance(60000);
    attach();
    emit(pkg);
    assertSame(first, e.run);
    assertEquals(8000, first.total);
    app.data.flag("keep", true);
    app.syncServices();
    assertSame(first, e.run);
    e.reset();
    emit(pkg);
    assertNotNull(e.gate);
    assertNull(e.run);
  }

  @Test
  public void sameBootRestoresIntoLatestFocusWithoutChargingGap() {
    begin(5);
    Usage before = e.run;
    advance(9000);
    emit("launcher");
    app.data.log.grant(before, 39);
    rows();
    advance(61000);
    e.grants.clear();
    e.restoring = true;
    emit(pkg);
    assertNull(e.gate);
    e.finishRestore(app.data.log.resumeGrants(39, SystemClock.elapsedRealtime()));
    assertEquals(before.uid, e.run.uid);
    assertEquals(9000, e.run.total);
    advance(4000);
    emit("launcher");
    assertEquals(1, rows().size());
    assertEquals(13000, rows().get(0).used(0, Long.MAX_VALUE));
    app.data.set("apps", pkg, false);
    e.invalidate(pkg);
    app.data.set("apps", pkg, true);
    emit(pkg);
    assertNotNull(e.gate);
  }

  @Test
  public void oldGraceDoesNotTransfer() {
    app.data.p.edit().putInt("grace", 3600).apply();
    try {
      org.json.JSONObject json = Options.dump(app.data);
      assertFalse(json.getJSONObject("defaults").has("grace"));
      json.getJSONObject("defaults").put("grace", 0);
      Options.Import cfg =
          Options.parse(json.toString(), java.util.Collections.singletonMap(pkg, "A"));
      assertFalse(cfg.settings.containsKey("grace"));
    } catch (Exception ex) {
      throw new AssertionError(ex);
    }
  }

  static class FakeTask {
    public android.content.ComponentName topActivity =
        new android.content.ComponentName("org.example.focus", "Home");
    public int userId = 0, displayId = 0;
    public boolean isFocused = true, isVisible = true;
  }

  @Test
  public void selectsFocusedTaskWithoutGeometry() {
    FakeTask stale = new FakeTask(),
        live = new FakeTask(),
        remote = new FakeTask(),
        hidden = new FakeTask();
    stale.isFocused = false;
    remote.displayId = 1;
    hidden.isVisible = false;
    assertSame(live, TaskSource.chooseFront(java.util.Arrays.asList(stale, remote, hidden, live)));
    assertSame(stale, TaskSource.chooseFront(java.util.Arrays.asList(stale, hidden)));
    assertFalse(TaskSource.possibleFront(stale));
    assertFalse(TaskSource.possibleFront(remote));
    assertFalse(TaskSource.possibleFront(hidden));
    assertNull(TaskSource.chooseFront(java.util.Collections.emptyList()));
    assertTrue(TaskSource.possibleFront(new Object()));
  }

  @Test
  public void frameworkHasStopAndOwnerSignatures() throws Exception {
    Class.forName("android.app.IActivityManager")
        .getMethod("forceStopPackage", String.class, int.class);
    Class.forName("android.app.ActivityManager").getMethod("getService");
    Class.forName("android.app.AppGlobals").getMethod("getPackageManager");
    Class.forName("android.content.pm.IPackageManager").getMethod("getPackagesForUid", int.class);
  }

  @Test
  public void stopChecksPackageProfileAndFreshnessWithoutGeometry() {
    FakeTask t = new FakeTask();
    assertTrue(StopPolicy.matches(pkg, TaskSource.packageOf(t), TaskSource.userOf(t), 10234, 150));
    assertFalse(StopPolicy.matches(pkg, "org.example.reader", 0, 10234, 1));
    assertFalse(StopPolicy.matches(pkg, pkg, 0, 1010234, 10));
    assertTrue(StopPolicy.matches(pkg, pkg, 10, 1010234, 10));
    assertFalse(StopPolicy.matches(pkg, pkg, 0, 10234, 1001));
    assertFalse(StopPolicy.matches(pkg, pkg, 0, 10234, -1));
    assertFalse(StopPolicy.matches(pkg, pkg, -1, 10234, 100));
    assertEquals(-1, TaskSource.userOf(new Object()));
    assertNull(TaskSource.packageOf(null));
    for (String p :
        new String[] {
          "android",
          "com.android.systemui",
          "com.android.dialer",
          "app.timeguard.android",
          "org.example.a;",
          "org.example.a b",
          "moe.shizuku.privileged.api"
        }) assertFalse(StopPolicy.eligible(p));
  }

  static class Calls extends Binder {
    int stops, queries;
    String target;
    long id;

    @Override
    protected boolean onTransact(int code, Parcel p, Parcel answer, int flags) {
      if (code == TaskSource.QUERY) queries++;
      if (code == TaskSource.STOP) {
        p.enforceInterface(TaskSource.ID);
        assertNotNull(p.readStrongBinder());
        id = p.readLong();
        assertTrue(p.readLong() <= SystemClock.elapsedRealtime());
        target = p.readString();
        stops++;
      }
      return true;
    }
  }

  Calls connect() {
    Calls calls = new Calls();
    app.bridge.ready = true;
    app.bridge.remote = calls;
    app.bridge.token = new Binder();
    return calls;
  }

  @Test
  public void firstDeclineOffersConsentAndSecondIsOneTap() {
    attach();
    Calls calls = connect();
    emit(pkg);
    Gate g = e.gate;
    assertEquals(-1, g.root.getLayoutParams().width);
    assertEquals("我不用了", g.home.getText().toString());
    g.home.performClick();
    assertTrue(g.showingRisk());
    assertEquals(0, calls.stops);
    g.home.performClick();
    assertFalse(g.showingRisk());
    assertFalse(app.data.b("stopAccepted", false));
    g.home.performClick();
    text(g.root, "启用并停止当前应用").performClick();
    assertTrue(g.closing);
    assertEquals(1, calls.stops);
    assertEquals(pkg, calls.target);
    g.home.performClick();
    assertEquals(1, calls.stops);
    e.stopResult(calls.id + 1, pkg, StopPolicy.OK);
    e.stopResult(calls.id, "wrong.pkg", StopPolicy.OK);
    assertSame(g, e.gate);
    e.stopResult(calls.id, pkg, StopPolicy.OK);
    assertNull(e.gate);
    assertNull(e.run);
    assertEquals(1, rows().size());
    emit(pkg);
    assertNull(e.gate);
    advance(350);
    emit(pkg);
    assertNotNull(e.gate);
    e.gate.home.performClick();
    assertEquals(2, calls.stops);
    assertFalse(e.gate.showingRisk());
    assertTrue(e.grants.isEmpty());
  }

  @Test
  public void backSwitchAndExpiredWaitNeverStop() {
    begin(1);
    Calls calls = connect();
    app.data.flag("stopAccepted", true);
    advance(61000);
    Gate g = e.gate;
    assertEquals("结束使用", g.home.getText().toString());
    advance(40000);
    assertEquals(0, calls.stops);
    g.root.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
    assertEquals(0, calls.stops);
    emit("launcher");
    advance(150);
    assertNull(e.gate);
    g.home.performClick();
    assertEquals(0, calls.stops);
    emit(pkg);
    emit("browser");
    e.gate.home.performClick();
    assertEquals(0, calls.stops);
    advance(180);
    assertEquals(1, rows().size());
  }

  @Test
  public void explicitEndPreservesOtherGrant() {
    String b = "org.example.reader";
    app.data.set("apps", b, true);
    begin(5);
    Usage first = e.run;
    emit(b);
    enter(1);
    Calls calls = connect();
    app.data.flag("stopAccepted", true);
    advance(60000);
    assertTrue(e.gate.ext);
    e.gate.home.performClick();
    assertEquals(1, calls.stops);
    assertEquals(b, calls.target);
    e.stopResult(calls.id, b, StopPolicy.OK);
    emit(pkg);
    assertSame(first, e.run);
    assertEquals(2, rows().size());
  }

  @Test
  public void ignoredRepliesAndTimeoutDoNotRetryOrStopOtherApps() {
    attach();
    Calls calls = connect();
    app.data.flag("stopAccepted", true);
    emit(pkg);
    Gate g = e.gate;
    g.home.performClick();
    assertTrue(g.closing);
    advance(2100);
    assertFalse(g.closing);
    assertEquals(1, calls.stops);
    e.stopResult(calls.id, pkg, StopPolicy.OK);
    assertSame(g, e.gate);
    g.home.performClick();
    String b = "org.example.reader";
    app.data.set("apps", b, true);
    emit(b);
    Gate other = e.gate;
    e.stopResult(calls.id, pkg, StopPolicy.OK);
    assertSame(other, e.gate);
    assertEquals(b, e.foreground);
    assertEquals(2, calls.stops);
    app.bridge.lost("test");
    other.home.performClick();
    assertEquals(2, calls.stops);
  }

  @Test
  public void optOutAndUnavailableChannelNeverSubmitStop() {
    attach();
    emit(pkg);
    Gate g = e.gate;
    g.home.performClick();
    assertFalse(g.showingRisk());
    assertFalse(g.closing);
    Calls calls = connect();
    app.data.flag("stopEnabled", false);
    app.data.flag("stopAccepted", true);
    g.home.performClick();
    assertEquals(0, calls.stops);
    assertFalse(optionsDump().contains("stopAccepted"));
  }

  private String optionsDump() {
    try {
      return Options.dump(app.data).toString();
    } catch (Exception ex) {
      throw new AssertionError(ex);
    }
  }

  @Test
  public void restoringTwoGrantsPreservesTheirSeparateDeadlines() {
    String b = "org.example.reader";
    app.data.set("apps", b, true);
    begin(5);
    Usage first = e.run;
    advance(8000);
    emit(b);
    enter(2);
    Usage second = e.run;
    advance(4000);
    emit("home");
    app.data.log.grant(first, 82);
    app.data.log.grant(second, 82);
    rows();
    e.grants.clear();
    e.restoring = true;
    emit(b);
    emit(pkg);
    e.finishRestore(app.data.log.resumeGrants(82, SystemClock.elapsedRealtime()));
    assertEquals(first.uid, e.run.uid);
    assertEquals(first.deadline, e.run.deadline);
    emit(b);
    assertEquals(second.uid, e.run.uid);
    assertEquals(second.deadline, e.run.deadline);
    assertEquals(2, rows().size());
    e.reset();
    rows();
    assertTrue(app.data.log.resumeGrants(82, SystemClock.elapsedRealtime()).isEmpty());
  }

  @Test
  public void presetIdsAreNeverArrayOffsets() throws Exception {
    for (int i = 0; i < 3; i++) {
      assertEquals(i, Options.math(Options.preset(i))[0]);
      assertEquals(Options.LEVELS[i], Options.levelName(i));
    }
    assertEquals("自定义", Options.levelName(3));
    for (int x : new int[] {Integer.MIN_VALUE, -1, 4, 999, Integer.MAX_VALUE}) {
      assertThrows(IllegalArgumentException.class, () -> Options.levelName(x));
      assertThrows(IllegalArgumentException.class, () -> Options.preset(x));
    }
    for (String bad :
        new String[] {
          "-1,1,20,3,1",
          "2147483647,1,20,3,1",
          "4,1,20,3,1",
          "1,2,99,15,1",
          "3,1,0,3,1",
          "bad",
          "2147483648,1,20,3,1"
        }) {
      assertThrows(IllegalArgumentException.class, () -> Options.math(bad));
      assertArrayEquals(Options.math(Options.preset(1)), Options.displayedMath(bad));
      org.json.JSONObject backup =
          new org.json.JSONObject()
              .put("version", 2)
              .put("format", "TimeGuard")
              .put("defaults", new org.json.JSONObject().put("math", bad))
              .put("apps", new org.json.JSONArray());
      assertThrows(
          IllegalArgumentException.class,
          () -> Options.parse(backup.toString(), java.util.Collections.emptyMap()));
    }
    app.data.p.edit().putString("math", "-1,1,10,3,1").putInt("unlock", 1).apply();
    attach();
    emit(pkg);
    assertNotNull(e.gate.q);
    assertEquals(1, e.gate.math[0]);
    main.go(2);
  }

  private Journal.Row record(String target, String why, int kind, long start, long actual) {
    Usage u = new Usage(target, why, 5, kind == Journal.EXTEND, why, false, 10000, start);
    u.leave(10000 + actual);
    return new Journal.Row(u, app.data, kind);
  }

  @Test
  public void todayCountsOnlySuccessfulPlansAndSplitsMidnight() {
    long start = Journal.midnight(java.time.LocalDate.now()),
        end = Journal.midnight(java.time.LocalDate.now().plusDays(1));
    Journal.Today r = new Journal.Today(pkg, start, end);
    r.include(record(pkg, "跨日", Journal.OPEN, start - 30000, 300000));
    r.include(record(pkg, "查资料", Journal.OPEN, start + 300000, 40000));
    r.include(record(pkg, "未完成", Journal.EXTEND, start + 400000, 10000));
    r.include(record(pkg, "主动放弃", Journal.DECLINE, start + 430000, 0));
    r.include(record("org.other", "查资料", Journal.OPEN, start + 440000, 20000));
    r.include(record(pkg, "明天", Journal.OPEN, end, 10000));
    r.finish();
    assertEquals(320000, r.used);
    assertEquals(1, r.opens);
    assertEquals("查资料", r.top);
    assertEquals(1, r.reasons.size());
  }

  @Test
  public void todaySnapshotChangesWithReasonAndNotWithExtensions() throws Exception {
    long t = Journal.midnight(java.time.LocalDate.now()) + 3600000;
    Journal j = app.data.log;
    j.worker
        .submit(
            () ->
                j.replace(
                    java.util.Arrays.asList(
                        record(pkg, "查资料", Journal.OPEN, t, 20000),
                            record(pkg, "查资料", Journal.OPEN, t + 60000, 25000),
                        record(pkg, "回消息", Journal.OPEN, t + 130000, 30000),
                            record(pkg, "没做完", Journal.EXTEND, t + 240000, 5000))))
        .get(10, java.util.concurrent.TimeUnit.SECONDS);
    attach();
    emit(pkg);
    Gate g = e.gate;
    rows();
    advance(5);
    assertEquals(3, g.today.opens);
    assertEquals(80000, g.today.used);
    assertTrue(g.summary.getText().toString().contains("1分20秒"));
    assertTrue(g.repeat.getText().toString().contains("查资料"));
    assertTrue(g.repeat.getText().toString().contains("2 次"));
    text(g.root, "回消息").performClick();
    assertTrue(g.repeat.getText().toString().contains("1 次"));
    g.purpose.setText("没做完");
    assertTrue(g.repeat.getText().toString().contains("0 次"));
    g.purpose.setText("");
    assertTrue(g.repeat.getText().toString().contains("查资料"));
    j.worker
        .submit(() -> j.replace(java.util.Collections.emptyList()))
        .get(10, java.util.concurrent.TimeUnit.SECONDS);
    g.loadToday();
    rows();
    advance(1);
    assertEquals(0, g.today.opens);
    assertEquals(0, g.today.used);
  }

  @Test
  public void quickSwitchCannotPaintPreviousTodayOrEnterRecents() {
    String other = "org.example.another";
    app.data.set("apps", other, true);
    attach();
    emit(pkg);
    Gate a = e.gate;
    emit(other);
    Gate b = e.gate;
    rows();
    advance(1);
    assertNull(a.today);
    assertEquals(other, b.today.pkg);
    assertNull(text(b.root, "多任务"));
    assertEquals(0, b.today.opens);
    assertFalse(b.question.equals(a.question));
    assertNotEquals(a.motif, b.motif);
    emit(other);
    assertSame(b, e.gate);
  }

  @Test
  public void deckAndHeaderAreStableOnRefresh() {
    ReflectionPrompt.Deck deck = new ReflectionPrompt.Deck();
    String q = "", more = "";
    ReflectionPrompt.Motif last = null;
    for (int i = 0; i < 100; i++) {
      String next = deck.question(false), extra = deck.question(true);
      ReflectionPrompt.Motif icon = deck.motif();
      assertNotEquals(q, next);
      assertNotEquals(more, extra);
      assertNotEquals(last, icon);
      last = icon;
      q = next;
      more = extra;
    }
    attach();
    emit(pkg);
    Gate g = e.gate;
    String title = g.question;
    g.purpose.setText("查资料");
    g.mins.setText("5");
    emit(pkg);
    assertSame(g, e.gate);
    assertNotNull(text(g.root, title));
    for (int width : new int[] {960, 1170}) {
      g.root.measure(
          View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
      g.root.layout(0, 0, width, 1800);
      assertTrue(g.home.getHeight() > 0);
      assertTrue(g.summary.getWidth() > 0);
    }
  }

  @Test
  public void delayedEventBeforeDeadlineCountsOnlyTheLivePart() {
    begin(1);
    advance(52000);
    emit("launcher");
    advance(7000);
    long arrived = SystemClock.uptimeMillis();
    advance(2000);
    e.event(pkg, arrived, false);
    assertNull(e.run);
    assertNotNull(e.gate);
    assertTrue(e.gate.ext);
    assertEquals(53000, rows().get(0).used(0, Long.MAX_VALUE));
  }

  @Test
  public void duplicateSignalsAreCoalescedAndImmediateReopenIsVerified() {
    attach();
    Calls calls = connect();
    app.data.flag("stopAccepted", true);
    emit(pkg);
    for (int i = 0; i < 40; i++) {
      emit(pkg);
      app.bridge.query();
    }
    assertNotNull(e.gate);
    advance(2);
    assertEquals(1, calls.queries);
    e.gate.home.performClick();
    e.stopResult(calls.id, pkg, StopPolicy.OK);
    emit(pkg);
    assertNull(e.gate);
    e.event(pkg, SystemClock.uptimeMillis(), true);
    assertNotNull(e.gate);
    assertEquals(1, calls.stops);
    advance(400);
    assertNotNull(e.gate);
    assertEquals(1, calls.stops);
  }

  @Test
  public void reopenAfterLosingShizukuUsesAccessibility() {
    attach();
    Calls calls = connect();
    app.data.flag("stopAccepted", true);
    emit(pkg);
    e.gate.home.performClick();
    e.stopResult(calls.id, pkg, StopPolicy.OK);
    app.bridge.lost("test");
    emit(pkg);
    assertNotNull(e.gate);
    assertEquals(1, calls.stops);
  }

  @Test
  public void customizedAndEmptyTagsArePreservedOnUpgrade() throws Exception {
    for (String old : new String[] {Options.OLD_TAGS, "", "自定义用途"}) {
      app.data.p.edit().putString("tags", old).remove("purposes220").apply();
      Data upgraded = new Data(app);
      assertEquals(
          old.equals(Options.OLD_TAGS) ? Options.DEFAULT_TAGS : old, upgraded.str("tags", "na"));
      upgraded.log.worker.shutdown();
      assertTrue(upgraded.log.worker.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS));
      upgraded.log.close();
    }
  }

  @Test
  public void tiedReasonsUseNewestAndRecheckAfterWrite() throws Exception {
    long at = Journal.midnight(java.time.LocalDate.now()) + 500000;
    Journal j = app.data.log;
    j.worker
        .submit(
            () ->
                j.replace(
                    java.util.Arrays.asList(
                        record(pkg, "资料", Journal.OPEN, at, 30000),
                        record(pkg, "消息", Journal.OPEN, at + 60000, 50000))))
        .get(10, java.util.concurrent.TimeUnit.SECONDS);
    attach();
    emit(pkg);
    Gate g = e.gate;
    rows();
    advance(2);
    assertEquals("消息", g.today.top);
    Usage u = new Usage(pkg, "资料", 1, false, "资料", false, 0, at + 200000);
    u.leave(35000);
    j.save(u, Journal.OPEN);
    g.loadToday();
    rows();
    advance(1);
    assertEquals("资料", g.today.top);
    assertEquals(3, g.today.opens);
    assertEquals(115000, g.today.used);
  }

  @Test
  public void visitTransitionsAndReplay() {
    java.time.LocalDate day = java.time.LocalDate.of(2026, 1, 4);
    long t = Journal.midnight(day) + 300000;
    DeviceUsage.Stream s = new DeviceUsage.Stream(java.util.Collections.singleton(pkg));
    s.event(1, pkg, t);
    s.event(1, pkg, t + 200);
    s.event(2, pkg, t + 1000);
    s.event(1, pkg, t + 1200);
    assertEquals(0, s.snapshot(t + 2000).previous(pkg));
    for (int i = 0; i < 2; i++) {
      DeviceUsage.Stream copy = s.fork();
      copy.event(1, "other.app", t + 4200);
      copy.event(1, pkg, t + 4500);
      copy.event(2, pkg, t + 6500);
      DeviceUsage.Report r = copy.snapshot(t + 9000);
      assertEquals(2, r.get(day, pkg).visits);
      assertEquals(6000, r.get(day, pkg).used);
      assertEquals(t + 6500, r.previous(pkg));
      assertNull(r.get(day, "other.app"));
    }
    assertEquals(1, s.snapshot(t + 2000).get(day, pkg).visits);
  }

  @Test
  public void midnightScreenAndLock() {
    java.time.LocalDate day = java.time.LocalDate.of(2026, 1, 4);
    long t = Journal.midnight(day);
    DeviceUsage.Stream s = new DeviceUsage.Stream(java.util.Collections.singleton(pkg));
    s.event(1, pkg, t - 30000);
    s.event(android.app.usage.UsageEvents.Event.SCREEN_NON_INTERACTIVE, "android", t + 270000);
    s.event(1, pkg, t + 280000);
    s.event(android.app.usage.UsageEvents.Event.KEYGUARD_SHOWN, "android", t + 285000);
    s.event(android.app.usage.UsageEvents.Event.SCREEN_INTERACTIVE, "android", t + 290000);
    s.event(1, pkg, t + 291000);
    DeviceUsage.Report r = s.snapshot(t + 300000);
    assertEquals(30000, r.get(day.minusDays(1), pkg).used);
    assertEquals(270000, r.get(day, pkg).used);
    assertEquals(1, r.get(day.minusDays(1), pkg).visits);
    assertEquals(0, r.get(day, pkg).visits);
    s.event(android.app.usage.UsageEvents.Event.KEYGUARD_HIDDEN, "android", t + 300000);
    s.event(1, pkg, t + 301000);
    assertEquals(271000, s.snapshot(t + 302000).get(day, pkg).used);
  }

  @Test
  public void replaceOnlyCoveredDays() {
    java.time.LocalDate day = java.time.LocalDate.of(2026, 1, 4);
    long t = Journal.midnight(day);
    DeviceUsage.Report r = new DeviceUsage.Report();
    DeviceUsage.bucket(r, pkg, t - 10000, t + 25000, 35000, day.minusDays(1), day);
    assertNull(r.get(day.minusDays(1), pkg));
    DeviceUsage.Metric a = r.at(day, pkg);
    a.visits = 3;
    a.hasEvents = true;
    a.used = 15000;
    DeviceUsage.bucket(r, pkg, t, t + 90000, 30000, day, day);
    DeviceUsage.bucket(r, "other.pkg", t, t + 90000, 11000, day, day);
    Records.Stats stats = new Records.Stats(day, 7);
    stats.add(record(pkg, "查资料", Journal.OPEN, t - 120000, 50000));
    stats.add(record(pkg, "查资料", Journal.OPEN, t + 1000, 15000));
    java.util.Map<String, String> managed = new java.util.HashMap<>();
    managed.put(pkg, "示例");
    managed.put("other.pkg", "其他");
    stats.merge(r, managed);
    assertEquals(91000, stats.total);
    assertEquals(41000, stats.daily[6]);
    assertEquals(80000L, stats.apps.get(pkg).longValue());
    assertEquals(4, stats.visits);
    assertTrue(stats.estimated);
    assertEquals(2, stats.opened);
    assertEquals("系统 + 本地", stats.origin());
  }

  @Test
  public void firstExpiryEndAndReturn() {
    begin(1);
    advance(10000);
    emit("org.launcher");
    advance(4000);
    emit(pkg);
    advance(46000);
    assertTrue(e.gate.ext);
    e.gate.home.performClick();
    Journal.Row row = rows().get(0);
    assertTrue(row.endedAt > 0);
    assertEquals(2, row.visits(0, Long.MAX_VALUE));
    assertEquals(56000, row.used(0, Long.MAX_VALUE));
    assertEquals(1, rows().size());
  }

  @Test
  public void extensionIsNotAnotherUnlockOrOnTimeEnd() {
    begin(1);
    advance(60000);
    enter(1);
    advance(60000);
    e.gate.home.performClick();
    Records.Stats s = new Records.Stats(java.time.LocalDate.now(), 7);
    for (Journal.Row r : rows()) {
      assertEquals(0, r.endedAt);
      s.add(r);
    }
    assertEquals(1, s.opened);
    assertEquals(1, s.ext);
    assertEquals(1, s.visits);
  }

  @Test
  public void reflectionAndOpenCounts() {
    assertEquals(6, ReflectionPrompt.Deck.basedOn(1800000, 8, 299999, 2, 3, 4).size());
    assertTrue(ReflectionPrompt.Deck.basedOn(1799999, 7, 300000, 1, 2, 5).isEmpty());
    assertEquals("", Gate.ago(500, 501));
    assertEquals("2 分钟前", Gate.ago(120500, 500));
    attach();
    emit(pkg);
    Gate g = e.gate;
    rows();
    advance(1);
    assertNotNull(g.today);
    g.purpose.setText("查路线");
    String question = g.headline.getText().toString();
    DeviceUsage.Report r = new DeviceUsage.Report();
    DeviceUsage.Metric m = r.at(DeviceUsage.date(g.today.from), pkg);
    m.visits = 11;
    m.hasEvents = true;
    m.used = 2400000;
    m.lastExit = System.currentTimeMillis() - 120000;
    g.showUsage(g.today, r, true);
    assertEquals("打开 11 次   解锁 0 次", g.counts.getText().toString());
    assertTrue(g.summary.getText().toString().contains("系统"));
    assertEquals(question, g.headline.getText().toString());
    g.showUsage(g.today, null, true);
    assertTrue(g.summary.getText().toString().contains("本地"));
  }

  private DeviceUsage.Report queryDay(java.time.LocalDate day) throws Exception {
    java.util.concurrent.atomic.AtomicReference<DeviceUsage.Report> r =
        new java.util.concurrent.atomic.AtomicReference<>();
    java.util.concurrent.atomic.AtomicBoolean done =
        new java.util.concurrent.atomic.AtomicBoolean();
    app.device.query(
        day,
        1,
        false,
        x -> {
          r.set(x);
          done.set(true);
        });
    app.device.worker.submit(() -> {}).get(10, java.util.concurrent.TimeUnit.SECONDS);
    advance(1);
    assertTrue(done.get());
    return r.get();
  }

  @Test
  public void optionalSystemReadRevokeAndErase() throws Exception {
    assertFalse(app.device.enabled());
    java.time.LocalDate day = java.time.LocalDate.now().minusDays(1);
    long t = Journal.midnight(day) + 3600000;
    org.robolectric.shadows.ShadowAppOpsManager ops =
        org.robolectric.shadow.api.Shadow.extract(
            app.getSystemService(android.app.AppOpsManager.class));
    String op = android.app.AppOpsManager.OPSTR_GET_USAGE_STATS;
    ops.setMode(
        op,
        android.os.Process.myUid(),
        app.getPackageName(),
        android.app.AppOpsManager.MODE_ALLOWED);
    assertTrue(app.device.permitted());
    assertNull(queryDay(day));
    org.robolectric.shadows.ShadowUsageStatsManager mgr =
        org.robolectric.shadow.api.Shadow.extract(
            app.getSystemService(android.app.usage.UsageStatsManager.class));
    mgr.addEvent(pkg, t, 1);
    mgr.addEvent(pkg, t + 20000, 2);
    mgr.addUsageStats(
        android.app.usage.UsageStatsManager.INTERVAL_DAILY,
        org.robolectric.shadows.ShadowUsageStatsManager.UsageStatsBuilder.newBuilder()
            .setPackageName(pkg)
            .setFirstTimeStamp(t)
            .setLastTimeStamp(t + 40000)
            .setTotalTimeInForeground(30000)
            .build());
    app.device.configure(true);
    DeviceUsage.Report r = queryDay(day);
    assertNotNull(r);
    assertNotNull(r.get(day, pkg));
    assertEquals(30000, r.get(day, pkg).used);
    assertEquals(1, r.get(day, pkg).visits);
    assertEquals(1, queryDay(day).get(day, pkg).visits);
    assertFalse(app.getSharedPreferences("usage_days", 0).getAll().isEmpty());
    ops.setMode(
        op,
        android.os.Process.myUid(),
        app.getPackageName(),
        android.app.AppOpsManager.MODE_IGNORED);
    assertNull(queryDay(day));
    app.device.configure(false);
    assertNull(queryDay(day));
    assertTrue(app.getSharedPreferences("usage_days", 0).getAll().isEmpty());
  }

  @Test
  public void removingOneAppPreservesOtherSummaries() throws Exception {
    android.content.SharedPreferences db = app.getSharedPreferences("usage_days", 0);
    db.edit()
        .putString("day", new org.json.JSONObject().put(pkg, 1).put("other", 2).toString())
        .putString("older", new org.json.JSONObject().put(pkg, 1).toString())
        .apply();
    app.device.configure(true);
    assertFalse(Options.dump(app.data).has(DeviceUsage.KEY));
    app.device.forget(pkg);
    app.device.worker.submit(() -> {}).get(10, java.util.concurrent.TimeUnit.SECONDS);
    assertFalse(db.contains("older"));
    assertEquals(2, new org.json.JSONObject(db.getString("day", "")).getInt("other"));
    assertFalse(new org.json.JSONObject(db.getString("day", "")).has(pkg));
  }

  @Test
  public void slowStatsNeverDelayGateOrReplaceNewerRequest() throws Exception {
    app.device.configure(true);
    java.util.concurrent.CountDownLatch hold = new java.util.concurrent.CountDownLatch(1);
    app.device.worker.submit(
        () -> {
          hold.await(8, java.util.concurrent.TimeUnit.SECONDS);
          return null;
        });
    try {
      attach();
      emit(pkg);
      assertTrue(e.gate.attached);
      rows();
      advance(1);
      assertTrue(e.gate.summary.getText().toString().contains("本地"));
      java.util.List<Integer> calls = new java.util.ArrayList<>();
      app.device.query(java.time.LocalDate.now(), 1, false, r -> calls.add(1));
      app.device.query(
          java.time.LocalDate.now(),
          1,
          false,
          r -> {
            assertNull(r);
            calls.add(2);
          });
      app.device.configure(false);
      hold.countDown();
      app.device.worker.submit(() -> {}).get(10, java.util.concurrent.TimeUnit.SECONDS);
      advance(1);
      assertEquals(java.util.Collections.singletonList(2), calls);
      assertTrue(e.gate.attached);
    } finally {
      hold.countDown();
    }
  }

  @Test
  public void repeatedReadReconcilesDelayedEvents() throws Exception {
    org.robolectric.shadows.ShadowAppOpsManager ops =
        org.robolectric.shadow.api.Shadow.extract(
            app.getSystemService(android.app.AppOpsManager.class));
    ops.setMode(
        android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
        android.os.Process.myUid(),
        app.getPackageName(),
        android.app.AppOpsManager.MODE_ALLOWED);
    app.device.configure(true);
    org.robolectric.shadows.ShadowUsageStatsManager mgr =
        org.robolectric.shadow.api.Shadow.extract(
            app.getSystemService(android.app.usage.UsageStatsManager.class));
    long now = System.currentTimeMillis();
    java.time.LocalDate day = DeviceUsage.date(now);
    if (DeviceUsage.date(now - 12000).equals(day)) {
      mgr.addEvent(pkg, now - 10000, 1);
      assertTrue(queryDay(day).get(day, pkg).used >= 10000);
      mgr.addEvent(pkg, now - 1500, 2);
      DeviceUsage.Metric m = queryDay(day).get(day, pkg);
      assertEquals(8500, m.used);
      assertEquals(1, m.visits);
      assertEquals(8500, queryDay(day).get(day, pkg).used);
    }
  }
}
