package app.timeguard.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Local prompts and four small, static line drawings. No animation or bitmap decoding. */
final class ReflectionPrompt extends View {
  private static final String[] QUESTIONS = {
    "这次打开，有明确的目的吗？", "你想用它完成哪件事？", "现在有必须处理的事吗？", "这次想找什么？",
    "办完哪件事就可以退出？", "你打算花几分钟？", "这件事可以稍后再做吗？", "刚才是什么让你想打开它？",
    "你原本打算做什么？", "有什么想弄明白的问题？", "你想休息，还是有事要办？", "看完什么就可以停下来？",
    "打开之后，第一步做什么？", "这次打开是出于习惯吗？", "接下来的时间想怎么用？", "如果现在不打开，会错过什么？"
  };
  private static final String[] EXTRA = {"还有哪件事没有完成？", "还需要几分钟收尾？", "刚才的目标完成了吗？", "继续用，是为了什么？"};

  enum Motif {
    COMPASS(0xff2259a5, 0xffeaf2ff, 0xffa5cbff, 0xff1c2d46),
    LEAF(0xff136654, 0xffe6f5ef, 0xff87d6bc, 0xff16362f),
    SUNRISE(0xff934319, 0xfffff1e5, 0xffffbd8c, 0xff40291e),
    ORBIT(0xff6145a3, 0xfff1edff, 0xffc6b5ff, 0xff2f2546);
    final int ink, bg, nightInk, nightBg;

    Motif(int ink, int bg, int nightInk, int nightBg) {
      this.ink = ink;
      this.bg = bg;
      this.nightInk = nightInk;
      this.nightBg = nightBg;
    }
  }

  static final class Deck {
    private final Random random = new Random();
    private int last = -1, extra = -1, style = -1;
    private String previousContext = "";

    static List<String> basedOn(
        long used, int opens, long gap, int extensions, int repeats, int hour) {
      List<String> questions = new ArrayList<>();
      if (gap >= 0 && gap < 5 * 60000L) questions.add("刚离开不久，有新的事情吗？");
      if (opens >= 8) questions.add("今天已打开 " + opens + " 次，这次要做什么？");
      if (used >= 30 * 60000L) questions.add("今天已用 " + (used / 60000L) + " 分钟，还要继续吗？");
      if (extensions >= 2) questions.add("今天已加时 " + extensions + " 次，这次准备何时停下？");
      if (repeats >= 3) questions.add("今天多次用同一个理由，这次也一样吗？");
      if (hour >= 0 && hour < 5) questions.add("已经很晚了，这件事能等到明天吗？");
      return questions;
    }

    String mixed(
        String base, long used, int opens, long gap, int extensions, int repeats, int hour) {
      List<String> choices = basedOn(used, opens, gap, extensions, repeats, hour);
      choices.remove(previousContext);
      if (choices.isEmpty() || random.nextInt(3) == 0) {
        previousContext = "";
        return base;
      }
      previousContext = choices.get(random.nextInt(choices.size()));
      return previousContext;
    }

    private int next(int count, int previous) {
      if (previous < 0) return random.nextInt(count);
      return (previous + 1 + random.nextInt(count - 1)) % count;
    }

    String question(boolean extension) {
      if (extension) {
        extra = next(EXTRA.length, extra);
        return EXTRA[extra];
      }
      last = next(QUESTIONS.length, last);
      return QUESTIONS[last];
    }

    Motif motif() {
      Motif[] styles = Motif.values();
      style = next(styles.length, style);
      return styles[style];
    }
  }

  private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path shape = new Path();
  private final Motif motif;

  ReflectionPrompt(Context c, Motif motif, int color) {
    super(c);
    this.motif = motif;
    pen.setColor(color);
    pen.setStyle(Paint.Style.STROKE);
    pen.setStrokeWidth(2.1f);
    pen.setStrokeJoin(Paint.Join.ROUND);
    pen.setStrokeCap(Paint.Cap.ROUND);
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    int state = canvas.save();
    canvas.scale(getWidth() / 56f, getHeight() / 56f);
    shape.rewind();
    switch (motif) {
      case COMPASS:
        canvas.drawCircle(28, 28, 20, pen);
        for (int i = 0; i < 4; i++) {
          canvas.drawLine(28, 8, 28, 11, pen);
          canvas.rotate(90, 28, 28);
        }
        shape.moveTo(38, 17);
        shape.lineTo(32, 32);
        shape.lineTo(18, 39);
        shape.lineTo(24, 24);
        shape.close();
        canvas.drawPath(shape, pen);
        canvas.drawLine(24, 24, 32, 32, pen);
        break;
      case LEAF:
        shape.moveTo(14, 39);
        shape.cubicTo(6, 16, 28, 17, 44, 8);
        shape.cubicTo(46, 28, 40, 47, 14, 39);
        shape.close();
        canvas.drawPath(shape, pen);
        canvas.drawLine(9, 46, 36, 20, pen);
        canvas.drawLine(23, 32, 23, 24, pen);
        canvas.drawLine(27, 29, 35, 29, pen);
        break;
      case SUNRISE:
        canvas.drawArc(17, 22, 39, 44, 180, 180, false, pen);
        canvas.drawLine(6, 33, 50, 33, pen);
        canvas.drawLine(14, 39, 42, 39, pen);
        canvas.drawLine(22, 45, 34, 45, pen);
        int saved = canvas.save();
        canvas.rotate(-60, 28, 33);
        for (int i = 0; i < 5; i++) {
          canvas.drawLine(28, 11, 28, 16, pen);
          canvas.rotate(30, 28, 33);
        }
        canvas.restoreToCount(saved);
        break;
      case ORBIT:
        canvas.rotate(-28, 28, 28);
        canvas.drawCircle(28, 28, 14, pen);
        canvas.drawOval(4, 22, 52, 34, pen);
        canvas.rotate(28, 28, 28);
        canvas.drawLine(42, 5, 42, 13, pen);
        canvas.drawLine(38, 9, 46, 9, pen);
        canvas.drawCircle(12, 15, 1.2f, pen);
        break;
    }
    canvas.restoreToCount(state);
  }
}
