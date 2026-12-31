package app.timeguard.android;

import android.app.AlertDialog;
import android.content.*;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Global defaults for every managed app. */
final class OptionDialogs {
  final Main m;
  final Ui u;
  final Data d;
  final String pkg;
  final Map<String, String> draft = new HashMap<>();
  final String[] names = {"tags", "more", "quick", "math"};
  final LinearLayout section;

  OptionDialogs(Main owner, LinearLayout section, String id) {
    m = owner;
    this.section = section;
    pkg = id;
    d = m.d;
    u = m.u;
    for (String key : new String[] {"tags", "more", "quick", "math", "casual"}) {
      String k = Options.key(key, id);
      if (d.p.contains(k)) draft.put(key, d.str(k, ""));
    }
    refresh();
  }

  String value(String key) {
    return draft.containsKey(key) ? draft.get(key) : Options.get(d, key, "");
  }

  String hint(String k) {
    if (!pkg.isEmpty() && !draft.containsKey(k)) return "跟随全局";
    String v = value(k);
    if (k.equals("math")) {
      int[] a = Options.displayedMath(v);
      return Options.levelName(a[0]) + "  ·  " + a[4] + " 道题";
    }
    if (k.equals("quick")) return v.replace(",", " / ") + " 分钟";
    if (v.isEmpty()) return "仅手动输入";
    List<String> all = Options.tags(v);
    return String.join("、", all.subList(0, Math.min(3, all.size())))
        + (all.size() > 3 ? " 等 " + all.size() + " 项" : "");
  }

  void refresh() {
    section.removeAllViews();
    String[] labels = {"意图标签", "加时理由", "快捷时长", "口算难度与题量"};
    for (int j = 0; j < names.length; j++) {
      String k = names[j];
      if (k.equals("math") && d.n("unlock", 1) != 1) continue;
      m.arrow(
          section,
          labels[j],
          hint(k),
          () -> {
            if (k.equals("math")) math();
            else if (k.equals("quick")) quick();
            else tags(k);
          });
    }
  }

  void save(String key, String v) {
    if (v == null) draft.remove(key);
    else draft.put(key, v);
    if (pkg.isEmpty()) {
      SharedPreferences.Editor edit = d.p.edit();
      for (String field : new String[] {key, "casual"}) Options.put(edit, field, draft.get(field));
      edit.apply();
    }
    refresh();
  }

  AlertDialog modal(String title, LinearLayout content, String key) {
    LinearLayout wrapper = u.col();
    u.pad(wrapper, 22, 12);
    u.add(wrapper, content, 0);
    AlertDialog dialog =
        new AlertDialog.Builder(
                m,
                u.dark
                    ? android.R.style.Theme_Material_Dialog_Alert
                    : android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle(title)
            .setView(u.scroll(wrapper))
            .setNegativeButton("取消", null)
            .setNeutralButton(
                pkg.isEmpty() ? "恢复默认" : "跟随全局",
                (x, i) -> {
                  if (key.equals("tags")) draft.remove("casual");
                  save(key, null);
                })
            .setPositiveButton("确定", null)
            .create();
    dialog.show();
    return dialog;
  }

  void quick() {
    LinearLayout box = u.col();
    u.add(box, u.sub("输入 1–9 个时长，单位为分钟，用空格或逗号分隔。"), 2);
    EditText field = u.add(box, u.field("例如 3,5,10", value("quick"), false), 12);
    AlertDialog dlg = modal("快捷时长", box, "quick");
    dlg.getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                save("quick", Options.quick(field.getText().toString()));
                dlg.dismiss();
              } catch (IllegalArgumentException e) {
                field.setError(e.getMessage());
              }
            });
  }

  void math() {
    int[] old = Options.displayedMath(value("math")), which = {old[0]};
    LinearLayout box = u.col(), custom = u.col();
    TextView note = u.add(box, u.sub(""), 4);
    String[] descriptions = {
      "20 以内的两个数，加减法，1 题", "百以内四则运算，1 题", "11–199 的两个数，四则运算，2 题", "范围用于两个运算数。减法为正数，除法可整除。"
    };
    Runnable draw =
        () -> {
          custom.setVisibility(which[0] == 3 ? 0 : 8);
          note.setText(descriptions[which[0]]);
        };
    m.choices(box, Options.LEVELS, which, draw);
    u.add(box, custom, 8);
    EditText min = m.number(custom, "最小数", old[1]),
        max = m.number(custom, "最大数", old[2]),
        count = m.number(custom, "题目数量", old[4]);
    LinearLayout ops = u.add(custom, u.row(), 14);
    CheckBox[] buttons = new CheckBox[4];
    for (int i = 0; i < 4; i++) {
      CheckBox op = buttons[i] = u.flex(ops, new CheckBox(m), 0);
      op.setText(new String[] {"+", "−", "×", "÷"}[i]);
      op.setTextSize(18);
      op.setTextColor(u.ink);
      op.setChecked((old[3] & (1 << i)) != 0);
    }
    draw.run();
    AlertDialog dlg = modal("口算难度与题量", box, "math");
    dlg.getButton(-1)
        .setOnClickListener(
            v -> {
              int mask = 0;
              for (int i = 0; i < 4; i++) if (buttons[i].isChecked()) mask |= 1 << i;
              try {
                String result =
                    which[0] != 3
                        ? Options.preset(which[0])
                        : "3," + Ui.val(min) + "," + Ui.val(max) + "," + mask + "," + Ui.val(count);
                Options.math(result);
                save("math", result);
                dlg.dismiss();
              } catch (IllegalArgumentException ex) {
                m.a.toast(ex.getMessage());
              }
            });
  }

  void tags(String key) {
    boolean purpose = key.equals("tags");
    ArrayList<String> labels = new ArrayList<>(Options.tags(value(key)));
    String[] casual = {value("casual")};
    LinearLayout box = u.col();
    u.add(box, u.sub(purpose ? "点名称可改名或指定为「随手打开」。箭头调整顺序。" : "点名称改名，箭头调整顺序。"), 0);
    LinearLayout input = u.add(box, u.row(), 12);
    EditText field = u.flex(input, u.field("添加标签", "", false), 0);
    field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(24)});
    LinearLayout rows = u.add(box, u.col(), 10);
    class Editor {
      void redraw() {
        rows.removeAllViews();
        for (int j = 0; j < labels.size(); j++) {
          int i = j;
          String label = labels.get(i);
          LinearLayout row = u.add(rows, u.row(), 3);
          TextView name = u.flex(row, u.text(label, 15, u.ink, false), 0);
          u.pad(name, 0, 12);
          if (purpose && label.equals(casual[0])) name.setTextColor(u.brand);
          u.tap(
              name,
              () -> {
                LinearLayout pop = u.col();
                u.pad(pop, 22, 8);
                EditText text = u.add(pop, u.field("标签名称", label, false), 0);
                CheckBox mark = new CheckBox(m);
                mark.setChecked(label.equals(casual[0]));
                mark.setText("计入「随手打开」统计");
                mark.setTextColor(u.ink);
                if (purpose) u.add(pop, mark, 10);
                AlertDialog edit =
                    new AlertDialog.Builder(
                            m,
                            u.dark
                                ? android.R.style.Theme_Material_Dialog_Alert
                                : android.R.style.Theme_Material_Light_Dialog_Alert)
                        .setTitle("编辑标签")
                        .setView(pop)
                        .setPositiveButton("确定", null)
                        .setNegativeButton("取消", null)
                        .show();
                edit.getButton(-1)
                    .setOnClickListener(
                        v -> {
                          String s = text.getText().toString().trim();
                          if (s.isEmpty()
                              || s.contains("\n")
                              || s.contains("\r")
                              || s.length() > 24
                              || (!s.equals(label) && labels.contains(s))) {
                            text.setError("请输入 1–24 字且不重复的名称");
                            return;
                          }
                          if (purpose) {
                            if (mark.isChecked()) casual[0] = s;
                            else if (label.equals(casual[0])) casual[0] = "";
                          }
                          labels.set(i, s);
                          redraw();
                          edit.dismiss();
                        });
              });
          for (int k : new int[] {-1, 1, 0}) {
            TextView t = u.text(k < 0 ? "↑" : k > 0 ? "↓" : "×", 20, u.muted, false);
            t.setGravity(Gravity.CENTER);
            t.setContentDescription((k < 0 ? "上移" : k > 0 ? "下移" : "删除") + label);
            row.addView(t, new LinearLayout.LayoutParams(u.dp(40), u.dp(44)));
            if (i + k < 0 || i + k >= labels.size()) t.setAlpha(.22f);
            else
              u.tap(
                  t,
                  () -> {
                    if (k == 0) {
                      labels.remove(i);
                      if (label.equals(casual[0])) casual[0] = "";
                    } else Collections.swap(labels, i, i + k);
                    redraw();
                  });
          }
        }
      }

      void add() {
        String s = field.getText().toString().trim();
        if (s.isEmpty()
            || s.contains("\n")
            || s.contains("\r")
            || labels.contains(s)
            || labels.size() >= 24) {
          field.setError("名称不可为空或重复，最多 24 个");
          return;
        }
        labels.add(s);
        field.setText("");
        redraw();
      }
    }
    Editor editor = new Editor();
    editor.redraw();
    TextView add = u.btn("添加", false, editor::add);
    input.addView(add, new LinearLayout.LayoutParams(u.dp(64), -2));
    field.setOnEditorActionListener(
        (v, id, ev) -> {
          if (ev == null || ev.getAction() == 0) editor.add();
          return true;
        });
    AlertDialog dlg = modal(purpose ? "意图标签" : "加时理由", box, key);
    dlg.getButton(-1)
        .setOnClickListener(
            v -> {
              if (!field.getText().toString().trim().isEmpty()) {
                editor.add();
                if (!field.getText().toString().trim().isEmpty()) return;
              }
              if (purpose) draft.put("casual", casual[0]);
              save(key, Options.normalizeTags(String.join("\n", labels)));
              dlg.dismiss();
            });
  }
}
