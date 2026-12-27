package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import blcosmetics.emote.EmoteSlots;
import blcosmetics.emote.Emotes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Badlion's cosmetic menu {@code kj_2} (research/src/net/badlion/a/kj_2.java:42-150) as the Emotes menu {@code kv_2} or
 * the Spray menu {@code kx_2} ({@link MenuKind}), with tiles {@code cj_0}; layout from the styles at IR.java:1604-1642.
 * 993 x 720, centred: the left column (current slot, its keybinds, a 375 px slot wheel with three pages, Buy and, for
 * emotes, Settings), the right column ("Available Emotes"/"Available Sprays", search, the 174 px tiles, the wheel/menu
 * keybinds). Selecting a wheel slot then a tile assigns it ({@code kj_2.aF}); the list is {@code kj_2.qy}'s, favourites
 * first (one favourites set for both, {@code db_2.fu().hi()}).
 */
public final class CosmeticMenuScreen extends Gui3Screen {
  private final MenuKind kind;
  private int slot;
  private int page = 1;
  private final Widgets.Search search = new Widgets.Search();
  /** The list's bar sits 8 px inside the list box on the right, top and bottom (measured live: x 1112-1120, y 127-650 at 1280). */
  private final Scroll scroll = new Scroll(8, 8, 8);
  private final Widgets.Hover remove = new Widgets.Hover(), buy = new Widgets.Hover(), settings = new Widgets.Hover();
  private final java.util.Map<String, Widgets.Hover> tileHover = new java.util.HashMap<>();
  private List<Tile> tiles = new ArrayList<>();
  private String selectedTile;
  /** {@code Account.version()} the tiles were built from: a new owned list (an in-game account switch) rebuilds them. */
  private int builtVersion;

  /** One {@code cj_0}. */
  private record Tile(String id, String title, boolean favorite, boolean locked) {}

  /** The Emotes menu's first-open tutorial (kj_2.java:156-159: {@code bQ("emote-menu")}, one step at Settings). */
  private final InfoPopup tutorial;

  public CosmeticMenuScreen(MenuKind kind) {
    super(100);
    this.kind = kind;
    tutorial = kind.emote() ? new InfoPopup("emote-menu",
        new InfoPopup.Step("New Emote Settings", "We added new options for emotes for you to use")) : null;
  }

  @Override
  public void init() {
    super.init();
    kind.validate();
    rebuild();
  }

  /** {@code kj_2.qy()}: the kind's entries, favourites first (stable). */
  private void rebuild() {
    builtVersion = BadlionCosmetics.ACCOUNT.version();
    EmoteSlots favourites = Emotes.slots();
    List<Tile> out = new ArrayList<>();
    for (MenuKind.Entry e : kind.entries())
      out.add(new Tile(e.id(), e.title(), favourites != null && favourites.favorite(e.id()), e.locked()));
    List<Tile> sorted = new ArrayList<>(out);
    sorted.sort((a, b) -> Boolean.compare(b.favorite, a.favorite));
    tiles = sorted;
    if (selectedTile != null && sorted.stream().noneMatch(t -> t.id().equals(selectedTile))) selectedTile = null;
  }

  private float cw() { return Gui.px(993); }
  private float ch() { return Gui.px(720); }
  private float x0() { return (Gui.width() - cw()) / 2; }
  private float y0() { return (Gui.height() - ch()) / 2; }

  /** The header bar ({@code aa_0}): 56 px measured live, dark, top corners rounded, logo and the 30 px close button. */
  private static float headerH() {
    return Gui.px(56);
  }

  private final Widgets.Hover exit = new Widgets.Hover();

  @Override
  protected float[] animationBox() {
    return new float[] {x0(), y0(), cw(), ch()};
  }

  @Override
  protected void draw(int mx, int my, float partial) {
    if (BadlionCosmetics.ACCOUNT.version() != builtVersion) { // the list changed under the open menu (account switch)
      kind.validate();
      rebuild();
    }
    float x0 = x0(), y0 = y0(), cw = cw(), ch = ch(), p = Gui.px(8), hh = headerH();
    Gui.round(x0, y0, cw, ch, Gui.px(5), Widgets.BG_LIGHT);
    Gui.round(x0, y0, cw, hh, Gui.px(5), 0, Gui.px(5), 0, Widgets.BG_DARK);
    CosmeticWheelScreen.drawLogo(x0 + p, y0 + (hh - Gui.px(45)) / 2, Gui.px(200), Gui.px(45), Gui.px(26));
    float eb = Gui.px(30), ex = x0 + cw - p - eb, ey = y0 + (hh - eb) / 2;
    Widgets.button(ex, ey, eb, eb, null, 0, exit, mx, my, Widgets.BUTTON, Widgets.BUTTON_HOVER, Widgets.WHITE);
    Gui.texture("blc/textures/gui/icon/exit.png", ex + eb * 0.15f, ey + eb * 0.15f, eb * 0.7f, eb * 0.7f, Widgets.WHITE);
    click(ex, ey, eb, eb, this::close);
    float lx = x0 + p, ly = y0 + hh + p, colH = ch - hh - p * 2;
    drawLeft(lx, ly, colH, mx, my);
    drawRight(lx + Gui.px(400) + p, ly, cw - p * 2 - Gui.px(400) - p, colH, mx, my);
    if (tutorial != null) tutorial.draw(mx, my);
  }

  private void drawLeft(float lx, float ly, float colH, int mx, int my) {
    float w = Gui.px(400), p = Gui.px(8);
    // The title container is a zt_2, which draws no background (seen live).
    Fonts.box(Fonts.Face.MENU, Gui.px(26), "Current " + kind.noun, lx, ly, w - p, Gui.px(34), 0.5f, 0.5f, false, Widgets.WHITE);
    float dy = ly + Gui.px(34) + p;
    Gui.round(lx + p, dy, w - p * 2, Gui.px(5), Gui.px(2), Widgets.OUTLINE);
    // icon + keybinds row (400 x 20%)
    float ry = dy + Gui.px(5) + p, rowH = colH * 0.2f;
    String id = kind.slot(slot);
    float cur = w * 0.4f, icon = Gui.px(100);
    if (!id.isEmpty()) kind.icon(id, lx + (cur - icon) / 2, ry, icon, Widgets.WHITE);
    String title = kind.title(id);
    // Unstyled text is jm_0's default, Roboto 18 (measured live), here and for the tile names and Remove.
    Fonts.box(Fonts.Face.MENU, Gui.px(18), title, lx + p, ry + icon, cur - p * 2, Gui.px(30), 0.5f, 0, false, Widgets.WHITE);
    float mx0 = lx + cur + p, mw = w * 0.6f - p * 2, my0 = ry + Gui.px(4);
    float bh = Gui.px(34);
    // Remove: centred with margin-right 8 (IR.java:1617), so 4 px left of the column centre (A4-L13)
    float rmx = mx0 + (mw - Gui.px(95) - Gui.px(8)) / 2;
    Widgets.button(rmx, my0, Gui.px(95), bh, "Remove", Gui.px(18), remove, mx, my, Widgets.BUTTON, Widgets.BUTTON_HOVER, Widgets.WHITE);
    click(rmx, my0, Gui.px(95), bh, () -> assign("")); // kk: aF("")
    // "<noun> Keybind": the slot's bind (Cy.R(CA)); Auto Keybind: the item's own bind (Cy.S(CA)), shown only when
    // Cy.S(CA) isn't null (kj_2.b(gm_2)); a click makes it listen for a key (fe_0)
    keyField(mx0 + mw * 0.01f, my0 + bh + p, mw * 0.98f, bh, kind.noun + " Keybind", blcosmetics.BadlionConfig.keyName(kind.slotKey(slot)));
    String auto = kind.autoKeyItem(slot);
    if (auto == null && listening != null) stopListening(); // the field went away (fe_0.rE)
    if (auto != null) {
      float ax = mx0 + mw * 0.01f, ay = my0 + (bh + p) * 2, aw = mw * 0.98f;
      keyField(ax, ay, aw, bh, "Auto Keybind", listening != null ? listeningText() : kind.binds().get(auto).name());
      click(ax + aw - Gui.px(66), ay + Gui.px(4), Gui.px(62), bh - Gui.px(8), () -> listen(auto)); // the fe_0 input box
    }
    // slot wheel (375, centred, margin-top 4)
    float wy = ry + rowH + Gui.px(4), ws = Gui.px(375), wx = lx + (w - ws) / 2;
    CosmeticWheelScreen.drawWheel(wx, wy, ws);
    int hovered = CosmeticWheelScreen.sector(mx, my, wx, wy, ws);
    for (int i = 0; i < 6; i++) {
      int n = i + (page - 1) * 6;
      String sid = kind.slot(n);
      drawSmallSlot(kind, wx, wy, ws, i, sid, kind.title(sid), hovered == i || i == slot % 6); // kj_2.al: position CA % 6 on every page
      CosmeticWheelScreen.drawNumber(wx, wy, ws, i, String.valueOf(n + 1));
    }
    click(wx, wy, ws, ws, () -> { int sec = CosmeticWheelScreen.sector(Gui.mouseX(), Gui.mouseY(), wx, wy, ws); if (sec >= 0) slot = sec + (page - 1) * 6; }); // kj_2.al
    float c = ws / 3, nw = Gui.px(125), nh = Gui.px(30);
    float navX = wx + c + (c - nw) / 2, navY = wy + c + (c - nh) / 2;
    PageNav.draw(navX, navY, nw, nh, page, 3, mx, my);
    click(navX, navY, nw, nh, () -> page = PageNav.click(navX, navY, nw, nh, page, 3, Gui.mouseX(), Gui.mouseY()));
    // Buy / Settings (bottom, 50 tall, padding 8)
    // the buy container (IR.java:1623, row CENTER) centres its 150 px buttons with 8 px side margins (A4-M6); the
    // Spray menu has no Settings button (kj_2.java:118-124), so Buy sits alone in the middle
    int buttons = kind.emote() ? 2 : 1;
    float by = ly + colH - Gui.px(50) + p, bw = Gui.px(150), total = buttons * (bw + p * 2), bx = lx + (w - total) / 2;
    Widgets.iconButton(bx + p, by, bw, bh, "blc/textures/gui/icon/store_icon.png", "Buy " + kind.plural, buy, mx, my);
    click(bx + p, by, bw, bh, () -> Links.open(kind.store())); // km: open qz() in the browser
    if (kind.emote()) {
      Widgets.iconButton(bx + p * 3 + bw, by, bw, bh, "blc/textures/gui/icon/settings.png", "Settings", settings, mx, my);
      click(bx + p * 3 + bw, by, bw, bh, blcosmetics.BadlionConfig::openPage); // kn: Badlion's settings at EMOTES -> the mod's OneConfig page
      tutorial.target(bx + p * 3 + bw, by, bw, bh);
    }
  }

  /** A slot in the menu's wheel ({@code ck_0(false, ...)}): names highlight, icons aren't tinted. */
  private static void drawSmallSlot(MenuKind kind, float x, float y, float s, int i, String id, String title, boolean highlight) {
    float box = s / 3.0f, bx = x + CosmeticWheelScreen.SLOT[i][0] * s, by = y + CosmeticWheelScreen.SLOT[i][1] * s;
    float el = box * 0.52174f, ex = bx + (box - el) / 2.0f, ey = by + (box - el) / 2.0f, icon = el * 0.85f;
    if (!id.isEmpty()) kind.icon(id, ex + (el - icon) / 2.0f, ey, icon, Widgets.WHITE);
    Fonts.box(Fonts.Face.MENU, Gui.px(18), title, ex, ey + icon, el, el * 0.1f, 0.5f, 0.0f, true,
        highlight ? Widgets.ACTIVE : Widgets.WHITE);
  }

  /**
   * {@code fg_0} (fg_0.java:20-28) in {@code transparent-text-keybind-element} (IR.java:439-441): container-light fill,
   * r5, normal outline, padding 4; the label ({@code -text}: margin-top 4, no vertical centring, so it sits at the top:
   * live its baseline is 25 px below the field's top) and the key ({@code fe_0} with {@code keybind} and {@code -input}:
   * 62 wide, the full content height, dark, the keybind style's 1 px outline, at the right).
   */
  private static void keyField(float x, float y, float w, float h, String label, String key) {
    Gui.round(x, y, w, h, Gui.px(5), Widgets.BUTTON);
    Gui.outline(x, y, w, h, 1, Gui.px(5), Widgets.OUTLINE);
    float size = Gui.px(18);
    Fonts.box(Fonts.Face.MENU, size, label, x + Gui.px(4), y + Gui.px(8), w, Fonts.lineHeight(Fonts.Face.MENU, size), 0, 0, false, Widgets.WHITE);
    float kw = Gui.px(62), kh = h - Gui.px(8), kx = x + w - Gui.px(4) - kw, ky = y + Gui.px(4);
    Gui.round(kx, ky, kw, kh, Gui.px(5), Widgets.BG_DARK);
    Gui.outline(kx, ky, kw, kh, 1, Gui.px(5), Widgets.OUTLINE);
    KeyBox.keyText(key, kx, ky, kw, kh, size);
  }

  // ---- the Auto Keybind field's input (fe_0, research/src/net/badlion/a/fe_0.java) ----

  /** The item being rebound while the field listens ({@code fe_0.afD}), and the codes so far ({@code afE..afH}). */
  private String listening;
  private int lKey = -1, lCtrl = -1, lAlt = -1, lShift = -1;

  /** Keys that can't follow a modifier ({@code fe_0.afB}). */
  private static final java.util.Set<Integer> NO_COMBO = java.util.Set.of(59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 87, 88, 0, 1, 58, 70, 222);

  /** {@code fe_0.m}: a left click on the box starts listening; any button while listening is a key ({@code -100 + b}). */
  private void listen(String item) {
    listening = item;
    lKey = lCtrl = lAlt = lShift = -1;
    ItemBinds.capturing = true;
  }

  /** {@code fe_0.a(IR)} while listening: the modifier so far, then "____" blinking at 1 Hz. */
  private String listeningText() {
    String s = lCtrl >= 0 ? "CTRL + " : lAlt >= 0 ? "ALT + " : lShift >= 0 ? "SHIFT + " : "";
    return System.currentTimeMillis() % 1000L > 500L ? s : s + "____";
  }

  /**
   * {@code fe_0.bm(code)}: ESC clears the bind; CTRL/ALT/SHIFT are remembered (one at a time) and also count as the key
   * if nothing follows; any other key saves the bind with the modifier held so far.
   */
  private void listenKey(int code) {
    if (code == 1) { // KEY_ESCAPE
      lKey = 0;
      lCtrl = lAlt = lShift = -1;
      saveListening();
      return;
    }
    boolean ctrl = code == 29 || code == 157, alt = code == 56 || code == 184, shift = code == 42 || code == 54;
    if (ctrl || alt || shift) {
      // fe_0.aa: a second, different modifier cancels (Badlion also explains why in a popup)
      if ((ctrl && (lAlt >= 0 || lShift >= 0)) || (alt && (lCtrl >= 0 || lShift >= 0)) || (shift && (lCtrl >= 0 || lAlt >= 0))) {
        stopListening();
        return;
      }
      if (ctrl) lCtrl = code;
      else if (alt) lAlt = code;
      else lShift = code;
      if (lKey == -1) lKey = code;
      return;
    }
    if ((lCtrl >= 0 || lAlt >= 0 || lShift >= 0) && NO_COMBO.contains(code)) { // with Badlion's "not allowed" popup
      stopListening();
      return;
    }
    lKey = code;
    saveListening();
  }

  /** {@code fe_0.save()}: the bind from the codes (a modifier counts only if it isn't the key itself), then stop. */
  private void saveListening() {
    String item = listening;
    if (item != null) {
      ItemBinds.Bind b = lKey == -1 ? ItemBinds.Bind.NONE : new ItemBinds.Bind(lKey,
          lCtrl >= 0 && lCtrl != lKey, lAlt >= 0 && lAlt != lKey, lShift >= 0 && lShift != lKey);
      kind.binds().set(item, b);
    }
    stopListening();
  }

  /** {@code fe_0.cancel()}. */
  private void stopListening() {
    listening = null;
    lKey = lCtrl = lAlt = lShift = -1;
    ItemBinds.capturing = false;
  }

  @Override
  public void handleKeyboard() {
    if (listening == null) {
      super.handleKeyboard();
      return;
    }
    int code = org.lwjgl.input.Keyboard.getEventKey();
    if (org.lwjgl.input.Keyboard.getEventKeyState()) listenKey(code);
    else saveListening(); // fe_0.e: a key released while listening saves
  }

  @Override
  public void removed() {
    stopListening();
    super.removed();
  }

  private List<Tile> visible() {
    String q = search.query().toLowerCase(Locale.ROOT);
    if (q.isEmpty()) return tiles;
    List<Tile> out = new ArrayList<>();
    for (Tile t : tiles) if (t.title.toLowerCase(Locale.ROOT).contains(q)) out.add(t);
    return out;
  }

  private void drawRight(float rx, float ry, float rw, float colH, int mx, int my) {
    float p = Gui.px(8), hh = Gui.px(34);
    Fonts.box(Fonts.Face.MENU, Gui.px(26), "Available " + kind.plural, rx + p, ry, rw, hh, 0, 0.5f, false, Widgets.WHITE);
    float sx = rx + rw - Gui.px(300);
    search.draw(sx, ry, Gui.px(300), hh, mx, my);
    click(sx, ry, Gui.px(300), hh, () -> search.click(sx, ry, Gui.px(300), hh, Gui.mouseX(), Gui.mouseY()));
    float dy = ry + hh + p;
    Gui.round(rx + p, dy, rw - p * 2, Gui.px(5), Gui.px(2), Widgets.OUTLINE);
    float ey = dy + Gui.px(5) + p, eh = Gui.px(540);
    Gui.rect(rx, ey, rw, eh, Widgets.BG);
    float ix = rx + Gui.px(4), iy = ey + Gui.px(4), iw = rw - Gui.px(8), ih = eh - Gui.px(8);
    List<Tile> list = visible();
    float cell = Gui.px(182);
    int cols = Math.max(1, (int) (iw / cell));
    float content = (float) Math.ceil(list.size() / (double) cols) * cell;
    scroll.update(ix, iy, iw, ih, content);
    scroll.trackBox(rx, ey, rw, eh);
    scrollArea(ix, iy, iw, ih, scroll);
    Gui.pushClip(ix, iy, iw, ih);
    for (int i = 0; i < list.size(); i++) {
      float tx = ix + (i % cols) * cell + Gui.px(4), ty = iy + (i / cols) * cell + Gui.px(4) - scroll.offset();
      if (ty > iy + ih || ty + Gui.px(174) < iy) continue;
      drawTile(list.get(i), tx, ty, mx, my, Gui.inside(mx, my, ix, iy, iw, ih));
    }
    Gui.popClip();
    scroll.draw(); // gl_1: the track shows even when nothing scrolls
    click(rx + rw - Gui.px(8) - Scroll.BAR, ey, Scroll.BAR, eh, () -> scroll.press(Gui.mouseX(), Gui.mouseY()));
    // footer
    float fy = ry + colH - Gui.px(50) + p, total = Gui.px(205) + p + Gui.px(262), fx = rx + (rw - total) / 2;
    keyField(fx, fy, Gui.px(205), hh, "Wheel Keybind", blcosmetics.BadlionConfig.keyName(kind.wheelKey()));
    keyField(fx + Gui.px(205) + p, fy, Gui.px(262), hh, kind.noun + " Menu Keybind", blcosmetics.BadlionConfig.keyName(kind.menuKey()));
  }

  /**
   * {@code cj_0}: star, for emotes the infinite toggle (right) and the lock (locked), the 100 px icon, the name;
   * selected = 3 px outline.
   */
  private void drawTile(Tile t, float x, float y, int mx, int my, boolean inList) {
    float s = Gui.px(174), p = Gui.px(8), icon = Gui.px(20);
    Widgets.Hover h = tileHover.computeIfAbsent(t.id, k -> new Widgets.Hover());
    boolean over = inList && Gui.inside(mx, my, x, y, s, s) && Gui.visible(x, y, s, s);
    Gui.round(x, y, s, s, Gui.px(5), Gui.lerp(Widgets.BUTTON, Widgets.BUTTON_HOVER, h.update(over)));
    Gui.outline(x, y, s, s, 1, Gui.px(5), Widgets.OUTLINE);
    if (t.id.equals(selectedTile)) Gui.outline(x, y, s, s, 3, Gui.px(5), Widgets.ACTIVE);
    float hx = x + p, hy = y + p, hw = s - p * 2;
    Gui.texture(t.favorite ? "blc/textures/gui/icon/star.png" : "blc/textures/gui/icon/star_outline.png", hx, hy, icon, icon, Widgets.WHITE);
    float rxp = hx + hw - icon - (t.locked ? icon + Gui.px(4) : 0);
    boolean inf = kind.emote() && Emotes.infinite(t.id);
    if (kind.emote()) { // cj_0.java:51-62: the repeat toggle and the lock exist for EMOTE tiles only
      if (inf) Gui.round(rxp, hy, icon, icon, Gui.px(5), Widgets.ACTIVE);
      else if (Gui.inside(mx, my, rxp, hy, icon, icon)) Gui.round(rxp, hy, icon, icon, Gui.px(5), Widgets.BUTTON_HOVER);
      Gui.texture("blc/textures/gui/icon/arrow-circle.png", rxp, hy, icon, icon, Widgets.WHITE);
      // Locked emotes show the premium gem (gp_1.zF = gui/premium/prem_256.png), not a padlock.
      if (t.locked) Gui.texture("blc/textures/gui/premium/prem_256.png", rxp + icon + Gui.px(4), hy, icon, icon, Widgets.WHITE);
    }
    float img = Gui.px(100);
    kind.icon(t.id, x + (s - img) / 2, hy + icon, img, Widgets.WHITE);
    Fonts.box(Fonts.Face.MENU, Gui.px(18), t.title, x + (s - Gui.px(140)) / 2, hy + icon + img, Gui.px(140), Gui.px(50) - p,
        0.5f, 0.5f, true, Widgets.WHITE);
    click(x, y, s, s, () -> assign(t.id));
    click(hx, hy, icon, icon, () -> { // AJ star: favourite toggle; kj_2 rebuilds the tiles, so the selection clears (A4-L12)
      Emotes.setFavorite(t.id, !t.favorite);
      selectedTile = null;
      rebuild();
    });
    if (kind.emote()) {
      click(rxp, hy, icon, icon, () -> Emotes.setInfinite(t.id, !Emotes.slots().infinite(t.id))); // AJ repeat
      if (t.locked) tooltip("Locked to Premium Users", rxp + icon + Gui.px(4), hy, icon, icon, mx, my);
      tooltip(inf ? "Disable Infinite Emote" : "Enable Infinite Emote", rxp, hy, icon, icon, mx, my);
    }
  }

  @Override
  protected void press(int mx, int my, int button) {
    if (listening != null) {
      listenKey(-100 + button); // fe_0.m: -100 + button
      return;
    }
    if (button == 0 && Toasts.press(mx, my)) return;
    if (button == 0 && tutorial != null && tutorial.press(mx, my)) return;
    if (button == 0) Widgets.Search.blur(); // EC loses focus on any click (LOSE_FOCUS); a click on the field focuses it again
    super.press(mx, my, button);
  }

  /** {@code kj_2.aF(id)}: assigns the item to the selected slot and selects its tile. */
  private void assign(String id) {
    selectedTile = id.isEmpty() ? null : id;
    kind.assign(slot, id);
  }

  @Override
  protected void release(int x, int y, int button) {
    super.release(x, y, button);
    scroll.release();
  }

  @Override
  protected void key(char c, int key) {
    if (search.key(c, key)) scroll.reset();
  }
}
