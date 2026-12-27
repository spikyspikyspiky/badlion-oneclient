package blcosmetics.render;

import blcosmetics.Catalog;
import blcosmetics.Equipped;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * Arm bands: Badlion's {@code aDT.a(ada, model, aCV)} (research/src/net/badlion/a/aDT.java:28-97). On the arm chosen in
 * {@code cosmeticData.armBandData} ({@code {"hand":"LEFT"|"RIGHT"}}, RIGHT by default), unlit, slim arms narrower; the
 * multi-layer texture draws a second pass.
 */
public final class ArmBandRenderer {
  private final Binder binder;
  private final Models models;

  public ArmBandRenderer(Binder binder, Models models) {
    this.binder = binder;
    this.models = models;
  }

  /** {@code armBandData} parsed once per value (stage 14), not on every draw. */
  private static final ParsedData<Void, Boolean> LEFT = new ParsedData<>("armBandData", (raw, none) -> leftHand(raw));

  static boolean leftHand(Equipped e) {
    return LEFT.get(e, null);
  }

  private static boolean leftHand(JsonElement raw) {
    if (raw == null) return false;
    try {
      JsonObject band = new JsonParser().parse(raw.getAsString()).getAsJsonObject();
      return band.has("hand") && "LEFT".equals(band.get("hand").getAsString());
    } catch (RuntimeException bad) {
      return false;
    }
  }

  /**
   * {@code adz_0.a(player, aCV, hand)} (research/src/net/badlion/a/adz_0.java:27-80), first person: only when the band
   * is on the arm being drawn; the texture bound as {@code aCY.Q} binds it, the arm's {@code postRender}, then
   * {@code T(+-0.062 | +-0.032 slim, 0.4, 0)}, {@code rotX 180}, {@code S(0.063 | 0.048, 0.06, 0.064)},
   * {@code S(1.13 | 1.15, 1.13, 1.13)}, the base mesh and the multi-layer overlay. Lit (lighting stays as the arm had it).
   */
  boolean firstPerson(net.minecraft.client.render.model.entity.PlayerModel arms, boolean slim, Equipped e, boolean left) {
    if (leftHand(e) != left) return false;
    Catalog.Def def = binder.catalog().def(e.type, e.id);
    ObjModel model = def == null ? null : models.get(def);
    if (model == null || !model.ready() || !binder.bind(e)) return false;
    GlStateManager.pushMatrix();
    (left ? arms.leftArm : arms.rightArm).transform(0.0625f);
    GlStateManager.translatef(left ? (slim ? 0.032f : 0.062f) : (slim ? -0.032f : -0.062f), 0.4f, 0.0f);
    GlStateManager.rotatef(180.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.scaled(slim ? 0.048 : 0.063, 0.06, 0.064);
    GlStateManager.scalef(slim ? 1.15f : 1.13f, 1.13f, 1.13f);
    model.draw(0);
    if (def.multiLayer && binder.bindPath(e, Binder.overlayPath(def))) model.draw(0, e.color(binder.catalog()));
    GlStateManager.popMatrix();
    return true;
  }

  public void render(RenderContext c, Equipped e) {
    Catalog.Def def = binder.catalog().def(e.type, e.id);
    ObjModel model = def == null ? null : models.get(def);
    if (model == null || !model.ready()) return;
    boolean left = leftHand(e);
    GlStateManager.pushMatrix();
    if (c.sneaking) GlStateManager.translatef(0.0f, 0.2f, 0.0f);
    c.attach(left ? RenderContext.Part.LEFT_ARM : RenderContext.Part.RIGHT_ARM);
    GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 1.0f);
    GlStateManager.rotatef(180.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.rotatef(-90.0f, 1.0f, 0.0f, 0.0f);
    boolean slim = c.slim;
    if (left) GlStateManager.translatef(slim ? -0.032f : -0.062f, 0.4f, 0.0f);
    else GlStateManager.translatef(slim ? 0.032f : 0.062f, 0.4f, 0.0f);
    GlStateManager.scaled(slim ? 0.048 : 0.063, 0.06, 0.064);
    GlStateManager.rotatef(180.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.disableLighting();
    GlStateManager.scalef(slim ? 1.15f : 1.13f, 1.13f, 1.13f);
    model.draw(0); // adm.t(0, false): the base mesh only, in the colour Binder.bind set, never per-vertex chroma
    // aDT.java:72-80: the multi-layer overlay draws with aDD.cvz = true, so a CHROMA colour goes per vertex (A2-M4).
    if (def.multiLayer && binder.bindPath(e, Binder.overlayPath(def))) model.draw(0, e.color(binder.catalog()));
    GlStateManager.enableLighting();
    GlStateManager.popMatrix();
  }
}
