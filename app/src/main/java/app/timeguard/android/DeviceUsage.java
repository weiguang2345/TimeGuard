package app.timeguard.android;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Process;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.*;

/** Optional, on-demand Android statistics. Never participates in grant decisions. */
final class DeviceUsage {
  static final String KEY = "deviceUsage";
  private final App app;
  final ExecutorService worker =
      Executors.newSingleThreadExecutor(
          r ->
              new Thread(
                  () -> {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    r.run();
                  },
                  "usage-summary"));
  private volatile int revision, gateId, historyId;
  // The following state is confined to the background worker.
  private Stream stream;
  private long cursor, refreshed, lastRead;
  private LocalDate anchor;
  private ZoneId zone;
  private SharedPreferences archive;
  private final Report history = new Report();

  DeviceUsage(App app) {
    this.app = app;
  }

  boolean enabled() {
    return app.data.b(KEY, false);
  }

  boolean permitted() {
    try {
      AppOpsManager ops = app.getSystemService(AppOpsManager.class);
      String op = AppOpsManager.OPSTR_GET_USAGE_STATS;
      int uid = Process.myUid();
      String pkg = app.getPackageName();
      int mode =
          Build.VERSION.SDK_INT >= 29
              ? ops.unsafeCheckOpNoThrow(op, uid, pkg)
              : ops.checkOpNoThrow(op, uid, pkg);
      return mode == AppOpsManager.MODE_ALLOWED;
    } catch (RuntimeException failure) {
      return false;
    }
  }

  void configure(boolean enabled) {
    app.data.flag(KEY, enabled);
    invalidate(!enabled);
  }

  void invalidate(boolean clear) {
    revision++;
    worker.execute(
        () -> {
          reset();
          if (clear) archive().edit().clear().apply();
        });
  }

  void forget(String pkg) {
    revision++;
    worker.execute(
        () -> {
          reset();
          SharedPreferences.Editor editor = archive().edit();
          for (Map.Entry<String, ?> entry : archive().getAll().entrySet()) {
            try {
              JSONObject row = new JSONObject(String.valueOf(entry.getValue()));
              if (row.remove(pkg) == null) continue;
              if (row.length() == 0) editor.remove(entry.getKey());
              else editor.putString(entry.getKey(), row.toString());
            } catch (JSONException malformed) {
              editor.remove(entry.getKey());
            }
          }
          editor.apply();
        });
  }

  private void reset() {
    stream = null;
    cursor = refreshed = 0;
    history.days.clear();
  }

  private SharedPreferences archive() {
    if (archive == null) archive = app.getSharedPreferences("usage_days", Context.MODE_PRIVATE);
    return archive;
  }

  // Separate generations prevent rapid page switches from queueing full rereads.
  void query(LocalDate from, int count, boolean gate, Consumer<Report> callback) {
    if (!enabled()) {
      callback.accept(null);
      return;
    }
    int version = revision;
    int id = gate ? ++gateId : ++historyId;
    worker.execute(
        () -> {
          if (id != (gate ? gateId : historyId)) return;
          if (version != revision) {
            app.ui.post(
                () -> {
                  if (id == (gate ? gateId : historyId)) callback.accept(null);
                });
            return;
          }
          Report result = null;
          try {
            if (enabled() && permitted()) {
              result = read(from, count);
              if (!permitted()) {
                result = null;
                reset();
              }
            } else reset();
          } catch (RuntimeException | JSONException failure) {
            reset();
          }
          Report output = result;
          app.ui.post(
              () -> {
                if (id == (gate ? gateId : historyId))
                  callback.accept(version == revision && enabled() ? output : null);
              });
        });
  }

  static final class Metric {
    long used, lastExit;
    int visits;
    boolean hasEvents, systemTotal;

    Metric copy() {
      Metric m = new Metric();
      m.used = used;
      m.lastExit = lastExit;
      m.visits = visits;
      m.hasEvents = hasEvents;
      m.systemTotal = systemTotal;
      return m;
    }
  }

  static final class Report {
    final Map<LocalDate, Map<String, Metric>> days = new HashMap<>();

    Metric get(LocalDate day, String pkg) {
      Map<String, Metric> row = days.get(day);
      return row == null ? null : row.get(pkg);
    }

    Metric at(LocalDate day, String pkg) {
      return days.computeIfAbsent(day, x -> new HashMap<>())
          .computeIfAbsent(pkg, x -> new Metric());
    }

    long previous(String pkg) {
      long last = 0;
      for (Map<String, Metric> row : days.values()) {
        Metric m = row.get(pkg);
        if (m != null) last = Math.max(last, m.lastExit);
      }
      return last;
    }

    void copyTo(Report out, LocalDate from, LocalDate through, Set<String> apps) {
      for (Map.Entry<LocalDate, Map<String, Metric>> day : days.entrySet()) {
        if (day.getKey().isBefore(from) || day.getKey().isAfter(through)) continue;
        for (Map.Entry<String, Metric> item : day.getValue().entrySet())
          if (apps.contains(item.getKey()))
            out.days
                .computeIfAbsent(day.getKey(), x -> new HashMap<>())
                .put(item.getKey(), item.getValue().copy());
      }
    }
  }

  /**
   * Events can include several activities for one visit. Count package transitions only. Other apps
   * are represented by an empty marker and never retained.
   */
  static final class Stream {
    final Set<String> apps;
    final Report report = new Report();
    String current = "", paused = "";
    long since, pausedAt, priorExit;
    boolean screenOff, locked;

    Stream fork() {
      Stream next = new Stream(apps);
      report.copyTo(next.report, LocalDate.MIN, LocalDate.MAX, apps);
      next.current = current;
      next.paused = paused;
      next.since = since;
      next.pausedAt = pausedAt;
      next.priorExit = priorExit;
      next.screenOff = screenOff;
      next.locked = locked;
      return next;
    }

    Stream(Set<String> apps) {
      this.apps = apps;
    }

    void event(int type, String pkg, long at) {
      if (type == UsageEvents.Event.SCREEN_INTERACTIVE) {
        screenOff = false;
        return;
      }
      if (type == UsageEvents.Event.KEYGUARD_HIDDEN) {
        locked = false;
        return;
      }
      if (type == UsageEvents.Event.SCREEN_NON_INTERACTIVE
          || type == UsageEvents.Event.KEYGUARD_SHOWN
          || type == UsageEvents.Event.DEVICE_SHUTDOWN
          || type == UsageEvents.Event.DEVICE_STARTUP) {
        if (type == UsageEvents.Event.SCREEN_NON_INTERACTIVE) screenOff = true;
        if (type == UsageEvents.Event.KEYGUARD_SHOWN) locked = true;
        if (type == UsageEvents.Event.DEVICE_STARTUP) {
          current = "";
          screenOff = false;
          locked = false;
        }
        close(at);
        paused = "";
        return;
      }
      if (screenOff || locked || pkg == null || pkg.isEmpty()) return;
      if (type == UsageEvents.Event.ACTIVITY_PAUSED) {
        if (current.equals(pkg)) close(at);
        return;
      }
      if (type != UsageEvents.Event.ACTIVITY_RESUMED || current.equals(pkg)) return;
      close(at);
      if (!apps.contains(pkg)) {
        paused = "";
        return;
      }
      current = pkg;
      since = at;
      Metric m = report.at(date(at), pkg);
      m.hasEvents = true;
      if (!pkg.equals(paused) || at - pausedAt >= 1000) m.visits++;
      else if (pausedAt > 0) {
        Metric previous = report.get(date(pausedAt - 1), pkg);
        if (previous != null && previous.lastExit == pausedAt) previous.lastExit = priorExit;
      }
      paused = "";
    }

    void close(long at) {
      if (current.isEmpty()) return;
      if (at > since) {
        interval(report, current, since, at);
        Metric m = report.at(date(at - 1), current);
        priorExit = m.lastExit;
        m.lastExit = at;
      }
      paused = current;
      pausedAt = at;
      current = "";
    }

    static void interval(Report report, String pkg, long from, long to) {
      while (from < to) {
        LocalDate day = date(from);
        long bound = Math.min(to, Journal.midnight(day.plusDays(1)));
        if (bound <= from) break;
        Metric m = report.at(day, pkg);
        m.hasEvents = true;
        m.used += bound - from;
        from = bound;
      }
    }

    Report snapshot(long now) {
      Report out = new Report();
      report.copyTo(out, LocalDate.MIN, LocalDate.MAX, apps);
      if (!current.isEmpty()) interval(out, current, since, now);
      return out;
    }
  }

  static LocalDate date(long at) {
    return Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate();
  }

  // Android can expand INTERVAL_DAILY to adjacent periods. Never charge a
  // bucket spanning local midnight to a single day or sum it with event time.
  static void bucket(
      Report out, String pkg, long start, long end, long ms, LocalDate first, LocalDate last) {
    if (start <= 0 || end < start || ms <= 0) return;
    LocalDate day = date(start);
    if (day.isBefore(first) || day.isAfter(last)) return;
    long midnight = Journal.midnight(day), next = Journal.midnight(day.plusDays(1));
    if (end > next || ms > next - midnight) return;
    Metric m = out.at(day, pkg);
    if (!m.systemTotal) m.used = 0;
    m.used = Math.min(next - midnight, m.used + ms);
    m.systemTotal = true;
  }

  private Report read(LocalDate from, int count) throws JSONException {
    long now = System.currentTimeMillis();
    LocalDate today = date(now), through = from.plusDays(count - 1);
    Set<String> apps = app.data.list("apps");
    if (apps.isEmpty()) return null;
    UsageStatsManager manager = app.getSystemService(UsageStatsManager.class);
    if (manager == null) return null;
    boolean fresh =
        stream == null
            || !today.equals(anchor)
            || !ZoneId.systemDefault().equals(zone)
            || !stream.apps.equals(apps)
            || now < lastRead
            || now - refreshed > 30 * 60000L;
    if (fresh) {
      reset();
      zone = ZoneId.systemDefault();
      anchor = today;
      stream = new Stream(apps);
      cursor = Journal.midnight(today.minusDays(1));
      refreshed = now;
    }
    // The first request covers yesterday for midnight carry-in. Subsequent
    // requests read only the delta. No alarms, listeners, or periodic queries.
    Stream live = stream;
    // Android can publish an activity transition slightly after the UI event.
    // Keep a small uncommitted tail so the next on-demand read can reconcile it.
    lastRead = now;
    long commitBefore = now - 4000;
    if (now + 1 > cursor) {
      UsageEvents events = manager.queryEvents(cursor, now + 1);
      if (events != null) {
        UsageEvents.Event event = new UsageEvents.Event();
        while (events.hasNextEvent()) {
          if (!events.getNextEvent(event)) break;
          long at = event.getTimeStamp();
          if (at < cursor || at > now) continue;
          if (at >= commitBefore && live == stream) live = stream.fork();
          live.event(event.getEventType(), event.getPackageName(), at);
        }
        cursor = Math.max(cursor, commitBefore);
      } else {
        reset();
        return null;
      }
    }
    Report recent = live.snapshot(now);
    LocalDate oldest = today.minusDays(29);
    LocalDate lower = from.isBefore(oldest) ? oldest : from;
    LocalDate start = lower.isBefore(today.minusDays(1)) ? lower : today.minusDays(1);
    // Query historical buckets just on demand. Keep one in-memory range.
    if (!through.isBefore(oldest)) {
      LocalDate queryFrom = fresh || !history.days.containsKey(start) ? start : today;
      List<UsageStats> buckets =
          manager.queryUsageStats(
              UsageStatsManager.INTERVAL_DAILY, Journal.midnight(queryFrom), now + 1);
      if (buckets != null)
        for (UsageStats stat : buckets) {
          String pkg = stat.getPackageName();
          if (apps.contains(pkg))
            bucket(
                recent,
                pkg,
                stat.getFirstTimeStamp(),
                stat.getLastTimeStamp(),
                stat.getTotalTimeInForeground(),
                queryFrom,
                today);
        }
      if (queryFrom.isBefore(today)) {
        for (LocalDate day = queryFrom; day.isBefore(today); day = day.plusDays(1)) {
          if (history.days.containsKey(day)) continue;
          Map<String, Metric> row = restore(day, apps);
          Map<String, Metric> obtained = recent.days.get(day);
          if (obtained != null)
            for (Map.Entry<String, Metric> entry : obtained.entrySet()) {
              Metric old = row.get(entry.getKey()), m = entry.getValue();
              if (old != null && old.hasEvents && !m.hasEvents) {
                m.visits = old.visits;
                m.lastExit = old.lastExit;
                m.hasEvents = true;
              }
              row.put(entry.getKey(), m.copy());
            }
          history.days.put(day, row);
          store(day, row);
        }
      }
      if (fresh) prune(oldest);
    }
    Report out = new Report();
    history.copyTo(out, count == 1 && from.equals(today) ? oldest : from, through, apps);
    recent.copyTo(out, today, through, apps);
    return out;
  }

  private String key(LocalDate day) {
    return zone.getId() + "|" + day;
  }

  private Map<String, Metric> restore(LocalDate day, Set<String> apps) {
    Map<String, Metric> row = new HashMap<>();
    String raw = archive().getString(key(day), null);
    if (raw == null) return row;
    try {
      JSONObject data = new JSONObject(raw);
      for (String pkg : apps) {
        JSONArray a = data.optJSONArray(pkg);
        if (a == null) continue;
        Metric m = new Metric();
        m.used = a.getLong(0);
        m.visits = a.getInt(1);
        m.lastExit = a.getLong(2);
        m.hasEvents = a.getBoolean(3);
        m.systemTotal = true;
        row.put(pkg, m);
      }
    } catch (JSONException malformed) {
      row.clear();
    }
    return row;
  }

  private void store(LocalDate day, Map<String, Metric> row) throws JSONException {
    if (row.isEmpty()) return;
    JSONObject data = new JSONObject();
    for (Map.Entry<String, Metric> e : row.entrySet()) {
      Metric m = e.getValue();
      data.put(
          e.getKey(), new JSONArray().put(m.used).put(m.visits).put(m.lastExit).put(m.hasEvents));
    }
    String json = data.toString();
    if (!json.equals(archive().getString(key(day), null)))
      archive().edit().putString(key(day), json).apply();
  }

  private void prune(LocalDate oldest) {
    SharedPreferences.Editor edit = archive().edit();
    for (String k : archive().getAll().keySet()) {
      if (!k.startsWith(zone.getId() + "|")
          || k.compareTo(key(oldest)) < 0
          || k.compareTo(key(anchor)) >= 0) edit.remove(k);
    }
    edit.apply();
  }
}
