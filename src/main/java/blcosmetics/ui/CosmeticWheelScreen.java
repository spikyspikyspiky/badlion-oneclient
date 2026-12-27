package blcosmetics.ui;

import blcosmetics.emote.EmoteMenus;

/**
 * Badlion's cosmetic wheel {@code kr_2} (research/src/net/badlion/a/kr_2.java) as the emote wheel {@code kw_2} or the
 * spray wheel {@code ky_2} ({@link MenuKind}), its wheel widget {@code cq_0}, paged slots {@code ck_0} and slot
 * element {@code ci_0}, with the theme values of {@code IR}/{@code JA} (styles IR.java:1583-1603). 575 x 575 px,
 * centred; the four layers drawn at their texture size times {@code height / 1150}; six 60-degree sectors from the top,
 * clockwise, hit between radius 220 and 575 (x height/1150); a click or a slot key (default 1-6) runs the slot
 * ({@code am}: plays the emote if owned and not locked, or picks the spray) and closes; 100 ms open.
 */
public final class CosmeticWheelScreen extends Gui3Screen {
  // Theme (IR.h / JA.h): containerLightColor, backgroundDarkColor, activeTabColor, activeTabHoverColor, outline, buttons.
  static final int CONTAINER_LIGHT = 0x330F0F0F, BG_DARK = 0xC2202020, ACTIVE = 0xFF1DC3FF, ACTIVE_HOVER = 0xFF30C8FF;
  static final int OUTLINE = 0x33FFFFFF, BUTTON = 0x330F0F0F, BUTTON_HOVER = 0x33FFFFFF, WHITE = 0xFFFFFFFF;
  static final String TEX = "blc/textures/menu/emote/";
  /** {@code cq_0.aP}: slot box origins as fractions of the wheel; each box is a third of the wheel. */
  static final float[][] SLOT = {{0.33333334f, -0.033333335f}, {0.6333333f, 0.18333334f}, {0.61333334f, 0.5f},
      {0.33333334f, 0.68333334f}, {0.05333333f, 0.5f}, {0.033333335f, 0.18333334f}};
  /** {@code cq_0.aQ}: number buttons. */
  static final float[][] NUMBER = {{0.475f, 0.24f}, {0.68f, 0.36f}, {0.68f, 0.59f}, {0.475f, 0.71f}, {0.273f, 0.59f}, {0.273f, 0.36f}};

  private final MenuKind kind;
  private int page = 1;
  private final Tween menuHover = new Tween(0, 10), wheelHover = new Tween(0, 10);

  public CosmeticWheelScreen(MenuKind kind) {
    super(100);
    this.kind = kind;
  }

  public MenuKind kind() {
    return kind;
  }

  @Override
  public void init() {
    super.init();
    kind.validate(); // kr_2.open -> Cy.validate()
  }

  private static float wheelSize() {
    return Gui.px(575);
  }

  private static float wx() {
    return (Gui.width() - wheelSize()) / 2.0f;
  }

  private static float wy() {
    return (Gui.height() - wheelSize()) / 2.0f;
  }

  /** {@code ck_0.aN}: the slot index for sector n on the current page. */
  private int slotIndex(int n) {
    return n + (page - 1) * 6;
  }

  private int pages() {
    return Math.max(1, (int) Math.ceil(kind.count() / 6.0));
  }

  /** {@code cq_0.U}: the sector under the mouse, or -1. */
  static int sector(float mx, float my, float x, float y, float size) {
    float cx = x + size / 2.0f, cy = y + size / 2.0f, dx = mx - cx, dy = my - cy;
    double d = dx * dx + dy * dy;
    float f = size / 1150.0f;
    double outer = f * 575.0f, inner = f * 220.0f;
    if (d < inner * inner || d > outer * outer) return -1;
    double deg = Math.toDegrees(Math.atan2(dy, dx)) + 120.0;
    while (deg < 0.0) deg += 360.0;
    return (int) Math.floor(deg / 60.0);
  }

  @Override
  protected void draw(int mx, int my, float partial) {
    float s = wheelSize(), x = wx(), y = wy();
    drawWheel(x, y, s);
    int hovered = sector(mx, my, x, y, s);
    for (int i = 0; i < 6; i++) {
      String id = kind.slot(slotIndex(i));
      drawSlot(kind, x, y, s, i, id, kind.title(id), hovered == i);
      drawNumber(x, y, s, i, String.valueOf(slotIndex(i) + 1));
    }
    drawCenter(x + s / 3.0f, y + s / 3.0f, s / 3.0f, mx, my);
  }

  /** {@code cq_0.a(IR)} (cq_0.java:46-72): the four layers, each at its texture size x height/1150, centred. */
  static void drawWheel(float x, float y, float s) {
    float f = s / 1150.0f, cx = x + s / 2.0f, cy = y + s / 2.0f;
    String[] names = {"white-background", "lines", "white-center", "blue-outline"};
    int[] colors = {CONTAINER_LIGHT, BG_DARK, BG_DARK, ACTIVE};
    for (int i = 0; i < 4; i++) {
      String path = TEX + names[i] + ".png";
      int[] size = Gui.size(path);
      if (size == null) continue;
      float w = size[0] * f, h = size[1] * f;
      Gui.texture(path, cx - w / 2.0f, cy - h / 2.0f, w, h, colors[i]);
    }
  }

  /**
   * One slot ({@code ci_0} in its {@code cq_0} third): the element is 52.174% of the box, centred; the icon is 85% of
   * it, centred horizontally; the name below is the element's width x 10%, centred, top-aligned, truncated. Hover tints
   * the icon {@code activeTabHoverColor} and the name {@code activeTabColor} ({@code cosmetic-wheel-hovered}).
   */
  static void drawSlot(MenuKind kind, float x, float y, float s, int i, String id, String title, boolean hovered) {
    float box = s / 3.0f, bx = x + SLOT[i][0] * s, by = y + SLOT[i][1] * s;
    float el = box * 0.52174f, ex = bx + (box - el) / 2.0f, ey = by + (box - el) / 2.0f;
    float icon = el * 0.85f;
    if (!id.isEmpty()) kind.icon(id, ex + (el - icon) / 2.0f, ey, icon, hovered ? ACTIVE_HOVER : WHITE);
    // cosmetic-wheel-name has no font: jm_0's default, Roboto Regular 18 (jm_0.Jn()).
    Fonts.box(Fonts.Face.MENU, Gui.px(18), title, ex, ey + icon, el, el * 0.1f, 0.5f, 0.0f, true, hovered ? ACTIVE : WHITE);
  }

  /** {@code ek_2.a(Emote)}: {@code slideout/emotes/icons/<id>.png} (100 x 100), else the generic emote icon. */
  static String iconPath(String id) {
    String path = "blc/textures/slideout/emotes/icons/" + id + ".png";
    return Gui.size(path) != null ? path : "blc/textures/slideout/emotes/emote-icon.png";
  }

  /** The 30 x 30 number button ({@code AO} with {@code cosmetic-wheel-button}); label size round(0.7 x height / scale). */
  static void drawNumber(float x, float y, float s, int i, String label) {
    float b = Gui.px(30), bx = x + NUMBER[i][0] * s, by = y + NUMBER[i][1] * s;
    Gui.round(bx, by, b, b, Gui.px(5), BUTTON);
    Gui.outline(bx, by, b, b, 1, Gui.px(5), OUTLINE);
    float size = Math.round(b * 0.7f / Gui.scale()) * Gui.scale();
    Fonts.box(Fonts.Face.MENU, size, label, bx, by, b, b, 0.5f, 0.5f, false, WHITE);
  }

  /** The centre third ({@code kr_2} children, IR.java:1594-1602): logo, Menu/Wheel buttons, page navigation. */
  private void drawCenter(float x, float y, float s, int mx, int my) {
    // Logo container: 100% x 30%, margin-top 30, row centred; logo 175 x 50, v-centred. Measured live: gui3 takes the
    // percentage of the parent's height after the element's own margin, (s - 30) x 0.3.
    float ly = y + Gui.px(30), lh = (s - Gui.px(30)) * 0.3f;
    float logoW = Gui.px(175), logoH = Gui.px(50);
    drawWheelLogo(x + (s - logoW) / 2.0f, ly + (lh - logoH) / 2.0f, logoW, logoH, Gui.px(22));
    // Keybinds container: 100% x 25%, row; two 82 x 30 buttons, each centred in half (auto margins).
    float ky = ly + lh, kh = s * 0.25f, bw = Gui.px(82), bh = Gui.px(30);
    float menuX = x + (s / 2.0f - bw) / 2.0f, wheelX = x + s / 2.0f + (s / 2.0f - bw) / 2.0f, by = ky + (kh - bh) / 2.0f;
    // the key boxes show the bound keys (kr_2: Cy's binds), not fixed letters (A4-M14)
    menuButton(menuX, by, bw, bh, "Menu", blcosmetics.BadlionConfig.keyName(kind.menuKey()), menuHover, Gui.inside(mx, my, menuX, by, bw, bh));
    menuButton(wheelX, by, bw, bh, "Wheel", blcosmetics.BadlionConfig.keyName(kind.wheelKey()), wheelHover, Gui.inside(mx, my, wheelX, by, bw, bh));
    // Navigation (GE, 140 x 28, centred, margin-top 8).
    float nw = Gui.px(140), nh = Gui.px(28), nx = x + (s - nw) / 2.0f, ny = ky + kh + Gui.px(8);
    PageNav.draw(nx, ny, nw, nh, page, pages(), mx, my);
  }

  /** {@code fl_0}: icon 20% x 100% (fit to width, v-centred, margin-right 8), "BADLION CLIENT" in Fjalla One, centred. */
  static void drawLogo(float x, float y, float w, float h, float textSize) {
    String path = "blc/textures/gui/bl-logo-small.png";
    int[] size = Gui.size(path);
    // The menus' header logo (center-menu-logo, 200 x 45): measured live as 20% of (w - 16); its text aligns at (0, 0).
    float iw = (w - Gui.px(16)) * 0.2f, ih = size == null ? h : iw * size[1] / size[0];
    Gui.texture(path, x, y + (h - ih) / 2.0f, iw, ih, WHITE);
    float tx = x + iw + Gui.px(8);
    Fonts.box(Fonts.Face.FJALLA_ONE, textSize, "BADLION CLIENT", tx, y, x + w - tx, h, 0.5f, 0.5f, false, WHITE);
  }

  /**
   * The wheel's logo ({@code fl_0("abstract-cosmetic-wheel")}, 175 x 50; IR.java:445-447, 1596): the icon element is
   * 20 % of the logo's width after its own 8 px right margin (gui3 takes a percentage after the element's margin, as the
   * logo container's height above), the image keeps the texture's aspect inside it ({@code ae_0} HORIZONTAL:
   * height = width x 90/78) and is drawn at whole pixels ({@code gi_1.a((int) x, (int) y, ...)}, ae_0.java:131-166). The
   * text element is as wide as its text ({@code kg_0}), so its HALF alignment doesn't move it: it starts right after the
   * margin. (Measured live: icon 33 x 39 and text 2 px left of a centred one.)
   */
  private static void drawWheelLogo(float x, float y, float w, float h, float textSize) {
    String path = "blc/textures/gui/bl-logo-small.png";
    int[] size = Gui.size(path);
    float iw = (w - Gui.px(8)) * 0.2f, ih = size == null ? h : iw * size[1] / size[0];
    Gui.texture(path, (int) x, (int) (y + (h - ih) / 2.0f), iw, ih, WHITE);
    float tx = x + iw + Gui.px(8);
    Fonts.box(Fonts.Face.FJALLA_ONE, textSize, "BADLION CLIENT", tx, y, x + w - tx, h, 0.0f, 0.5f, false, WHITE);
  }

  /** {@code abstract-cosmetic-wheel-menu-button} (82 x 30): label 16 px at left+4, the key box 20 x 20 at right-4. */
  private static void menuButton(float x, float y, float w, float h, String label, String key, Tween hover, boolean over) {
    hover.target(over ? 1 : 0);
    Gui.round(x, y, w, h, Gui.px(5), Gui.lerp(BUTTON, BUTTON_HOVER, hover.update()));
    Gui.outline(x, y, w, h, 1, Gui.px(5), OUTLINE);
    Fonts.box(Fonts.Face.MENU, Gui.px(16), label, x + Gui.px(4), y, w, h, 0.0f, 0.5f, false, WHITE);
    float k = Gui.px(20), kx = x + w - Gui.px(4) - k, ky = y + (h - k) / 2.0f;
    KeyBox.draw(kx, ky, k, key);
  }

  @Override
  protected void press(int mx, int my, int button) {
    if (button != 0) return;
    float s = wheelSize(), x = wx(), y = wy(), c = s / 3.0f;
    int n = sector(mx, my, x, y, s);
    if (n >= 0) {
      play(slotIndex(n));
      return;
    }
    float ky = y + c + Gui.px(30) + (c - Gui.px(30)) * 0.3f, kh = c * 0.25f, bw = Gui.px(82), bh = Gui.px(30), by = ky + (kh - bh) / 2.0f;
    float menuX = x + c + (c / 2.0f - bw) / 2.0f, wheelX = x + c + c / 2.0f + (c / 2.0f - bw) / 2.0f;
    if (Gui.inside(mx, my, menuX, by, bw, bh)) {
      EmoteMenus.openMenu(kind); // qB: open the Emotes / Spray menu
      return;
    }
    if (Gui.inside(mx, my, wheelX, by, bw, bh)) {
      close(); // qA: close the wheel
      return;
    }
    float nw = Gui.px(140), nh = Gui.px(28), nx = x + c + (c - nw) / 2.0f, ny = ky + kh + Gui.px(8);
    int p = PageNav.click(nx, ny, nw, nh, page, pages(), mx, my);
    if (p != page) page = p;
  }

  /** {@code am(n)} ({@link MenuKind#activate}), then every menu closes. */
  private void play(int slot) {
    kind.activate(slot);
    close();
  }

  /**
   * A slot key while the wheel is open ({@code kr_2.a(char, int, ...)}, kr_2.java:80-93: the key bound to slot n,
   * {@code Cy.R(n).aa(key)}): the OneConfig binds Emote 1-6 / Spray 1-6 call this ({@link EmoteMenus#slotKey}).
   */
  public void slotKey(int n) {
    play(slotIndex(n));
  }
}
