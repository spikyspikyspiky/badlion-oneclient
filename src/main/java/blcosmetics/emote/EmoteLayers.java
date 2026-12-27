package blcosmetics.emote;

import blcosmetics.BadlionConfig;
import blcosmetics.mixin.LivingEntityRendererAccessor;
import blcosmetics.render.CapeLayerState;
import blcosmetics.render.RenderContext;
import java.nio.FloatBuffer;
import java.util.List;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.entity.layer.EntityRenderLayer;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.living.LivingEntity;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Other mods' player layers during a Badlion emote (LabyMod coexistence audit #4). The emote replaces the whole player
 * draw ({@code PlayerRendererMixin}), as Badlion's does, so the layers other mods add to the player renderer (LabyMod,
 * Dawn and Lunar cosmetics) would vanish. They draw here instead, on the emote's pose, inside the frame of the emote's
 * body bone: the body bone's rigid transform goes on the GL matrix, and each body part of the renderer's
 * {@link PlayerModel} takes the pivot and angles of the emote bone Badlion's own cosmetics attach to
 * ({@link EmoteController#attach}), relative to that body frame. A layer that reads a part's pivot and angles (LabyMod)
 * gets the bone's exact transform; one that reads only the angles and keeps its own rest pivots (Dawn's anchors) still
 * moves with the body, and its limb items sit right wherever the emote keeps shoulders and hips at vanilla's offsets.
 * The parts are put back afterwards.
 *
 * <p>Vanilla's layers (armour, held items, the cape, stuck arrows, deadmau5 ears) and this mod's stay out: the emote
 * draws armour, held items and Badlion's cosmetics itself and skips the rest, as Badlion does. Costs seven modelview
 * readbacks (the body frame, then each part), only for an emoting player with another mod's layer on the renderer.
 */
final class EmoteLayers {
  private EmoteLayers() {}

  /** {@code PlayerRenderer.scale}'s 0.9375 and {@code LivingEntityRenderer}'s lift into model space. */
  private static final float SCALE = 0.9375f, LIFT = 1.5078125f;
  private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16), BODY_MATRIX = BufferUtils.createFloatBuffer(16);
  private static final float[] M = new float[16], BODY = new float[16], REL = new float[16];
  private static final RenderContext.Part[] PARTS = RenderContext.Part.values();
  /** The parts' pivots and angles before the pose: {@link #parts}' order, six floats each. */
  private static final float[] SAVED = new float[12 * 6];

  /** After the emote drew {@code p} ({@code scale}: the emote model's own scale). */
  static void render(ClientPlayerEntity p, PlayerRenderer renderer, double x, double y, double z, float partial,
                     float scale, EmoteController emote) {
    List<EntityRenderLayer<?>> layers = ((LivingEntityRendererAccessor) renderer).blcosmetics$layers();
    if (!hasForeign(layers)) return;
    PlayerModel model = renderer.getModel();
    ModelPart[] parts = parts(model);
    for (int i = 0; i < parts.length; i++) save(parts[i], i);
    // Model space as LivingEntityRenderer sets it up, scaled by the emote's size relative to the player's, so each
    // bone's transform relative to it is a rotation and a translation only: what a ModelPart can hold.
    float k = scale / SCALE;
    RenderContext.Attach attach = emote.attach();
    matrix(attach, RenderContext.Part.BODY, scale, k, BODY);
    rigid(BODY);
    BODY_MATRIX.clear();
    BODY_MATRIX.put(BODY).flip();
    for (RenderContext.Part part : PARTS) {
      matrix(attach, part, scale, k, M);
      relative(BODY, M, REL);
      set(part(model, part), REL);
    }
    pair(model.head, model.hat);
    pair(model.body, model.jacket);
    pair(model.leftArm, model.leftSleeve);
    pair(model.rightArm, model.rightSleeve);
    pair(model.leftLeg, model.leftPants);
    pair(model.rightLeg, model.rightPants);
    float yaw = p.lastBodyYaw + (p.bodyYaw - p.lastBodyYaw) * partial;
    float headYaw = p.lastHeadYaw + (p.headYaw - p.lastHeadYaw) * partial;
    float pitch = p.lastPitch + (p.pitch - p.lastPitch) * partial;
    float speed = Math.min(1, p.lastWalkAnimationSpeed + (p.walkAnimationSpeed - p.lastWalkAnimationSpeed) * partial);
    float progress = p.walkAnimationProgress - p.walkAnimationSpeed * (1 - partial);
    // Badlion's cape draws from the emote (BadlionCosmetics.renderEmoting) unless its cosmetics hide in emotes; the
    // other mods' one-cape rules read this flag, which the cape layer's callback sets outside emotes.
    CapeLayerState.ran = !BadlionConfig.hideCosmeticsInEmotes;
    GlStateManager.pushMatrix();
    try {
      GlStateManager.translated(x, y, z);
      GlStateManager.rotatef(180.0f - yaw, 0.0f, 1.0f, 0.0f);
      GlStateManager.scalef(-1.0f, -1.0f, 1.0f);
      GlStateManager.scalef(SCALE, SCALE, SCALE);
      GlStateManager.translatef(0.0f, -LIFT, 0.0f);
      GlStateManager.scalef(k, k, k);
      GlStateManager.multMatrix(BODY_MATRIX);
      for (EntityRenderLayer<?> layer : layers) {
        if (!foreign(layer)) continue;
        GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
        @SuppressWarnings("unchecked") EntityRenderLayer<LivingEntity> l = (EntityRenderLayer<LivingEntity>) layer;
        l.render(p, progress, speed, partial, p.ticks + partial, headYaw - yaw, pitch, 0.0625f);
      }
    } finally {
      GlStateManager.popMatrix();
      for (int i = 0; i < parts.length; i++) restore(parts[i], i);
    }
  }

  private static boolean hasForeign(List<EntityRenderLayer<?>> layers) {
    for (EntityRenderLayer<?> l : layers) if (foreign(l)) return true;
    return false;
  }

  /** Another mod's layer: not vanilla's and not this mod's. */
  private static boolean foreign(EntityRenderLayer<?> layer) {
    String n = layer.getClass().getName();
    return !n.startsWith("net.minecraft.") && !n.startsWith("blcosmetics.");
  }

  /**
   * The transform of the bone {@code part} attaches to, into {@code out} (column-major). It is built from the identity,
   * so it is relative to the scaled model space above and needs no camera: model space's inverse (lift, flip, player
   * scale; the body yaw cancels against the emote root's, which differs from vanilla's by 180°), the emote's root scale,
   * then the attach.
   */
  private static void matrix(RenderContext.Attach attach, RenderContext.Part part, float scale, float k, float[] out) {
    GlStateManager.pushMatrix();
    try {
      GlStateManager.loadIdentity();
      GlStateManager.scalef(1 / k, 1 / k, 1 / k);
      GlStateManager.translatef(0.0f, LIFT, 0.0f);
      GlStateManager.scalef(1 / SCALE, -1 / SCALE, -1 / SCALE);
      GlStateManager.scalef(scale, scale, scale);
      attach.apply(part);
      // stage 21: in the entity pass the CPU modelview holds it (no glGet per emoting player and part)
      if (blcosmetics.render.Modelview.copy(out)) {
        if (blcosmetics.render.RenderFlags.checkModelview) blcosmetics.render.Modelview.check(out);
      } else {
        MATRIX.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX);
        MATRIX.get(out);
      }
    } finally {
      GlStateManager.popMatrix();
    }
  }

  /** Sets {@code to}'s pivot and angles from {@code m}: {@code ModelPart.transform} is {@code translate(pivot / 16) rotZ rotY rotX}. */
  private static void set(ModelPart to, float[] m) {
    float[] angles = angles(m);
    to.x = m[12] * 16.0f;
    to.y = m[13] * 16.0f;
    to.z = m[14] * 16.0f;
    to.rotationX = angles[0];
    to.rotationY = angles[1];
    to.rotationZ = angles[2];
  }

  /** Normalises {@code m}'s rotation columns in place, leaving a rotation and a translation (no scale). */
  static void rigid(float[] m) {
    for (int c = 0; c < 3; c++) {
      float len = (float) Math.sqrt(m[c * 4] * m[c * 4] + m[c * 4 + 1] * m[c * 4 + 1] + m[c * 4 + 2] * m[c * 4 + 2]);
      if (len != 0) for (int row = 0; row < 3; row++) m[c * 4 + row] /= len;
    }
  }

  /** {@code out = body⁻¹ · m} for a rigid {@code body} (its inverse: the transposed rotation, then minus its translation). */
  static void relative(float[] body, float[] m, float[] out) {
    for (int c = 0; c < 4; c++) {
      for (int row = 0; row < 3; row++) {
        float v = 0;
        for (int k = 0; k < 3; k++) v += body[row * 4 + k] * (m[c * 4 + k] - (c == 3 ? body[12 + k] : 0));
        out[c * 4 + row] = v;
      }
      out[c * 4 + 3] = m[c * 4 + 3];
    }
  }

  /**
   * The {@code rotZ · rotY · rotX} angles (radians, as x, y, z) of a column-major matrix's rotation, its columns
   * normalised first (a bone may carry a little scale).
   */
  static float[] angles(float[] m) {
    double[] r = new double[9]; // row-major 3x3
    for (int c = 0; c < 3; c++) {
      double len = Math.sqrt(m[c * 4] * m[c * 4] + m[c * 4 + 1] * m[c * 4 + 1] + m[c * 4 + 2] * m[c * 4 + 2]);
      for (int row = 0; row < 3; row++) r[row * 3 + c] = len == 0 ? 0 : m[c * 4 + row] / len;
    }
    double y = Math.asin(Math.max(-1, Math.min(1, -r[6])));
    double x = Math.atan2(r[7], r[8]);
    double z = Math.atan2(r[3], r[0]);
    return new float[] {(float) x, (float) y, (float) z};
  }

  private static ModelPart part(PlayerModel m, RenderContext.Part part) {
    return switch (part) {
      case BODY -> m.body;
      case HEAD -> m.head;
      case LEFT_ARM -> m.leftArm;
      case RIGHT_ARM -> m.rightArm;
      case LEFT_LEG -> m.leftLeg;
      case RIGHT_LEG -> m.rightLeg;
    };
  }

  private static ModelPart[] parts(PlayerModel m) {
    return new ModelPart[] {m.head, m.body, m.leftArm, m.rightArm, m.leftLeg, m.rightLeg,
        m.hat, m.jacket, m.leftSleeve, m.rightSleeve, m.leftPants, m.rightPants};
  }

  /** The second skin layer's part follows its base part, as {@code PlayerModel.setAngles} does. */
  private static void pair(ModelPart from, ModelPart to) {
    to.x = from.x;
    to.y = from.y;
    to.z = from.z;
    to.rotationX = from.rotationX;
    to.rotationY = from.rotationY;
    to.rotationZ = from.rotationZ;
  }

  private static void save(ModelPart p, int i) {
    float[] s = SAVED;
    int o = i * 6;
    s[o] = p.x; s[o + 1] = p.y; s[o + 2] = p.z;
    s[o + 3] = p.rotationX; s[o + 4] = p.rotationY; s[o + 5] = p.rotationZ;
  }

  private static void restore(ModelPart p, int i) {
    float[] s = SAVED;
    int o = i * 6;
    p.x = s[o]; p.y = s[o + 1]; p.z = s[o + 2];
    p.rotationX = s[o + 3]; p.rotationY = s[o + 4]; p.rotationZ = s[o + 5];
  }
}
