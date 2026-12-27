package blcosmetics.render;

import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.render.particle.Emitters;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;

/**
 * AURA and BOOTS cosmetics: Badlion's {@code aDA} base (decoded.jar {@code net/badlion/a/aDA}) with {@code aDU}
 * (aura: spawner {@code aFm}) and {@code aDV} (boots: spawner {@code aFn}, right leg then left). Boots with a model
 * (ids 4-7) draw it on both legs; the particle boots and both auras have no model ({@code cvd}: drawn without one).
 */
public final class BootsRenderer {
  private final Binder binder;
  private final Models models;

  public BootsRenderer(Binder binder, Models models) {
    this.binder = binder;
    this.models = models;
  }

  /** {@code aDA.a(aDa, Wb, aCV)}. */
  public void render(RenderContext c, Equipped e) {
    Catalog.Def def = binder.catalog().def(e.type, e.id);
    if (def == null) return;
    ObjModel model = def.modelName == null ? null : models.get(def);
    if (def.modelName != null && model == null) return; // "Boots Missing Model"
    if (model != null && !model.ready()) return;
    GlStateManager.clearColor();
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableRescaleNormal();
    boolean lighting = GlMirror.lighting; // VZ.adV (mirrored, A3-L2)
    GlStateManager.disableLighting();
    GlStateManager.pushMatrix();
    // aDU.b / aDV.b draw nothing; the spawners run from aDU.a / aDV.a after this returns true. Running them here,
    // before the model, changes nothing they read.
    if (e.type == CosmeticType.AURA) Emitters.aura(e);
    else {
      Emitters.boots(e, true);
      Emitters.boots(e, false);
    }
    Catalog.Sizing s = def.sizingData;
    if (s != null) {
      GlStateManager.translatef(s.offsetX, s.offsetY, s.offsetZ);
      GlStateManager.scalef(s.scale, s.scale, s.scale);
    }
    if (model != null && binder.bind(e)) {
      float f = 0.0625f;
      for (RenderContext.Part leg : new RenderContext.Part[] {RenderContext.Part.LEFT_LEG, RenderContext.Part.RIGHT_LEG}) {
        GlStateManager.pushMatrix();
        if (c.sneaking) GlStateManager.translatef(0.0f, 0.2f, 0.0f);
        c.attach(leg);
        // aDD.cvz = applyChroma || allowChroma: the coloured pass, per-vertex for a chroma colour (aDD.M).
        boolean colored = model.def.applyChroma || def.allowChroma;
        GlStateManager.scalef(1.0f, -1.0f, 1.0f);
        GlStateManager.scalef(f, f, f);
        GlStateManager.translatef(0.0f, -12.0f, 0.0f);
        if (c.boots) {
          GlStateManager.scalef(1.5f, 1.0f, 1.5f);
          GlStateManager.translatef(0.0f, -1.0f, 0.0f);
        }
        model.draw(0, colored ? e.color(binder.catalog()) : null); // adm_0.a(0, false, aCV)
        GlStateManager.popMatrix();
      }
    }
    if (lighting) GlStateManager.enableLighting();
    GlStateManager.popMatrix();
  }
}
