package blcosmetics.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Badlion's notifications ({@code NG} -> {@code iq_2}, research/src/net/badlion/a/iq_2.java, with elements
 * {@code gp_0}, gp_0.java): lite element ({@code backgroundDarkColor}, r5, normal outline: Badlion's defaults Rounded and
 * Outline on, position Bottom Right; de_1.java:101-103), at least 400 wide and 100 tall, margin 8 (IR.java:703-715): the
 * 40 px type icon (margin 0/16, tinted by {@code aHI.a}), the text column (title 22 px truncated, text 18 px secondary
 * wrapped, both 250 px wide), the 30 px exit button. A notification slides in from the right edge
 * ({@code aNE(0, 10)} to 1), stays {@code duration} ms (5000 by default, {@code aHJ.cBj}), slides out and is removed;
 * the newest is at the bottom of the column. They draw over the game and over menus, as Badlion's notification menu does.
 */
public final class Toasts {
  private Toasts() {}

  /** {@code aHI.a}: the icon and its tint. */
  public enum Kind {
    ERROR("blc/textures/gui/icon/error_alert.png", 0xFFDC4040),
    WARNING("blc/textures/gui/icon/error_alert.png", 0xFFF4B12A),
    SUCCESS("blc/textures/gui/icon/success_alert.png", 0xFF00CC36),
    INFO("blc/textures/gui/icon/info_alert.png", 0xFF1DC3FF);

    final String icon;
    final int tint;

    Kind(String icon, int tint) {
      this.icon = icon;
      this.tint = tint;
    }
  }

  private static final class Toast {
    final Kind kind;
    final String title, text;
    final long duration;
    final Tween slide = new Tween(0, 10);
    long shown = -1L;
    boolean leaving;
    final Widgets.Hover exit = new Widgets.Hover();

    Toast(Kind kind, String title, String text, long duration) {
      this.kind = kind;
      this.title = title;
      this.text = text;
      this.duration = duration;
      slide.target(1);
    }
  }

  private static final List<Toast> TOASTS = new ArrayList<>();

  /** {@code NG.a(aHJ...a(WARNING))}: the warning Badlion shows when a cosmetic call fails. Any thread. */
  public static void warning(String title, String text) {
    show(Kind.WARNING, title, text, 5000L);
  }

  public static void show(Kind kind, String title, String text, long duration) {
    net.minecraft.client.Minecraft.getInstance().executeTask(() -> {
      if (blcosmetics.ModSwitch.on) TOASTS.add(new Toast(kind, title, text, duration));
    });
  }

  /** Switched off ({@link blcosmetics.ModSwitch}): every notification goes (client thread). */
  public static void clear() {
    TOASTS.clear();
    EXITS.clear();
  }

  /** The column's boxes from the last draw, for clicks on the exit buttons. */
  private static final List<float[]> EXITS = new ArrayList<>();

  /** A press at the mouse: true when it closed a notification. */
  static boolean press(int mx, int my) {
    for (int i = 0; i < EXITS.size() && i < TOASTS.size(); i++) {
      float[] b = EXITS.get(i);
      if (Gui.inside(mx, my, b[0], b[1], b[2], b[3])) {
        Toast t = TOASTS.get(i);
        t.leaving = true;
        t.slide.target(0);
        return true;
      }
    }
    return false;
  }

  /** Draws the column (call inside {@link Gui#begin}). Render thread. */
  static void draw() {
    EXITS.clear();
    if (TOASTS.isEmpty()) return;
    int mx = Gui.mouseX(), my = Gui.mouseY();
    long now = System.currentTimeMillis();
    float m = Gui.px(8), w = Gui.px(400), h = Gui.px(100), y = Gui.height() - m;
    for (int i = TOASTS.size() - 1; i >= 0; i--) {
      Toast t = TOASTS.get(i);
      if (t.shown == -1L) t.shown = now;
      if (!t.leaving && now > t.shown + t.duration) {
        t.leaving = true;
        t.slide.target(0);
      }
      float s = t.slide.update();
      if (t.leaving && s == 0) {
        TOASTS.remove(i);
        continue;
      }
      y -= h;
      float home = Gui.width() - m - w, x = Gui.width() - (Gui.width() - home) * s; // gp_0.a: from the right edge
      Gui.round(x, y, w, h, Gui.px(5), Widgets.BG_DARK);
      Gui.outline(x, y, w, h, 1, Gui.px(5), Widgets.OUTLINE);
      float icon = Gui.px(40), ix = x + Gui.px(16);
      Gui.textureFit(t.kind.icon, ix, y + (h - icon) / 2, icon, icon, t.kind.tint);
      float tx = ix + icon + Gui.px(16) + Gui.px(8), title = Gui.px(22), small = Gui.px(18), p = Gui.px(8);
      float lt = Fonts.lineHeight(Fonts.Face.MENU, title), ls = Fonts.lineHeight(Fonts.Face.MENU, small);
      Fonts.box(Fonts.Face.MENU, title, t.title, tx, y + p, Gui.px(250), lt, 0, 0, true, Widgets.WHITE);
      float ty = y + p + lt + Gui.px(4);
      for (String line : wrap(t.text, small, Gui.px(250))) { // the text element wraps at its 250 px max width (live)
        Fonts.box(Fonts.Face.MENU, small, line, tx, ty, Gui.px(250), ls, 0, 0, false, Widgets.SECONDARY);
        ty += ls;
      }
      float eb = Gui.px(30), ex = x + w - p - eb, ey = y + p;
      Gui.round(ex, ey, eb, eb, Gui.px(5), Gui.lerp(Widgets.BUTTON, Widgets.BUTTON_HOVER, t.exit.update(Gui.inside(mx, my, ex, ey, eb, eb))));
      Gui.outline(ex, ey, eb, eb, 1, Gui.px(5), Widgets.OUTLINE);
      Gui.textureFit("blc/textures/gui/icon/exit.png", ex + (eb - Gui.px(23)) / 2 + Gui.px(3), ey + (eb - Gui.px(18)) / 2, Gui.px(18), Gui.px(18), Widgets.WHITE);
      EXITS.add(0, new float[] {ex, ey, eb, eb});
      y -= m;
    }
  }

  /** Word wrap at {@code width} ({@code ah_0}'s line breaking). */
  private static List<String> wrap(String text, float size, float width) {
    List<String> out = new ArrayList<>();
    StringBuilder line = new StringBuilder();
    for (String word : text.split(" ")) {
      String next = line.length() == 0 ? word : line + " " + word;
      if (line.length() > 0 && Fonts.width(Fonts.Face.MENU, size, next) > width) {
        out.add(line.toString());
        line.setLength(0);
        line.append(word);
      } else {
        line.setLength(0);
        line.append(next);
      }
    }
    if (line.length() > 0) out.add(line.toString());
    return out;
  }

  /** In game (no gui3 menu open): the column over the frame, from the end of {@code GameRenderer.render}. */
  public static void drawOverlay() {
    if (TOASTS.isEmpty() || net.minecraft.client.Minecraft.getInstance().screen instanceof Gui3Screen) return;
    // At the tail of the frame: leave blending and culling as the frame had them (audit 17 A5-I2).
    boolean blend = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
    boolean cull = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_CULL_FACE);
    Gui.begin();
    try {
      draw();
    } finally {
      Gui.end();
      if (!blend) net.minecraft.client.render.platform.GlStateManager.disableBlend();
      if (cull) net.minecraft.client.render.platform.GlStateManager.enableCull();
    }
  }
}
