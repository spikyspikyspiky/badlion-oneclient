package blcosmetics.render;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;
import java.util.OptionalInt;
import java.util.WeakHashMap;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.resource.Identifier;

/**
 * The enchantment glint Badlion draws over cape geometry: per-player {@code cosmeticData.glintData} ({@code adl_0},
 * parsed in {@code aCV.brp}, research/src/net/badlion/a/aCV.java:132-148) and the two-pass draw {@code aDW.a(Runnable,
 * aCO)} (aDW.java:17-41), called after each cape strip ({@code aed_0.java:439-442}, {@code aDZ.java:440-443}) and over
 * the shoulder pads ({@code aDX.java:213-220}). The MD5 cape's glint ({@code aht_0.java:304-307}) is not wired here.
 */
public final class CosmeticGlint {
  /**
   * {@code aCV.brp}: a parsed glintData is switched off unless the <em>viewer's</em> account has the
   * {@code premiumplus} permission ({@code Wrapper.getPermissions()}). The mod can't read that permission (it comes
   * from Badlion's encrypted permissions call), so it assumes a viewer without it, exactly as Badlion draws for one;
   * {@code -Dblcosmetics.viewerPremiumPlus=true} draws as for a premium+ viewer.
   */
  /** Whether the viewer counts as premium+ ({@code -Dblcosmetics.viewerPremiumPlus}; see {@link #color}). */
  public static boolean viewerPremiumPlus = Boolean.getBoolean("blcosmetics.viewerPremiumPlus");
  /** {@code WO.aMA}: the 1.8 item glint texture. */
  private static final Identifier GLINT = new Identifier("textures/misc/enchanted_item_glint.png");
  /** {@code adl_0.glintColor}'s default, {@code new aCO(-8372020)}. */
  private static final int DEFAULT_COLOR = -8372020;
  private static final Map<Equipped, java.util.Optional<blcosmetics.ModColor>> PARSED = new WeakHashMap<>();

  private CosmeticGlint() {}

  /**
   * {@code aCV.brT()} and {@code aCV.getGlintColor().brd()}: the glint colour (ARGB) when this cosmetic draws a glint,
   * else empty. Only capes carry glint data ({@code aCV.brU} returns null for every other type).
   */
  public static OptionalInt color(Equipped e) {
    if (!viewerPremiumPlus || e.type != CosmeticType.CAPE || e.data == null) return OptionalInt.empty();
    java.util.Optional<blcosmetics.ModColor> c = PARSED.computeIfAbsent(e, CosmeticGlint::parse);
    if (c.isEmpty()) return OptionalInt.empty();
    // aCV.awr moves the glint colour with the item's mod colour (aCY.V, aCY.java:1257-1262), which the bind runs only for a
    // cape that allows chroma and whose data holds a colour (load/a.java:52), when that colour isn't transparent (unless
    // BREATHING), once per client tick.
    blcosmetics.Catalog catalog = blcosmetics.BadlionCosmetics.catalog();
    blcosmetics.Catalog.Def def = catalog == null ? null : catalog.def(e.type, e.id);
    if (def != null && def.allowChroma && e.data.has("color")) {
      blcosmetics.ModColor mod = e.color(catalog);
      if (!((mod.held() >>> 24) == 0 && !mod.breathing())) c.get().update(FrameClock.clientTicks());
    }
    return OptionalInt.of(c.get().held());
  }

  /**
   * glintData is a JSON string holding {@code {"glint": bool, "glintColor": aCO}} (Gson field names of {@code adl_0}
   * and {@code aCO}; {@code aCO.color} is {@code {"red","green","blue","alpha"}} bytes). Defaults follow the field
   * initialisers: glint true, colour -8372020. A bad value logs in Badlion and leaves no glint.
   * <p>{@code brd()} returns the colour the item holds: for CHROMA / RAINBOW / BREATHING Badlion moves it on its
   * account-wide clock ({@code aCO.awr}), as {@code ModColor.update} does (stage 6).
   */
  private static java.util.Optional<blcosmetics.ModColor> parse(Equipped e) {
    JsonElement raw = e.data.get("glintData");
    if (raw == null || !raw.isJsonPrimitive()) return java.util.Optional.empty();
    try {
      JsonObject glint = JsonParser.parseString(raw.getAsString()).getAsJsonObject();
      if (glint.has("glint") && !glint.get("glint").getAsBoolean()) return java.util.Optional.empty();
      if (!glint.has("glintColor") || !glint.get("glintColor").isJsonObject()) return java.util.Optional.of(blcosmetics.ModColor.fixed(DEFAULT_COLOR));
      JsonObject aco = glint.getAsJsonObject("glintColor");
      // aCO.brd(): a disabled colour is the transparent css (0, 0, 0, 0).
      if (aco.has("enabled") && !aco.get("enabled").getAsBoolean()) return java.util.Optional.of(blcosmetics.ModColor.fixed(0));
      // Gson builds aCO through aCO() = aCO(-1): without a "color" field the colour stays white.
      int argb = -1;
      if (aco.has("color") && aco.get("color").isJsonObject()) {
        JsonObject c = aco.getAsJsonObject("color");
        argb = channel(c, "alpha") << 24 | channel(c, "red") << 16 | channel(c, "green") << 8 | channel(c, "blue");
      }
      String mode = aco.has("mode") && aco.get("mode").isJsonPrimitive() ? aco.get("mode").getAsString() : "STATIC";
      return java.util.Optional.of(blcosmetics.ModColor.mode(argb, mode, null));
    } catch (RuntimeException bad) {
      return java.util.Optional.empty();
    }
  }

  /** A {@code U} channel: a Java byte in the JSON (signed or not), 0 when absent (Gson leaves the field 0). */
  private static int channel(JsonObject c, String name) {
    return c.has(name) ? c.get(name).getAsInt() & 0xFF : 0;
  }

  /**
   * {@code aDW.a(Runnable, aCO)} (aDW.java:17-41): glint colour, glint texture, additive blend (768, 1), two texture
   * matrix passes (scale 0.5, scroll over 3000 ms rotated -50, then over 4873 ms rotated 10), each re-running the
   * geometry; then back to the modelview matrix and blend (770, 771). The cosmetic texture is not re-bound.
   */
  public static void draw(int argb, Runnable geometry) {
    GlStateManager.color4f((argb >> 16 & 255) / 255.0f, (argb >> 8 & 255) / 255.0f, (argb & 255) / 255.0f,
        (argb >>> 24) / 255.0f);
    CosmeticTextures.bind(GLINT);
    GlStateManager.blendFunc(768, 1);
    GlStateManager.matrixMode(5890);
    GlStateManager.pushMatrix();
    GlStateManager.scalef(0.5f, 0.5f, 0.5f);
    float f2 = (float) (ItemCosmetics.systemTime.getAsLong() % 3000L) / 3000.0f / 8.0f * 16.0f;
    GlStateManager.translatef(f2, 0.0f, 0.0f);
    GlStateManager.rotatef(-50.0f, 0.0f, 0.0f, 1.0f);
    geometry.run();
    GlStateManager.popMatrix();
    GlStateManager.pushMatrix();
    GlStateManager.scalef(0.5f, 0.5f, 0.5f);
    float f3 = (float) (ItemCosmetics.systemTime.getAsLong() % 4873L) / 4873.0f / 8.0f * 16.0f;
    GlStateManager.translatef(-f3, 0.0f, 0.0f);
    GlStateManager.rotatef(10.0f, 0.0f, 0.0f, 1.0f);
    geometry.run();
    GlStateManager.popMatrix();
    GlStateManager.matrixMode(5888);
    GlStateManager.blendFunc(770, 771);
  }
}
