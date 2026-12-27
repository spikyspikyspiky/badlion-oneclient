package blcosmetics.render.particle;

import blcosmetics.render.particle.Vec.Mat4;
import blcosmetics.render.particle.Vec.Quat;
import blcosmetics.render.particle.Vec.V3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.mob.MobEntity;

/**
 * The particle side of Badlion's per-player render data {@code aDa} (decoded.jar {@code net/badlion/a/aDa}; research/src
 * {@code ada_0}): world positions and orientations of the limbs, recomputed every frame from the player model
 * ({@code aDa.a(Wb, prevX, prevY, prevZ, partial)}, called from {@code ap_2.renderCosmetic}, research/src/net/badlion/a/
 * ap_2.java:58). The vectors and quaternions are updated in place: particles hold on to them, so attached particles
 * follow the limb.
 */
public final class PlayerPose {

  final V3 leftArm = new V3(), rightArm = new V3(), leftLeg = new V3(), rightLeg = new V3(); // cuc cud cue cuf
  final V3 body = new V3(), bodyHigh = new V3(), bodyTop = new V3(), head = new V3(); // cug cuh cui cuj
  final Quat leftArmRot = new Quat(), rightArmRot = new Quat(), leftLegRot = new Quat(), rightLegRot = new Quat(); // cuk..cun
  final Quat bodyRot = new Quat(), bodyRot2 = new Quat(), bodyRot3 = new Quat(), headRot = new Quat(); // cuo cup cuq cur
  /** {@code ctH..ctM}: position and last-tick position ({@code aDa.g}, every frame). */
  double x, y, z, prevX, prevY, prevZ;
  /**
   * {@code ctU, ctV, ctW, ctX}: last and current body yaw (raw), interpolated head yaw and pitch. Like the rest of
   * {@code aDa.a(d...)} they skip the first frame of each tick ({@code ap_2.a(ada, bet, f)} / {@code ada.hQ}).
   */
  float lastBodyYaw, bodyYaw, headYaw, pitch;
  boolean sneaking, chest;
  private int lastTick = Integer.MIN_VALUE;
  /** The wearer: entity -> PlayerData -> pose -> entity is a cycle the collector frees with the entity. */
  private final ClientPlayerEntity player;

  private PlayerPose(ClientPlayerEntity player) {
    this.player = player;
  }

  /**
   * {@code afx_0.cyp}: the one render data every menu preview shares (static in Badlion), posed by the preview drawing
   * now; no entity, so no sneak drop, sleeping, death tilt or riding, and the partial tick is 0.
   */
  static final PlayerPose PREVIEW = new PlayerPose(null);

  /** {@code ada.a(0, 0, 0, angle, 0, 0, 0, 0, 0, angle, angle, angle, 0)} then {@code ada.a(wb, 0, 0, 0, 0)} (afx_0.java:264-267). */
  static void preview(PlayerModel model, float angle, boolean sneaking) {
    PlayerPose p = PREVIEW;
    p.x = p.y = p.z = p.prevX = p.prevY = p.prevZ = 0;
    p.sneaking = sneaking;
    p.chest = false;
    p.lastBodyYaw = p.bodyYaw = p.headYaw = angle;
    p.pitch = 0;
    p.bones(model, 0.0f);
  }

  /** The pose last computed for this player, or null if it hasn't rendered. Kept on the entity (A3-H1). */
  static PlayerPose of(ClientPlayerEntity p) {
    return blcosmetics.PlayerData.of(p).pose;
  }

  /**
   * Live particles that read this pose (attached to its bones, or Power Up following the feet), counted by
   * {@link ParticleManager} as they're added and removed. Render thread.
   */
  int refs;
  /** The cosmetic list {@link #emits} was worked out for (by identity), and whether any of it can spawn particles. */
  private java.util.List<blcosmetics.Equipped> emitList;
  private boolean emits;

  /**
   * Per frame, where {@code ap_2.renderCosmetic} updates {@code aDa}. The limbs ({@link #bones}, most of the work) are
   * only placed when something can read them this frame (stage 19): a cosmetic in {@code list} that can spawn particles
   * (only spawners and live particles read a pose), or a live particle holding this pose. They are a function of this
   * frame's model and position alone, so skipping a frame nobody reads changes nothing.
   */
  static PlayerPose update(ClientPlayerEntity p, PlayerModel model, float partial, java.util.List<blcosmetics.Equipped> list) {
    blcosmetics.PlayerData data = blcosmetics.PlayerData.of(p);
    PlayerPose pose = data.pose;
    if (pose == null) data.pose = pose = new PlayerPose(p);
    pose.x = p.x;
    pose.y = p.y;
    pose.z = p.z;
    pose.prevX = p.lastX;
    pose.prevY = p.lastY;
    pose.prevZ = p.lastZ;
    pose.sneaking = p.isSneaking();
    pose.chest = p.getArmor(2) != null;
    if (pose.lastTick != p.ticks) pose.lastTick = p.ticks;
    else {
      pose.lastBodyYaw = p.lastBodyYaw;
      pose.bodyYaw = p.bodyYaw;
      pose.headYaw = p.lastHeadYaw + (p.headYaw - p.lastHeadYaw) * partial;
      pose.pitch = p.lastPitch + (p.pitch - p.lastPitch) * partial;
    }
    if (list != pose.emitList || !Emitters.catalogReady()) {
      pose.emitList = list;
      pose.emits = Emitters.mayEmit(list);
    }
    if (pose.emits || pose.refs > 0) pose.bones(model, partial);
    return pose;
  }

  /** {@code aDa.btL()}: the feet, interpolated with the timer's partial tick, written into {@code dest}. */
  V3 feet(V3 dest) {
    float f = player == null ? 0.0f : Emitters.partialTicks();
    return dest.set(lerp(f, (float) prevX, (float) x), lerp(f, (float) prevY, (float) y), lerp(f, (float) prevZ, (float) z));
  }

  private static float lerp(float f, float a, float b) {
    return a + f * (b - a);
  }

  /**
   * Scratch for {@link #bones}, which runs for every wearer every frame (stage 14: nothing allocated). The arithmetic and
   * its order are the same as with fresh objects, so the results are bit for bit the same. Render thread only.
   */
  private final Mat4 mat = new Mat4();
  private final Quat yawRot = new Quat(), partY = new Quat(), partZ = new Quat(), partX = new Quat(), limb = new Quat(),
      offset = new Quat();
  private final V3 offsetBy = new V3(), from = new V3(), to = new V3();

  /** {@code aDa.a(Wb, d, d2, d3, f)}. */
  private void bones(PlayerModel m, float f) {
    positionInto(m.head, 0.0f, -0.4f, 0.0f, head);
    offsetPositionInto(m.leftArm, 0.6f, 1.6f, 0.0f, 0.0f, -0.7f, 0.0f, leftArm);
    offsetPositionInto(m.rightArm, -0.6f, 1.6f, 0.0f, 0.0f, -0.7f, 0.0f, rightArm);
    positionInto(m.leftLeg, 0.0f, 0.7f, 0.0f, leftLeg);
    positionInto(m.rightLeg, 0.0f, 0.7f, 0.0f, rightLeg);
    offsetPositionInto(m.body, 0.0f, 0.95f, -0.2f, 0.0f, 0.0f, 0.0f, body);
    offsetPositionInto(m.body, 0.0f, 1.1f, -0.2f, 0.0f, 0.0f, 0.0f, bodyHigh);
    offsetPositionInto(m.body, 0.0f, 1.2f, 0.0f, 0.0f, 0.0f, 0.0f, bodyTop);
    float yaw = lastBodyYaw + (bodyYaw - lastBodyYaw) * f;
    Quat q = yawRot.setAngleAxis((float) -Math.toRadians(yaw), 0.0f, 1.0f, 0.0f);
    leftArm.rotate(q);
    rightArm.rotate(q);
    body.rotate(q);
    bodyHigh.rotate(q);
    bodyTop.rotate(q);
    V3 at = from.set((float) prevX, (float) prevY, (float) prevZ).lerp(to.set((float) x, (float) y, (float) z), f);
    leftArm.add(at);
    rightArm.add(at);
    leftLeg.add(at);
    rightLeg.add(at);
    body.add(at);
    bodyHigh.add(at);
    bodyTop.add(at);
    head.add(at);
    leftArmRot.set(q).mul(partRotation(m.leftArm));
    rightArmRot.set(q).mul(partRotation(m.rightArm));
    bodyRot.set(q).mul(partRotation(m.body));
    bodyRot2.set(q).mul(partRotation(m.body));
    bodyRot3.set(q).mul(partRotation(m.body));
    if (player == null) { // a preview's wearer (aBf): the legs and head turn with the body only (decoded aDa.java:244-247)
      leftLegRot.set(q);
      rightLegRot.set(q);
      headRot.set(q);
    } else {
      leftLegRot.set(limbRotation(m.leftLeg));
      rightLegRot.set(limbRotation(m.rightLeg));
      headRot.set(limbRotation(m.head));
    }
  }

  /**
   * {@code aDa.a(Wc, Vector3f)}: the point {@code v} in the part's space, in world space, through the same chain as
   * {@code RendererLivingEntity} / {@code RenderPlayer} for 1.8.9 (sneak drop for other players, body yaw, riding clamp,
   * death tilt, sleeping, the 0.9375 scale, the sneak 0.2, the part's pivot and Z/Y/X rotations).
   */
  V3 position(ModelPart part, V3 v) {
    return positionInto(part, v.x, v.y, v.z, new V3());
  }

  /** {@link #position} of {@code (vx, vy, vz)}, written into {@code dest}. */
  private V3 positionInto(ModelPart part, float vx, float vy, float vz, V3 dest) {
    float f4 = partial();
    Mat4 mat = this.mat.identity();
    Minecraft mc = Minecraft.getInstance();
    if (player != null && mc.player != player && player.isSneaking()) mat.translate(0.0f, -0.125f, 0.0f);
    float f3 = bodyYaw(f4);
    if (player == null || !player.isSleeping()) mat.rotate((float) Math.toRadians(180.0f - f3), 0.0f, 1.0f, 0.0f);
    deathOrSleep(mat, f4, f3, false);
    mat.scale(-1.0f, -1.0f, 1.0f);
    mat.scale(0.9375f, 0.9375f, 0.9375f);
    mat.translate(0.0f, -1.5078125f, 0.0f);
    if (player == null ? sneaking : player.isSneaking()) mat.translate(0.0f, 0.2f, 0.0f);
    mat.translate(part.x * 0.0625f, part.y * 0.0625f, part.z * 0.0625f);
    if (part.rotationZ != 0.0f) mat.rotate(part.rotationZ, 0.0f, 0.0f, 1.0f);
    if (part.rotationY != 0.0f) mat.rotate(part.rotationY, 0.0f, 1.0f, 0.0f);
    if (part.rotationX != 0.0f) mat.rotate(part.rotationX, 1.0f, 0.0f, 0.0f);
    return mat.transformPosition(dest.set(vx, vy, vz));
  }

  /** {@code aDa.b(Wc)}: the part's world orientation (legs and head), in a scratch quaternion the caller copies. */
  private Quat limbRotation(ModelPart part) {
    float f3 = partial();
    Mat4 mat = this.mat.identity();
    float f4 = bodyYaw(f3);
    if (player == null || !player.isSleeping()) mat.rotate((float) Math.toRadians(180.0f - f4), 0.0f, 1.0f, 0.0f);
    deathOrSleep(mat, f3, f4, true);
    mat.scale(-1.0f, 1.0f, -1.0f);
    mat.scale(0.9375f, 0.9375f, 0.9375f);
    if (part.rotationZ != 0.0f) mat.rotate(part.rotationZ, 0.0f, 0.0f, 1.0f);
    if (part.rotationY != 0.0f) mat.rotate(-part.rotationY, 0.0f, 1.0f, 0.0f);
    if (part.rotationX != 0.0f) mat.rotate(part.rotationX, 1.0f, 0.0f, 0.0f);
    return limb.setFromNormalized(mat);
  }

  /** Death tilt or sleeping turn, shared by {@code aDa.a(Wc, v)} and {@code aDa.b(Wc)}. */
  private void deathOrSleep(Mat4 mat, float f, float bodyYaw, boolean rotationOnly) {
    if (player == null) return;
    if (player.deathTicks > 0) {
      float t = ((float) player.deathTicks + f - 1.0f) / 20.0f * 1.6f;
      if ((t = (float) Math.sqrt(t)) > 1.0f) t = 1.0f;
      mat.rotate((float) Math.toRadians(t * 90.0f), 0.0f, 0.0f, 1.0f);
    } else if (player.isSleeping()) {
      float angle = sleepRotation(player.getSleepingCameraAngle());
      mat.rotateY((float) Math.toRadians(angle));
      mat.rotateZ((float) Math.toRadians(90.0f)); // aou_0.ca = 90
      mat.rotateY((float) Math.toRadians(270.0f));
    }
  }

  /** {@code UA.sleepDirectionToRotation(UA.rotationToSleepDirection(deg))} (UA.java:32-64): 90 / 0 / 270 / 180, else 0. */
  private static float sleepRotation(float deg) {
    if (deg == 90.0f) return 90.0f;
    if (deg == 270.0f) return 0.0f;
    if (deg == 0.0f) return 270.0f;
    if (deg == 180.0f) return 180.0f;
    return 0.0f;
  }

  /**
   * The interpolated body yaw, or with a living vehicle the head yaw clamped to within 85 degrees of the vehicle's
   * ({@code XH.y} interpolates the shorter way round).
   */
  private float bodyYaw(float f) {
    if (player == null) return interpRot(f, lastBodyYaw, bodyYaw);
    float yaw = interpRot(f, player.lastBodyYaw, player.bodyYaw);
    float head = interpRot(f, player.lastHeadYaw, player.headYaw);
    Entity vehicle = player.vehicle;
    if (player.isRiding() && vehicle instanceof MobEntity mob) {
      yaw = interpRot(f, mob.lastBodyYaw, mob.bodyYaw);
      float d = wrap(head - yaw);
      if (d < -85.0f) d = -85.0f;
      if (d >= 85.0f) d = 85.0f;
      yaw = head - d;
      if (d * d > 2500.0f) yaw += d * 0.2f;
    }
    return yaw;
  }

  /** {@code aDa.a(Wc, v, v2)}: Badlion converts the part's radian angles with toRadians again and rotates the offset
   * about 16-long axes; ported as written. {@code v + rotated v2}, written into {@code dest}. */
  private V3 offsetPositionInto(ModelPart part, float vx, float vy, float vz, float v2x, float v2y, float v2z, V3 dest) {
    float ax = (float) Math.toRadians(part.rotationX), ay = (float) Math.toRadians(part.rotationY), az = (float) Math.toRadians(part.rotationZ);
    Quat q = offset;
    V3 v2 = offsetBy.set(v2x, v2y, v2z);
    v2.rotate(q.setAngleAxis(ax, 16.0f, 0.0f, 0.0f));
    v2.rotate(q.setAngleAxis(ay, 0.0f, 16.0f, 0.0f));
    v2.rotate(q.setAngleAxis(az, 0.0f, 0.0f, 16.0f));
    return dest.set(vx, vy, vz).add(v2);
  }

  /** {@code aDa.c(Wc)}: {@code Rz * Ry * Rx}, in a scratch quaternion the caller uses at once. */
  private Quat partRotation(ModelPart part) {
    Quat y = partY.setAngleAxis(part.rotationY, 0.0f, 1.0f, 0.0f);
    Quat r = partZ.setAngleAxis(part.rotationZ, 0.0f, 0.0f, 1.0f).mul(y);
    return r.mul(partX.setAngleAxis(part.rotationX, 1.0f, 0.0f, 0.0f));
  }

  private float partial() {
    return player == null || Minecraft.getInstance().isPaused() ? 0.0f : Emitters.partialTicks();
  }

  /** {@code XH.y(f, a, b)} = {@code a + f * XH.cz(b - a)}. */
  private static float interpRot(float f, float a, float b) {
    return a + f * wrap(b - a);
  }

  /** {@code XH.cz}. */
  private static float wrap(float f) {
    if ((f %= 360.0f) >= 180.0f) f -= 360.0f;
    if (f < -180.0f) f += 360.0f;
    return f;
  }
}
