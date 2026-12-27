package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A menu's first-open tutorial: Badlion's info popup {@code ze_1} (research/src/net/badlion/a/ze_1.java) as
 * {@code ym_1.a(n, JW)}/{@code zr()}/{@code zL()}/{@code aB(n)} run it (ym_1.java:589-600, 783-824). A menu registers its
 * steps; on open it shows the first step past the menu's saved progress ({@code de_1.viewedInfoPopups}, by menu name),
 * a 400 px card beside the step's element with an arrow at it, and a 50% black backdrop over everything except the card
 * and the element (10 px round it, radius 5: {@code zk_2} with {@code zl_2}s, drawn by {@code yq_1.a(ym_1, zj_2)}).
 * Next/Done saves the progress and moves on. The only menu with a step in 1.8.9 is the Emotes menu ("New Emote
 * Settings", at its Settings button, kj_2.java:156-159). Progress is kept in {@code config/blcosmetics/info-popups.json},
 * starting from Badlion's own (read once from {@code badlion_settings.json}).
 */
final class InfoPopup {
  /** {@code JW}: a step's title, text and the element it points at. */
  record Step(String title, String description) {}

  /** The element's box, in screen pixels, as the menu last drew it. */
  private float ex, ey, ew, eh;
  private final String menu;
  private final List<Step> steps = new ArrayList<>();
  /** {@code Ua}: saved progress when opened; {@code Ub}: the step shown (1-based), past the end when none. */
  private int seen, shown;
  private final Widgets.Hover next = new Widgets.Hover();

  InfoPopup(String menu, Step... steps) {
    this.menu = menu;
    this.steps.addAll(List.of(steps));
    seen = Store.get(menu);
    shown = seen + 1;
  }

  boolean showing() {
    return shown >= 1 && shown <= steps.size();
  }

  /** Where the current step's element is (the menu calls this as it draws the element). */
  void target(float x, float y, float w, float h) {
    ex = x;
    ey = y;
    ew = w;
    eh = h;
  }

  // ze_1's styles (IR.java:688-694): 400 wide, at least 100 tall; header padding 16/16/8/16, title 26 px; description
  // 16 px, wrapped at 350, margin 8 above and below, 16 at the sides; footer row at the end, 35 tall, buttons 100 x 35.
  private static float w() { return Gui.px(400); }

  private List<String> lines(Step s) {
    return wrap(s.description, Gui.px(16), Gui.px(350));
  }

  private float h(Step s) {
    float header = Gui.px(16) + Fonts.lineHeight(Fonts.Face.MENU, Gui.px(26)) + Gui.px(8);
    float desc = Gui.px(8) + lines(s).size() * Fonts.lineHeight(Fonts.Face.MENU, Gui.px(16)) + Gui.px(8);
    float footer = Gui.px(35) + Gui.px(16);
    return Math.max(Gui.px(100), header + desc + footer);
  }

  /** The card's place and the arrow's side, as {@code ze_1.tick} places it. */
  private float[] place(Step s) {
    float w = w(), h = h(s);
    float x = ex + ew + 20.0f, y = ey;
    int side = 0; // LEFT: the card right of the element, arrow on its left edge
    if (x + w > Gui.width()) {
      x = ex - w - 20.0f;
      side = 1; // RIGHT
      if (x < 0.0f) {
        x = ex;
        y = ey + eh + 20.0f;
        side = 2; // TOP
      }
    }
    if (y + h > Gui.height()) {
      if (side == 2) {
        y = ey - h - 20.0f;
        side = 3; // BOTTOM
      } else y = ey + eh - h;
    }
    return new float[] {x, y, w, h, side};
  }

  /** The backdrop, the card and its arrow, over the menu. */
  void draw(int mx, int my) {
    if (!showing()) return;
    Step s = steps.get(shown - 1);
    float[] p = place(s);
    float x = p[0], y = p[1], w = p[2], h = p[3];
    backdrop(x, y, w, h);
    Gui.round(x, y, w, h, Gui.px(5), 0xFF1F1F1F);
    Gui.outline(x, y, w, h, 2, Gui.px(5), Widgets.OUTLINE);
    arrow((int) p[4], x, y, w, h);
    float tx = x + Gui.px(16), ty = y + Gui.px(16);
    Fonts.box(Fonts.Face.MENU, Gui.px(26), s.title, tx, ty, Gui.px(470), Fonts.lineHeight(Fonts.Face.MENU, Gui.px(26)), 0, 0, true, Widgets.WHITE);
    float dy = ty + Fonts.lineHeight(Fonts.Face.MENU, Gui.px(26)) + Gui.px(8) + Gui.px(8), lh = Fonts.lineHeight(Fonts.Face.MENU, Gui.px(16));
    for (String line : lines(s)) {
      Fonts.box(Fonts.Face.MENU, Gui.px(16), line, tx, dy, Gui.px(350), lh, 0, 0, false, Widgets.WHITE);
      dy += lh;
    }
    float bw = Gui.px(100), bh = Gui.px(35), by = y + h - Gui.px(16) - bh, nx = x + w - Gui.px(16) - bw, px = nx - Gui.px(16) - bw;
    boolean first = shown - seen == 1;
    // Previous: transparent, no outline; hidden on the first step (AO.f(n2 == 1, true): disabled and not shown, live)
    if (!first) Fonts.box(Fonts.Face.MENU, Gui.px(18), "Previous", px, by, bw, bh, 0.5f, 0.5f, false, Widgets.WHITE);
    int total = steps.size() - seen, step = shown - seen;
    String label = (step == total ? "Done" : "Next") + " (" + step + "/" + total + ")";
    Widgets.button(nx, by, bw, bh, label, Gui.px(18), next, mx, my, Widgets.ACTIVE, Widgets.ACTIVE_HOVER, Widgets.WHITE); // tab-active
  }

  /** A click: Next/Done advances ({@code aB(1)}); returns true when the popup took it. */
  boolean press(int mx, int my) {
    if (!showing()) return false;
    Step s = steps.get(shown - 1);
    float[] p = place(s);
    float bw = Gui.px(100), bh = Gui.px(35), by = p[1] + p[3] - Gui.px(16) - bh, nx = p[0] + p[2] - Gui.px(16) - bw;
    if (Gui.inside(mx, my, nx, by, bw, bh)) {
      if (shown > Store.get(menu)) Store.put(menu, shown);
      shown++;
    }
    return true; // the backdrop blocks the menu below while the popup shows
  }

  /**
   * {@code yq_1.a(ym_1, zj_2)}: the holes (the card, and the element 10 px round it with radius 5) marked in depth with
   * a nearly clear colour, then the 50% black backdrop behind them over the whole window.
   */
  private void backdrop(float x, float y, float w, float h) {
    float r = 10.0f;
    org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);
    net.minecraft.client.render.platform.GlStateManager.enableDepthTest();
    net.minecraft.client.render.platform.GlStateManager.depthFunc(515);
    net.minecraft.client.render.platform.GlStateManager.pushMatrix();
    net.minecraft.client.render.platform.GlStateManager.translatef(0, 0, 1);
    Gui.rect(x, y, w, h, 0x01FFFFFF);
    Gui.round(ex - r, ey - r, ew + 2 * r, eh + 2 * r, 5.0f, 0x01FFFFFF);
    net.minecraft.client.render.platform.GlStateManager.translatef(0, 0, -1);
    Gui.rect(0, 0, Gui.width(), Gui.height(), 0x80000000);
    net.minecraft.client.render.platform.GlStateManager.popMatrix();
    net.minecraft.client.render.platform.GlStateManager.disableDepthTest();
  }

  /** {@code ze_1.a(IR)}: two triangles, the outline colour then the fill 2 px inside, at the element's middle. */
  private void arrow(int side, float x, float y, float w, float h) {
    float a0, b0, a1, b1, a2, b2, c0, d0, c1, d1, c2, d2;
    float my = ey + eh / 2.0f - 10.0f, mx = ex + ew / 2.0f;
    switch (side) {
      case 0 -> { a0 = x; a1 = x - 10; a2 = x; b0 = my; b1 = my + 10; b2 = my + 20; c0 = x; c1 = x - 8; c2 = x; d0 = my + 2; d1 = my + 10; d2 = my + 18; }
      case 1 -> { a0 = x + w; a1 = x + w; a2 = x + w + 10; b0 = my; b1 = my + 20; b2 = my + 10; c0 = x + w; c1 = x + w; c2 = x + w + 8; d0 = my + 2; d1 = my + 18; d2 = my + 10; }
      case 2 -> { a0 = mx; a1 = mx - 10; a2 = mx + 10; b0 = y - 10; b1 = y; b2 = y; c0 = mx; c1 = mx - 8; c2 = mx + 8; d0 = y - 8; d1 = y; d2 = y; }
      default -> { a0 = mx - 10; a1 = mx; a2 = mx + 10; b0 = y + h; b1 = y + h + 10; b2 = y + h; c0 = mx - 8; c1 = mx; c2 = mx + 8; d0 = y + h; d1 = y + h + 8; d2 = y + h; }
    }
    triangle(a0, b0, a1, b1, a2, b2, Widgets.OUTLINE);
    triangle(c0, d0, c1, d1, c2, d2, 0xFF1F1F1F);
  }

  private static void triangle(float x0, float y0, float x1, float y1, float x2, float y2, int argb) {
    net.minecraft.client.render.platform.GlStateManager.enableBlend();
    net.minecraft.client.render.platform.GlStateManager.blendFunc(770, 771);
    net.minecraft.client.render.platform.GlStateManager.disableTexture();
    Gui.color(argb);
    var t = net.minecraft.client.render.vertex.Tesselator.getInstance();
    var b = t.getBuffer();
    b.begin(4, net.minecraft.client.render.vertex.DefaultVertexFormat.POSITION);
    b.vertex(x0, y0, 0).nextVertex();
    b.vertex(x1, y1, 0).nextVertex();
    b.vertex(x2, y2, 0).nextVertex();
    t.end();
    net.minecraft.client.render.platform.GlStateManager.enableTexture();
    net.minecraft.client.render.platform.GlStateManager.color4f(1, 1, 1, 1);
  }

  /** Greedy word wrap at {@code width}. */
  private static List<String> wrap(String text, float size, float width) {
    List<String> out = new ArrayList<>();
    StringBuilder line = new StringBuilder();
    for (String word : text.split(" ")) {
      String next = line.isEmpty() ? word : line + " " + word;
      if (!line.isEmpty() && Fonts.width(Fonts.Face.MENU, size, next) > width) {
        out.add(line.toString());
        line = new StringBuilder(word);
      } else line = new StringBuilder(next);
    }
    if (!line.isEmpty()) out.add(line.toString());
    return out;
  }

  /** {@code de_1.viewedInfoPopups}: menu name to steps seen. */
  static final class Store {
    private static Map<String, Integer> seen;

    static synchronized int get(String menu) {
      load();
      return seen.getOrDefault(menu, 0);
    }

    static synchronized void put(String menu, int n) {
      load();
      seen.put(menu, n);
      try {
        JsonObject o = new JsonObject();
        seen.forEach(o::addProperty);
        Files.createDirectories(file().getParent());
        Files.writeString(file(), new GsonBuilder().setPrettyPrinting().create().toJson(o));
      } catch (Exception e) {
        BadlionCosmetics.LOG.warn("Couldn't save info popups: {}", e.getClass().getSimpleName());
      }
    }

    private static Path file() {
      return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("blcosmetics").resolve("info-popups.json");
    }

    private static void load() {
      if (seen != null) return;
      seen = new HashMap<>();
      try {
        JsonObject o = null;
        if (Files.exists(file())) o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
        else { // Badlion's own progress, read once
          Path settings = blcosmetics.asset.LocalBadlionAssets.gameDir().map(d -> d.resolve("badlion_settings.json")).orElse(null);
          if (settings != null && Files.exists(settings)) {
            JsonElement s = JsonParser.parseString(Files.readString(settings));
            if (s.isJsonObject() && s.getAsJsonObject().get("viewedInfoPopups") instanceof JsonObject v) o = v;
          }
        }
        if (o != null) for (Map.Entry<String, JsonElement> e : o.entrySet()) if (e.getValue().isJsonPrimitive()) seen.put(e.getKey(), e.getValue().getAsInt());
      } catch (Exception e) {
        // start from nothing seen
      }
    }
  }
}
