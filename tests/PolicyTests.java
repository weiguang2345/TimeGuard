package app.timeguard.android;

import java.util.*;

public class PolicyTests {
  static int n;

  static void check(boolean v, String info) {
    n++;
    if (!v) throw new AssertionError(info);
  }

  public static void main(String[] args) {

    WindowRule overnight = new WindowRule(1, 1380, 360);
    for (int week = 1; week <= 7; week++)
      for (int m = 0; m < 1440; m++) {
        check(
            overnight.active(week, m) == (week == 1 && m >= 1380 || week == 2 && m < 360),
            "weekday rollover");
        check(
            new WindowRule(31, 540, 1080).active(week, m) == (week <= 5 && m >= 540 && m < 1080),
            "workday");
      }
    java.time.ZonedDateTime now =
        java.time.ZonedDateTime.parse("2026-12-28T22:59:59+08:00[Asia/Shanghai]");
    check(WindowRule.next(Collections.singletonList(overnight), now) == 1000, "next boundary");
    check(
        WindowRule.next(Collections.singletonList(overnight), now.plusSeconds(1)) == 7 * 3600000L,
        "overnight end");
    Random random = new Random(125);
    for (int pass = 0; pass < 2500; pass++) {
      long start = 31500L, wall = 1798675200000L;
      Usage u = new Usage("a", "test", 5, false, "test", false, start, wall);
      long t = 0, total = 0;
      while (t < 300000) {
        int active = 1 + random.nextInt(40000), off = 1 + random.nextInt(29000);
        total += Math.min(active, 300000 - t);
        t += active;
        u.leave(start + t);
        check(u.total == total, "foreground usage");
        check(u.remaining(start + t) == Math.max(0, 300000 - t), "fixed deadline");
        check(
            u.returnable(start + t + 30000) == (t + 30000 < 300000),
            "30s return depends only on deadline");
        check(u.returnable(start + t) == (t < 300000), "immediate return");
        t += off;
        if (t >= 300000) {
          check(!u.returnable(start + t), "expired while away");
          break;
        }
        check(u.returnable(start + t), "valid deadline");
        u.enter(start + t);
      }
      long sum = 0;
      for (long[] seg : u.pieces) sum += seg[1] - seg[0];
      check(sum == total, "durable sum");
    }
    Usage clock = new Usage("a", "test", 1, false, "test", false, 0, 10000000000L);
    clock.checkpoint(20000);
    clock.checkpoint(76000);
    check(
        clock.total == 60000 && clock.remaining(76000) == 0,
        "wall time adjustments and delayed callbacks");
    check(Usage.overlap(119000, 181000, 120000, 180000) == 60000, "split midnight");
    Policy.Order events = new Policy.Order();
    for (int i = 0; i < 1000; i++) {
      long t = i * 100L;
      check(events.accept("target", t, false), "target");
      check(!events.accept("target", t + 1, false), "coalesce");
      check(!events.accept("keyboard", t + 2, true), "transient");
      check(!events.accept("home", t - 5, false), "stale");
      check("target".equals(events.pkg), "focus retained");
      check(events.accept("home", t + 4, false), "leave");
    }
    int total = 0;
    for (List<Policy.Question> pool : Policy.pool()) {
      System.out.println(pool.get(0).label + " ... " + pool.size());
      total += pool.size();
      for (Policy.Question q : pool) {
        String[] fields = q.label.split(" ");
        int a = Integer.parseInt(fields[0]), b = Integer.parseInt(fields[2]);
        int answer =
            "+".equals(fields[1])
                ? a + b
                : "−".equals(fields[1]) ? a - b : "×".equals(fields[1]) ? a * b : a / b;
        check(
            answer == q.answer && q.answer >= 2 && q.answer <= 100 && a % 10 != 0 && b % 10 != 0,
            q.label);
        if ("÷".equals(fields[1])) check(a % b == 0, "exact");
      }
    }
    check(total == 5703, "question bank " + total);
    System.out.println(
        "Policy OK: "
            + n
            + " assertions, including 2500 randomized timers, 1000 simulated event sequences and "
            + total
            + " questions.");
  }
}
