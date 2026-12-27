package blcosmetics.render;

import blcosmetics.Catalog;
import blcosmetics.Equipped;
import com.google.gson.JsonObject;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * Shields on the left arm or the back: Badlion's {@code aFH} (research/src/net/badlion/a/aFH.java:48-162). Unlit, blended,
 * back faces culled; models.json sizing and {@code inverted}; {@code shield_height} on the arm (before 1.12).
 */
public final class ShieldRenderer {
  private final Binder binder;
  private final Models models;

  public ShieldRenderer(Binder binder, Models models) {
    this.binder = binder;
    this.models = models;
  }

  /** {@code adh_0.fromGlobalData}: the global data's {@code location}, ARM by default. */
  public static boolean onBack(JsonObject global) {
    if (global == null || !global.has("location") || !global.get("location").isJsonPrimitive()) return false;
    return "BACK".equals(global.get("location").getAsString());
  }

  /** {@code aFH.at}: the model exists and has loaded (on 1.8.9 arm shields always draw). */
  public boolean drawable(Equipped e) {
    Catalog.Def def = binder.catalog().def(e.type, e.id);
    ObjModel model = def == null ? null : models.get(def);
    return model != null && model.ready();
  }

  public void render(RenderContext c, Equipped e) {
    Catalog.Def def = binder.catalog().def(e.type, e.id);
    ObjModel model = models.get(def);
    boolean back = onBack(e.global);
    GlStateManager.pushMatrix();
    GlStateManager.clearColor();
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableRescaleNormal();
    GlStateManager.disableLighting();
    GlStateManager.pushMatrix();
    if (!back) {
      c.attach(RenderContext.Part.LEFT_ARM);
      // aFH.f(sneaking, slim, chest)
      GlStateManager.translatef(c.chest ? 0.1f : 0.015f, 0.0f, c.chest ? -0.05f : 0.0f);
      GlStateManager.rotatef(-90.0f, c.chest ? -0.15f : 0.0f, 1.0f, 0.0f);
      GlStateManager.translated(c.sneaking ? (double) -0.1f : 0.0, c.sneaking ? 1.05 : 0.85,
          c.slim && !c.chest ? (double) -0.14f : (double) -0.225f);
      GlStateManager.rotatef(180.0f, 1.0f, 0.0f, 0.0f);
    } else {
      c.attach(RenderContext.Part.BODY);
      // aFH.s(sneaking, chest)
      GlStateManager.rotatef(180.0f, 0.0f, 0.0f, 1.0f);
      GlStateManager.rotatef(c.sneaking ? -3.0f : 0.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.translatef(0.0f, c.sneaking ? -1.1f : -0.9f, c.sneaking ? 0.03f : 0.17f);
      if (c.chest) GlStateManager.translatef(0.0f, 0.0f, 0.06f);
    }
    // aFH.c(adm): models.json sizing, inverted, scale * 0.1.
    Catalog.Sizing s = model.def.sizingData == null ? new Catalog.Sizing() : model.def.sizingData;
    GlStateManager.translatef(s.offsetX, s.offsetY, s.offsetZ);
    if (model.def.shield().inverted) GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.scaled(s.scale * 0.1, s.scale * 0.1, s.scale * 0.1);
    // M3: type-check shield_height so bad server data can't throw between pushMatrix and popMatrix.
    if (!back && e.global != null && e.global.has("shield_height")
        && e.global.get("shield_height").isJsonPrimitive() && e.global.get("shield_height").getAsJsonPrimitive().isNumber())
      GlStateManager.translated(0.0, e.global.get("shield_height").getAsDouble(), 0.0);
    GlStateManager.enableCull();
    boolean multiLayer = def.multiLayer;
    int coloredIndex = def.multiLayerColoredIndex;
    if (multiLayer && coloredIndex != 0) GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    draw(model, e, binder.catalog());
    if (multiLayer) {
      // aFH.c(aCV, colouredIndex): the "-1" layer.
      if (coloredIndex == 1) binder.color(e);
      else GlStateManager.color4f(1, 1, 1, 1);
      binder.bindStill(e, Binder.overlayPath(def));
      GlStateManager.blendFunc(770, 771);
      GlStateManager.pushMatrix();
      draw(model, e, binder.catalog());
      GlStateManager.popMatrix();
      GlStateManager.blendFunc(770, 771);
    }
    blcosmetics.render.particle.Emitters.shield(e, back); // aFH.java:93: afs_0 (THIRD_PERSON_LEFT_HAND, not blocking)
    GlStateManager.enableLighting();
    GlStateManager.popMatrix();
    GlStateManager.cullFace(1029);
    GlStateManager.disableRescaleNormal();
    GlStateManager.popMatrix();
  }

  /** {@code aFH.a(adm, aCV)}: {@code fire_shield} ping-pongs its OBJ frames 0..3 every 166 ms; sub-models follow. */
  private static void draw(ObjModel model, Equipped e, Catalog catalog) {
    int frame = 0;
    if (model.def.modelName.equalsIgnoreCase("fire_shield")) {
      frame = (int) (System.currentTimeMillis() / 166L) % 7;
      if (frame >= 4) frame = 3 - (frame - 3);
    }
    // aDD.java:264-272: shield 250's shieldFX program wraps the main mesh only; sub-models draw with a null aCV
    // (adm_0.hU -> t -> aj(null), adm_0.java:150-161).
    // aFH.java:80-86 sets aDD.cvz around these draws, so the main mesh takes the per-vertex chroma of the item's
    // colour (aDD.b reads aCV.getModColor(); audit 18 N6); sub-models draw with a null aCV, so never.
    FxShaders.begin(e);
    model.draw(frame, e.color(catalog));
    FxShaders.end();
    if (model.subModels != null) for (ObjModel sub : model.subModels) sub.draw(frame);
  }
}
