package app.timeguard.android;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Uses a document picked by the owner. No broad storage or network permissions. */
final class Backup {
  static final int EXPORT = 8301, IMPORT = 8302;

  static void launch(Main m, Intent intent, int code) {
    try {
      m.startActivityForResult(intent, code);
    } catch (Exception e) {
      m.a.toast("系统文件选择器不可用");
    }
  }

  static void exportFile(Main m) {
    launch(
        m,
        new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            .putExtra(Intent.EXTRA_TITLE, "TimeGuard-" + Data.day() + ".json"),
        EXPORT);
  }

  static void importFile(Main m) {
    if (m.catalog == null) {
      m.a.toast("应用列表加载中，请稍后重试");
      return;
    }
    launch(
        m,
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true),
        IMPORT);
  }

  static void handle(Main m, int request, Uri file) {
    if (request != EXPORT && request != IMPORT) return;
    if (!"content".equals(file.getScheme())) {
      m.a.toast("请选择本地文档");
      return;
    }
    Map<String, String> installed = new HashMap<>();
    if (request == IMPORT) {
      if (m.catalog == null) {
        m.a.toast("请在应用列表加载后重新导入");
        return;
      }
      for (Main.Item i : m.catalog) installed.put(i.id, i.name);
    }
    m.d.log.run(
        () -> {
          try {
            if (request == EXPORT) {
              byte[] buf = Options.dump(m.d).toString().getBytes(StandardCharsets.UTF_8);
              if (buf.length > 16777216) throw new IllegalArgumentException("备份超过 16 MB");
              try (OutputStream out = m.getContentResolver().openOutputStream(file, "wt")) {
                if (out == null) throw new IOException();
                out.write(buf);
              }
              m.runOnUiThread(() -> m.a.toast("已导出配置和使用记录"));
            } else {
              ByteArrayOutputStream out = new ByteArrayOutputStream();
              try (InputStream in = m.getContentResolver().openInputStream(file)) {
                if (in == null) throw new IOException();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) {
                  if (count + out.size() > 16777216)
                    throw new IllegalArgumentException("文件超过 16 MB");
                  out.write(buffer, 0, count);
                }
              }
              Options.Import cfg = Options.parse(out.toString("UTF-8"), installed);
              m.runOnUiThread(
                  () -> {
                    if (m.isDestroyed() || m.isFinishing()) return;
                    new AlertDialog.Builder(m)
                        .setTitle("恢复本地备份？")
                        .setMessage(
                            "受管应用 "
                                + cfg.apps.size()
                                + " 个，跳过 "
                                + cfg.skipped
                                + " 个。"
                                + (cfg.rows == null
                                    ? "旧版配置只替换名单与偏好，保留使用记录。"
                                    : "将替换当前名单、偏好和所有使用记录，恢复 " + cfg.rows.size() + " 条记录。")
                                + "系统授权不受影响。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton(
                            "导入",
                            (v, n) -> {
                              m.a.engine.reset();
                              m.d.log.run(
                                  () -> {
                                    cfg.apply(m.d);
                                    m.a.device.invalidate(true);
                                    m.runOnUiThread(
                                        () -> {
                                          if (!m.isDestroyed()) {
                                            m.recent();
                                            m.go(2);
                                            m.a.toast("已恢复备份");
                                          }
                                        });
                                  });
                            })
                        .show();
                  });
            }
          } catch (Exception failure) {
            m.runOnUiThread(
                () -> m.a.toast(request == EXPORT ? "导出失败，请检查文件位置" : "导入失败，原配置未变。请检查文件格式及大小。"));
          }
        });
  }
}
