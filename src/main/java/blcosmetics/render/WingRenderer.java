package blcosmetics.render;

import blcosmetics.BadlionConfig;
import blcosmetics.Catalog;
import blcosmetics.Equipped;
import blcosmetics.ModColor;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.util.math.MathHelper;

/**
 * OBJ wings: Badlion's {@code aFR.a(ada, model, aCV)} (research/src/net/badlion/a/aFR.java:50-177). Unlit; a 2 s flap
 * on a wall clock kept per wing cosmetic ({@code czm}, {@code czn}); the second wing is the first mirrored with front
 * faces culled. Wings with a sub-model draw the base untinted, then the sub-model with the {@code _2} texture, tinted.
 */
public final class WingRenderer {
  private final Binder binder;
  private final Models models;
  /** Per wing id: {@code czm} (last time, ms; -1 at start) and {@code czn} (flap time, mod 10 s). */
  private final Map<Integer, double[]> clocks = new HashMap<>();

  public WingRenderer(Binder binder, Models models) {
    this.binder = binder;
    this.models = models;
  }

  /** {@code df_1.getActualWingsScale}: clamp((wingsScaling + 5) / 10, 0.5, 1). */
  public static float actualWingsScale() {
    return MathHelper.clamp((BadlionConfig.wingsScale + 5.0f) / 10.0f, 0.5f, 1.0f);
  }

  public boolean render(RenderContext c, Equipped e) {
    Catalog.Def def = binder.catalog().def(e.type, e.id);
    ObjModel model = def == null ? null : models.get(def);
    if (model == null || !model.ready() || model.mesh(0) == null) return false;
    ObjModel overlay = model.subModels != null && !model.subModels.isEmpty() ? model.subModels.get(0) : null;
    Catalog.Sizing sizing = def.sizing();
    Catalog.WingData wing = def.wings();
    GlStateManager.pushMatrix();
    GlStateManager.clearColor();
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableRescaleNormal();
    GlStateManager.disableLighting();
    if (c.emoting) c.attach(RenderContext.Part.BODY);
    double[] clock = clocks.computeIfAbsent(e.id, k -> new double[] {-1.0, 0.0});
    long now = System.currentTimeMillis();
    if (!Minecraft.getInstance().isPaused()) clock[1] = ((double) now - clock[0] + clock[1]) % 10000.0;
    clock[0] = now;
    float f2 = (float) (1.0 + clock[1] / 2000.0);
    float f3 = f2 * (float) Math.PI * 2.0f;
    float f4 = sizing.scale != 1.0f ? sizing.scale : 0.1f;
    GlStateManager.scalef(f4, f4, f4);
    float f5 = c.sneaking ? wing.sneakOffset : 0.0f;
    float f6 = c.sneaking ? wing.sneakZOffset : 0.0f;
    float f7 = c.chest ? wing.armorOffset : 0.0f;
    GlStateManager.translatef(-1.0f + sizing.offsetX, 2.0f + sizing.offsetY + f5, 2.0f + sizing.offsetZ + f7 + f6);
    if (c.sneaking) GlStateManager.rotatef(30.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.rotatef(180.0f, 1.0f, 0.0f, 0.0f);
    float f8 = actualWingsScale();
    GlStateManager.scalef(f8, f8, f8);
    GlStateManager.enableCull();
    for (int i = 0; i < 2; ++i) {
      GlStateManager.pushMatrix();
      // Badlion translates z by xOffset too.
      GlStateManager.translatef(wing.xOffset, wing.yOffset, wing.xOffset);
      float angle = wing.flapBase - (float) SineTable.cos(f3) * 30; // aFR: XH.cos, not MathHelper
      GlStateManager.rotatef(angle, 0.0f, 1.0f, 0.0f);
      GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
      if (overlay != null) {
        if (i == 1) binder.bind(e);
        GlStateManager.color3f(1.0f, 1.0f, 1.0f);
        model.draw(0);
      }
      binder.color(e);
      // aFR.java:142-160: aDD.cvz is set around this draw only, so the overlay (or the base without one) takes the
      // per-vertex chroma of the item's colour (audit 18 N6); the base under an overlay above draws plain.
      ModColor color = e.color(binder.catalog());
      if (overlay != null) {
        // The "-overlay" texture exists only for still wings (load/a registers it in the still branch).
        if (def.animationData == null && binder.bindStill(e, Binder.wingOverlayPath(def))) overlay.draw(0, color);
      } else model.draw(0, color);
      GlStateManager.popMatrix();
      if (wing.wingTranslate) GlStateManager.translatef(2.0f, 0.0f, 0.0f);
      GlStateManager.scalef(-1.0f, 1.0f, 1.0f);
      if (i == 0) cullFace(1028);
      blcosmetics.render.particle.Emitters.wing(e, angle, 0.0f, i == 0); // aFR.java:169
    }
    GlStateManager.enableLighting();
    cullFace(1029);
    GlStateManager.disableRescaleNormal();
    GlStateManager.popMatrix();
    return true;
  }

  /**
   * Sets the cull mode in GL and in GlStateManager's cache: another mod can leave GL's mode out of step with the cache,
   * which then skips the call (one wing went missing that way).
   */
  static void cullFace(int mode) {
    org.lwjgl.opengl.GL11.glCullFace(mode);
    GlStateManager.cullFace(mode);
  }
}
