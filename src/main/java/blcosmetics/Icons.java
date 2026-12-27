package blcosmetics;

import blcosmetics.render.Binder;
import blcosmetics.render.CosmeticTextures;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.text.Formatting;
import org.lwjgl.opengl.GL11;

/**
 * Badlion's player icons on nametags and in Tab: which player gets which icon follows Badlion ({@code ap_2.c},
 * research/src/net/badlion/a/ap_2.java:123-178: an {@code INSIDER_NAMETAG_ICON} wins on nametags, Tab takes the first of
 * either; the BLC icon's tint; never on a sneaking or spectating player's tag or beyond 64 blocks), drawn in Badlion's
 * own icon art. The layout is the Lunar mod's, not Badlion's (the user's choice; a deliberate difference): the icons
 * then line up with the Lunar mod's logo, and Badlion's Tab spot before the ping numbers doesn't fit OneClient's ping.
 *
 * <p>Nametag (the Lunar mod's {@code renderLivingLabel} layout): the box grows 6 on each side for a 10-pixel icon inside
 * it on the left, the text moves 6 right, and the icon draws at 0.15 alpha after the see-through text and at full
 * alpha before the opaque text. Next to the Lunar mod's logo on the same tag, whose place that mod fixes beside the
 * name, the Badlion icon goes to its left: the box grows 12 on the left only and the text stays. Order, left to right:
 * Badlion icon, Lunar logo, name, Lunar badge. Drawn inside the label's own transform, so PolyNametag's scale and offsets
 * apply.
 *
 * <p>Tab (the Lunar mod's Tab layout): an 8-pixel icon at the name's x with the name 9 right, and the player's name
 * column 9 wider. No ping number: OneClient's ping is left as it is. With the Lunar mod too, this wrapper is the outer
 * one (priority 1100), so the order matches the nametag's: Badlion icon, Lunar logo, name.
 */
public final class Icons {
  private Icons() {}

  /** {@code aCY.csE}: the plain BLC icon. */
  private static final Equipped BLC_ICON = new Equipped(1, CosmeticType.BLC_NAMETAG_ICON, new com.google.gson.JsonObject(), null);

  /**
   * The nametag icon for a player, or null: the first {@code INSIDER_NAMETAG_ICON} (wins), else the first
   * {@code BLC_NAMETAG_ICON}. Your own list comes from sign-in and already ends with the BLC icon, as Badlion appends it
   * when it loads the account's cosmetics ({@code aCY.java:330-333}); without one (sign-in off or failed) you still get
   * the plain BLC icon, as logged-in Badlion always shows it.
   */
  static Equipped icon(UUID uuid) {
    Equipped found = null;
    List<Equipped> list = BadlionCosmetics.cosmetics(uuid);
    if (list != null) {
      for (int ix = 0, nx = list.size(); ix < nx; ix++) {
        Equipped e = list.get(ix);
        if (e.type == CosmeticType.INSIDER_NAMETAG_ICON) return e;
        if (e.type == CosmeticType.BLC_NAMETAG_ICON && found == null) found = e;
      }
    }
    return found != null ? found : selfFallback(uuid);
  }

  /**
   * {@code aCY.a(UUID,int,int)} (research/src/net/badlion/a/aCY.java:1144-1158): Tab takes the FIRST BLC/INSIDER icon in
   * list order, not insider-wins (L11). Badlion also skips server-disabled entries ({@code aCV.Tx()}) and shows a hidden
   * insider icon with id != 1 as the plain BLC logo ({@code csE}), but both only happen after a server's
   * {@code disable_cosmetics} message ({@code aCY.a(adq_0)}, aCY.java:1612-1650), which the mod never receives (no
   * server channel, singleplayer). So neither applies here (A2-L11).
   */
  static Equipped tabIcon(UUID uuid) {
    List<Equipped> list = BadlionCosmetics.cosmetics(uuid);
    if (list != null) {
      for (int ix = 0, nx = list.size(); ix < nx; ix++) {
        Equipped e = list.get(ix);
        if (e.type == CosmeticType.BLC_NAMETAG_ICON || e.type == CosmeticType.INSIDER_NAMETAG_ICON) return e;
      }
    }
    return selfFallback(uuid);
  }

  /** The plain BLC icon for you when your list has none (see {@link #icon}); null for everyone else. */
  private static Equipped selfFallback(UUID uuid) {
    return BadlionCosmetics.isSelf(uuid) && BadlionCosmetics.binder() != null ? BLC_ICON : null;
  }

  /** Binds the icon's texture (frame {@code millis / frameDelay % frames} when animated); false while it loads. */
  private static boolean bind(Equipped icon) {
    Binder binder = BadlionCosmetics.binder();
    if (binder == null) return false;
    Catalog.Def def = binder.catalog().def(icon.type, icon.id);
    if (def == null) return false;
    String path = Binder.basePath(def);
    if (path == null) return false;
    CosmeticTextures.Frames frames = binder.textures().get(path, def.linear(), true);
    int frame = def.animationData != null && !def.animationData.customFrameDelay
        ? (int) (System.currentTimeMillis() / def.animationData.frameDelay % def.animationData.frames) : 0;
    return CosmeticTextures.bind(frames, frame, false);
  }

  /**
   * {@code aEI}/{@code aCY.a}: {@code bl = aCV.brv() == 1} for EITHER icon type (M2) — the icon with id 1 (the gold
   * insider icon, or the plain BLC logo) is tinted; others draw white. A non-chroma id-1 icon uses its mod colour; a
   * chroma one uses its animated colour (Badlion smooth-shades the quad; the flat colour is close and still animates).
   */
  private static int color(Equipped icon) {
    if (icon.id == 1) {
      ModColor c = icon.color(BadlionCosmetics.catalog());
      return c.chroma() ? c.argb() : c.base();
    }
    return -1;
  }

  // ---- nametags ----

  /**
   * One label's Badlion icon: the box grows {@code left} and {@code right}, the text moves {@code shift}, and the icon's
   * left edge is {@code lunarPad + left} left of the name's vanilla x ({@code lunarPad}: how far the Lunar mod grew the
   * box on this tag, 0 without it).
   */
  public record Tag(Equipped icon, int left, int right, int shift, int lunarPad) {
    /** Alone, or beside the Lunar mod's badge only: the Lunar mod's logo layout. */
    static Tag alone(Equipped icon, int lunarPad) {
      return new Tag(icon, 6, 6, 6, lunarPad);
    }

    /** Beside the Lunar mod's logo: the icon goes left of it, the box grows on the left only. */
    static Tag besideLunarLogo(Equipped icon, int lunarPad) {
      return new Tag(icon, 12, 0, 0, lunarPad);
    }
  }

  private static Entity tagEntity;
  private static String tagLabel;
  private static Tag tag;
  private static int tagFrame = -1;
  /** A frame counter bumped once per rendered frame ({@code runGame}), so the per-label cache below is invalidated
   * every frame (L7): a mod that reuses the same label String across frames must not pin a stale icon decision. */
  private static volatile int frame;

  public static void nextFrame() {
    frame++;
  }

  /**
   * The icon and layout for this label, or null (cached per label within a frame; the nametag mixins ask several times).
   * Null while the mod is switched off ({@link ModSwitch}): the LabyMod mod reads this to place its own icons.
   */
  public static Tag nameTag(Entity e, String label) {
    if (!ModSwitch.on) return null;
    if (e == tagEntity && label == tagLabel && frame == tagFrame) return tag;
    tagEntity = e;
    tagLabel = label;
    tagFrame = frame;
    tag = null;
    if (!BadlionConfig.nameTagIcons || !(e instanceof PlayerEntity player) || e.isSneaking() || player.isSpectator()) return null;
    Entity camera = Minecraft.getInstance().getCamera();
    if (camera != null && e.squaredDistanceTo(camera) > 4096.0) return null;
    // Who has an icon first: most players have none, and the label checks below run regexes (stage 14).
    Equipped icon = icon(e.getUuid());
    if (icon == null) return null;
    String name = strip(player.getGameProfile().getName());
    if (name == null || name.isEmpty() || !strip(label).contains(name)) return null;
    LunarInterop.NameTag lunar = LunarInterop.nameTag(e, label);
    if (lunar == null) return tag = Tag.alone(icon, 0);
    return tag = lunar.logo() ? Tag.besideLunarLogo(icon, lunar.pad()) : Tag.alone(icon, lunar.pad());
  }

  /** {@code Formatting.strip}, without its regex when there is no section sign to strip (the same string back). */
  private static String strip(String s) {
    return s == null || s.indexOf('\u00a7') < 0 ? s : Formatting.strip(s);
  }

  /** How far this label's text moves right. */
  public static int nameTagShift(Entity e, String label) {
    Tag t = nameTag(e, label);
    return t == null ? 0 : t.shift();
  }

  /**
   * Widens the queued background quad: vertices left of the middle move {@code left} left, the others {@code right}
   * right (keeps PolyNametag's corners).
   */
  public static void widenNameTag(BufferBuilder buffer, Entity e, String label) {
    Tag t = nameTag(e, label);
    int count = buffer.getVertexCount();
    if (t == null || count == 0) return;
    java.nio.ByteBuffer bytes = buffer.getBuffer();
    int stride = buffer.getFormat().getVertexSize();
    float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
    for (int i = 0; i < count; i++) {
      float x = bytes.getFloat(i * stride);
      min = Math.min(min, x);
      max = Math.max(max, x);
    }
    float middle = (min + max) / 2;
    for (int i = 0; i < count; i++) {
      float x = bytes.getFloat(i * stride);
      bytes.putFloat(i * stride, x < middle ? x - t.left() : x + t.right());
    }
  }

  /**
   * Before the name tag's background is drawn ({@code NameTagBackgroundMixin}): the box widened for the icon, then a
   * player's name tag border around it ({@code biv.java:370-383}, drawn before the box; the bounds only for wearers).
   */
  public static void beforeNameTagBox(BufferBuilder buffer, Entity e, String label) {
    widenNameTag(buffer, e, label);
    if (e instanceof net.minecraft.entity.living.player.PlayerEntity && blcosmetics.render.NameTagBorder.has(e.getUuid())) {
      float[] box = bounds(buffer);
      if (box != null) blcosmetics.render.NameTagBorder.nameTag(e.getUuid(), box[0], box[1], box[2], box[3]);
    }
  }

  /** The x and y extent of the quads in a buffer ({x0, x1, y0, y1}), or null when it's empty. */
  public static float[] bounds(BufferBuilder buffer) {
    int count = buffer.getVertexCount();
    if (count == 0) return null;
    java.nio.ByteBuffer bytes = buffer.getBuffer();
    int stride = buffer.getFormat().getVertexSize();
    float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
    for (int i = 0; i < count; i++) {
      float x = bytes.getFloat(i * stride), y = bytes.getFloat(i * stride + 4);
      x0 = Math.min(x0, x);
      x1 = Math.max(x1, x);
      y0 = Math.min(y0, y);
      y1 = Math.max(y1, y);
    }
    return new float[] {x0, x1, y0, y1};
  }

  /**
   * One icon pass in the label's transform, as the Lunar mod draws its logo: 10 x 10 at 1 pixel inside the box's left
   * edge and 1.5 above the text line (10 higher for "deadmau5", as vanilla lifts that label), at alpha 0.15 for the
   * see-through pass (depth off) and 1 for the depth-tested one.
   */
  public static void nameTagIcon(Entity e, String label, TextRenderer font, boolean seeThrough) {
    Tag t = nameTag(e, label);
    if (t == null || !bind(t.icon())) return;
    float half = font.getWidth(label) / 2, top = label.equals("deadmau5") ? -10 : 0;
    float x = -half - t.lunarPad() - t.left(), y = top - 1.5f, size = 10;
    int color = color(t.icon());
    int alpha = seeThrough ? 38 : 255; // 0.15 and 1, as bytes
    blcosmetics.render.GlGuard.enter(); // stage 20: the icon's array draw in the GL state guard
    try {
      icon(x, y, size, color, alpha);
    } finally {
      blcosmetics.render.GlGuard.exit();
    }
  }

  private static void icon(float x, float y, float size, int color, int alpha) {
    GlStateManager.enableAlphaTest();
    // biv.java:337,430: Badlion's icon passes run under alphaFunc(GREATER, 0), so the faint see-through pass keeps the
    // icon's anti-aliased edges instead of losing them under vanilla's 0.1 cutoff
    GlStateManager.alphaFunc(516, 0.0f);
    GlStateManager.blendFuncSeparate(770, 771, 1, 0);
    GlStateManager.enableBlend();
    GlStateManager.enableTexture();
    quad(x, y, size, color, alpha);
    GlStateManager.color4f(1, 1, 1, 1);
    GlStateManager.alphaFunc(516, 0.1f); // vanilla's cutoff back
  }

  /** A {@code size} square at (x, y) with the bound texture, tinted {@code rgb} at {@code alpha} (0-255). */
  private static void quad(float x, float y, float size, int rgb, int alpha) {
    Tesselator tesselator = Tesselator.getInstance();
    BufferBuilder b = tesselator.getBuffer();
    b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    int r = rgb >> 16 & 255, g = rgb >> 8 & 255, bl = rgb & 255;
    b.vertex(x, y + size, 0).texture(0, 1).color(r, g, bl, alpha).nextVertex();
    b.vertex(x + size, y + size, 0).texture(1, 1).color(r, g, bl, alpha).nextVertex();
    b.vertex(x + size, y, 0).texture(1, 0).color(r, g, bl, alpha).nextVertex();
    b.vertex(x, y, 0).texture(0, 0).color(r, g, bl, alpha).nextVertex();
    tesselator.end();
  }

  // ---- Tab ----

  /** The icons queued this frame (reused slots, not one record per icon per frame); render thread only. */
  private static Equipped[] tabIcons = new Equipped[16];
  private static float[] tabXs = new float[16], tabYs = new float[16];
  private static int tabCount;

  /** Extra name-column width for this player: 9 when they have an icon. */
  public static int tabWidth(PlayerInfo info) {
    return BadlionConfig.tabIcons && info != null && tabIcon(info.getProfile().getId()) != null ? 9 : 0;
  }

  /** Where the name draws: 9 right of {@code x} when the player's icon goes before it (queued here), else at {@code x}. */
  public static float tabNameX(PlayerInfo info, float x, float y) {
    if (!BadlionConfig.tabIcons || info == null) return x;
    Equipped icon = tabIcon(info.getProfile().getId());
    if (icon == null) return x;
    if (tabCount == tabIcons.length) {
      tabIcons = java.util.Arrays.copyOf(tabIcons, tabCount * 2);
      tabXs = java.util.Arrays.copyOf(tabXs, tabCount * 2);
      tabYs = java.util.Arrays.copyOf(tabYs, tabCount * 2);
    }
    tabIcons[tabCount] = icon;
    tabXs[tabCount] = x;
    tabYs[tabCount++] = y;
    return x + 9;
  }

  /** Draws the queued icons (8 x 8) after the whole list (batching mods such as Argentum would paint over them otherwise). */
  public static void drawTab() {
    if (tabCount == 0) return;
    blcosmetics.render.GlGuard.enter(); // stage 20
    try {
      GlStateManager.enableBlend();
      GlStateManager.blendFuncSeparate(770, 771, 1, 0);
      GlStateManager.enableTexture();
      for (int i = 0; i < tabCount; i++) if (bind(tabIcons[i])) quad(tabXs[i], tabYs[i], 8, color(tabIcons[i]), 255);
      GlStateManager.color4f(1, 1, 1, 1);
    } finally {
      blcosmetics.render.GlGuard.exit();
      java.util.Arrays.fill(tabIcons, 0, tabCount, null);
      tabCount = 0;
    }
  }
}
