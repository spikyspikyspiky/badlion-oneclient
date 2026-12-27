package blcosmetics.render;

import blcosmetics.Catalog;
import blcosmetics.Equipped;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;

/**
 * Badlion's flat capes: {@code aDX.a(ada, model, aCV)} (research/src/net/badlion/a/aDX.java:51-225) with the strips of
 * {@code aed_0} (RECTANGLE, CURVED_RECTANGLE) and {@code aDZ} (DYNAMIC_CURVE). On macOS Badlion draws these through its
 * GL 2.1 fallback (display list / client arrays, {@code aed_0.java:397-448}, {@code aDZ.java:391-452}): position and
 * texture only, lighting off, the entity's lightmap coordinate on unit 1, so faces are unshaded. This draws the same
 * strips in immediate mode with the lightmap coordinate vanilla already set for the entity.
 */
public final class CapeRenderer {
  private final Binder binder;
  /** {@code aCY.bsm()} / {@code aCY.bsl()}: the shared rectangle and curved strips. */
  private final float[] rectangle = CapeGeometry.rectangle(1, 0, 0), curved = CapeGeometry.rectangle(6, 5, 0);
  /** {@code aCY.bsn()}: one dynamic cape per player; created flat on first sight ({@code d(0, 0, true)}). */
  private final Map<UUID, Dynamic> dynamic = new HashMap<>();
  /** {@code aDZ.cvz}: a static the RECTANGLE / CURVED draw also reads (aed_0.java:419, Badlion's quirk). */
  private static boolean dynamicTint;
  /** {@code aDZ.cwG}: +1 every 16.67 ms of wall time, counted once per frame ({@code aDZ.ay}, called from {@code ave.av}). */
  private static long phaseTicks, lastPhaseNanos;
  private final ModelPart shoulders;

  /** World unload: forget every player's dynamic cape (Badlion's {@code aCY.bso()} on disconnect). */
  void clear() {
    dynamic.clear();
  }

  private static final class Dynamic {
    final float[] mesh = CapeGeometry.dynamic(phaseTicks / 10f, 0);
    float lastAmplitude, lastF3, lastF10;
    /** {@code aDZ.cwP}: {@code sin(1.5 pi + phase) * amplitude} of the last rebuild (0 for the flat first mesh). */
    float cwP;
    /**
     * The phase counter the mesh and {@code cwP} were last built for (-1: the flat first mesh, built differently). Both
     * are functions of the phase and the amplitude only, so a rebuild with the same two is skipped (stage 17: the
     * counter steps at 60 Hz, the frames come faster).
     */
    long builtPhase = -1;
  }

  public CapeRenderer(Binder binder) {
    this.binder = binder;
    // aDX.a(wb_0): a part at texture offset (0, 17) on the 22 x 23 cape texture, two 2 x 1 x 5 shoulder pads.
    Model base = new Model() {};
    shoulders = new ModelPart(base, 0, 17);
    shoulders.setTextureSize(22, 23);
    shoulders.addBox(-5.0f, -1.0f, -2.0f, 2, 1, 5, 0.0f);
    shoulders.addBox(3.0f, -1.0f, -2.0f, 2, 1, 5, 0.0f);
  }

  /** {@code aDZ.ay(nanoTime)}: once per rendered frame, before anything draws. */
  public static void frameTick(long nanos) {
    if (nanos - lastPhaseNanos > 16_666_666L) {
      lastPhaseNanos = nanos;
      ++phaseTicks;
    }
  }

  /** Draws one Badlion cape; the texture is already bound by {@link Binder#bind}. */
  public void render(RenderContext c, Equipped cape) {
    Catalog.Def def = binder.catalog().def(cape.type, cape.id);
    if (!cape.alwaysOverlay()) GlStateManager.color4f(1, 1, 1, 1);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
    GlStateManager.pushMatrix();
    if (c.emoting) c.attach(RenderContext.Part.BODY);
    double d5 = MathHelper.sin(c.bodyYaw * (float) Math.PI / 180.0f);
    double d6 = -MathHelper.cos(c.bodyYaw * (float) Math.PI / 180.0f);
    float f3 = MathHelper.clamp((float) c.capeDy * 10.0f, -6.0f, 32.0f);
    float f4 = (float) (c.capeDx * d5 + c.capeDz * d6) * 100.0f;
    float f5 = (float) (c.capeDx * d6 - c.capeDz * d5) * 100.0f;
    if (f4 < 0.0f) f4 = 0.0f;
    if (f4 > 165.0f) f4 = 165.0f;
    Equipped.CloakStyle style = cape.cloakStyle;
    boolean dyn = style == Equipped.CloakStyle.DYNAMIC_CURVE;
    float f6 = dyn ? 16.0f : 32.0f;
    f3 += (float) MathHelper.sin((float) (c.walk * 6.0)) * f6 * c.bob;
    if (!c.emoting && c.sneaking) {
      f4 += 5.0f;
      GlStateManager.translatef(0.0f, 0.1f, 0.0f);
      f3 += 25.0f;
      GlStateManager.translatef(0.0f, 0.05f, -0.0178f);
    }
    GlStateManager.disableLighting();
    GlStateManager.scalef(0.0625f, 0.0625f, 0.0625f);
    GlStateManager.translatef(0.0f, 0.0f, 2.0f);
    if (def != null) {
      Catalog.Sizing s = def.sizing();
      GlStateManager.translatef(s.offsetX, s.offsetY, s.offsetZ);
      GlStateManager.scalef(s.scale, s.scale, s.scale);
    }
    GlStateManager.rotatef(6.0f + Math.min(f4 / 2.0f + f3, 90.0f), 1.0f, 0.0f, 0.0f);
    GlStateManager.rotatef(f5 / 2.0f, 0.0f, 0.0f, 1.0f);
    GlStateManager.rotatef(-f5 / 2.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(-90.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(180.0f, 1.0f, 0.0f, 0.0f);
    float f8 = Math.max(Math.min(0.0f, f3), -3.0f);
    float f9 = Math.min(f4 + f3, 90.0f);
    // aDX.java:115-116: aDX.cwB / cwC, handed to the cape particle spawner (aFo) below.
    float cwB = (f4 - f3) / 2.0f / (float) Math.PI - 1.0f;
    float cwC = (-f4 + f3) / 4.0f / (float) Math.PI + 1.0f;
    boolean multiLayer = def != null && def.multiLayer;
    int coloredIndex = def != null ? def.multiLayerColoredIndex : 1;
    if (multiLayer && coloredIndex != 0) GlStateManager.color4f(1, 1, 1, 1);
    float[] mesh;
    Dynamic d = null;
    if (style == Equipped.CloakStyle.DYNAMIC_CURVE) {
      d = dynamic.get(c.uuid);
      if (d == null) dynamic.put(c.uuid, d = new Dynamic());
      // aDX.java:160-165: Badlion skips the rebuild only while a replay plays back paused (afs_1.ayw(), the Replay
      // module), so in normal play the wave keeps moving behind the pause menu (audit 18 N11; there's no replay here).
      else rebuild(d, f9, f8);
      mesh = d.mesh;
    } else mesh = style == Equipped.CloakStyle.RECTANGLE ? rectangle : curved;
    // aed_0.cvz / aDZ.cvz = true for the first pass; the second layer draws untinted (or tinted, colouredIndex 1).
    // Both strips read aDZ.cvz; only the DYNAMIC path sets it (true, then false for the second layer).
    if (dyn) dynamicTint = true;
    boolean previewLight = dyn && !c.inWorld;
    strip(mesh, cape, dynamicTint, previewLight, dyn);
    if (cape.alwaysOverlay() || multiLayer) {
      if (dyn) dynamicTint = false;
      overlay(cape, def, multiLayer, coloredIndex);
      strip(mesh, cape, dynamicTint, previewLight, dyn);
      GlStateManager.popMatrix();
      GlStateManager.blendFunc(770, 771);
    }
    // aDX.java:138,150,175-177: the spawner after the strips; DYNAMIC scales both by (1 - cwP / 2).
    if (d != null) {
      cwC *= -d.cwP / 2.0f + 1.0f;
      cwB *= -d.cwP / 2.0f + 1.0f;
    }
    blcosmetics.render.particle.Emitters.cape(cape, style == Equipped.CloakStyle.CURVED_RECTANGLE, cwB, cwC);
    GlStateManager.enableLighting();
    GlStateManager.popMatrix();
    if (!cape.shoulders) return;
    // Shoulder pads, lit (aDX.java:198-224).
    GlStateManager.pushMatrix();
    binder.bind(cape);
    if (c.emoting) c.attach(RenderContext.Part.BODY);
    else if (c.sneaking) {
      GlStateManager.translatef(0.0f, 0.2f, 0.0f);
      GlStateManager.rotatef(10.0f, 1.0f, 0.0f, 0.0f);
    }
    GlStateManager.rotatef(-f5 / 2.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.enableBlend();
    cape.color(binder.catalog()).bind();
    ImmediateParts.render(shoulders, 0.0625f);
    // aDX.java:213-220: the glint re-renders the pads.
    OptionalInt glint = CosmeticGlint.color(cape);
    if (glint.isPresent()) CosmeticGlint.draw(glint.getAsInt(), () -> ImmediateParts.render(shoulders, 0.0625f));
    GlStateManager.color4f(1, 1, 1, 1); // W.aer()
    GlStateManager.popMatrix();
    GlStateManager.disableBlend();
  }

  /** {@code aDZ.d(f2, f3, false)}: skipped when nothing moved and the amplitude is 0. */
  private static void rebuild(Dynamic d, float f2, float f3) {
    float amplitude = f2 / 55.0f;
    if (amplitude == d.lastAmplitude && f3 == d.lastF3 && d.lastF10 == amplitude && amplitude == 0.0f) return;
    boolean same = d.builtPhase == phaseTicks && Float.floatToRawIntBits(amplitude) == Float.floatToRawIntBits(d.lastAmplitude);
    d.lastF10 = amplitude;
    if (!same) {
      CapeGeometry.dynamic(phaseTicks / 10.0f, amplitude, d.mesh);
      d.cwP = (float) Math.sin(Math.PI * 1.5f + phaseTicks / 10.0f) * amplitude; // aDZ.java:193
      d.builtPhase = phaseTicks;
    }
    d.lastAmplitude = amplitude;
    d.lastF3 = f3;
  }

  /**
   * One strip draw as {@code aed_0.ap} / {@code aDZ.ao} on the fallback path: the FX program (cape 891), blend on, the
   * mod colour if the tint flag is set, else white; draw; the glint; white; blend off; FX program off. The dynamic strip
   * sets the lightmap coordinate: the entity's in the world (already current), (240, 240) in a menu preview
   * ({@code aDD.cvy}), left set afterwards.
   */
  private void strip(float[] mesh, Equipped cape, boolean tint, boolean previewLight, boolean dynamic) {
    FxShaders.begin(cape, dynamic); // cape 891's cloakFX program (aed_0.java:402-411, aDZ.java:393-402)
    GlStateManager.enableBlend();
    if (tint) cape.color(binder.catalog()).bind();
    else GlStateManager.color4f(1, 1, 1, 1);
    if (previewLight) org.lwjgl.opengl.GL13.glMultiTexCoord2f(org.lwjgl.opengl.GL13.GL_TEXTURE1, 240.0f, 240.0f);
    drawStrip(mesh);
    // aed_0.java:439-442 / aDZ.java:440-443: the glint re-draws the strip (FX program still bound).
    OptionalInt glint = CosmeticGlint.color(cape);
    if (glint.isPresent()) CosmeticGlint.draw(glint.getAsInt(), () -> drawStrip(mesh));
    GlStateManager.color4f(1, 1, 1, 1);
    GlStateManager.disableBlend();
    FxShaders.end();
  }

  private static void drawStrip(float[] mesh) {
    GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
    for (int i = 0; i < mesh.length; i += 5) {
      GL11.glTexCoord2f(mesh[i + 3], mesh[i + 4]);
      GL11.glVertex3f(mesh[i], mesh[i + 1], mesh[i + 2]);
    }
    GL11.glEnd();
  }

  /** {@code aDX.a(aCV, multiLayer, colouredIndex)}: bind the {@code -1} layer, colour it, blendFunc, push. */
  private void overlay(Equipped cape, Catalog.Def def, boolean multiLayer, int coloredIndex) {
    if (multiLayer && coloredIndex == 1) binder.color(cape);
    else GlStateManager.color4f(1, 1, 1, 1);
    if (multiLayer) binder.bindPath(cape, Binder.overlayPath(def));
    else bindStill(cape, def);
    GlStateManager.blendFunc(770, 771);
    GlStateManager.pushMatrix();
  }

  /** Non-multi-layer second layers bind frame 0 of {@code -1}. */
  private void bindStill(Equipped cape, Catalog.Def def) {
    CosmeticTextures.Frames f = binder.textures().get(Binder.overlayPath(def), def.linear(), false);
    CosmeticTextures.bind(f, 0, false);
  }
}
