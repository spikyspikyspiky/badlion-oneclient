package blcosmetics.render;

import blcosmetics.BadlionConfig;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.ModColor;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;

/**
 * OBJ head, face and body accessories (hats, ears, glasses, masks, bandanas, necklaces, tails, belts, backs): Badlion's
 * {@code aem_0.a(ada, model, aCV)} (research/src/net/badlion/a/aem_0.java:117-214) with {@code aem_0.a(aCV, adm, ada)}
 * (:62-108), unlit, alpha test GREATER 0, back faces culled.
 */
public final class AccessoryRenderer {
  private final Binder binder;
  private final Models models;

  public AccessoryRenderer(Binder binder, Models models) {
    this.binder = binder;
    this.models = models;
  }

  /** {@code aem_0.an}: body cosmetics hang from the body, the rest from the head. */
  private static boolean onBody(CosmeticType t) {
    return t == CosmeticType.NECK || t == CosmeticType.TAIL || t == CosmeticType.BACK || t == CosmeticType.BELT;
  }

  public boolean render(RenderContext c, Equipped e) {
    boolean body = onBody(e.type);
    if (!BadlionConfig.headCosmeticsWithHelmet && !body && c.helmet) return false;
    Catalog.Def def = binder.catalog().def(e.type, e.id);
    if (def == null) return false;
    ObjModel model = models.get(def);
    if (def.hasModel && model == null) return false;
    if (def.hasModel && !model.ready()) return false;
    GlStateManager.pushMatrix();
    GlStateManager.clearColor(); // W.aer: resetColor
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableRescaleNormal();
    GlStateManager.disableLighting();
    GlStateManager.alphaFunc(516, 0.0f);
    GlStateManager.pushMatrix();
    // aem_0.am: the 1.8 sneak offset, except ids 24 and 26.
    if (c.sneaking && e.id != 24 && e.id != 26) GlStateManager.translatef(0.0f, 0.2f, 0.0f);
    if (!body) c.attach(RenderContext.Part.HEAD);
    else if (e.type == CosmeticType.BELT && c.emoting && c.bones != null) {
      // aem_0.java:159-163: during an emote the wrapper is p_0, a VT, so a belt hangs off the emote's "body" bone 0.55
      // down; outside emotes the 1.8.9 wrapper (aPF) isn't one and belts take the body part (audit 18 N1).
      c.bones.bone("body");
      GlStateManager.translatef(0.0f, -0.55f, 0.0f);
    } else c.attach(RenderContext.Part.BODY);
    double scale = 1.0;
    if (def.hasModel) {
      GlStateManager.rotatef(180.0f, 0.0f, 0.0f, 1.0f);
      GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
      scale = model.transform();
    }
    if (c.uuid != null) scale += HeadOffsets.apply(e, def.modelName == null ? "" : def.modelName, c);
    GlStateManager.scaled(scale, scale, scale);
    Catalog.Sizing s = def.sizingData;
    if (s != null) {
      GlStateManager.translatef(s.offsetX, s.offsetY, s.offsetZ);
      GlStateManager.scalef(s.scale, s.scale, s.scale);
    }
    if (def.glow) {
      GLX.multiTexCoord2f(GLX.GL_TEXTURE1, 255, 0);
      GlStateManager.depthMask(false);
    }
    if (def.hasModel) draw(e, def, model, c);
    if (def.glow) {
      GLX.multiTexCoord2f(GLX.GL_TEXTURE1, c.light & 0xFFFF, c.light >> 16);
      GlStateManager.depthMask(true);
    }
    blcosmetics.render.particle.Emitters.head(e); // aem_0.java:206: afp_0
    GlStateManager.alphaFunc(516, 0.1f);
    GlStateManager.enableLighting();
    GlStateManager.popMatrix();
    GlStateManager.cullFace(1029);
    GlStateManager.disableRescaleNormal();
    GlStateManager.popMatrix();
    return true;
  }

  /**
   * {@code aem_0.a(aCV, adm, ada)} (research/src/net/badlion/a/aem_0.java:61-102). Cull is enabled here and left on, as
   * in Badlion. Per-vertex chroma follows its {@code aDD.cvz} call sites (A2-M4): the base model (bandana or not) when
   * the model applies chroma or the cosmetic allows it, regardless of the multi-layer index (:72-80); each
   * {@code applyChroma} sub-model (:86-91); and always the multi-layer overlay pass (:96-100). {@code aDD.M} then
   * colours per vertex only when the mod colour is CHROMA.
   */
  private void draw(Equipped e, Catalog.Def def, ObjModel model, RenderContext c) {
    GlStateManager.enableCull();
    FxShaders.begin(e); // bandana 345's bandanaFX: every aDD.b draw below gets the aCV (aem_0.java:62-108, aDD.java:264-272)
    boolean multiLayer = def.multiLayer; // bl2
    int coloredIndex = def.multiLayerColoredIndex; // n2
    boolean chroma = model.def.applyChroma || def.allowChroma; // bl3
    ModColor color = e.color(binder.catalog()); // aCV.getModColor(), what aDD.b reads
    if (chroma && (!multiLayer || coloredIndex == 0)) binder.color(e);
    ModColor base = chroma ? color : null; // aDD.cvz = bl3
    if (e.type == CosmeticType.BANDANA) {
      GlStateManager.scaled(1.01, 1.01, 1.01);
      model.draw(0, base);
      GlStateManager.scaled(0.9900990099009901, 0.9900990099009901, 0.9900990099009901);
    } else model.draw(0, base);
    if (model.subModels != null) {
      for (ObjModel sub : model.subModels) {
        if (!bindSubModel(e, def, model, sub)) continue;
        boolean subChroma = sub.def.applyChroma; // bl5
        if (subChroma) binder.color(e);
        sub.draw(0, subChroma ? color : null);
      }
    }
    if (multiLayer) {
      // aem_0.c (:216-229): the "-1" layer, tinted for colouredIndex 1, drawn 1% larger with aDD.cvz = true.
      if (coloredIndex == 1) binder.color(e);
      else GlStateManager.color4f(1, 1, 1, 1);
      binder.bindStill(e, Binder.overlayPath(def));
      GlStateManager.blendFunc(770, 771);
      GlStateManager.pushMatrix();
      GlStateManager.scaled(1.01, 1.01, 1.01);
      model.draw(0, color);
      GlStateManager.scaled(0.9900990099009901, 0.9900990099009901, 0.9900990099009901);
      GlStateManager.popMatrix(); // aem_0.bvg (:231-234)
      GlStateManager.blendFunc(770, 771);
    }
    FxShaders.end();
    if (e.type == CosmeticType.BANDANA && def.renderPlayerHead) playerHead(c);
  }

  /**
   * {@code aCY.a(aCV, adm)} (research/src/net/badlion/a/aCY.java:810-867): a sub-model without its own texture draws with
   * the bound one. One with its own texture ({@code subModelTexture}) draws only when the texture key Badlion checks is
   * registered, and that key names the cosmetic's <em>main</em> model ({@code ctv.b(aNN, aoa_02.bHJ())}, aoa_02 the main
   * model; per frame {@code ctv.a(aNN, i, ...)} for animated ones), while {@code load/a} registers sub-model textures under
   * the sub-model's own name and never per frame ({@code load/a.java:74-86, 107-112}). So it draws only for a still
   * cosmetic whose main model has an own-texture sub-model of the same name; Witch Hat's ring (hat 159) and the Squid
   * Hat's eyes (hat 186) don't draw in Badlion (badlionDiff "Cosmetic draws").
   */
  private boolean bindSubModel(Equipped e, Catalog.Def def, ObjModel main, ObjModel sub) {
    if (!sub.def.subModelTexture) return true;
    boolean registered;
    if (def.animationData != null) registered = def.animationData.frames <= 0;
    else {
      registered = false;
      for (ObjModel s : main.subModels) registered |= s.def.subModelTexture && s.def.modelName.equals(main.def.modelName);
    }
    return registered && binder.bindPath(e, Binder.subModelPath(def, sub.def.modelName));
  }

  /**
   * {@code aem_0.b(ada)}: re-draws the head front and hat front over a bandana that renders the player's head, with the
   * render data's skin (empty in a preview without a player: whatever an empty texture name binds). In a preview
   * ({@code aDD.cvy}) without a lightmap coordinate.
   */
  private static void playerHead(RenderContext c) {
    CosmeticTextures.bind(new Identifier(c.skinPath == null ? "" : c.skinPath));
    GlStateManager.pushMatrix();
    GlStateManager.translated(0.0, 0.8, 4.55);
    Tesselator tesselator = Tesselator.getInstance();
    BufferBuilder b = tesselator.getBuffer();
    Integer light = c.inWorld ? c.light : null;
    b.begin(7, light == null ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.PARTICLE);
    quad(b, 1, 0, 0.125, 0.125, 0.25, 0.25, light);
    float f = 0.0625f;
    quad(b, 1 + f, 0.01, 0.625, 0.125, 0.75, 0.25, light);
    tesselator.end();
    GlStateManager.popMatrix();
  }

  /** A square of half-size {@code h} at depth {@code z}, corners in Badlion's order; a lightmap coordinate if given. */
  private static void quad(BufferBuilder b, double h, double z, double u0, double v0, double u1, double v1, Integer light) {
    double[][] corners = {{-h, h, u0, v0}, {-h, -h, u0, v1}, {h, -h, u1, v1}, {h, h, u1, v0}};
    for (double[] k : corners) {
      b.vertex(k[0], k[1], z).texture(k[2], k[3]).color(255, 255, 255, 255);
      if (light != null) b.texture(light >> 16 & 0xFFFF, light & 0xFFFF);
      b.nextVertex();
    }
  }
}
