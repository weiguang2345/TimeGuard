package app.timeguard.android;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import android.os.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Serialized journal. Database work is kept off the window-event path. */
final class Journal extends SQLiteOpenHelper {
  static final int OPEN = 0, EXTEND = 1, DECLINE = 2;

  static final class Row {
    String id, pkg, name, why;
    long at, endedAt;
    int min, kind;
    boolean skipped, legacy, casual;
    long[][] spans;

    Row(Usage u, Data data, int type) {
      id = u.uid;
      pkg = u.pkg;
      name = data.label(pkg);
      why = u.why;
      at = u.wall;
      endedAt = u.endedAt;
      kind = type;
      casual = type == OPEN && u.why.equals(Options.get(data, "casual", ""));
      min = type == DECLINE ? 0 : u.minutes;
      skipped = u.skipped;
      spans = new long[u.pieces.size()][];
      for (int i = 0; i < spans.length; i++) spans[i] = u.pieces.get(i).clone();
    }

    Row(JSONObject o) throws JSONException {
      id = o.getString("id");
      pkg = o.getString("pkg");
      name = o.optString("name", pkg);
      why = o.getString("why");
      at = o.getLong("at");
      min = o.getInt("min");
      kind = o.getInt("kind");
      endedAt = o.optLong("endedAt");
      if (kind != OPEN || endedAt < at || endedAt > 32503680000000L) endedAt = 0;
      skipped = o.optBoolean("skip");
      legacy = o.optBoolean("legacy");
      casual = o.optBoolean("casual");
      if (id.isEmpty()
          || id.length() > 100
          || pkg.isEmpty()
          || pkg.length() > 400
          || name.length() > 1024
          || why.length() > 500
          || kind < 0
          || kind > 2
          || min < 0
          || min > 1440
          || at < 1
          || at > 32503680000000L) throw new JSONException("bad row");
      JSONArray a = o.getJSONArray("spans");
      spans = new long[a.length()][2];
      long total = 0;
      for (int i = 0; i < a.length(); i++) {
        JSONArray span = a.getJSONArray(i);
        long s = span.getLong(0), e = span.getLong(1);
        if (s < 1 || e < s || e > 32503680000000L || (total += e - s) > min * 60000L)
          throw new JSONException("bad span");
        spans[i][0] = s;
        spans[i][1] = e;
      }
      if (kind == DECLINE && (min != 0 || total != 0)) throw new JSONException("bad decline");
    }

    JSONObject json() throws JSONException {
      JSONArray a = new JSONArray();
      for (long[] p : spans) a.put(new JSONArray().put(p[0]).put(p[1]));
      return new JSONObject()
          .put("id", id)
          .put("pkg", pkg)
          .put("name", name)
          .put("why", why)
          .put("at", at)
          .put("endedAt", endedAt)
          .put("min", min)
          .put("kind", kind)
          .put("skip", skipped)
          .put("legacy", legacy)
          .put("casual", casual)
          .put("spans", a);
    }

    long finish() {
      return spans.length == 0 ? at : spans[spans.length - 1][1];
    }

    long first() {
      long l = at;
      for (long[] p : spans) l = Math.min(l, p[0]);
      return l;
    }

    long last() {
      long r = Math.max(at, endedAt);
      for (long[] p : spans) r = Math.max(r, p[1]);
      return r;
    }

    // A new plan or a decline represents one local entry. A continuation
    // after a gap is another visit, but granting extra time in place is not.
    int visits(long from, long to) {
      int count = kind != EXTEND && at >= from && at < to ? 1 : 0;
      for (int i = 1; i < spans.length; i++) if (spans[i][0] >= from && spans[i][0] < to) count++;
      return count;
    }

    long used(long from, long to) {
      long t = 0;
      for (long[] p : spans) t += Usage.overlap(p[0], p[1], from, to);
      return t;
    }
  }

  final ExecutorService worker =
      Executors.newSingleThreadExecutor(r -> new Thread(r, "usage-store"));
  final Data data;
  final Handler ui = new Handler(Looper.getMainLooper());

  Journal(Data d) {
    super(d.c, "usage.db", null, 2);
    data = d;
    run(this::migrate);
  }

  public void onCreate(SQLiteDatabase db) {
    db.execSQL(
        "CREATE TABLE entries (uid TEXT PRIMARY KEY, start INTEGER, finish INTEGER, payload TEXT"
            + " NOT NULL)");
    db.execSQL("CREATE INDEX by_start ON entries(start)");
    db.execSQL("CREATE INDEX by_finish ON entries(finish)");
    createGrants(db);
  }

  public void onUpgrade(SQLiteDatabase db, int from, int to) {
    if (from == 1 && to == 2) createGrants(db);
    else throw new IllegalStateException();
  }

  private static void createGrants(SQLiteDatabase db) {
    db.execSQL(
        "CREATE TABLE grants (pkg TEXT PRIMARY KEY, uid TEXT NOT NULL, boot INTEGER, started"
            + " INTEGER, deadline INTEGER, original TEXT, occurrence TEXT)");
  }

  static int bootNumber(Context c) {
    try {
      return android.provider.Settings.Global.getInt(
          c.getContentResolver(), android.provider.Settings.Global.BOOT_COUNT, -1);
    } catch (RuntimeException unavailable) {
      return -1;
    }
  }

  // This index is private to this device. Backups contain journal rows only.
  void grant(Usage u, int boot) {
    Row row = new Row(u, data, u.extension ? EXTEND : OPEN);
    ContentValues meta = new ContentValues();
    meta.put("pkg", u.pkg);
    meta.put("uid", u.uid);
    meta.put("boot", boot);
    meta.put("started", u.started);
    meta.put("deadline", u.deadline);
    meta.put("original", u.original);
    meta.put("occurrence", u.skipWindow);
    run(
        () -> {
          SQLiteDatabase db = getWritableDatabase();
          db.beginTransaction();
          try {
            write(db, row);
            db.delete(
                "grants",
                "deadline<=? OR boot<>? OR pkg=?",
                new String[] {"" + u.started, "" + boot, u.pkg});
            if (boot >= 0) db.insertOrThrow("grants", null, meta);
            db.setTransactionSuccessful();
          } finally {
            db.endTransaction();
          }
        });
  }

  void revoke(String id) {
    run(
        () ->
            getWritableDatabase()
                .delete(
                    "grants", id == null ? null : "pkg=?", id == null ? null : new String[] {id}));
  }

  Map<String, Usage> resumeGrants(int boot, long now) {
    Map<String, Usage> found = new HashMap<>();
    SQLiteDatabase db = getWritableDatabase();
    if (boot < 0) {
      db.delete("grants", null, null);
      return found;
    }
    db.delete(
        "grants",
        "boot<>? OR started>? OR deadline<=?",
        new String[] {"" + boot, "" + now, "" + now});
    try (Cursor c =
        db.rawQuery(
            "SELECT g.pkg,g.uid,g.started,g.deadline,g.original,g.occurrence,e.payload FROM grants"
                + " g JOIN entries e ON e.uid=g.uid",
            null)) {
      while (c.moveToNext()) {
        try {
          Row r = new Row(new JSONObject(c.getString(6)));
          if (!r.pkg.equals(c.getString(0))
              || !r.id.equals(c.getString(1))
              || !data.managed(r.pkg)
              || r.kind == DECLINE
              || r.legacy) continue;
          Usage u =
              new Usage(
                  r.pkg,
                  r.why,
                  r.min,
                  r.kind == EXTEND,
                  c.getString(4),
                  r.skipped,
                  c.getLong(2),
                  r.at,
                  r.id);
          if (u.started < 0 || u.deadline != c.getLong(3) || u.remaining(now) == 0) continue;
          u.skipWindow = c.getString(5);
          for (long[] span : r.spans) {
            u.total += span[1] - span[0];
            u.pieces.add(span);
          }
          if (u.total > now - u.started) continue;
          u.away = now;
          found.put(r.pkg, u);
        } catch (JSONException | IllegalArgumentException corrupt) {
          /* Never infer permission from damaged history. */
        }
      }
    }
    return found;
  }

  void run(Runnable job) {
    worker.execute(
        () -> {
          try {
            job.run();
          } catch (RuntimeException ex) {
            ui.post(() -> android.widget.Toast.makeText(data.c, "记录读写失败，请检查存储空间", 0).show());
          }
        });
  }

  void migrate() {
    if (data.b("migrated2", false)) return;
    SQLiteDatabase db = getWritableDatabase();
    JSONArray history = data.history();
    db.beginTransaction();
    try {
      for (int i = 0; i < history.length(); i++) {
        JSONObject o = history.optJSONObject(i);
        if (o == null) continue;
        try {
          long at = o.getLong("at");
          String pkg = o.getString("pkg");
          long length =
              Math.max(0, Math.min(data.p.getLong("use:" + at, 0), o.getInt("min") * 60000L));
          o.put("id", "v1-" + at + "-" + i)
              .put("name", data.label(pkg))
              .put("kind", o.optBoolean("ext") ? EXTEND : OPEN)
              .put("legacy", true)
              .put("spans", new JSONArray().put(new JSONArray().put(at).put(at + length)));
          write(db, new Row(o));
        } catch (JSONException ex) {
          throw new IllegalArgumentException(ex);
        }
      }
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
    SharedPreferences.Editor ed = data.p.edit().putBoolean("migrated2", true).remove("history");
    for (String k : data.p.getAll().keySet()) if (k.startsWith("use:")) ed.remove(k);
    ed.apply();
  }

  private void write(SQLiteDatabase db, Row row) {
    cached = null;
    ContentValues v = new ContentValues();
    v.put("uid", row.id);
    v.put("start", row.first());
    v.put("finish", row.last());
    try {
      v.put("payload", row.json().toString());
    } catch (JSONException ex) {
      throw new IllegalArgumentException(ex);
    }
    if (db.insertWithOnConflict("entries", null, v, SQLiteDatabase.CONFLICT_REPLACE) == -1)
      throw new IllegalStateException();
  }

  void save(Usage u, int type) {
    Row row = new Row(u, data, type);
    run(() -> write(getWritableDatabase(), row));
  }

  List<Row> read(long low, long high) {
    List<Row> out = new ArrayList<>();
    try (Cursor cursor =
        getReadableDatabase()
            .rawQuery(
                "SELECT payload FROM entries WHERE start < ? AND finish >= ? ORDER BY start DESC",
                new String[] {"" + high, "" + low})) {
      while (cursor.moveToNext()) out.add(new Row(new JSONObject(cursor.getString(0))));
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
    return out;
  }

  void replace(List<Row> list) {
    cached = null;
    SQLiteDatabase db = getWritableDatabase();
    db.beginTransaction();
    try {
      db.delete("grants", null, null);
      db.delete("entries", null, null);
      for (Row row : list) write(db, row);
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
  }

  static long midnight(LocalDate day) {
    return day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
  }

  static final class Today {
    final long from, end;
    final String pkg;
    long used, lastExit;
    int opens, visits, extensions;
    String top = "";
    // Rows arrive newest first. The most recent reason wins ties.
    final Map<String, Integer> reasons = new LinkedHashMap<>();

    Today(String pkg, long from, long end) {
      this.pkg = pkg;
      this.from = from;
      this.end = end;
    }

    void include(Row r) {
      if (!pkg.equals(r.pkg)) return;
      visits += r.visits(from, end);
      if (r.kind == DECLINE) return;
      if (r.at >= from && r.at < end && r.kind == EXTEND) extensions++;
      for (long[] span : r.spans) if (span[1] <= end) lastExit = Math.max(lastExit, span[1]);
      used += r.used(from, end);
      if (r.kind != OPEN || r.at < from || r.at >= end) return;
      opens++;
      String label = r.why.trim();
      if (!label.isEmpty()) reasons.put(label, reasons.getOrDefault(label, 0) + 1);
    }

    void finish() {
      int best = 0;
      for (Map.Entry<String, Integer> entry : reasons.entrySet()) {
        if (entry.getValue() > best) {
          top = entry.getKey();
          best = entry.getValue();
        }
      }
    }
  }

  // Only the serialized journal worker accesses the single cached snapshot.
  // A grant, checkpoint, import or local date change invalidates it.
  private Today cached;

  Today summarize(String pkg, LocalDate day) {
    long from = midnight(day), end = midnight(day.plusDays(1));
    if (cached != null && cached.pkg.equals(pkg) && cached.from == from && cached.end == end)
      return cached;
    Today result = new Today(pkg, from, end);
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT payload FROM entries WHERE start < ? AND finish >= ? ORDER BY start DESC,"
                    + " rowid DESC",
                new String[] {"" + end, "" + from})) {
      while (c.moveToNext()) {
        JSONObject row = new JSONObject(c.getString(0));
        if (pkg.equals(row.optString("pkg"))) result.include(new Row(row));
      }
    } catch (JSONException ex) {
      throw new IllegalStateException(ex);
    }
    if (result.lastExit == 0) {
      // Indexed newest-first lookup, only when there was no use today.
      try (Cursor c =
          getReadableDatabase()
              .rawQuery(
                  "SELECT payload FROM entries WHERE finish < ? ORDER BY finish DESC LIMIT 128",
                  new String[] {"" + from})) {
        while (c.moveToNext()) {
          JSONObject o = new JSONObject(c.getString(0));
          if (!pkg.equals(o.optString("pkg"))) continue;
          Row previous = new Row(o);
          if (previous.spans.length > 0) {
            result.lastExit = previous.finish();
            break;
          }
        }
      } catch (JSONException ignored) {
      }
    }
    result.finish();
    cached = result;
    return result;
  }

  void today(String pkg, java.util.function.Consumer<Today> callback) {
    run(
        () -> {
          Today snapshot;
          try {
            snapshot = summarize(pkg, LocalDate.now());
          } catch (RuntimeException unavailable) {
            ui.post(() -> callback.accept(null));
            return;
          }
          ui.post(() -> callback.accept(snapshot));
        });
  }
}
