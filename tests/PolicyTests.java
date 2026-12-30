package app.timeguard.android;

import java.util.*;

public class PolicyTests {
  static int n;

  static void check(boolean v, String info) {
    n++;
    if (!v) throw new AssertionError(info);
  }

  public static void main(String[] args) {
    for (int m = 0; m < 1440; m++) {
      check(!Policy.restricted(0, 0, m), "disabled");
      check(Policy.restricted(540, 1080, m) == (m >= 540 && m < 1080), "same day");
      check(Policy.restricted(1320, 420, m) == (m >= 1320 || m < 420), "overnight");
    }
    check(Policy.budget(0, 12345, 0, 456789) == Long.MAX_VALUE, "no caps");
    check(Policy.budget(5, 90000, 10, 540000) == 60000, "global");
    check(Policy.budget(1, 45000, 10, 45000) == 15000, "per-app");
    check(Policy.budget(1, 65000, 0, 65000) == 0, "exhaustion");
    check(Policy.resume(1, 29999, 30), "grace");
    check(!Policy.resume(1, 30000, 30), "boundary");
    check(!Policy.resume(1, 0, 0), "immediate");
    check(!Policy.resume(0, 0, 30), "expired");
    check(Policy.reminder(180000, 5) == 60000, "short reminder");
    check(Policy.reminder(60000, 5) == 0, "1 min");
    check(Policy.reminder(3600000, 5) == 300000, "long reminder");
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
            + " assertions, including 1000 simulated event sequences and "
            + total
            + " questions.");
  }
}
