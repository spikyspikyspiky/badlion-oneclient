package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import blcosmetics.Catalog;
import blcosmetics.Category;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.account.Account;
import blcosmetics.account.Cosmetic;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.lwjgl.input.Mouse;

/**
 * Badlion's cosmetics menu: "Your Cosmetics" ({@code jx_1}, research/src/net/badlion/a/jx_1.java) with its cards
 * ({@code BK}) and preview ({@code BW}/{@code aFA}), and the Store's Featured ({@code jj_1}), Cosmetics ({@code ji_1})
 * and Premium ({@code jk_1}) tabs. Layout from the theme's class rules (IR.java:1643-1655, 3059-3110; margins are
 * top/right/bottom/left as {@code gm_1.i} sets them): the root is the screen with 16 px padding; the main container has
 * the 60 px header (logo, Store / Your Cosmetics tabs, search, exit). Every scroll container keeps
 * {@link Scroll#reserve} out of its content for the bar. Buying only opens store.badlion.net in the browser, as Badlion
 * does. Equip toggles call {@link Account#toggle} (Badlion's {@code BK.a}: enable/disable); a card's settings button runs
 * {@link CosmeticPopups#of} ({@code BK.D}); its colour wheel opens the {@link ColorPicker} ({@code AY}). Clicks and the
 * wheel go to what was drawn under the mouse ({@link Gui3Screen#click}).
 */
public final class CosmeticsScreen extends Gui3Screen {
  private enum Tab { YOURS, FEATURED, STORE, PREMIUM }

  private Tab tab;
  private Category category = Category.OTHER;
  private Category storeCategory = Category.OTHER;
  private final Widgets.Search search = new Widgets.Search();
  private final Scroll leftScroll = new Scroll(), gridScroll = new Scroll(), hotScroll = new Scroll();
  /** Your Cosmetics' viewer ({@code new BW(f, true)}, with the drag physics) and the Store's ({@code new BW()}, none; N5). */
  private final Preview preview = new Preview(true), storePreview = new Preview(false);
  /** Each card's own preview particles ({@code bx.ZQ.cys}), while the screen is open. */
  private static final java.util.Map<String, blcosmetics.render.particle.PreviewParticles> CARD_PARTICLES = new java.util.HashMap<>();

  /**
   * {@code bx.tick} → {@code aFx.tick} for every card, and the viewers' {@code BW.tick}: their particles move (A5-M3).
   * Static for the cards' shared particle lists; the badlionDiff harness calls it too.
   */
  public static void tickCards() {
    for (blcosmetics.render.particle.PreviewParticles p : CARD_PARTICLES.values()) p.tick();
  }
  private final Map<Object, Widgets.Hover> hovers = new HashMap<>();
  private final Map<Cosmetic, Widgets.Toggle> toggles = new HashMap<>();
  /** {@code jx_1.BN} / {@code ji_1.BN}: the card picked for the preview. */
  private Cosmetic selected;
  /** {@code zn_1(50, 4)} / {@code zn_1(30, 4)}: cards shown so far in the lazy grid, and whether its last one was in view. */
  private int shown = 50;
  private boolean lastInView;
  private int listSize;
  private Popup popup;
  private ColorPicker picker;
  /** {@code Account.version()} the Your Cosmetics list was built from (A4-L17: an account switch rebuilds it). */
  private int builtVersion = -1;
  /**
   * {@code Account.generation()} when the menu opened. An in-game account switch since then discards an open popup or
   * colour picker unsent: their edits were for the old account's item, and sending them would change the new
   * account's (Badlion has no in-game switch; its restart closes the menu).
   */
  private int generation = BadlionCosmetics.ACCOUNT.generation();

  /** @param store open on the Store (Badlion's {@code cosmetics_landing_page_store} remote flag), else Your Cosmetics */
  public CosmeticsScreen(boolean store) {
    super(0);
    tab = store ? Tab.FEATURED : Tab.YOURS;
    shown = store ? 30 : 50; // zn_1(30, 4) on the Store, zn_1(50, 4) in Your Cosmetics
  }

  private Widgets.Hover hover(Object key) {
    return hovers.computeIfAbsent(key, k -> new Widgets.Hover());
  }

  /** A card's, store card's and price button's hovers, by cosmetic (no key object per card per frame). */
  private final Map<Cosmetic, Widgets.Hover> cardHovers = new HashMap<>(), storeHovers = new HashMap<>(), buyHovers = new HashMap<>();

  private static Widgets.Hover hover(Map<Cosmetic, Widgets.Hover> kind, Cosmetic c) {
    return kind.computeIfAbsent(c, k -> new Widgets.Hover());
  }

  private static Catalog catalog() {
    return BadlionCosmetics.catalog();
  }

  // ---- layout ----

  private float rootX() { return Gui.px(16); }
  private float rootY() { return Gui.px(16); }
  private float mainW() { return Math.max(0, Gui.width() - Gui.px(32)); }
  private float mainH() { return Math.max(0, Gui.height() - Gui.px(32)); }
  private float contentY() { return rootY() + Gui.px(60) + (tab == Tab.YOURS ? 0 : Gui.px(50)); }
  private float contentH() { return Math.max(0, mainH() - Gui.px(60) - (tab == Tab.YOURS ? 0 : Gui.px(50))); }

  @Override
  protected float[] animationBox() {
    return new float[] {rootX(), rootY(), mainW(), mainH()};
  }

  @Override
  public void tick() {
    super.tick();
    tickCards();
    preview.tick();
    storePreview.tick();
    // zn_1.tick: 4 more cards while the last one is in view
    if (lastInView && shown < listSize) shown += 4;
    if (popup != null) popup.tick();
  }

  @Override
  protected void draw(int mx, int my, float partial) {
    if (BadlionCosmetics.catalog() == null) { // A4-L19: no Badlion install (or still starting): say so
      Fonts.box(Fonts.Face.MENU, Gui.px(22), "Badlion Cosmetics: " + BadlionCosmetics.status(), 0, 0, Gui.width(), Gui.height(), 0.5f, 0.5f, false, Widgets.WHITE);
      return;
    }
    if (tab == Tab.YOURS && BadlionCosmetics.ACCOUNT.version() != builtVersion) yours = null;
    int now = BadlionCosmetics.ACCOUNT.generation();
    if (now != generation) {
      generation = now;
      if (popup != null) popup.discard();
      popup = null;
      if (picker != null) picker.discard();
      picker = null;
    }
    float x = rootX(), y = rootY(), w = mainW(), h = mainH();
    Gui.round(x, y, w, h, Gui.px(5), Widgets.BG);
    Gui.outline(x, y, w, h, 1, Gui.px(5), Widgets.OUTLINE);
    boolean blocked = popup != null || picker != null;
    int hx = blocked ? -1 : mx, hy = blocked ? -1 : my;
    drawHeader(x, y, w, hx, hy);
    switch (tab) {
      case YOURS -> drawYours(x, contentY(), w, contentH(), hx, hy);
      case FEATURED -> { drawSubHeader(x, y + Gui.px(60), w, hx, hy); drawFeatured(x, contentY(), w, contentH(), hx, hy); }
      case STORE -> { drawSubHeader(x, y + Gui.px(60), w, hx, hy); drawStore(x, contentY(), w, contentH(), hx, hy); }
      case PREMIUM -> { drawSubHeader(x, y + Gui.px(60), w, hx, hy); drawPremium(x, contentY(), w, contentH(), hx, hy); }
    }
    if (picker != null) {
      clearClicks();
      picker.draw(this, mx, my);
    }
    if (popup != null) {
      if (popup.closed()) popup = null;
      else {
        clearClicks();
        Gui.rect(0, 0, Gui.width(), Gui.height(), 0x99000000); // qh_1: the page behind a popup dims (measured live)
        Popup.focus = null;
        popup.draw(this, mx, my);
        if (popup.closed()) popup = null;
      }
    }
  }

  /** {@code cosmetics-store-menu-header} (IR.java:3061-3067): 60 tall, padding 0/8, super-dark, top corners r5. */
  private void drawHeader(float x, float y, float w, int mx, int my) {
    float h = Gui.px(60), p = Gui.px(8);
    Gui.round(x, y, w, h, Gui.px(5), 0, Gui.px(5), 0, Widgets.BG_SUPER_DARK);
    float iw = w - p * 2, ix = x + p;
    // left 25%: center-menu logo 200 x 45 (text Fjalla One 26)
    CosmeticWheelScreen.drawLogo(ix, y + (h - Gui.px(45)) / 2, Gui.px(200), Gui.px(45), Gui.px(26));
    // centre: two 200 x 34 tabs, margin 0/4, centred
    float cx = ix + iw * 0.25f, cw = iw * 0.5f, bw = Gui.px(200), bh = Gui.px(34), total = (bw + Gui.px(8)) * 2;
    float ty = y + (h - bh) / 2;
    float tx1, ty1, tx2, ty2;
    if (total <= cw) { // one centred row
      tx1 = cx + (cw - total) / 2 + Gui.px(4);
      ty1 = ty2 = ty;
      tx2 = tx1 + bw + Gui.px(8);
    } else { // the row wraps: each tab centred on its own line from the header's top, the second overhanging it (live)
      tx1 = tx2 = cx + (cw - bw) / 2;
      ty1 = y;
      ty2 = y + bh;
    }
    float sx1 = tx1, sy1 = ty1, sx2 = tx2, sy2 = ty2;
    tabButton(tx1, ty1, bw, bh, "Store", tab != Tab.YOURS, "tab-store", mx, my);
    click(tx1, ty1, bw, bh, () -> { if (tab == Tab.YOURS) switchTab(Tab.FEATURED); });
    tabButton(tx2, ty2, bw, bh, "Your Cosmetics", tab == Tab.YOURS, "tab-yours", mx, my);
    click(sx2, sy2, bw, bh, () -> { if (tab != Tab.YOURS) switchTab(Tab.YOURS); });
    // right 25%: search (fills, margin 0/4) and the 34 x 34 exit, margin-left 4
    float rx = ix + iw * 0.75f, rw = iw * 0.25f, ex = rx + rw - bh;
    float sx = rx + Gui.px(4), sw = ex - Gui.px(4) - sx - Gui.px(4);
    search.draw(sx, ty, sw, bh, mx, my);
    click(sx, ty, sw, bh, () -> search.click(sx, ty, sw, bh, Gui.mouseX(), Gui.mouseY()));
    boolean over = Gui.inside(mx, my, ex, ty, bh, bh);
    Gui.round(ex, ty, bh, bh, Gui.px(5), Gui.lerp(Widgets.BUTTON, Widgets.BUTTON_HOVER, hover("exit").update(over)));
    Gui.outline(ex, ty, bh, bh, 1, Gui.px(5), Widgets.OUTLINE);
    Gui.texture("blc/textures/gui/icon/exit.png", ex + bh * 0.15f, ty + bh * 0.15f, bh * 0.7f, bh * 0.7f, Widgets.WHITE);
    click(ex, ty, bh, bh, this::close);
  }

  /** {@code IH} tab: {@code tab-active} fills {@code activeTabColor} (hover {@code activeTabHoverColor}), else the normal tab. */
  private void tabButton(float x, float y, float w, float h, String label, boolean active, Object key, int mx, int my) {
    tabButton(x, y, w, h, label, active, key, mx, my, Widgets.BUTTON, Widgets.BUTTON_HOVER);
  }

  private void tabButton(float x, float y, float w, float h, String label, boolean active, Object key, int mx, int my, int base, int over) {
    // IH labels are unstyled: jm_0's default Roboto 18 (measured live).
    if (active) Widgets.button(x, y, w, h, label, Gui.px(18), hover(key), mx, my, Widgets.ACTIVE, Widgets.ACTIVE_HOVER, Widgets.WHITE);
    else Widgets.button(x, y, w, h, label, Gui.px(18), hover(key), mx, my, base, over, Widgets.WHITE);
  }

  /** {@code cosmetics-store-menu-sub-header} (IR.java:3068-3070): 50 tall, dark; Featured, Cosmetics, Premium (gold). */
  private void drawSubHeader(float x, float y, float w, int mx, int my) {
    float h = Gui.px(50), bw = Gui.px(200), bh = Gui.px(34), total = (bw + Gui.px(8)) * 3;
    Gui.rect(x, y, w, h, Widgets.BG_DARK);
    float bx = x + (w - total) / 2 + Gui.px(4), by = y + (h - bh) / 2;
    Tab[] tabs = {Tab.FEATURED, Tab.STORE, Tab.PREMIUM};
    String[] names = {"Featured", "Cosmetics", "Premium"};
    for (int i = 0; i < 3; i++) {
      float tx = bx + (bw + Gui.px(8)) * i;
      if (i == 2) tabButton(tx, by, bw, bh, names[i], tab == tabs[i], "sub-" + i, mx, my, Widgets.PREMIUM, Widgets.PREMIUM_HOVER);
      else tabButton(tx, by, bw, bh, names[i], tab == tabs[i], "sub-" + i, mx, my);
      Tab t = tabs[i];
      click(tx, by, bw, bh, () -> { if (tab != t) switchTab(t); });
    }
  }

  private void switchTab(Tab t) {
    tab = t;
    yours = null; // a new jx_1 builds its list again
    search.clear();
    gridScroll.reset();
    hotScroll.reset();
    shown = t == Tab.YOURS ? 50 : 30;
    selected = null;
    if (t == Tab.FEATURED) StorePromo.open();
    else StorePromo.close();
  }

  @Override
  public void init() {
    super.init();
    if (tab == Tab.FEATURED) StorePromo.open(); // jj_1: ye_2.aB(true)
  }

  /** ESC, the exit button and closing the menu close an open popup first with {@code close(true)}, which sends its edits (A4-H3). */
  @Override
  public void removed() {
    super.removed();
    if (popup != null) popup.close();
    popup = null;
    if (picker != null) picker.close();
    picker = null;
    StorePromo.close(); // jj_1.close: ye_2.yN()
    CARD_PARTICLES.clear(); // the cards go with the screen
  }

  // ---- Your Cosmetics (jx_1) ----

  /** The Your Cosmetics list, built when the tab or category opens ({@code jx_1.pU()} feeds {@code zn_1} once). */
  private List<Cosmetic> yours;

  /** The list filtered by the search ({@code zn_1.aK}: name contains, case-insensitive). */
  private List<Cosmetic> yourList() {
    if (yours == null) {
      builtVersion = BadlionCosmetics.ACCOUNT.version();
      yours = buildYours();
    }
    if (yours == null) return List.of(); // not signed in or still loading: an empty grid, as Badlion's
    String q = search.query().toLowerCase(Locale.ROOT);
    if (q.isEmpty()) return yours;
    Catalog cat = catalog();
    List<Cosmetic> out = new ArrayList<>(yours);
    out.removeIf(c -> !c.name(cat).toLowerCase(Locale.ROOT).contains(q));
    return out;
  }

  /**
   * {@code jx_1.pU()} (jx_1.java:85-104): named, not locked-rotation, by category; equipped first (stable). Like
   * Badlion's, it isn't re-sorted when you toggle a card, only when the category changes or the menu opens.
   */
  private List<Cosmetic> buildYours() {
    List<Cosmetic> owned = BadlionCosmetics.ACCOUNT.owned();
    if (owned == null) return null;
    Catalog cat = catalog();
    List<Cosmetic> out = new ArrayList<>();
    for (Cosmetic c : owned) {
      String name = c.name(cat);
      // jx_1.java:124-127: locked monthly-rotation cloaks are hidden, so their selection (SELECT_MONTHLY_CLOAK) has no
      // button; the mod never sends that call.
      if (name == null || c.locked() && c.rotationSelectableKey()) continue;
      if (category == Category.PREMIUM) {
        String s = c.source();
        if (!s.equals("PREMIUM") && !s.equals("PREMIUM_PLUS") && !s.equals("COSMETIC_ROTATION")) continue;
      } else {
        if (c.category() == Category.OTHER) continue;
        if (category != Category.OTHER && c.category() != category) continue;
      }
      out.add(c);
    }
    out.sort((a, b) -> Boolean.compare(b.active, a.active));
    return out;
  }

  /**
   * {@code jx_1}: the left container ({@code new-cosmetics-menu-left-container}: 172 wide, background, margin-right 16,
   * scroll Y) with the category tabs ({@code new-cosmetics-menu-category-tab-btn}: 90 % of the content width, 34 tall,
   * centred, margin-top 16); the middle (fills, margin-top 8) with the card grid; the right preview (30 %, margin 16).
   */
  private void drawYours(float x, float y, float w, float h, int mx, int my) {
    float lw = Gui.px(172);
    Gui.rect(x, y, lw, h, Widgets.BG);
    Category[] cats = Category.values();
    // the list's scroll extent measures 9 px (the bar's width) more than its tabs: live its thumb is 575 px at 1280x720
    // and 214 at 854x480, which is 650 + 9 px of content; the cause isn't visible in gl_1/zw_2 (see 15-stage4a.md)
    float tabH = Gui.px(34), step = tabH + Gui.px(16), content = step * cats.length + Scroll.BAR;
    leftScroll.update(x, y, lw, h, content);
    scrollArea(x, y, lw, h, leftScroll);
    Gui.pushClip(x, y, lw, h);
    float inner = lw - Scroll.reserve(), tw = inner * 0.9f, tx = x + (inner - tw) / 2;
    for (int i = 0; i < cats.length; i++) {
      float ty = y + Gui.px(16) + step * i - leftScroll.offset();
      categoryTab(tx, ty, tw, tabH, cats[i], category == cats[i], mx, my);
      Category c = cats[i];
      click(tx, ty, tw, tabH, () -> {
        if (category != c) { // jx_1.pS(): new list, search cleared, selection dropped
          category = c;
          yours = null;
          search.clear();
          selected = null;
          shown = 50;
          gridScroll.reset();
        }
      });
    }
    Gui.popClip();
    leftScroll.draw();
    click(x + lw - Gui.px(8) - Scroll.BAR, y, Scroll.BAR, h, () -> leftScroll.press(Gui.mouseX(), Gui.mouseY()));
    // right 30% x 100%, margin 16/16; the percentage is of the width left after its own margins (365 px at 1280, live)
    float rw = Math.max(0, (w - Gui.px(32)) * 0.3f), rx = x + w - rw - Gui.px(16), ry = y + Gui.px(16), rh = Math.max(0, h - Gui.px(32));
    // middle fills, margin-top 8
    float midX = x + lw + Gui.px(16), midW = Math.max(0, rx - Gui.px(16) - midX), midY = y + Gui.px(8), midH = Math.max(0, h - Gui.px(8));
    drawGrid(midX, midY, midW, midH, yourList(), mx, my);
    Gui.round(rx, ry, rw, rh, Gui.px(5), Widgets.BG_DARK);
    Gui.outline(rx, ry, rw, rh, 1, Gui.px(5), Widgets.OUTLINE);
    preview.drawPanel(rx, ry, rw, rh, -0.4f, previewList());
    click(rx, ry, rw, rh, () -> preview.press(rx, ry, rw, rh, Gui.mouseX(), Gui.mouseY()));
  }

  /** {@code jx_1.tick()} (jx_1.java:38-50): the selected cosmetic plus every equipped one of another type. */
  private List<Equipped> previewList() {
    List<Equipped> out = new ArrayList<>();
    if (selected != null) out.add(eq(selected));
    List<Cosmetic> owned = BadlionCosmetics.ACCOUNT.owned();
    if (owned != null) for (Cosmetic c : owned) if (c.active && (selected == null || c.type != selected.type)) out.add(eq(c));
    return out;
  }

  private static Equipped eq(Cosmetic c) {
    Equipped e = new Equipped(c.id, c.type, c.data, c.global);
    e.own = true;
    return e;
  }

  /** {@code new-cosmetics-menu-category-tab-btn}: no fill unless active; icon 20 x 20, margin-left 8, label 18 px. */
  private void categoryTab(float x, float y, float w, float h, Category c, boolean active, int mx, int my) {
    boolean over = Gui.inside(mx, my, x, y, w, h) && Gui.visible(x, y, w, h);
    float t = hover(c).update(over);
    int fill = active ? Gui.lerp(Widgets.ACTIVE, Widgets.ACTIVE_HOVER, t) : Gui.lerp(0, Widgets.BUTTON_HOVER, t);
    Gui.round(x, y, w, h, Gui.px(5), fill);
    float size = Gui.px(18);
    if (c == Category.OTHER) { // new-cosmetics-menu-category-tab-centered
      Fonts.box(Fonts.Face.ROBOTO_REGULAR, size, c.label, x, y, w, h, 0.5f, 0.5f, true, Widgets.WHITE);
      return;
    }
    float is = Gui.px(20), ix = x + Gui.px(8);
    Gui.textureFit("blc/textures/slideout/cosmetics/" + c.icon + ".png", ix, y + (h - is) / 2, is, is, Widgets.WHITE);
    Fonts.box(Fonts.Face.ROBOTO_REGULAR, size, c.label, ix + is + Gui.px(8), y, Gui.px(150), h, 0, 0.5f, true, Widgets.WHITE);
  }

  /**
   * {@code new-cosmetics-menu-cosmetics-container} (IR.java:1650): row-wrap with SPACE_EVENLY, scroll Y, padding 0/4;
   * cards 247 x 247 with 8 px margins; {@code zn_1(50, 4)} shows 50 then 4 more each tick while the last is in view.
   */
  private void drawGrid(float x, float y, float w, float h, List<Cosmetic> list, int mx, int my) {
    float card = Gui.px(247), m = Gui.px(8), cell = card + m * 2;
    float iw = Math.max(0, w - Gui.px(8) - Scroll.reserve());
    int cols = Math.max(1, (int) (iw / cell));
    int n = Math.min(list.size(), shown);
    float content = (float) Math.ceil(n / (double) cols) * cell;
    gridScroll.update(x, y, w, h, content);
    scrollArea(x, y, w, h, gridScroll);
    listSize = list.size();
    lastInView = n > 0 && (Math.ceil(n / (double) cols) * cell - gridScroll.offset() <= h + cell);
    Gui.pushClip(x, y, w, h);
    for (int i = 0; i < n; i++) {
      float cx = evenX(x + Gui.px(4), iw, cell, cols, n, i) + m, cy = y + (i / cols) * cell + m - gridScroll.offset();
      if (cy > y + h || cy + card < y) continue;
      drawCard(list.get(i), cx, cy, card, mx, my);
    }
    Gui.popClip();
    gridScroll.draw(); // the track shows even with nothing to scroll (live)
    click(x + w - Gui.px(8) - Scroll.BAR, y, Scroll.BAR, h, () -> gridScroll.press(Gui.mouseX(), Gui.mouseY()));
  }

  /**
   * x of item {@code i} in a {@code SPACE_EVENLY} row-wrap of {@code n} items, {@code cols} per line, cells {@code cell}
   * wide in {@code width}: each line spreads its own items, so a short last line (or a lone search hit) is centred.
   */
  static float evenX(float x, float width, float cell, int cols, int n, int i) {
    int line = i / cols, inLine = Math.min(cols, n - line * cols);
    float gap = (width - inLine * cell) / (inLine + 1);
    return x + gap + (i % cols) * (cell + gap);
  }

  /**
   * {@code BK} (BK.java:16-38): row 1 (60, padding 0/8): the colour wheel ({@code AY} with {@code bJ(true)}) when the
   * colour can change, the name 18 px centred and truncated, the settings button ({@code BK.D}); both side slots keep
   * their 22 + 8 px when hidden ({@code bj}), so the name stays centred (A4-M2). The 120 px preview; row 3 the 58 x 29
   * toggle. BLC icon: forced on; locked: forced with "Re-subscribe to Premium to regain access to these cosmetics".
   */
  private void drawCard(Cosmetic c, float x, float y, float s, int mx, int my) {
    Catalog cat = catalog();
    // BK is an ay_0 button: its backgroundDarkColor fill lerps to the theme's button hover colour (IR.java:405)
    boolean over = Gui.inside(mx, my, x, y, s, s) && Gui.visible(x, y, s, s);
    Gui.round(x, y, s, s, Gui.px(5), Gui.lerp(Widgets.BG_DARK, Widgets.BUTTON_HOVER, hover(cardHovers, c).update(over)));
    Gui.outline(x, y, s, s, 1, Gui.px(5), Widgets.OUTLINE);
    click(x, y, s, s, () -> selected = c); // BK.f: select for the preview
    float p = Gui.px(8), row = Gui.px(60), icon = Gui.px(22);
    float iconY = y + (row - icon) / 2;
    if (c.colorCustomizable(cat)) {
      Gui.texture("blc/textures/gui/icon/color_wheel.png", x + p, iconY, icon, icon, Widgets.WHITE);
      click(x + p, iconY, icon, icon, () -> openPicker(c, x + p, iconY, icon));
    }
    Fonts.box(Fonts.Face.ROBOTO_REGULAR, Gui.px(18), c.name(cat), x + p + icon + p, y, s - (p + icon + p) * 2, row, 0.5f, 0.5f, true, Widgets.WHITE);
    CosmeticPopups.Action action = CosmeticPopups.of(c);
    if (action != null) {
      float bx = x + s - p - icon;
      Gui.textureFit(action.icon(), bx, iconY, icon, icon, Widgets.WHITE);
      click(bx, iconY, icon, icon, () -> popup = action.open().get());
    }
    float pv = Gui.px(120);
    thumbnail(c, x + (s - pv) / 2, y + row, pv, true); // BK: new bx(aCV).bN(type == AURA)
    float tw = Gui.px(58), th = Gui.px(29), tx = x + (s - tw) / 2, ty = y + row + pv + (row - th) / 2;
    Widgets.Toggle t = toggles.computeIfAbsent(c, k -> new Widgets.Toggle(k.active));
    t.set(c.active);
    boolean forced = c.type == CosmeticType.BLC_NAMETAG_ICON || c.locked();
    t.draw(tx, ty, tw, th, forced, c.active, mx, my);
    click(tx, ty, tw, th, () -> {
      if (!forced && BadlionCosmetics.ACCOUNT.identity() != null) BadlionCosmetics.ACCOUNT.toggle(c, !c.active); // BK.a
    });
    if (c.type == CosmeticType.BLC_NAMETAG_ICON) tooltip("The BLC Icon will always be active if you have no other icon enabled!", tx, ty, tw, th, mx, my);
    else if (c.locked()) tooltip("Re-subscribe to Premium to regain access to these cosmetics", tx, ty, tw, th, mx, my);
  }

  /** {@code AY}: the card's colour picker; closing writes the colour ({@code awr()}) and sends it ({@code aCY.P}). */
  private void openPicker(Cosmetic c, float x, float y, float s) {
    Catalog cat = catalog();
    picker = new ColorPicker(x, y, s, s, c.data, c.color(cat).base(), blcosmetics.ModColor.ownSpeed(c.type, c.id), p -> {
      picker = null;
      if (c.data == null) c.data = new com.google.gson.JsonObject();
      p.writeTo(c.data);
      blcosmetics.ModColor.ownSpeed(c.type, c.id, p.speed()); // local only, as aCO's speed in Badlion (A5-L8)
      // BK's AY.i(...): awr() then aCY.P(aCV) on every close, changed or not, as Badlion does
      if (BadlionCosmetics.ACCOUNT.identity() != null) BadlionCosmetics.ACCOUNT.updateData(c);
    });
  }

  /**
   * {@code bx_0.a(IR)} (bx_0.java:46-180): sprays, emotes and icons draw their texture flat; everything else draws through
   * the preview renderer alone ({@code NONE}, or {@code HEAD} for bandanas) with Badlion's per-type size and offsets.
   * It clips to the card only where Badlion's card sets {@code ZU}: the Your Cosmetics card for an aura ({@code BK},
   * {@code bN(type == AURA)}; audit 18 N13g).
   */
  /** {@code gI.b(x, y, 0, 0, s, s, aCO)}: a textured square whose corners take the chroma sweep at their own position. */
  private static void chromaQuad(float x, float y, float s, blcosmetics.ModColor color) {
    float[][] corners = {{x, y + s, 0, 1}, {x + s, y + s, 1, 1}, {x + s, y, 1, 0}, {x, y, 0, 0}};
    var t = net.minecraft.client.render.vertex.Tesselator.getInstance();
    var b = t.getBuffer();
    b.begin(7, net.minecraft.client.render.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
    for (float[] k : corners) {
      int argb = color.chromaAt(k[0], k[1], 0);
      b.vertex(k[0], k[1], 0).texture(k[2], k[3]).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24).nextVertex();
    }
    t.end();
  }

  private static void thumbnail(Cosmetic c, float x, float y, float s, boolean clipAura) {
    Equipped e = eq(c);
    if (c.type == CosmeticType.BOW || c.type == CosmeticType.SHIELD) { // bx_0.java:143-150: drawn worn on the back
      com.google.gson.JsonObject back = new com.google.gson.JsonObject();
      back.addProperty("location", "BACK");
      e = new Equipped(c.id, c.type, c.data, back);
      e.own = true;
    }
    switch (c.type) {
      case SPRAY, INSIDER_NAMETAG_ICON, BLC_NAMETAG_ICON, SUPPORTER_PASS_ICON -> {
        // bx_0.java:165-179: the cosmetic's texture bound as the menu binds it (tinted by the mod colour when the data
        // holds one, load/a.a), blending on; a chroma colour on a chroma-capable icon sweeps per corner instead.
        if (BadlionCosmetics.binder() != null && BadlionCosmetics.binder().bind(e)) {
          net.minecraft.client.render.platform.GlStateManager.enableBlend();
          Catalog.Def def = BadlionCosmetics.catalog().def(c.type, c.id);
          blcosmetics.ModColor color = e.color(BadlionCosmetics.catalog());
          boolean sweep = def != null && def.allowChroma && color.chroma();
          // A4-M17: drawn minified from a larger sheet; with repeat, nearest sampling picked up the texture's opposite
          // (transparent white) border as strips at the hexagon's sides (live). Clamped for this draw, then the texture's
          // own wrap is put back. The filter stays Badlion's (nearest: these entries have no LINEAR filtering); linear
          // sampling blended the white border into a light rim (audit 17 A5-L7).
          int t = org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
          int ws = org.lwjgl.opengl.GL11.glGetTexParameteri(t, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S);
          int wt = org.lwjgl.opengl.GL11.glGetTexParameteri(t, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T);
          org.lwjgl.opengl.GL11.glTexParameteri(t, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
          org.lwjgl.opengl.GL11.glTexParameteri(t, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
          if (sweep) {
            net.minecraft.client.render.platform.GlStateManager.color4f(1, 1, 1, 1);
            net.minecraft.client.render.platform.GlStateManager.shadeModel(7425);
            chromaQuad(x, y, s, color);
            net.minecraft.client.render.platform.GlStateManager.shadeModel(7424);
          } else Gui.quad(x, y, s, s, 0, 0, 1, 1);
          org.lwjgl.opengl.GL11.glTexParameteri(t, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S, ws);
          org.lwjgl.opengl.GL11.glTexParameteri(t, org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T, wt);
        }
        net.minecraft.client.render.platform.GlStateManager.color4f(1, 1, 1, 1);
      }
      case EMOTE -> {
        blcosmetics.emote.EmoteModels m = blcosmetics.emote.Emotes.models();
        blcosmetics.emote.EmoteDef d = m == null ? null : m.byCosmeticId(c.id);
        if (d != null) Gui.texture(CosmeticWheelScreen.iconPath(d.id), x, y, s, s, Widgets.WHITE);
      }
      default -> {
        float size = 0, ox = 0, oy = 0, f6 = 1, rot = 0;
        switch (c.type) {
          case CAPE -> size = 0.65f;
          case BOW, SHIELD, BACK -> size = 0.35f;
          default -> { if (hat(c.type)) size = 1.0f; }
        }
        switch (c.type) {
          case HAT -> { oy = hatOffset(c.id); if (c.id == 186) size = 0.6f; }
          case PLAYER_PET, PET -> { ox = 0.75f; oy = 1.2f; size = 2.0f; rot = 10; if (c.id == 60) { ox += 0.35f; oy += 0.15f; } }
          case NOSE, BANDANA, MASK, EYES -> oy = 0.7f;
          case EARS -> { ox = 0.1f; oy = 0.84f; f6 = 0.8f; }
          case NECK -> oy = 0.35f;
          case MOUTH -> oy = 0.49f;
          case WINGS -> { ox = 0.1f; oy = 0.2f; f6 = 0.8f; }
          case BACK -> { oy = 0; rot = 220; }
          case SHIELD -> oy = 0;
          case BOW -> rot = -180;
          case TAIL -> { ox = 0.2f; oy = 0.1f; rot = 220; }
          case ARM_BAND -> { ox = 0.52f; size = 2.0f; }
          default -> { }
        }
        Preview.Mode mode = c.type == CosmeticType.BANDANA ? Preview.Mode.HEAD : Preview.Mode.NONE;
        boolean clip = clipAura && c.type == CosmeticType.AURA;
        if (clip) Gui.pushClip(x, y, s, s);
        net.minecraft.client.render.platform.Lighting.turnOnGui();
        blcosmetics.render.particle.PreviewParticles particles =
            CARD_PARTICLES.computeIfAbsent(c.cardKey(), k -> new blcosmetics.render.particle.PreviewParticles());
        Preview.render(List.of(e), mode, x + s * ox, y + s * oy, s * f6, s * f6, size, rot, 0, true, false, particles, true);
        net.minecraft.client.render.platform.Lighting.turnOff();
        if (c.locked()) Grayscale.region(x, y, s, s); // bx_0.java:173-175: JR over a locked cosmetic
        if (clip) Gui.popClip();
      }
    }
  }

  /** {@code aNI.isHatType} (aNI.java:58-59): TAIL and BELT too (audit 18 N2). */
  private static boolean hat(CosmeticType t) {
    return switch (t) {
      case HAT, EARS, NOSE, MOUTH, EYES, NECK, MASK, BANDANA, TAIL, BELT -> true;
      default -> false;
    };
  }

  /** {@code bx_0.aM(id)}. */
  private static float hatOffset(int id) {
    return switch (id) {
      case 9, 12, 17, 21, 24, 25, 36, 43, 45, 52, 68, 76, 77, 85, 86, 93, 96, 110, 114, 119, 121, 122, 130, 147, 159, 167,
          170, 172, 174, 175, 188, 189, 190, 196, 197, 202, 210, 213 -> 1.25f;
      case 55, 168, 171 -> 1.35f;
      case 116, 211 -> 0.85f;
      default -> 0.98f;
    };
  }

  // ---- Store ----

  private List<Cosmetic> storeList() {
    List<Cosmetic> store = BadlionCosmetics.ACCOUNT.store();
    return store == null ? List.of() : store;
  }

  /**
   * {@code jj_1} (jj_1.java): left 40 % (padding 16): the promo image button ({@code yk_2.za()}, fitted, keeping its
   * aspect; margin-bottom 8), then What's Hot! (320 tall, margin-top 8: the title with an auto top margin, the fixed
   * "12d 10h 30m" text with an auto bottom margin, the 240 px hot grid with padding 8/0); right 60 % (padding-top 16):
   * store cards (260, margin-bottom 16; {@code zn_1(30, 4)}), then View More in a 95 px row. Sizes never go below zero
   * (A4-M13).
   */
  private void drawFeatured(float x, float y, float w, float h, int mx, int my) {
    float p = Gui.px(16);
    float lx = x + p, lw = Math.max(0, w * 0.4f - p * 2), ly = y + p, lh = Math.max(0, h - p * 2);
    // the image button's height is a kg_0 fill, which keeps its last positive size when the space runs out (kg_0.bo): opened
    // in a short window it keeps its first pass's (the column minus its own margin) and pushes What's Hot out of view
    float hotH = Gui.px(320), fill = lh - hotH - Gui.px(8) - Gui.px(8), imgH = fill > 0 ? fill : Math.max(0, lh - Gui.px(8));
    Gui.pushClip(x, y, w, h); // the content container clips what is pushed out
    // left-image-btn: the button's normalButtonColor (#330F0F0F), whose hover colour is backgroundColor, the same (IR.java:3073)
    Gui.round(lx, ly, lw, imgH, Gui.px(5), Widgets.BUTTON);
    StorePromo.draw(lx, ly, lw, imgH);
    click(lx, ly, lw, imgH, () -> Links.open("https://store.badlion.net/?utm_campaign=store&utm_medium=minecraft&utm_source=mainpromo"));
    float hy = ly + imgH + Gui.px(8) + Gui.px(8);
    Gui.outline(lx, hy, lw, hotH, 1, Gui.px(5), Widgets.OUTLINE);
    // the two unstyled texts are laid out at the default font's 22 px line height and drawn at 18 px in the middle of it
    // (live: 25 px from title to timer, A4-L14)
    float line = Fonts.lineHeight(Fonts.Face.MENU, Gui.px(22)), free = (hotH - line * 2 - Gui.px(240)) / 2;
    Fonts.box(Fonts.Face.MENU, Gui.px(18), "What's Hot!", lx, hy + free, lw, line, 0.5f, 0.5f, false, Widgets.WHITE);
    Fonts.box(Fonts.Face.MENU, Gui.px(18), "12d 10h 30m", lx, hy + free + line, lw, line, 0.5f, 0.5f, false, Widgets.WHITE);
    featuredLists();
    List<Cosmetic> hot = featuredHot;
    float gy = hy + free + line * 2 + free, gh = Gui.px(240);
    storeGrid(lx, gy, lw, gh, Gui.px(8), hot, Gui.px(220), 0, hotScroll, "whatshot", mx, my);
    Gui.popClip();
    // right 60%: padding-top 16
    float rx = x + w * 0.4f, rw = w * 0.6f, ry = y + p, rh = Math.max(0, h - p - Gui.px(95));
    List<Cosmetic> list = featuredList;
    listSize = list.size();
    List<Cosmetic> visible = list.subList(0, Math.min(list.size(), shown));
    lastInView = storeGrid(rx, ry, rw, rh, 0, visible, Gui.px(260), Gui.px(16), gridScroll, "featured", mx, my);
    float bw = Gui.px(200), bh = Gui.px(34), by = y + h - Gui.px(95) + (Gui.px(95) - bh) / 2;
    Widgets.button(rx + (rw - bw) / 2, by, bw, bh, "View More", Gui.px(18), hover("viewmore"), mx, my, Widgets.BUTTON, Widgets.BUTTON_HOVER, Widgets.WHITE);
    click(rx + (rw - bw) / 2, by, bw, bh, () -> Links.open("https://store.badlion.net/?utm_campaign=store&utm_medium=minecraft&utm_source=viewmore"));
  }

  /** The Featured tab's two lists, rebuilt only when the store list, the catalog or the search changes. */
  private List<Cosmetic> featuredHot = List.of(), featuredList = List.of(), featuredFor;
  private Catalog featuredCatalog;
  private String featuredQuery;

  /** What's Hot (the store items whose data says {@code hot_cosmetic}) and the cards (not OTHER, matching the search). */
  private void featuredLists() {
    List<Cosmetic> store = storeList();
    String query = search.query();
    Catalog cat = catalog();
    if (store == featuredFor && cat == featuredCatalog && query.equals(featuredQuery)) return;
    List<Cosmetic> hot = new ArrayList<>();
    for (Cosmetic c : store) if (c.data != null && c.data.has("hot_cosmetic") && c.data.get("hot_cosmetic").getAsBoolean()) hot.add(c);
    List<Cosmetic> list = new ArrayList<>();
    String q = query.toLowerCase(Locale.ROOT);
    for (Cosmetic c : store) {
      if (c.category() == Category.OTHER) continue;
      String name = c.name(cat);
      if (!q.isEmpty() && (name == null || !name.toLowerCase(Locale.ROOT).contains(q))) continue;
      list.add(c);
    }
    featuredHot = hot;
    featuredList = list;
    featuredFor = store;
    featuredCatalog = cat;
    featuredQuery = query;
  }

  /**
   * A store card grid (SPACE_EVENLY row-wrap, scroll Y, the bar's 17 px kept out); {@code jj_1.a(aCV, featured)} cards,
   * whose price button opens the product with {@code source} ("whatshot" or "featured"). True when the last card is in
   * view (the lazy grid's trigger).
   */
  private boolean storeGrid(float x, float y, float w, float h, float padTop, List<Cosmetic> list, float card, float marginBottom,
                            Scroll scroll, String source, int mx, int my) {
    float iw = Math.max(0, w - Scroll.reserve()), cellH = card + marginBottom;
    int cols = Math.max(1, (int) (iw / card));
    float content = padTop * 2 + (float) Math.ceil(list.size() / (double) cols) * cellH;
    scroll.update(x, y, w, h, content);
    scrollArea(x, y, w, h, scroll);
    Gui.pushClip(x, y, iw, h); // children are clipped to the content box, left of the bar
    for (int i = 0; i < list.size(); i++) {
      float cx = evenX(x, iw, card, cols, list.size(), i), cy = y + padTop + (i / cols) * cellH - scroll.offset();
      if (cy > y + h || cy + card < y) continue;
      Cosmetic c = list.get(i);
      storeCard(c, cx, cy, card, false, mx, my, () -> Links.open("https://store.badlion.net/product/" + c.productId
          + "?utm_campaign=store&utm_medium=minecraft&utm_source=" + source), null);
    }
    Gui.popClip();
    scroll.draw();
    click(x + w - Gui.px(8) - Scroll.BAR, y, Scroll.BAR, h, () -> scroll.press(Gui.mouseX(), Gui.mouseY()));
    return !list.isEmpty() && content - scroll.offset() <= h + cellH;
  }

  /**
   * {@code jj_1.a(aCV, bl)} / {@code ji_1.e(aCV)}: header 50 (padding 0/16) with the colour wheel when chroma is allowed
   * ({@code AY} with {@code bJ(true)}, gp_1.java:61), the title centred, a blank button slot; the 120 px preview, centred
   * between header and footer; footer 50 with the 200 x 34 price button: the discount ({@code footer-discount-price},
   * 16 px {@code #1DC3FF}, {@code §m}, margin-right 4) then the price. {@code selected}: {@code AM}'s
   * {@code transparent-select-button-selected}, a 3 px {@code #1DC3FF} outline (A4-M10).
   */
  private void storeCard(Cosmetic c, float x, float y, float s, boolean selected, int mx, int my, Runnable buy, Runnable select) {
    Catalog cat = catalog();
    // ji_1's cards are AM buttons (hover lerps to the button hover colour); jj_1's are plain ab_0 boxes
    int fill = Widgets.BG_DARK;
    if (select != null) {
      boolean over = Gui.inside(mx, my, x, y, s, s) && Gui.visible(x, y, s, s);
      fill = Gui.lerp(Widgets.BG_DARK, Widgets.BUTTON_HOVER, hover(storeHovers, c).update(over));
    }
    Gui.round(x, y, s, s, Gui.px(5), fill);
    if (selected) Gui.outline(x, y, s, s, 2, Gui.px(5), Widgets.ACTIVE); // selectedOutline (3 px) shows 2 px wide live
    else Gui.outline(x, y, s, s, 1, Gui.px(5), Widgets.OUTLINE);
    if (select != null) click(x, y, s, s, select);
    float hh = Gui.px(50), p = Gui.px(16), sw = Gui.px(22);
    float tx = x + p + sw + Gui.px(8), tw = s - p * 2 - (sw + Gui.px(8)) * 2;
    if (c.colorCustomizable(cat)) Gui.texture("blc/textures/gui/icon/color_wheel.png", x + p, y + (hh - sw) / 2, sw, sw, Widgets.WHITE);
    Fonts.box(Fonts.Face.ROBOTO_REGULAR, Gui.px(18), c.name(cat), tx, y, tw, hh, 0.5f, 0.5f, true, Widgets.WHITE);
    float pv = Gui.px(120);
    thumbnail(c, x + (s - pv) / 2, y + hh + (s - hh * 2 - pv) / 2, pv, false); // ji_1: new bx(aCV), no clip
    float bw = Gui.px(200), bh = Gui.px(34), bx = x + (s - bw) / 2, by = y + s - hh + (hh - bh) / 2;
    String price = c.priceText();
    Widgets.button(bx, by, bw, bh, null, 0, hover(buyHovers, c), Gui.visible(bx, by, bw, bh) ? mx : -1, my,
        Widgets.BUTTON, Widgets.BUTTON_HOVER, Widgets.WHITE);
    click(bx, by, bw, bh, buy);
    if (c.discountPrice != 0) {
      String old = c.discountText();
      float ow = Fonts.width(Fonts.Face.MENU, Gui.px(16), old), pw = Fonts.width(Fonts.Face.MENU, Gui.px(18), price);
      float sx = bx + (bw - ow - Gui.px(4) - pw) / 2;
      Fonts.box(Fonts.Face.MENU, Gui.px(16), old, sx, by, ow, bh, 0, 0.5f, false, Widgets.ACTIVE);
      Gui.rect(sx, by + bh / 2, ow, Math.max(1, Gui.px(1)), Widgets.ACTIVE); // §m: KN's strike-through
      Fonts.box(Fonts.Face.MENU, Gui.px(18), price, sx + ow + Gui.px(4), by, pw, bh, 0, 0.5f, false, Widgets.WHITE);
    } else Fonts.box(Fonts.Face.MENU, Gui.px(18), price, bx, by, bw, bh, 0.5f, 0.5f, false, Widgets.WHITE);
  }

  /**
   * {@code ji_1} (ji_1.java:55-170): the category selector ({@code cosmetics-store-menu-content-container-cosmetic-selector}:
   * 172 wide, padding-top 8, dark; tabs {@code new-cosmetics-menu-category-tab-btn}: 90 % wide, centred, margin-top 16;
   * IR.java:1644, 3092), the store grid with category separators, the 490 px player viewer (margin 16).
   */
  private void drawStore(float x, float y, float w, float h, int mx, int my) {
    float lw = Gui.px(172);
    Gui.rect(x, y, lw, h, Widgets.BG_DARK);
    Set<Category> present = new LinkedHashSet<>();
    for (Cosmetic c : storeList()) present.add(c.category());
    int count = 1;
    for (Category c : Category.values()) if (c != Category.OTHER && present.contains(c)) count++;
    // the selector isn't a scroll container: when its tabs overflow (a short window) gui3 stops centring them and they
    // start at its left edge (measured live at 854x480: x 16, at 1280 and 1440: centred)
    boolean overflow = Gui.px(8) + count * (Gui.px(16) + Gui.px(34)) > h;
    float tw = lw * 0.9f, tx = overflow ? x : x + (lw - tw) / 2, ty = y + Gui.px(8) + Gui.px(16);
    Gui.pushClip(x, y, lw, h); // the selector clips its tabs to itself
    float top = ty;
    for (Category c : Category.values()) {
      if (c != Category.OTHER && !present.contains(c)) continue;
      // A tab that doesn't fit wraps to a next column right beside, from the top (gui3's column wrap; live at 854x480:
      // the wrapped tabs' icons show at x 179-187 beside rows 1-4, the rest under the clip; audit 17 A5-L11).
      if (ty + Gui.px(34) > y + h && ty > top) {
        tx += tw;
        ty = top;
      }
      categoryTab(tx, ty, tw, Gui.px(34), c, storeCategory == c, mx, my);
      float[] visible = Gui.clip(tx, ty, tw, Gui.px(34));
      if (visible != null)
        click(visible[0], visible[1], visible[2], visible[3], () -> {
          storeCategory = c;
          gridScroll.reset();
        });
      ty += Gui.px(34) + Gui.px(16);
    }
    Gui.popClip();
    float vw = Gui.px(490), vx = x + w - vw - Gui.px(16), vy = y + Gui.px(16), vh = Math.max(0, h - Gui.px(32));
    Gui.round(vx, vy, vw, vh, Gui.px(5), Widgets.BG_DARK);
    float pvy = vy + (vh - vh * 0.75f) / 2;
    storePreview.drawPanel(vx, pvy, vw, vh * 0.75f, 0.0f, previewList());
    click(vx, pvy, vw, vh * 0.75f, () -> storePreview.press(vx, pvy, vw, vh * 0.75f, Gui.mouseX(), Gui.mouseY()));
    float gx = x + lw, gw = Math.max(0, vx - Gui.px(16) - gx);
    List<Placed> placed = storeLayout(gx, y, gw);
    float content = placed.isEmpty() ? 0 : placed.get(placed.size() - 1).bottom - y;
    gridScroll.update(gx, y, gw, h, content);
    scrollArea(gx, y, gw, h, gridScroll);
    Gui.pushClip(gx, y, Math.max(0, gw - Scroll.reserve()), h); // children are clipped to the content box, left of the bar (live at 854x480)
    for (Placed pl : placed) {
      float py = pl.y - gridScroll.offset();
      if (py > y + h || py + pl.h < y) continue;
      if (pl.cosmetic == null) separator(pl.x, py, pl.w, pl.h, pl.label);
      else {
        Cosmetic c = pl.cosmetic;
        storeCard(c, pl.x, py, pl.w, c == selected, mx, my, () -> Links.open("https://store.badlion.net/product/" + c.productId
            + "?utm_campaign=store&utm_medium=minecraft&utm_source=cosmetics"), () -> selected = c); // ji_1: AM selects
      }
    }
    Gui.popClip();
    gridScroll.draw();
    click(gx + gw - Gui.px(8) - Scroll.BAR, y, Scroll.BAR, h, () -> gridScroll.press(Gui.mouseX(), Gui.mouseY()));
  }

  /** One entry of the store grid: a card, or a category separator ({@code cosmetic == null}). */
  private record Placed(Cosmetic cosmetic, String label, float x, float y, float w, float h, float bottom) {}

  /**
   * {@code ji_1.qh()} in {@code cosmetics-store-menu-content-container-cosmetic-search} (row-wrap, SPACE_EVENLY): with
   * "All Cosmetics", each category (not icons) gets a 100% x 70 separator, then its 266 px cards (margin 8 top and
   * bottom); otherwise only the category's cards. Search filters by name, and a category left without cards loses its
   * separator too ({@code zv_1}, zv_1.java:74-85).
   */
  private List<Placed> storeLayout(float gx, float gy, float gw) {
    float card = Gui.px(266), cellH = card + Gui.px(16), iw = Math.max(0, gw - Scroll.reserve());
    int cols = Math.max(1, (int) (iw / card));
    String q = search.query().toLowerCase(Locale.ROOT);
    Catalog cat = catalog();
    List<Placed> out = new ArrayList<>();
    float cy = gy;
    List<Category> groups = storeCategory == Category.OTHER ? List.of(Category.values()) : List.of(storeCategory);
    for (Category g : groups) {
      if (storeCategory == Category.OTHER && (g == Category.OTHER || g == Category.NAMETAG_ICONS)) continue;
      List<Cosmetic> items = new ArrayList<>();
      for (Cosmetic c : storeList()) {
        if (c.category() != g) continue;
        String name = c.name(cat);
        if (!q.isEmpty() && (name == null || !name.toLowerCase(Locale.ROOT).contains(q))) continue;
        items.add(c);
      }
      if (items.isEmpty()) continue;
      if (storeCategory == Category.OTHER) {
        out.add(new Placed(null, g.label, gx, cy, iw, Gui.px(70), cy + Gui.px(70)));
        cy += Gui.px(70);
      }
      for (int i = 0; i < items.size(); i++) {
        float x = evenX(gx, iw, card, cols, items.size(), i), y = cy + (i / cols) * cellH + Gui.px(8);
        out.add(new Placed(items.get(i), null, x, y, card, card, y + card + Gui.px(8)));
      }
      cy += (float) Math.ceil(items.size() / (double) cols) * cellH;
    }
    return out;
  }

  /** {@code cosmetics-store-menu-category-separator}: line, the label (margin 0/8), line; lines 2 px in the outline colour. */
  private static void separator(float x, float y, float w, float h, String label) {
    float p = Gui.px(8), size = Gui.px(18), tw = Fonts.width(Fonts.Face.MENU, size, label);
    float lw = (w - p * 2 - tw - p * 2) / 2, ly = y + h / 2 - Gui.px(1);
    Gui.rect(x + p, ly, lw, Gui.px(2), Widgets.OUTLINE);
    Fonts.box(Fonts.Face.MENU, size, label, x + p + lw + p, y, tw, h, 0, 0.5f, false, Widgets.WHITE);
    Gui.rect(x + p + lw + p + tw + p, ly, lw, Gui.px(2), Widgets.OUTLINE);
  }

  /**
   * {@code jk_1}: the promo element ({@code cosmetics-store-menu-content-container-store-promo}: the whole content,
   * margin 16, row FLEX_END) with the image fitted inside it ({@code ae_0.a.BOTH}), and its container (55 % x 30 % of the
   * element box, at the bottom right) holding the 300 x 60 "View More" (IR.java:3106-3110). The button is placed from
   * the element box, not the fitted image (A4-M5).
   */
  private void drawPremium(float x, float y, float w, float h, int mx, int my) {
    float p = Gui.px(16), bw0 = Math.max(0, w - p * 2), bh0 = Math.max(0, h - p * 2), bx0 = x + p, by0 = y + p;
    Gui.textureFit("blc/textures/gui/premium/premium_store_promo.png", bx0, by0, bw0, bh0, Widgets.WHITE);
    float cw = bw0 * 0.55f, ch = bh0 * 0.3f, cx = bx0 + bw0 - cw, cy = by0 + bh0 - ch;
    float bw = Gui.px(300), bh = Gui.px(60), bx = cx + (cw - bw) / 2, by = cy + (ch - bh) / 2;
    Widgets.button(bx, by, bw, bh, "View More", Gui.px(32), hover("premium-view"), mx, my, Widgets.BUTTON, Widgets.BUTTON_HOVER, Widgets.WHITE);
    click(bx, by, bw, bh, () -> Links.open("https://store.badlion.net/category/premium?utm_campaign=PremESCMenu&utm_medium=Client&utm_source=Cosmetic_Menu"));
  }

  // ---- input ----

  @Override
  protected void press(int mx, int my, int button) {
    if (button == 0 && Toasts.press(mx, my)) return;
    if (button == 0) Widgets.Search.blur(); // every field (search, popup fields, the picker's hex) loses focus on any click (EC LOSE_FOCUS); a click on one focuses it again
    super.press(mx, my, button);
  }

  @Override
  protected void release(int x, int y, int button) {
    super.release(x, y, button);
    preview.release();
    storePreview.release();
    leftScroll.release();
    gridScroll.release();
    hotScroll.release();
  }

  @Override
  public void render(int mx, int my, float partial) {
    preview.mouseMoved(Gui.mouseX(), Gui.mouseY(), Mouse.isButtonDown(0));
    storePreview.mouseMoved(Gui.mouseX(), Gui.mouseY(), Mouse.isButtonDown(0));
    super.render(mx, my, partial);
  }

  @Override
  protected void scroll(int x, int y, double amount) {
    if (popup != null || picker != null) return;
    super.scroll(x, y, amount);
  }

  @Override
  protected void key(char c, int key) {
    if (picker != null) {
      picker.key(c, key);
      return;
    }
    if (popup != null) {
      if (Popup.focus != null) Popup.focus.key(c, key);
      return;
    }
    if (search.key(c, key)) {
      shown = tab == Tab.YOURS ? 50 : 30;
      gridScroll.reset();
    }
  }
}
