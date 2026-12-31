package app.timeguard.android;

import java.time.*;
import java.util.*;

/** The weekday belongs to the start, including the after-midnight part of a window. */
final class WindowRule {
  final int days, start, end;

  WindowRule(int days, int start, int end) {
    if (days < 1
        || days > 127
        || start < 0
        || start >= 1440
        || end < 0
        || end >= 1440
        || start == end) throw new IllegalArgumentException("请选择星期和不同的起止时间");
    this.days = days;
    this.start = start;
    this.end = end;
  }

  boolean selected(int dow) {
    return (days & (1 << (dow - 1))) != 0;
  }

  boolean active(int dow, int minute) {
    if (start < end) return selected(dow) && minute >= start && minute < end;
    return (minute >= start && selected(dow)) || (minute < end && selected(dow == 1 ? 7 : dow - 1));
  }

  String weekdays() {
    if (days == 127) return "每天";
    if (days == 31) return "工作日（周一至五）";
    if (days == 96) return "周末";
    String s = "周";
    for (int i = 1; i <= 7; i++) if (selected(i)) s += "一二三四五六日".charAt(i - 1) + " ";
    return s.trim();
  }

  String label() {
    return clock(start) + " – " + (end < start ? "次日 " : "") + clock(end);
  }

  static String clock(int m) {
    return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60);
  }

  public String toString() {
    return days + "," + start + "," + end;
  }

  static List<WindowRule> parse(String text) {
    List<WindowRule> out = new ArrayList<>();
    if (!text.isEmpty())
      for (String line : text.split(";", -1)) {
        String[] a = line.split(",", -1);
        if (a.length != 3 || out.size() >= 32) throw new IllegalArgumentException();
        out.add(
            new WindowRule(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])));
      }
    return out;
  }

  static String encode(List<WindowRule> list) {
    List<String> values = new ArrayList<>();
    for (WindowRule r : list) values.add(r.toString());
    return String.join(";", values);
  }

  static boolean active(List<WindowRule> list, ZonedDateTime now) {
    for (WindowRule rule : list)
      if (rule.active(now.getDayOfWeek().getValue(), now.getHour() * 60 + now.getMinute()))
        return true;
    return false;
  }

  // Bind a skip to the specific local occurrences, including overnight rules.
  static String occurrence(List<WindowRule> list, ZonedDateTime now) {
    StringBuilder key = new StringBuilder();
    int minute = now.getHour() * 60 + now.getMinute();
    for (WindowRule r : list) {
      if (!r.active(now.getDayOfWeek().getValue(), minute)) continue;
      LocalDate date = now.toLocalDate();
      if (r.start > r.end && minute < r.end) date = date.minusDays(1);
      key.append(r).append('@').append(date).append('/').append(now.getZone()).append(';');
    }
    return key.toString();
  }

  static long next(List<WindowRule> list, ZonedDateTime now) {
    long next = Long.MAX_VALUE;
    for (WindowRule r : list)
      for (int delta = -1; delta <= 7; delta++) {
        LocalDate date = now.toLocalDate().plusDays(delta);
        if (!r.selected(date.getDayOfWeek().getValue())) continue;
        for (int m : new int[] {r.start, r.end + (r.end < r.start ? 1440 : 0)}) {
          ZonedDateTime boundary = date.atStartOfDay().plusMinutes(m).atZone(now.getZone());
          long ms = Duration.between(now, boundary).toMillis();
          if (ms > 0) next = Math.min(ms, next);
        }
      }
    return next;
  }
}
