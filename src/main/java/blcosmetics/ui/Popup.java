package blcosmetics.ui;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import org.lwjgl.input.Mouse;

/**
 * Badlion's settings popups ({@code qh_1}, research/src/net/badlion/a/qh_1.java) in the lite popup styles
 * (IR.java:926-963, 2816-2827): a 500 px column centred on the screen ({@code lite-popup-menu}: super-dark fill, normal
 * outline, r5), the 50 px header (dark, top corners r5, padding 8: the 22 px title and the {@code AB} exit button, a
 * 30 x 30 {@code transparent-icon-button-btn} with the {@code exit-btn} outline and its 18 x 18 icon, IR.java:425-478),
 * then rows. A row ({@code popup-menu-anchor-spaced-start}, IR.java:938) is 50 tall with margin 0/8 and padding 8 and
 * takes 100 % of the width left after its margins; its label is 18 px at the left, its control at the right
 * ({@code ob()}). With {@code anchored} the rows sit in {@code popup-menu-anchor} (margin-top 8, padding 8; ka_2, kh_2),
 * else straight under the header (kb_2, jZ, ki_2, jY). A footer ({@code popup-menu-footer}, 50 tall, padding 8,
 * SPACE_AROUND, bottom corners r5) holds 150 x 34 buttons.
 *
 * <p>{@code qh_1.p}: a left click outside the popup more than 100 ms after it opened closes it ({@code close()}); the
 * exit button, ESC and closing the menu close it with {@code close(true)}. Either way {@link #onClose} runs once (the
 * popups send their changes there).
 */
final class Popup {
  private final String title;
  private final boolean anchored;
  private final List<Row> rows = new ArrayList<>();
  private final List<Button> footer = new ArrayList<>();
  private final long opened = System.currentTimeMillis();
  private final Widgets.Hover exitHover = new Widgets.Hover();
  private Runnable onClose = () -> {};
  private boolean closed;
  /** The open dropdown, drawn over the rows. */
  private Dropdown open;

  Popup(String title, boolean anchored) {
    this.title = title;
    this.anchored = anchored;
  }

  Popup onClose(Runnable r) {
    onClose = r;
    return this;
  }

  Popup row(Row r) {
    if (r != null) rows.add(r);
    return this;
  }

  Popup button(String label, boolean confirm, Runnable action) {
    footer.add(new Button(label, confirm, action, new Widgets.Hover()));
    return this;
  }

  boolean closed() {
    return closed;
  }

  /** Closes the popup without {@link #onClose}: its edits are dropped unsent (an in-game account switch). */
  void discard() {
    closed = true;
    Widgets.Search.blur();
  }

  /** Closes the popup once, running {@link #onClose}. */
  void close() {
    if (closed) return;
    closed = true;
    Widgets.Search.blur(); // EC.nQ: a field removed with focus clears the text-field flag
    onClose.run();
  }

  private float w() { return Gui.px(500); }

  private float h() {
    float h = Gui.px(50);
    if (anchored) h += Gui.px(8) * 3;
    for (Row r : rows) h += r.height();
    if (!footer.isEmpty()) h += Gui.px(50);
    return h;
  }

  /** Per tick, as the popups' {@code tick()} writes the live value back (ka_2/kb_2.tick). */
  void tick() {
    for (Row r : rows) r.tick();
  }

  void draw(Gui3Screen screen, int mx, int my) {
    float w = w(), h = h(), x = (Gui.width() - w) / 2, y = (Gui.height() - h) / 2, p = Gui.px(8), hh = Gui.px(50);
    // qh_1.p: a click outside, after 100 ms
    screen.click(0, 0, Gui.width(), Gui.height(), () -> {
      if (System.currentTimeMillis() > opened + 100) close();
    });
    screen.click(x, y, w, h, () -> {});
    Gui.round(x, y, w, h, Gui.px(5), Widgets.BG_SUPER_DARK);
    Gui.round(x, y, w, hh, Gui.px(5), 0, Gui.px(5), 0, Widgets.BG_DARK);
    Gui.outline(x, y, w, h, 1, Gui.px(5), Widgets.OUTLINE); // the container's outline goes over its children (live: #49494A at the top)
    Fonts.box(Fonts.Face.MENU, Gui.px(22), title, x + p, y, Gui.px(425), hh, 0, 0.5f, true, Widgets.WHITE);
    float eb = Gui.px(30), ex = x + w - p - eb, ey = y + (hh - eb) / 2;
    boolean overExit = Gui.inside(mx, my, ex, ey, eb, eb);
    Gui.round(ex, ey, eb, eb, Gui.px(5), Gui.lerp(Widgets.BUTTON, Widgets.BUTTON_HOVER, exitHover.update(overExit)));
    Gui.outline(ex, ey, eb, eb, 1, Gui.px(5), Widgets.OUTLINE);
    // exit-btn-icon: 18 x 18, margins left 3 (R) / right 2 (P), centred in the row
    Gui.textureFit("blc/textures/gui/icon/exit.png", ex + (eb - Gui.px(23)) / 2 + Gui.px(3), ey + (eb - Gui.px(18)) / 2, Gui.px(18), Gui.px(18), Widgets.WHITE);
    screen.click(ex, ey, eb, eb, this::close);
    float ry = y + hh + (anchored ? p * 2 : 0), inset = anchored ? p : 0;
    float rx = x + inset + p, rw = w - inset * 2 - p * 2;
    for (Row r : rows) {
      r.draw(this, screen, rx, ry, rw, mx, my);
      // an open dz_0 list is a child of its row, so the rows after it draw over it (live: the Cloak Shoulders toggle
      // shows on top of the open Cloak Type list)
      if (open != null && unwrap(r) == open) open.drawList(this, screen, mx, my);
      ry += r.height();
    }
    if (!footer.isEmpty()) {
      float fy = y + h - hh;
      Gui.round(x, fy, w, hh, 0, Gui.px(5), 0, Gui.px(5), Widgets.BG);
      float bw = Gui.px(150), bh = Gui.px(34), inner = w - p * 2, gap = (inner - bw * footer.size()) / footer.size();
      float bx = x + p + gap / 2;
      for (Button b : footer) {
        float by = fy + (hh - bh) / 2;
        if (b.confirm) Widgets.button(bx, by, bw, bh, b.label, Gui.px(18), b.hover, mx, my, Widgets.ACTIVE, Widgets.ACTIVE_HOVER, Widgets.WHITE);
        else Widgets.button(bx, by, bw, bh, b.label, Gui.px(18), b.hover, mx, my, Widgets.BUTTON, Widgets.BUTTON_HOVER, Widgets.WHITE);
        screen.click(bx, by, bw, bh, b.action);
        bx += bw + gap;
      }
    }
  }

  private static Row unwrap(Row r) {
    return r instanceof Spaced sp ? sp.inner : r;
  }

  private record Button(String label, boolean confirm, Runnable action, Widgets.Hover hover) {}

  /** One row of the popup. */
  abstract static class Row {
    float height() {
      return Gui.px(50);
    }

    void tick() {}

    /** Draws the row in the box {@code (x, y, w, 50)} (inside its margins; the padding is the row's). */
    abstract void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my);

    static void label(String text, float x, float y, float w) {
      label(text, x, y, w, 18);
    }

    /**
     * The row's label: {@code lite-popup-menu-label} (18 px), or 22 px ({@code popup-menu-label}, {@code a.NORMAL}) where
     * Badlion's lite class name is misspelt and only the base class applies (kb_2's {@code "lite-lite-popup-menu"}).
     */
    static void label(String text, float x, float y, float w, float size) {
      Fonts.box(Fonts.Face.MENU, Gui.px(size), text, x + Gui.px(8), y, Gui.px(484), Gui.px(50), 0, 0.5f, true, Widgets.WHITE);
    }
  }

  /** A label and a text at the right ({@code popup-menu-right-text}). */
  static Row text(String label, Supplier<String> right) {
    return text(label, 18, right);
  }

  static Row text(String label, float labelSize, Supplier<String> right) {
    return new Row() {
      @Override
      void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
        label(label, x, y, w, labelSize);
        Fonts.box(Fonts.Face.MENU, Gui.px(18), right.get(), x + Gui.px(8), y, w - Gui.px(16), Gui.px(50), 1, 0.5f, false, Widgets.WHITE);
      }
    };
  }

  /**
   * A {@code popup-menu-anchor-spaced} row of kh_2: its {@code -sub} child is 50 tall, so the row's line is taller than
   * its 34 px content box and everything in it sits 8 px lower than in a {@code -spaced-start} row (live: every
   * Companion Settings row 7-8 px below the cloak popup's).
   */
  static Row spaced(Row r) {
    return new Spaced(r);
  }

  private static final class Spaced extends Row {
    final Row inner;

    Spaced(Row inner) {
      this.inner = inner;
    }

    @Override
    void tick() {
      inner.tick();
    }

    @Override
    void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
      inner.draw(popup, screen, x, y + Gui.px(8), w, mx, my);
    }
  }

  /** An empty 50 px row (kh_2's {@code popup-menu-anchor-spaced} placeholder when there is no note). */
  static Row blank() {
    return new Row() {
      @Override
      void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {}
    };
  }

  /** A long label alone ({@code popup-menu-label-long}). */
  static Row note(String label) {
    return new Row() {
      @Override
      void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
        label(label, x, y, w);
      }
    };
  }

  /** A label and the {@code popup-menu-toggle} switch (44 x 22, IR.java:953). */
  static Row toggle(String label, boolean on, Consumer<Boolean> changed) {
    return new Row() {
      boolean value = on;
      final Widgets.Toggle toggle = new Widgets.Toggle(on);

      @Override
      void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
        label(label, x, y, w);
        float tw = Gui.px(44), th = Gui.px(22), tx = x + w - Gui.px(8) - tw, ty = y + (Gui.px(50) - th) / 2;
        toggle.set(value);
        toggle.draw(tx, ty, tw, th, false, value, mx, my);
        screen.click(tx, ty, tw, th, () -> {
          value = !value;
          changed.accept(value);
        });
      }
    };
  }

  /** A label and the {@code dz_0} dropdown ({@code popup-menu-dropdown}: 200 x 34). */
  static Row dropdown(String label, String[] names, int selected, IntConsumer changed) {
    return new Dropdown(label, names, selected, changed);
  }

  static final class Dropdown extends Row {
    private final String label;
    private final String[] names;
    private int selected;
    private final IntConsumer changed;
    private float dx, dy;

    Dropdown(String label, String[] names, int selected, IntConsumer changed) {
      this.label = label;
      this.names = names;
      this.selected = Math.max(0, selected);
      this.changed = changed;
    }

    @Override
    void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
      label(label, x, y, w);
      float dw = Gui.px(200), dh = Gui.px(34), p = Gui.px(8);
      dx = x + w - p - dw;
      dy = y + (Gui.px(50) - dh) / 2;
      // dz_0: dropdownColor, r5, normal outline; title 16 px at left + 8; the 14 x 8 chevron at right - 8
      Gui.round(dx, dy, dw, dh, Gui.px(5), 0x800F0F0F);
      Gui.outline(dx, dy, dw, dh, 1, Gui.px(5), Widgets.OUTLINE);
      Fonts.box(Fonts.Face.MENU, Gui.px(16), names[selected], dx + p, dy, dw - p * 3 - Gui.px(14), dh, 0, 0.5f, true, Widgets.WHITE);
      chevron(dx + dw - p - Gui.px(14), dy + (dh - Gui.px(8)) / 2, Gui.px(14), Gui.px(8), popup.open == this);
      screen.click(dx, dy, dw, dh, () -> popup.open = popup.open == this ? null : this);
    }

    /** {@code dropdown-sub}: dropdownSubColor, segments hover dropdownHoverColor, 1 px dividers {@code 0x1AFFFFFF}. */
    void drawList(Popup popup, Gui3Screen screen, int mx, int my) {
      float dw = Gui.px(200), dh = Gui.px(34), p = Gui.px(8);
      screen.click(0, 0, Gui.width(), Gui.height(), () -> popup.open = null); // any click closes the list
      Gui.round(dx, dy + dh, dw, dh * names.length, Gui.px(5), 0xBA1F1F1F);
      Gui.outline(dx, dy + dh, dw, dh * names.length, 1, Gui.px(5), Widgets.OUTLINE);
      for (int i = 0; i < names.length; i++) {
        float oy = dy + dh * (i + 1);
        if (Gui.inside(mx, my, dx, oy, dw, dh)) Gui.rect(dx, oy, dw, dh, 0xC2202020);
        if (i < names.length - 1) Gui.rect(dx, oy + dh - 1, dw, 1, 0x1AFFFFFF);
        Fonts.box(Fonts.Face.MENU, Gui.px(18), names[i], dx + p, oy, dw - p, dh, 0, 0.5f, false, Widgets.WHITE);
        int index = i;
        screen.click(dx, oy, dw, dh, () -> {
          popup.open = null;
          if (index != selected) {
            selected = index;
            changed.accept(index);
          }
        });
      }
    }
  }

  /** {@code av_0}'s chevron: down when closed, up when open. */
  static void chevron(float x, float y, float w, float h, boolean up) {
    net.minecraft.client.render.platform.GlStateManager.disableTexture();
    Gui.color(Widgets.WHITE);
    org.lwjgl.opengl.GL11.glLineWidth(Math.max(1, Gui.px(2)));
    org.lwjgl.opengl.GL11.glBegin(org.lwjgl.opengl.GL11.GL_LINE_STRIP);
    org.lwjgl.opengl.GL11.glVertex2f(x, up ? y + h : y);
    org.lwjgl.opengl.GL11.glVertex2f(x + w / 2, up ? y : y + h);
    org.lwjgl.opengl.GL11.glVertex2f(x + w, up ? y + h : y);
    org.lwjgl.opengl.GL11.glEnd();
    org.lwjgl.opengl.GL11.glLineWidth(1);
    net.minecraft.client.render.platform.GlStateManager.enableTexture();
  }

  /** A value change from a slider: {@code iq_0.a.slide}. */
  interface Slide {
    void slide(float value);
  }

  /**
   * {@code ir_0} in {@code lite-popup-menu-slider} (8 px tall, the row's full width; ir_0.java, style
   * {@code lite-transparent-slider}, IR.java:444): the track in {@code backgroundDarkColor}, the part left of the knob in
   * {@code sliderColor}, a white knob twice the height, the normal outline; while the knob is hovered or dragged, the
   * value ({@code DecimalFormat} with as many decimals as the step) in a box above it. Dragging maps the mouse over
   * {@code [x + h, x + w - h]} ({@code Gs}/{@code Gt}) and snaps to the step ({@code iq_0.aN}); the knob eases to the
   * value at 40/s ({@code aNE(0, 40)}).
   */
  static Row slider(float min, float max, float step, float value, Slide slide) {
    return new SliderRow(min, max, step, value, slide);
  }

  static final class SliderRow extends Row {
    private final float min, max, step;
    private float value;
    private final Slide slide;
    private boolean sliding;
    private final Tween knob;
    private final DecimalFormat format;

    SliderRow(float min, float max, float step, float value, Slide slide) {
      this.min = min;
      this.max = max;
      this.step = step;
      this.slide = slide;
      this.value = snap(value);
      knob = new Tween(fraction(), 40);
      int decimals = Math.max(0, new java.math.BigDecimal(Float.toString(step)).scale());
      format = new DecimalFormat(decimals == 0 ? "0" : "0." + "#".repeat(decimals));
    }

    private float fraction() {
      return (value - min) / (max - min);
    }

    /** {@code iq_0.aN}: clamp, then snap to the step from the minimum (5 decimals, half even). */
    private float snap(float v) {
      v = Math.max(min, Math.min(max, v));
      float s = min + Math.round((v - min) / step) * step;
      s = new java.math.BigDecimal(s).setScale(5, java.math.RoundingMode.HALF_EVEN).floatValue();
      return Math.max(min, Math.min(max, s));
    }

    @Override
    void tick() {
      knob.target(fraction());
    }

    @Override
    void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
      float p = Gui.px(8), sh = Gui.px(8), sx = x + p, sw = w - p * 2, sy = y + (Gui.px(50) - sh) / 2;
      if (sliding) {
        if (!Mouse.isButtonDown(0)) {
          sliding = false;
          slide.slide(value);
        } else {
          float f = Math.max(0, Math.min(1, (mx - (sx + sh)) / (sw - sh * 2)));
          float v = snap(min + (max - min) * f);
          if (v != value) {
            value = v;
            slide.slide(value);
          }
        }
      }
      knob.target(fraction());
      float t = knob.update(), kd = sh * 2, kx = sx + sh + t * (sw - sh * 2) - kd / 2, ky = sy - (kd - sh) / 2;
      Gui.round(sx, sy, sw, sh, Gui.px(5), Widgets.BG_DARK);
      Gui.round(sx, sy, kx + kd / 2 - sx, sh, Gui.px(5), Widgets.ACTIVE);
      Gui.round(kx, ky, kd, kd, kd / 2, Widgets.WHITE);
      boolean overKnob = Gui.inside(mx, my, kx, ky, kd, kd);
      if (overKnob || sliding) {
        String s = format.format(value);
        float size = Gui.px(18), tw = Fonts.width(Fonts.Face.MENU, size, s), pad = 4;
        float tx = kx + kd / 2 - tw / 2, ty = sy - kd - pad;
        float bx = tx - pad, by = ty - size / 2 - pad, bw = tw + pad * 2, bh = size + pad * 2;
        Gui.round(bx, by, bw, bh, Gui.px(5), Widgets.BG_DARK);
        Gui.outline(bx, by, bw, bh, 1, Gui.px(5), Widgets.OUTLINE);
        Fonts.box(Fonts.Face.MENU, size, s, bx, by, bw, bh, 0.5f, 0.5f, false, Widgets.WHITE);
      }
      Gui.outline(sx, sy, sw, sh, 1, Gui.px(5), Widgets.OUTLINE);
      // iq_0.ag: the track and 5 px below it, or the knob
      screen.click(sx, sy, sw, sh + 5, () -> sliding = true);
      screen.click(kx, ky, kd, kd, () -> sliding = true);
    }
  }

  /** A label and a one-line text field ({@code EI} in {@code popup-menu-input-field}, half the row). */
  static Row field(String label, String placeholder, String value, int maxLength, Consumer<String> changed) {
    return new Row() {
      final Widgets.Search field = new Widgets.Search(placeholder, maxLength, value);

      @Override
      void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
        label(label, x, y, w);
        // popup-menu-anchor-spaced-sub (50 % of the row's content) holding the field with margins 0/8 (IR.java:939, 958)
        float sub = (w - Gui.px(16)) * 0.5f, fw = sub - Gui.px(16), fh = Gui.px(34);
        float fx = x + w - Gui.px(8) - sub + Gui.px(8), fy = y + (Gui.px(50) - fh) / 2;
        field.draw(fx, fy, fw, fh, mx, my);
        screen.click(fx, fy, fw, fh, () -> field.click(fx, fy, fw, fh, mx, my));
        if (field.focused()) Popup.focus = (c, k) -> {
          if (field.key(c, k)) changed.accept(field.query());
        };
      }
    };
  }

  /**
   * {@code iw_0} in {@code popup-menu-slider} (22 px tall), kh_2's sliders: no fill, the normal outline, a white handle
   * 1.8 x the height wide with {@code slider.png} over it, the drawn value easing to the real one at 0.05 per ms
   * ({@code iw_0.Gy}, iw_0.java:20-49). Dragging and snapping as {@code iq_0} (over the full width).
   */
  static final class Handle {
    private final float min, max, step;
    private float value, shown;
    private long last = -1L;
    private boolean sliding;
    private final Slide slide;

    Handle(float min, float max, float step, float value, Slide slide) {
      this.min = min;
      this.max = max;
      this.step = step;
      this.value = this.shown = Math.max(min, Math.min(max, value));
      this.slide = slide;
    }

    void draw(Gui3Screen screen, float x, float y, float w, float h, int mx) {
      if (sliding) {
        if (!Mouse.isButtonDown(0)) sliding = false;
        else {
          float f = Math.max(0, Math.min(1, (mx - x) / w));
          float v = min + Math.round((min + (max - min) * f - min) / step) * step;
          v = Math.max(min, Math.min(max, new java.math.BigDecimal(v).setScale(5, java.math.RoundingMode.HALF_EVEN).floatValue()));
          if (v != value) {
            value = v;
            slide.slide(v);
          }
        }
      }
      long now = System.nanoTime();
      float dt = last == -1L ? 0 : (now - last) / 1.0e6f;
      last = now;
      shown += (value - shown) * Math.min(1.0f, dt * 0.05f);
      float hw = h * 1.8f, hx = x + (w - hw) * (shown - min) / (max - min);
      Gui.round(hx, y, hw, h, Gui.px(5), Widgets.WHITE);
      Gui.texture("blc/textures/gui/icon/slider.png", hx, y, hw, h, Widgets.WHITE);
      Gui.outline(x, y, w, h, 1, Gui.px(5), Widgets.OUTLINE);
      screen.click(x, y, w, h + 5, () -> sliding = true);
    }
  }

  /**
   * A {@code popup-menu-anchor-spaced} row with a slider (kh_2): the label, the slider ({@code fraction} of the row's
   * content: 0.5 in {@code -sub}, 0.35 in {@code -sub-small}) and its value text with two trailing spaces, spread with
   * SPACE_BETWEEN (measured live: Tag Scale's slider starts 49 px after its label at 1280).
   */
  static Row handleSlider(String label, float fraction, float min, float max, float value, Slide slide, Supplier<String> text) {
    return new Row() {
      final Handle handle = new Handle(min, max, 0.01f, value, slide);

      @Override
      void draw(Popup popup, Gui3Screen screen, float x, float y, float w, int mx, int my) {
        // kh_2: the label is lite-popup-menu-label (18 px), the value only popup-menu-label (22 px; audit 17 A5-M5).
        float size = Gui.px(18), valueSize = Gui.px(22), cx = x + Gui.px(8), cw = w - Gui.px(16);
        String t = text.get() + "  ";
        float lw = Fonts.width(Fonts.Face.MENU, size, label), tw = Fonts.width(Fonts.Face.MENU, valueSize, t);
        float sw = cw * fraction, gap = Math.max(0, (cw - lw - sw - tw) / 2), sh = Gui.px(22);
        Fonts.box(Fonts.Face.MENU, size, label, cx, y, lw + 1, Gui.px(50), 0, 0.5f, false, Widgets.WHITE);
        handle.draw(screen, cx + lw + gap, y + (Gui.px(50) - sh) / 2, sw, sh, mx);
        Fonts.box(Fonts.Face.MENU, valueSize, t, cx + cw - tw, y, tw + 1, Gui.px(50), 0, 0.5f, false, Widgets.WHITE);
      }
    };
  }

  /** The focused text field's key handler, set while drawing. */
  static KeyHandler focus;

  interface KeyHandler {
    void key(char c, int key);
  }
}
