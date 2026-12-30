package app.timeguard.android;

import java.util.*;

/** All time budgets are in milliseconds. Minute of day is local civil time. */
final class Policy {
  static final long MIN = 60000L;

  static final class Question {
    final String label;
    final int answer;

    Question(int a, String op, int b, int result) {
      label = a + " " + op + " " + b;
      answer = result;
    }
  }

  // Derived from kokoroyi/TimeLock MathChallenge, MIT. Four equally likely operations.
  // Sample the same sets without allocating the entire 5,703-object bank at startup.
  static Question medium(Random r) {
    int op = r.nextInt(4);
    for (int i = 0; i < 96; i++) {
      if (op < 2) {
        int a = 11 + r.nextInt(89), b = 11 + r.nextInt(89);
        if (a % 10 == 0 || b % 10 == 0) continue;
        if (op == 0 && a + b <= 100) return new Question(a, "+", b, a + b);
        if (op == 1 && a - b >= 2 && a / 10 != b / 10) return new Question(a, "−", b, a - b);
      } else {
        int a = 2 + r.nextInt(7), b = 12 + r.nextInt(39);
        if (b % 10 == 0 || a * b > 100) continue;
        if (op == 2) return new Question(a, "×", b, a * b);
        if (a * b % 10 != 0) return new Question(a * b, "÷", a, b);
      }
    }
    return new Question(23, "+", 19, 42);
  }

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
