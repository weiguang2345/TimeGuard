package app.timeguard.android;

import java.util.*;

/** All time budgets are in milliseconds. Minute of day is local civil time. */
final class Policy {
  static final long MIN = 60000L;

  static boolean restricted(int from, int to, int now) {
    if (from == to) return false;
    return from < to ? now >= from && now < to : now >= from || now < to;
  }

  static long budget(int local, long used, int global, long all) {
    return Math.max(
        0,
        Math.min(
            local == 0 ? Long.MAX_VALUE : local * MIN - used,
            global == 0 ? Long.MAX_VALUE : global * MIN - all));
  }

  static boolean resume(long left, long gone, int grace) {
    return left > 0 && gone >= 0 && gone < grace * 1000L;
  }

  static long reminder(long total, int minutes) {
    return Math.min(minutes, total / MIN / 3) * MIN;
  }

  static final class Question {
    final String label;
    final int answer;

    Question(int a, String op, int b, int result) {
      label = a + " " + op + " " + b;
      answer = result;
    }
  }

  // Derived from kokoroyi/TimeLock MathChallenge, MIT. Four equally likely operations.
  static List<List<Question>> pool() {
    List<List<Question>> p = new ArrayList<>();
    for (int i = 0; i < 4; i++) p.add(new ArrayList<>());
    for (int a = 11; a <= 100; a++)
      for (int b = 11; b <= 100; b++) {
        if (a % 10 == 0 || b % 10 == 0) continue;
        if (a + b <= 100) p.get(0).add(new Question(a, "+", b, a + b));
        if (a - b >= 2 && a / 10 != b / 10) p.get(1).add(new Question(a, "−", b, a - b));
      }
    for (int a = 2; a <= 9; a++)
      for (int b = 12; a * b <= 100; b++) {
        if (b % 10 == 0) continue;
        p.get(2).add(new Question(a, "×", b, a * b));
        if (a * b % 10 != 0) p.get(3).add(new Question(a * b, "÷", a, b));
      }
    return p;
  }

  static class Order {
    long last = -1;
    String pkg = "";

    boolean accept(String name, long when, boolean temporary) {
      if (temporary || name == null || name.isEmpty() || when < last) return false;
      last = when;
      if (name.equals(pkg)) return false;
      pkg = name;
      return true;
    }
  }
}
