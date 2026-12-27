package blcosmetics.render.particle;

import blcosmetics.render.particle.Vec.Quat;
import blcosmetics.render.particle.Vec.V3;
import blcosmetics.render.particle.Vec.V4;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.vertex.BufferBuilder;

/**
 * Badlion's cosmetic particle, {@code NH} (decoded.jar {@code net/badlion/a/NH}; research/src/net/badlion/a/NH.java).
 * Ticks at 20 Hz in the manager, draws as a camera-facing quad. Field names follow what they are; the Badlion names
 * are noted where they help to cross-check.
 */
abstract class Particle {
  /** {@code NH.aCh}: the UV used when a sprite is missing. */
  private static final V4 DEFAULT_UV = new V4(0.0f, 0.0f, 0.125f, 0.125f);

  final V3 position = new V3();
  final V3 prevPosition = new V3(); // aCi
  final V3 velocity = new V3(); // aCj
  int age; // aCk
  int maxAge = 40; // aCl
  float prevRoll; // aCm
  float roll; // Vh
  float size = 0.1f;
  final V4 uv = new V4(); // aCn: u0, v0, u1, v1
  final V4 color = new V4(1.0f, 1.0f, 1.0f, 1.0f); // aCo
  int light; // aCp
  final boolean hasGlow;
  private final V3 renderPos = new V3(); // aCq
  V3 rollAxis = new V3(0.0f, 0.0f, 1.0f); // aCr
  V3 offset = new V3(); // aCs (read by the tests)
  Quat rotation = new Quat(); // aCt
  /** {@code aCu}: offset and rotation are live references to the owner's bones (else baked into the position). */
  boolean attached = true;
  float headYaw; // aCv
  /** False while this frame's sprite hasn't loaded into the atlas yet (Badlion loads sprites synchronously). */
  boolean uvReady = true;

  /** {@code NH(boolean)}: the lightmap coordinate current when the particle is made (the owner's, as it renders). */
  Particle(boolean hasGlow) {
    this.light = Emitters.currentLight;
    this.hasGlow = hasGlow;
  }

  /** {@code NH.a(Vector3fc)}: initial placement around the spawn origin. */
  abstract void place(V3 origin);

  /** {@code NH.bL(float)}: per-frame update before drawing (sprite, colour lerps). */
  void frame(float partial) {}

  /** {@code NH.QK()}: skip drawing this frame ({@code camera} carries the frame's first-person player). */
  boolean hidden(Camera camera) {
    return false;
  }

  /** {@code NH.tick()}. */
  void tick() {
    prevPosition.set(position);
    prevRoll = roll;
    position.add(velocity);
    ++age;
  }

  boolean isDead() {
    return age >= maxAge;
  }

  /** {@code NH.bM(f)}: {@code lerp(prev, pos, f).rotate(rotation) + offset}. */
  V3 renderPosition(float partial) {
    prevPosition.lerp(position, partial, renderPos);
    // An identity rotation (a particle's own, never set: Power Up, the sparks) leaves the values as they are, up to the
    // sign of an exact zero, so its factors aren't worked out per particle (stage 19)
    Quat q = rotation;
    if (q.x != 0.0f || q.y != 0.0f || q.z != 0.0f || q.w != 1.0f) Quat.transform(rotationFactors(q), renderPos);
    return renderPos.add(offset);
  }

  /**
   * The last rotation's {@link Quat#factors}, kept while the same quaternion holds the same values: an attached
   * particle's rotation is its owner's live bone, shared by the hundreds of particles of that limb, which sit together in
   * the list (stage 17). Render thread.
   */
  private static Quat factorsOf;
  private static int fqx, fqy, fqz, fqw;
  private static final float[] ROTATION = new float[9];

  private static float[] rotationFactors(Quat q) {
    int x = Float.floatToRawIntBits(q.x), y = Float.floatToRawIntBits(q.y), z = Float.floatToRawIntBits(q.z), w = Float.floatToRawIntBits(q.w);
    if (q != factorsOf || x != fqx || y != fqy || z != fqz || w != fqw) {
      q.factors(ROTATION);
      factorsOf = q;
      fqx = x;
      fqy = y;
      fqz = z;
      fqw = w;
    }
    return ROTATION;
  }

  /** {@code NH.bN(f)}: {@code XH.e(f, prevRoll, roll)} (lerp). */
  float renderRoll(float partial) {
    return prevRoll + partial * (roll - prevRoll);
  }

  /**
   * The camera every world particle turns to in one frame: {@code NH.d}'s yaw and pitch quaternions (as their rotation
   * {@link Quat#factors}) and the camera position. {@code NH.d} computes them per particle from values that don't change
   * within a frame; here they're computed once per batch ({@link #update}), the same floats. Render thread.
   */
  static final class Camera {
    final float[] yaw = new float[9], pitch = new float[9];
    final V3 position = new V3();
    /**
     * Whose attached particles {@code NN.QK} hides this frame: your own player in first person unless "Cosmetic
     * Particles in First Person" is on, else null.
     */
    net.minecraft.client.entity.living.player.ClientPlayerEntity firstPerson;
    private final Quat q = new Quat();

    /** From the entity render dispatcher, as {@code NH.d} reads it (no world: yaw 0, pitch -90 degrees). */
    Camera update() {
      float yawRad = 0.0f, pitchRad = (float) Math.toRadians(-90.0);
      Minecraft mc = Minecraft.getInstance();
      EntityRenderDispatcher view = mc.getEntityRenderDispatcher();
      if (mc.world != null) {
        yawRad = (float) Math.toRadians(-view.cameraYaw);
        pitchRad = (float) Math.toRadians(view.cameraPitch);
      }
      firstPerson = !blcosmetics.BadlionConfig.ownParticlesFirstPerson && mc.options.perspective == 0 ? mc.player : null;
      return set(yawRad, pitchRad, (float) view.cameraX, (float) view.cameraY, (float) view.cameraZ);
    }

    Camera set(float yawRad, float pitchRad, float x, float y, float z) {
      q.setAngleAxis(yawRad, 0.0f, 1.0f, 0.0f).factors(yaw);
      q.setAngleAxis(pitchRad, 1.0f, 0.0f, 0.0f).factors(pitch);
      position.set(x, y, z);
      return this;
    }
  }

  /** Render-thread temporaries reused by every particle's draw (A3-L3). */
  private static final V3 C0 = new V3(), C1 = new V3(), C2 = new V3(), C3 = new V3();
  private static final V3[] CORNERS = {C0, C1, C2, C3};
  private static final Quat Q_ROLL = new Quat();
  private static final float[] ROLL = new float[9];

  /**
   * {@code NH.d(f, bl)}: a quad of edge {@code size}, rolled about {@code rollAxis}, turned to face the camera (pitch,
   * then yaw), at the render position minus the camera position; left in the corner temporaries for {@link #emit} or
   * {@link #quad}. Badlion's entity-scale branch ({@code ait.s}, a scaled-player mod) has no counterpart here.
   *
   * <p>The corners {@code (-h, -h, 0)} and {@code (-h, h, 0)} are the first two negated, and each rotation is linear
   * with sign-symmetric rounding, so only two corners are turned (stage 17); the other two are their negations, the same
   * floats up to the sign of an exact zero.
   */
  final void corners(Camera camera, float partial) {
    V3 c0 = C0, c1 = C1;
    V3 at = renderPosition(partial);
    rolled(renderRoll(partial), c0, c1);
    Quat.transform(camera.yaw, Quat.transform(camera.pitch, c0));
    Quat.transform(camera.yaw, Quat.transform(camera.pitch, c1));
    V3 cam = camera.position;
    C2.set(-c0.x, -c0.y, -c0.z).add(at).sub(cam);
    C3.set(-c1.x, -c1.y, -c1.z).add(at).sub(cam);
    c0.add(at).sub(cam);
    c1.add(at).sub(cam);
  }

  /**
   * The corners {@code (h, h, 0)} and {@code (h, -h, 0)} rolled by {@code angle} about {@code rollAxis}, into
   * {@code c0, c1}. They depend only on the angle, the size and the axis, which most particles never change, so they are
   * kept on the particle and turned again only when one of those changes (stage 17).
   */
  private void rolled(float angle, V3 c0, V3 c1) {
    int a = Float.floatToRawIntBits(angle), sz = Float.floatToRawIntBits(size);
    V3 axis = rollAxis;
    int ax = Float.floatToRawIntBits(axis.x), ay = Float.floatToRawIntBits(axis.y), az = Float.floatToRawIntBits(axis.z);
    if (!rollKept || a != rollAngle || sz != rollSize || ax != rollAx || ay != rollAy || az != rollAz) {
      float h = size / 2.0f;
      Q_ROLL.setAngleAxis(angle, axis.x, axis.y, axis.z).factors(ROLL);
      Quat.transform(ROLL, c0.set(h, h, 0.0f));
      Quat.transform(ROLL, c1.set(h, -h, 0.0f));
      r0x = c0.x;
      r0y = c0.y;
      r0z = c0.z;
      r1x = c1.x;
      r1y = c1.y;
      r1z = c1.z;
      rollKept = true;
      rollAngle = a;
      rollSize = sz;
      rollAx = ax;
      rollAy = ay;
      rollAz = az;
      return;
    }
    c0.set(r0x, r0y, r0z);
    c1.set(r1x, r1y, r1z);
  }

  /** {@link #rolled}'s corners and what they were turned for (raw float bits). */
  private float r0x, r0y, r0z, r1x, r1y, r1z;
  private int rollAngle, rollSize, rollAx, rollAy, rollAz;
  private boolean rollKept;

  /** The quad {@link #corners} placed, through the buffer's per-element calls ({@code NH.d}'s draw). */
  final void emit(BufferBuilder b, boolean lightmap) {
    vertex(b, C0, uv.x, uv.y, lightmap);
    vertex(b, C1, uv.x, uv.w, lightmap);
    vertex(b, C2, uv.z, uv.w, lightmap);
    vertex(b, C3, uv.z, uv.y, lightmap);
  }

  /** Ints per {@code PARTICLE} (POSITION_TEX_COLOR_LIGHTMAP) vertex: 3 floats, 2 floats, 4 bytes, 2 shorts. */
  static final int QUAD_INTS = 4 * 7;

  /**
   * The same quad as {@link #emit} with the lightmap, as the bytes the buffer's calls would write to a little-endian
   * buffer, into {@code out[at..at+27]} for {@code vertices(int[])} (stage 17: the per-element calls were most of the
   * particles' cost). {@code ox, oy, oz} is the buffer's translation, which {@code vertex(x, y, z)} adds.
   */
  final void quad(int[] out, int at, double ox, double oy, double oz) {
    // color(float...): (int) (c * 255), each stored as its low byte; texture(int, int): the low short is the second argument
    int rgba = ((int) (color.x * 255.0f) & 255) | ((int) (color.y * 255.0f) & 255) << 8 | ((int) (color.z * 255.0f) & 255) << 16
        | ((int) (color.w * 255.0f) & 255) << 24;
    int lm = (light & 0xFFFF) | (light >> 16 & 0xFFFF) << 16;
    put(out, at, C0, uv.x, uv.y, rgba, lm, ox, oy, oz);
    put(out, at + 7, C1, uv.x, uv.w, rgba, lm, ox, oy, oz);
    put(out, at + 14, C2, uv.z, uv.w, rgba, lm, ox, oy, oz);
    put(out, at + 21, C3, uv.z, uv.y, rgba, lm, ox, oy, oz);
  }

  private static void put(int[] out, int i, V3 p, float u, float v, int rgba, int lm, double ox, double oy, double oz) {
    out[i] = Float.floatToRawIntBits((float) ((double) p.x + ox));
    out[i + 1] = Float.floatToRawIntBits((float) ((double) p.y + oy));
    out[i + 2] = Float.floatToRawIntBits((float) ((double) p.z + oz));
    out[i + 3] = Float.floatToRawIntBits(u);
    out[i + 4] = Float.floatToRawIntBits(v);
    out[i + 5] = rgba;
    out[i + 6] = lm;
  }

  /** Bytes one particle takes in the GPU path's buffer ({@link #record}, {@link #recordNow}). */
  static final int RECORD_BYTES = 104;

  /**
   * The GPU path's record of a {@link #frameStatic} particle between ticks (stage 19): previous and current position as
   * the tick left them (the shader lerps by the partial tick, turns by bone {@code slot} and adds its offset, as
   * {@link #renderPosition} does), the corners rolled by {@link #roll} (unchanged within the tick: {@code prevRoll ==
   * roll}), sprite UV, colour bytes, lightmap shorts and the slot. Native order, which {@link GpuParticles} requires to
   * be little-endian, so the colour's bytes land R, G, B, A.
   */
  final void record(java.nio.ByteBuffer out, int at, int slot) {
    record(out, at, slot, 0.0f, 0.0f, 0.0f);
  }

  /** {@link #record} with {@code (ox, oy, oz)} added to both positions (a particle's own fixed offset, baked in). */
  final void record(java.nio.ByteBuffer out, int at, int slot, float ox, float oy, float oz) {
    out.putFloat(at, prevPosition.x + ox);
    out.putFloat(at + 4, prevPosition.y + oy);
    out.putFloat(at + 8, prevPosition.z + oz);
    out.putFloat(at + 12, position.x + ox);
    out.putFloat(at + 16, position.y + oy);
    out.putFloat(at + 20, position.z + oz);
    rolled(roll, C0, C1);
    tail(out, at, slot, true);
  }

  /**
   * The record of a particle placed by the CPU this frame ({@link #corners} without the camera turn): its render
   * position as both positions and the identity slot 0, so the shader places it unchanged.
   */
  final void recordNow(java.nio.ByteBuffer out, int at, float partial) {
    V3 p = renderPosition(partial);
    for (int k = 0; k < 2; k++) {
      out.putFloat(at + k * 12, p.x);
      out.putFloat(at + k * 12 + 4, p.y);
      out.putFloat(at + k * 12 + 8, p.z);
    }
    rolled(renderRoll(partial), C0, C1);
    tail(out, at, 0, false);
  }

  /** {@code lerps}: the record keeps {@link #lerpTarget} (the shader lerps toward it), else the colour as it is now. */
  private void tail(java.nio.ByteBuffer out, int at, int slot, boolean lerps) {
    V3 c0 = C0, c1 = C1;
    out.putFloat(at + 24, c0.x);
    out.putFloat(at + 28, c0.y);
    out.putFloat(at + 32, c0.z);
    out.putFloat(at + 36, c1.x);
    out.putFloat(at + 40, c1.y);
    out.putFloat(at + 44, c1.z);
    out.putFloat(at + 48, uv.x);
    out.putFloat(at + 52, uv.y);
    out.putFloat(at + 56, uv.z);
    out.putFloat(at + 60, uv.w);
    // the colour (the shader takes (int) (c * 255) per channel, as color(float...) stores it) and what it lerps toward
    V4 t = lerps ? lerpTarget() : null;
    if (t == null) t = color;
    out.putFloat(at + 64, color.x);
    out.putFloat(at + 68, color.y);
    out.putFloat(at + 72, color.z);
    out.putFloat(at + 76, color.w);
    out.putFloat(at + 80, t.x);
    out.putFloat(at + 84, t.y);
    out.putFloat(at + 88, t.z);
    out.putFloat(at + 92, t.w);
    // texture(int, int): the low short is the second argument (as quad)
    out.putInt(at + 96, (light & 0xFFFF) | (light >> 16 & 0xFFFF) << 16);
    out.putFloat(at + 100, slot);
  }

  /**
   * {@code NH.e(f, false)}: the menu preview's quad ({@link PreviewParticles}), not turned to a camera: edge {@code size},
   * rolled about Z, at the render position 0.1 nearer, no lightmap coordinate.
   */
  final void drawFlat(BufferBuilder b, float partial) {
    float h = size / 2.0f;
    V3 c0 = C0.set(h, h, 0.0f), c1 = C1.set(h, -h, 0.0f), c2 = C2.set(-h, -h, 0.0f), c3 = C3.set(-h, h, 0.0f);
    V3 at = renderPosition(partial);
    float x = at.x, y = at.y, z = at.z + 0.1f;
    Quat qRoll = Q_ROLL.setAngleAxis(renderRoll(partial), 0.0f, 0.0f, 1.0f);
    for (V3 c : CORNERS) c.rotate(qRoll).add(x, y, z);
    vertex(b, c0, uv.x, uv.y, false);
    vertex(b, c1, uv.x, uv.w, false);
    vertex(b, c2, uv.z, uv.w, false);
    vertex(b, c3, uv.z, uv.y, false);
  }

  private void vertex(BufferBuilder b, V3 p, float u, float v, boolean lightmap) {
    b.vertex(p.x, p.y, p.z).texture(u, v).color(color.x, color.y, color.z, color.w);
    if (lightmap) b.texture(light >> 16 & 0xFFFF, light & 0xFFFF);
    b.nextVertex();
  }

  /** {@code NH.b(Vector3fc)}: position and previous position. */
  final void moveTo(V3 v) {
    moveTo(v.x, v.y, v.z);
  }

  /** {@code NH.k(x, y, z)}. */
  final void moveTo(float x, float y, float z) {
    prevPosition.set(x, y, z);
    position.set(x, y, z);
  }

  /** {@code NH.l(x, y, z)}. */
  final void setVelocity(float x, float y, float z) {
    velocity.set(x, y, z);
  }

  /** {@code NH.c(Vector3f)}: keep the vector as the live offset, or (not attached) add it to the position. */
  void setOffset(V3 v) {
    if (attached) {
      offset = v;
      liveBone = true;
    }
    else moveTo(new V3(position).add(v)); // getPosition().add(v) mutates position, then b() copies it
  }

  /** {@code NH.a(Quaternionf)}: keep the quaternion as the live rotation when attached. */
  void setRotation(Quat q) {
    if (attached) {
      rotation = q;
      liveBone = true;
    }
  }

  /**
   * Stage 19: {@link #rotation} or {@link #offset} was handed in by an emitter (a live bone of the owner's pose, or an
   * offset object), so the GPU path reads them each frame; otherwise they are this particle's own identity and zero.
   */
  boolean liveBone;

  /**
   * Stage 19 ({@link GpuParticles}): whether {@link #frame} changes nothing but what the last tick decided (its sprite
   * name is a function of tick state), so a frame can reuse the particle's GPU record between ticks. False for types
   * whose frame moves, recolours or resizes them (Power Up, Money Rain, water, the cloak particles).
   */
  boolean frameStatic() {
    return true;
  }

  /**
   * The colour a frame-static particle's frame lerps its colour toward by each frame's partial tick (Power Up), else
   * null; {@link GpuParticles} applies those frames in the shader and on the particle later ({@code catchUp}).
   */
  V4 lerpTarget() {
    return null;
  }

  /**
   * The sprite {@link #uv} holds (null: none, or written another way). A packed sprite's rectangle never changes while
   * the atlas lives (it and every particle go together, {@link Emitters#release}), so asking for the same sprite again
   * leaves the UV as it is (stage 17: the lookup ran for every particle every frame).
   */
  String spriteShown;

  /** {@code NH.a(PM, Vector4f)}: the sprite's atlas UV, or {@link #DEFAULT_UV} when the sprite doesn't exist. */
  final void sprite(String name) {
    if (name == spriteShown) return;
    switch (ParticleAtlas.uv(name, uv)) {
      case READY -> {
        uvReady = true;
        spriteShown = name;
      }
      case MISSING -> {
        uv.set(DEFAULT_UV);
        uvReady = true;
        spriteShown = name;
      }
      case LOADING -> {
        uvReady = false;
        spriteShown = null;
      }
    }
  }
}
