package blcosmetics.ui;

/**
 * Badlion's hover tooltip {@code IJ}/{@code II} (research/src/net/badlion/a/IJ.java) with direction {@code DOWN}, as
 * the cards and tiles use it: counted in client ticks while the element is hovered, it shows once the count passes 5
 * ({@code IJ.tick}, IJ.java:60-75) and hides when the mouse leaves the element or moves more than 10 px from where it
 * appeared. It sits above the element, centred, 14 px away ({@code GD}, IJ.java:139-148), kept inside the window
 * (IJ.java:173-184), and appears with {@code yz_1(300, 100)} (opacity over 300 ms after 100 ms) and {@code yx_1(CENTER,
 * 150, 8)} (a clip growing from the centre over 150 ms, 8 px larger than the box). Style {@code hover-tooltip}
 * (IR.java:449): padding 4/8, {@code tooltipData} fill {@code #D01F1F1F}, outline {@code #4D0F0F0F}, r5, text 18 px.
 */
final class Tooltip {
  private Tooltip() {}

  private static String text;
  private static float ex, ey, ew, eh;
  /** Hovered this frame (set while drawing, read by the next tick). */
  private static boolean hovered;
  private static int ticks;
  private static int shownX = -1, shownY = -1;
  private static long shownAt = -1L;

  /** Called while drawing for the element under the mouse. */
  static void hover(String t, float x, float y, float w, float h) {
    if (!t.equals(text) || x != ex || y != ey) {
      text = t;
      ticks = 0;
      shownAt = -1L;
      shownX = shownY = -1;
    }
    ex = x;
    ey = y;
    ew = w;
    eh = h;
    hovered = true;
  }

  /** Once per client tick. */
  static void tick() {
    int mx = Gui.mouseX(), my = Gui.mouseY();
    boolean moved = shownX != -1 && (long) (mx - shownX) * (mx - shownX) + (long) (my - shownY) * (my - shownY) > 100;
    if (hovered && !moved) {
      ticks++;
      if (ticks > 5 && shownAt == -1L) {
        shownAt = System.currentTimeMillis();
        shownX = mx;
        shownY = my;
      }
    } else {
      text = null;
      ticks = 0;
      shownAt = -1L;
      shownX = shownY = -1;
    }
    hovered = false;
  }

  static void draw() {
    boolean wasHovered = hovered;
    if (text == null || shownAt == -1L || !wasHovered) return;
    float size = Gui.px(18), pad = Gui.px(8), vpad = Gui.px(4);
    float w = Fonts.width(Fonts.Face.MENU, size, text) + pad * 2;
    float h = Fonts.lineHeight(Fonts.Face.MENU, size) + vpad * 2;
    float x = ex + ew / 2 - w / 2, y = ey - h - 14;
    if (x + w > Gui.width()) x = ex - w / 2;
    else if (x < 0) x = 0;
    if (y + h > Gui.height()) y = ey - h / 2;
    else if (y < 0) y = 0;
    long age = System.currentTimeMillis() - shownAt;
    float alpha = Math.max(0, Math.min(1, (age - 100) / 300.0f)), grow = Math.min(1, age / 150.0f);
    float cx = x - 8, cy = y - 8, cw = w + 16, ch = h + 16;
    Gui.pushClip(cx + cw / 2 * (1 - grow), cy + ch / 2 * (1 - grow), cw * grow, ch * grow);
    Gui.round(x, y, w, h, Gui.px(5), fade(0xD01F1F1F, alpha));
    Gui.outline(x, y, w, h, 1, Gui.px(5), fade(0x4D0F0F0F, alpha));
    Fonts.box(Fonts.Face.MENU, size, text, x, y, w, h, 0.5f, 0.5f, false, fade(Widgets.WHITE, alpha));
    Gui.popClip();
  }

  private static int fade(int argb, float a) {
    return Math.round((argb >>> 24) * a) << 24 | argb & 0xFFFFFF;
  }
}
