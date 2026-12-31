package app.timeguard.android;

import java.util.*;

/** One grant. Monotonic deadline and foreground intervals are independent. */
final class Usage {
  final String pkg, why, uid, original;
  String skipWindow = "";
  final int minutes;
  final boolean extension, skipped;
  final long wall, started, deadline;
  long away = -1, since, stamp, total, endedAt;
  final List<long[]> pieces = new ArrayList<>();

  Usage(
      String pkg,
      String why,
      int min,
      boolean ext,
      String original,
      boolean skip,
      long elapsed,
      long wall) {
    this(pkg, why, min, ext, original, skip, elapsed, wall, UUID.randomUUID().toString());
  }

  Usage(
      String pkg,
      String why,
      int min,
      boolean ext,
      String original,
      boolean skip,
      long elapsed,
      long wall,
      String uid) {
    this.pkg = pkg;
    this.why = why;
    minutes = min;
    extension = ext;
    this.original = original;
    skipped = skip;
    started = since = elapsed;
    this.wall = stamp = wall;
    deadline = elapsed + min * 60000L;
    this.uid = uid;
  }

  long remaining(long now) {
    return Math.max(0, deadline - now);
  }

  boolean returnable(long now) {
    return away >= 0 && now >= away && now < deadline;
  }

  void enter(long now) {
    if (away < 0) return;
    away = -1;
    since = now;
    stamp = wall + (now - started);
  }

  void checkpoint(long elapsed) {
    if (away >= 0) return;
    long until = Math.max(since, Math.min(deadline, elapsed)), delta = until - since;
    if (delta > 0) {
      long[] last = pieces.isEmpty() ? null : pieces.get(pieces.size() - 1);
      if (last != null && last[1] == stamp) last[1] += delta;
      else pieces.add(new long[] {stamp, stamp + delta});
      total += delta;
      since = until;
      stamp += delta;
    }
  }

  void leave(long now) {
    if (away >= 0) return;
    checkpoint(now);
    away = now;
  }

  static long overlap(long a, long b, long lo, long hi) {
    return Math.max(0, Math.min(b, hi) - Math.max(a, lo));
  }
}
