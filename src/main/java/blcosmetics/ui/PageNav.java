package blcosmetics.ui;

/**
 * Page navigation {@code GE} with three page buttons ({@code new GE(false, 3)}, GE.java): a back arrow, three square
 * page buttons {@code gy_0} and a forward arrow in a row, each as tall as the bar and square; outlines
 * {@code page-button-element(-prev/-next)} (IR.java:459-468). The current page's number is {@code activeTabColor},
 * pages past the last are {@code secondaryTextColor} and can't be clicked; arrows are white when they can move and
 * #808080 when not.
 */
final class PageNav {
  private PageNav() {}

  private static final int SECONDARY = 0x80FFFFFF, UNCLICKABLE = 0xFF808080;

  static void draw(float x, float y, float w, float h, int page, int pages, int mx, int my) {
    float c = w / 5.0f; // five cells across the bar (140 / 5 = 28 on the wheel, 125 / 5 = 25 in the menu, live)
    Gui.round(x, y, c, h, Gui.px(5), 0, Gui.px(5), 0, CosmeticWheelScreen.BUTTON);
    Gui.outline(x, y, c, h, 1, 0, CosmeticWheelScreen.OUTLINE);
    float icon = Math.min(c, h) * 0.8f;
    Gui.texture("blc/textures/gui/icon/page-left.png", x + (c - icon) / 2, y + (h - icon) / 2, icon, icon, page > 1 ? CosmeticWheelScreen.WHITE : UNCLICKABLE);
    for (int i = 1; i <= 3; i++) {
      float bx = x + c * i;
      Gui.rect(bx, y, c, h, CosmeticWheelScreen.BUTTON);
      Gui.outline(bx, y, c, h, 1, 0, CosmeticWheelScreen.OUTLINE);
      int color = i == page ? CosmeticWheelScreen.ACTIVE : i > pages ? SECONDARY : CosmeticWheelScreen.WHITE;
      // gy_0.a(IR): x centred, y = top + h/2 - size/2 - 1, baseline + ascent.
      float size = Gui.px(18); // page-button-element has no font: the 18 px default
      String label = String.valueOf(i);
      float tw = Fonts.width(Fonts.Face.MENU, size, label);
      Fonts.draw(Fonts.Face.MENU, size, label, bx + c / 2 - tw / 2, y + h / 2 - size / 2 - 1, color);
    }
    float nx = x + c * 4;
    Gui.round(nx, y, c, h, 0, Gui.px(5), 0, Gui.px(5), CosmeticWheelScreen.BUTTON);
    Gui.outline(nx, y, c, h, 1, 0, CosmeticWheelScreen.OUTLINE);
    Gui.texture("blc/textures/gui/icon/page-right.png", nx + (c - icon) / 2, y + (h - icon) / 2, icon, icon, page < pages ? CosmeticWheelScreen.WHITE : UNCLICKABLE);
  }

  /** The page after a click at (mx, my): arrows step, numbers jump, unreachable pages are ignored. */
  static int click(float x, float y, float w, float h, int page, int pages, int mx, int my) {
    float c = w / 5.0f;
    if (!Gui.inside(mx, my, x, y, c * 5, h)) return page;
    int cell = (int) ((mx - x) / c);
    if (cell == 0) return Math.max(1, page - 1);
    if (cell == 4) return Math.min(pages, page + 1);
    return cell <= pages ? cell : page;
  }
}
