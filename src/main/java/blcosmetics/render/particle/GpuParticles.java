package blcosmetics.render.particle;

import blcosmetics.render.GpuPrograms;
import blcosmetics.render.RenderFlags;
import blcosmetics.render.particle.Vec.Quat;
import blcosmetics.render.particle.Vec.V3;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBDrawInstanced;
import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

/**
 * Stage 19: world particles placed and billboarded on the GPU, from records kept between ticks.
 *
 * <p>Each batch (atlas, sheet) keeps one 76-byte record per drawn particle, in Badlion's list order, in a GL buffer
 * ({@link Particle#record}). A record is rebuilt only when the particles changed other than by a frame (a tick, a spawn:
 * {@link ParticleManager#version}) or the first-person player did; between ticks a frame only uploads the pose's bones
 * and rewrites the records of particles whose frame changes them ({@link Particle#frameStatic} false, or a roll that
 * changes within the tick, or a sprite still loading: {@link Particle#recordNow}). A GLSL 1.20 vertex shader does what
 * {@code NH.d} did per frame: lerps the two positions by the partial tick, turns by the owner's bone and adds its
 * offset ({@code renderPosition}), turns the rolled corners to the camera (pitch, then yaw), places them and applies the
 * fixed-function vertex stage. One instanced draw per batch, quads in list order (instances draw in order), each split
 * 0-1-2, 0-2-3; the fragment stage stays fixed function, so texturing, the lightmap, fog, the alpha test and blending are
 * the state {@code aFj.bwc} set. Positions differ from the CPU path by float rounding ({@code GpuParticleTest}).
 *
 * <p>The CPU path ({@link ParticleManager#draw}) draws instead when: the setting or flag is off; GLSL, instanced arrays or
 * enough vertex uniforms are missing, or the program fails to compile or link (logged once, CPU for the session); another
 * program is bound (a shader pack); GL lighting is on (the shader has no lighting; the particle pass never turns it on);
 * or the platform is big-endian.
 */
final class GpuParticles {
  private GpuParticles() {}

  /** Bone slots per batch: slot 0 is the identity (particles with their own fixed rotation and offset). */
  static final int SLOTS = 96;

  // NH.d per corner: c0, c1, -c0, -c1 with the UVs (u0 v0), (u0 v1), (u1 v1), (u1 v0); the fixed-function vertex stage after.
  static final String SHADER = """
      #version 120
      attribute float corner;
      attribute vec3 prev;
      attribute vec3 pos;
      attribute vec3 c0;
      attribute vec3 c1;
      attribute vec4 uv;
      attribute vec4 color;
      attribute vec4 target;
      attribute vec2 light;
      attribute float bone;
      // Per slot three rows (r0 r1 r2 x) (r3 r4 r5 y) (r6 r7 r8 z): the bone's Quat.factors and the offset.
      uniform vec4 bones[SLOTS3];
      uniform mat3 turn;
      uniform vec3 camera;
      uniform vec3 shift;
      uniform float partial;
      // Power Up's frames since the record: colour - target scaled by the product of their (1 - partial)
      uniform float keep;

      void main() {
        vec3 at = (pos - prev) * partial + prev;
        int b = int(bone + 0.5) * 3;
        vec4 r0 = bones[b];
        vec4 r1 = bones[b + 1];
        vec4 r2 = bones[b + 2];
        at = vec3(dot(r0.xyz, at) + r0.w, dot(r1.xyz, at) + r1.w, dot(r2.xyz, at) + r2.w);
        vec3 c;
        vec2 t;
        if (corner < 0.5) { c = c0; t = uv.xy; }
        else if (corner < 1.5) { c = c1; t = uv.xw; }
        else if (corner < 2.5) { c = -c0; t = uv.zw; }
        else { c = -c1; t = uv.zy; }
        vec4 eye = gl_ModelViewMatrix * vec4(turn * c + ((at - camera) + shift), 1.0);
        gl_Position = gl_ProjectionMatrix * eye;
        // the colour bytes color(float...) would store: (int) (c * 255) per channel
        vec4 k = floor(((color - target) * keep + target) * 255.0) / 255.0;
        gl_FrontColor = k;
        gl_BackColor = k;
        gl_TexCoord[0] = gl_TextureMatrix[0] * vec4(t, 0.0, 1.0);
        gl_TexCoord[1] = gl_TextureMatrix[1] * vec4(light, 0.0, 1.0);
        gl_FogFragCoord = abs(eye.z);
      }
      """.replace("SLOTS3", Integer.toString(SLOTS * 3));
  static final String[] ATTRIBUTES = {"corner", "prev", "pos", "c0", "c1", "uv", "color", "target", "light", "bone"};

  /** -1: not tried yet; 0: unavailable for the session (CPU path). */
  private static int program = -1;
  private static int bonesAt, turnAt, cameraAt, shiftAt, partialAt, keepAt, corners, elements;
  private static final FloatBuffer TURN = BufferUtils.createFloatBuffer(9);

  /** One batch's records and their GL buffer. Render thread. */
  static final class Batch {
    ByteBuffer data = BufferUtils.createByteBuffer(0);
    int count, buffer;
    /** What the records were built for: {@link ParticleManager#version}, the first-person player; -1: never. */
    int version = -1;
    Object firstPerson;
    /** Particles rewritten every frame, and their record indices. */
    Particle[] dynamic = new Particle[0];
    int[] dynamicAt = new int[0];
    int dynamicCount;
    /** The bone of each slot (its live rotation and offset), slot 0 the identity. */
    final Quat[] slotRotation = new Quat[SLOTS];
    final V3[] slotOffset = new V3[SLOTS];
    int slots;
    /** Slots that follow a wearer's feet (Power Up): the pose, its feet when the records were built, and last frame. */
    final PlayerPose[] slotPose = new PlayerPose[SLOTS];
    final V3[] slotFeet0 = new V3[SLOTS], slotFeet = new V3[SLOTS];
    final IdentityHashMap<PlayerPose, Integer> feetSlotOf = new IdentityHashMap<>();
    /** Power Up particles kept since the records were built, with their slots; the product of the frames' 1 - partial. */
    Particles.PowerUp[] lerping = new Particles.PowerUp[0];
    int[] lerpingSlot = new int[0];
    int lerpingCount;
    float keep = 1.0f;
    /** Frames drawn and records rebuilt, for {@link #stats}. */
    long frames, rebuilds;
    final IdentityHashMap<Quat, Integer> slotOf = new IdentityHashMap<>();
    final FloatBuffer bones = BufferUtils.createFloatBuffer(SLOTS * 12);
    final float[] factors = new float[9];
  }

  static final Batch ATLAS = new Batch(), SHEET = new Batch();

  /** Whether this frame's batches go through the GPU path (see the class comment). Render thread. */
  static boolean usable() {
    boolean on = RenderFlags.gpuParticles && RenderFlags.gpu() && program != 0;
    if (on && program < 0) on = (program = setup()) > 0;
    on = on && !blcosmetics.render.GlMirror.lighting;
    if (on && !used) ATLAS.version = SHEET.version = -1; // the CPU path drew meanwhile: build afresh
    used = on;
    return on;
  }

  /** Whether the last frame's particles went through this path. */
  private static boolean used;

  private static int setup() {
    if (ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN) return 0;
    ContextCapabilities caps = GLContext.getCapabilities();
    if (!caps.OpenGL20 || !caps.GL_ARB_instanced_arrays || !caps.GL_ARB_draw_instanced) {
      blcosmetics.BadlionCosmetics.LOG.warn("Badlion particles on the CPU: no instanced arrays");
      return 0;
    }
    if (GL11.glGetInteger(GL20.GL_MAX_VERTEX_UNIFORM_COMPONENTS) < (SLOTS * 3 + 64) * 4) {
      blcosmetics.BadlionCosmetics.LOG.warn("Badlion particles on the CPU: too few vertex uniforms");
      return 0;
    }
    int id = GpuPrograms.link("particles", SHADER, ATTRIBUTES);
    if (id == 0) return 0;
    bonesAt = GL20.glGetUniformLocation(id, "bones");
    turnAt = GL20.glGetUniformLocation(id, "turn");
    cameraAt = GL20.glGetUniformLocation(id, "camera");
    shiftAt = GL20.glGetUniformLocation(id, "shift");
    partialAt = GL20.glGetUniformLocation(id, "partial");
    keepAt = GL20.glGetUniformLocation(id, "keep");
    int prevArray = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING), prevElement = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING);
    corners = GL15.glGenBuffers();
    GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, corners);
    GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (FloatBuffer) BufferUtils.createFloatBuffer(4).put(new float[] {0, 1, 2, 3}).flip(), GL15.GL_STATIC_DRAW);
    elements = GL15.glGenBuffers();
    GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, elements);
    GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, (ByteBuffer) BufferUtils.createByteBuffer(6).put(new byte[] {0, 1, 2, 0, 2, 3}).flip(), GL15.GL_STATIC_DRAW);
    for (Batch b : new Batch[] {ATLAS, SHEET}) {
      b.buffer = GL15.glGenBuffers();
      b.version = -1;
    }
    GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevArray);
    GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, prevElement);
    return id;
  }

  /** The mod switched off ({@code Emitters.release}): the program and buffers go; the next use sets them up again. */
  static void release() {
    if (program > 0) {
      GL20.glDeleteProgram(program);
      GL15.glDeleteBuffers(corners);
      GL15.glDeleteBuffers(elements);
      for (Batch b : new Batch[] {ATLAS, SHEET}) GL15.glDeleteBuffers(b.buffer);
    }
    program = -1;
    for (Batch b : new Batch[] {ATLAS, SHEET}) {
      b.data = BufferUtils.createByteBuffer(0);
      java.util.Arrays.fill(b.lerping, null);
      b.lerpingCount = 0;
      b.keep = 1.0f;
      b.version = -1;
      b.firstPerson = null;
      java.util.Arrays.fill(b.dynamic, null);
      b.dynamicCount = 0;
      clearSlots(b);
    }
  }

  /**
   * {@code aFj.a(list, f, true)} on the GPU: the records rebuilt if the particles changed since they were built, else
   * this frame's changing particles rewritten; then one draw.
   */
  static void draw(Batch b, List<Particle> list, float partial, Particle.Camera camera, double ox, double oy, double oz) {
    boolean rebuilt = b.version != ParticleManager.version || b.firstPerson != camera.firstPerson;
    b.frames++;
    if (rebuilt) {
      b.rebuilds++;
      rebuild(b, list, partial, camera);
    } else {
      b.keep *= 1.0f - partial; // this frame's lerp for the kept Power Up records
      for (int i = 0; i < b.dynamicCount; i++) dynamic(b, b.dynamic[i], b.dynamicAt[i], partial);
    }
    if (b.count > 0) submit(b, rebuilt, partial, camera, ox, oy, oz);
  }

  /**
   * The same pass over the list as {@link ParticleManager#draw} (dead particles drop out, the rest keep their order;
   * hidden ones are skipped), each drawn particle's frame run and its record written: a frame-static one from its tick
   * state and bone slot, any other placed now and kept for rewriting each frame.
   */
  private static void rebuild(Batch b, List<Particle> list, float partial, Particle.Camera camera) {
    catchUp(b);
    clearSlots(b);
    b.dynamicCount = 0;
    int kept = 0, n = 0;
    for (int i = 0, size = list.size(); i < size; i++) {
      Particle p = list.get(i);
      if (p.isDead()) {
        ParticleManager.removed(p);
        continue;
      }
      list.set(kept++, p);
      if (p.hidden(camera)) continue;
      int at = n * Particle.RECORD_BYTES;
      if (at + Particle.RECORD_BYTES > b.data.capacity()) b.data = grow(b.data, at);
      p.frame(partial);
      boolean keepable = p.uvReady && p.frameStatic() && Float.floatToRawIntBits(p.prevRoll) == Float.floatToRawIntBits(p.roll);
      int slot = !keepable ? -1 : p instanceof Particles.PowerUp u ? feetSlot(b, u) : slot(b, p);
      if (slot >= 0 && p instanceof Particles.PowerUp u) {
        // its own fixed offset baked in, the wearer's feet move since now from the slot
        u.record(b.data, at, slot, u.offset.x, u.offset.y, u.offset.z);
        if (b.lerpingCount == b.lerping.length) {
          b.lerping = java.util.Arrays.copyOf(b.lerping, Math.max(64, b.lerpingCount * 2));
          b.lerpingSlot = java.util.Arrays.copyOf(b.lerpingSlot, b.lerping.length);
        }
        b.lerpingSlot[b.lerpingCount] = slot;
        b.lerping[b.lerpingCount++] = u;
      } else if (slot >= 0) p.record(b.data, at, slot);
      else {
        if (b.dynamicCount == b.dynamic.length) {
          b.dynamic = java.util.Arrays.copyOf(b.dynamic, Math.max(64, b.dynamicCount * 2));
          b.dynamicAt = java.util.Arrays.copyOf(b.dynamicAt, b.dynamic.length);
        }
        b.dynamic[b.dynamicCount] = p;
        b.dynamicAt[b.dynamicCount++] = n;
        placed(b, p, n, partial);
      }
      n++;
    }
    list.subList(kept, list.size()).clear();
    for (int i = b.dynamicCount; i < b.dynamic.length && b.dynamic[i] != null; i++) b.dynamic[i] = null;
    b.count = n;
    b.version = ParticleManager.version;
    b.firstPerson = camera.firstPerson;
  }

  /** A dynamic particle's frame, then its record placed now (or empty while its sprite loads, as the CPU path skips it). */
  private static void dynamic(Batch b, Particle p, int index, float partial) {
    p.frame(partial);
    placed(b, p, index, partial);
  }

  private static void placed(Batch b, Particle p, int index, float partial) {
    int at = index * Particle.RECORD_BYTES;
    if (p.uvReady) p.recordNow(b.data, at, partial);
    else for (int k = 0; k < Particle.RECORD_BYTES; k += 4) b.data.putInt(at + k, 0); // zero-size quad: draws nothing
  }

  /**
   * The bone slot for {@code p}: 0 for its own fixed identity rotation and zero offset; else the slot of its live
   * rotation and offset (by identity), a new one if there is room; -1 (place it every frame) when there isn't.
   */
  private static int slot(Batch b, Particle p) {
    if (!p.liveBone) {
      Quat q = p.rotation;
      V3 o = p.offset;
      boolean identity = q.x == 0 && q.y == 0 && q.z == 0 && q.w == 1 && o.x == 0 && o.y == 0 && o.z == 0;
      return identity ? 0 : -1;
    }
    Integer s = b.slotOf.get(p.rotation);
    if (s != null && b.slotOffset[s] == p.offset) return s;
    for (int i = 1; i < b.slots; i++) if (b.slotRotation[i] == p.rotation && b.slotOffset[i] == p.offset) return i;
    if (b.slots == SLOTS) return -1;
    int i = b.slots++;
    b.slotRotation[i] = p.rotation;
    b.slotOffset[i] = p.offset;
    b.slotOf.put(p.rotation, i);
    return i;
  }

  private static void clearSlots(Batch b) {
    java.util.Arrays.fill(b.slotRotation, null);
    java.util.Arrays.fill(b.slotOffset, null);
    java.util.Arrays.fill(b.slotPose, null);
    b.slotOf.clear();
    b.feetSlotOf.clear();
    b.slots = 1;
  }

  /**
   * A Power Up's slot: its wearer's feet, as its frame placed them now ({@code lastFeet}, the same for every one of that
   * wearer's), moving with the feet from here; -1 when it can't be kept (no pose, own rotation, no room).
   */
  private static int feetSlot(Batch b, Particles.PowerUp u) {
    PlayerPose pose = u.spawn.pose();
    Quat q = u.rotation;
    if (pose == null || q.x != 0 || q.y != 0 || q.z != 0 || q.w != 1) return -1;
    Integer s = b.feetSlotOf.get(pose);
    if (s != null) return s;
    if (b.slots == SLOTS) return -1;
    int i = b.slots++;
    b.slotPose[i] = pose;
    b.slotFeet0[i] = new V3().set(u.lastFeet);
    b.slotFeet[i] = new V3().set(u.lastFeet);
    b.feetSlotOf.put(pose, i);
    return i;
  }

  /**
   * The frames the GPU drew since the records were built, made on the kept Power Up particles (their colour lerps and
   * feet moves: {@code PowerUp.catchUp}), before anything else reads them: a tick, a rebuild, or the CPU path.
   */
  static void catchUp() {
    catchUp(ATLAS);
    catchUp(SHEET);
  }

  private static void catchUp(Batch b) {
    for (int i = 0; i < b.lerpingCount; i++) {
      int s = b.lerpingSlot[i];
      b.lerping[i].catchUp(b.keep, b.slotPose[s] != null ? b.slotFeet[s] : null);
      b.lerping[i] = null;
    }
    b.lerpingCount = 0;
    b.keep = 1.0f;
    for (int s = 1; s < b.slots; s++) if (b.slotPose[s] != null) b.slotFeet0[s].set(b.slotFeet[s]);
  }

  private static ByteBuffer grow(ByteBuffer old, int used) {
    ByteBuffer b = BufferUtils.createByteBuffer(Math.max(256 * Particle.RECORD_BYTES, old.capacity() * 2));
    b.put(old.duplicate().position(0).limit(used));
    return b.clear();
  }

  /**
   * The bones (each slot's live rotation factors and offset, slot 0 the identity), the records if they changed, and one
   * instanced draw; every binding and array this touches is put back. Inside {@link blcosmetics.render.GlGuard} (the
   * particle pass, {@code ParticleManager.render}): no program, vertex array or buffer bound and generic arrays off when
   * this starts (so its pointers go into the default vertex array), all of which it leaves so again; no glGet.
   */
  private static void submit(Batch b, boolean rebuilt, float partial, Particle.Camera camera, double ox, double oy, double oz) {
    FloatBuffer bones = b.bones;
    bones.clear();
    bones.put(1).put(0).put(0).put(0).put(0).put(1).put(0).put(0).put(0).put(0).put(1).put(0);
    float[] f = b.factors;
    for (int i = 1; i < b.slots; i++) {
      PlayerPose pose = b.slotPose[i];
      if (pose != null) { // a wearer's feet since the records: PowerUp.frame's move
        V3 now = pose.feet(b.slotFeet[i]), was = b.slotFeet0[i];
        bones.put(1).put(0).put(0).put(now.x - was.x).put(0).put(1).put(0).put(now.y - was.y).put(0).put(0).put(1).put(now.z - was.z);
        continue;
      }
      b.slotRotation[i].factors(f);
      V3 o = b.slotOffset[i];
      bones.put(f[0]).put(f[1]).put(f[2]).put(o.x).put(f[3]).put(f[4]).put(f[5]).put(o.y).put(f[6]).put(f[7]).put(f[8]).put(o.z);
    }
    bones.flip();
    try {
      GL20.glUseProgram(program);
      GL20.glUniform4(bonesAt, bones);
      TURN.clear();
      TURN.put(turnMatrix(camera)).flip();
      GL20.glUniformMatrix3(turnAt, false, TURN);
      V3 cam = camera.position;
      GL20.glUniform3f(cameraAt, cam.x, cam.y, cam.z);
      GL20.glUniform3f(shiftAt, (float) ox, (float) oy, (float) oz);
      GL20.glUniform1f(partialAt, partial);
      GL20.glUniform1f(keepAt, b.keep);
      GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, corners);
      GL20.glVertexAttribPointer(0, 1, GL11.GL_FLOAT, false, 4, 0L);
      GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, b.buffer);
      if (rebuilt || b.dynamicCount > 0) {
        // whole records again after a rebuild; else only the span the per-frame ones lie in
        int from = rebuilt ? 0 : b.dynamicAt[0] * Particle.RECORD_BYTES, to = rebuilt ? b.count * Particle.RECORD_BYTES
            : (b.dynamicAt[b.dynamicCount - 1] + 1) * Particle.RECORD_BYTES;
        if (rebuilt) GL15.glBufferData(GL15.GL_ARRAY_BUFFER, b.data.duplicate().position(0).limit(to), GL15.GL_DYNAMIC_DRAW);
        else GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, from, b.data.duplicate().position(from).limit(to));
      }
      int s = Particle.RECORD_BYTES;
      GL20.glVertexAttribPointer(1, 3, GL11.GL_FLOAT, false, s, 0L);
      GL20.glVertexAttribPointer(2, 3, GL11.GL_FLOAT, false, s, 12L);
      GL20.glVertexAttribPointer(3, 3, GL11.GL_FLOAT, false, s, 24L);
      GL20.glVertexAttribPointer(4, 3, GL11.GL_FLOAT, false, s, 36L);
      GL20.glVertexAttribPointer(5, 4, GL11.GL_FLOAT, false, s, 48L);
      GL20.glVertexAttribPointer(6, 4, GL11.GL_FLOAT, false, s, 64L);
      GL20.glVertexAttribPointer(7, 4, GL11.GL_FLOAT, false, s, 80L);
      GL20.glVertexAttribPointer(8, 2, GL11.GL_SHORT, false, s, 96L);
      GL20.glVertexAttribPointer(9, 1, GL11.GL_FLOAT, false, s, 100L);
      for (int a = 0; a < ATTRIBUTES.length; a++) {
        GL20.glEnableVertexAttribArray(a);
        if (a > 0) ARBInstancedArrays.glVertexAttribDivisorARB(a, 1);
      }
      GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, elements);
      ARBDrawInstanced.glDrawElementsInstancedARB(GL11.GL_TRIANGLES, 6, GL11.GL_UNSIGNED_BYTE, 0L, b.count);
    } finally {
      for (int a = 0; a < ATTRIBUTES.length; a++) {
        if (a > 0) ARBInstancedArrays.glVertexAttribDivisorARB(a, 0);
        GL20.glDisableVertexAttribArray(a);
      }
      GL20.glUseProgram(0);
      GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
      GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
    }
    // The tesselator's draw ends a colour-array draw with GlStateManager.clearColor() (vanilla's uploader); the same
    // here, so the state the next draw sees is the CPU path's.
    GlStateManager.clearColor();
  }

  /** Harness hook (ctl callh): the last frame's records per batch, how many were placed this frame, and the slots. */
  static String stats() {
    return "atlas " + ATLAS.count + " (" + ATLAS.dynamicCount + " per frame, " + ATLAS.slots + " slots, rebuilt " + ATLAS.rebuilds
        + " of " + ATLAS.frames + " frames), sheet " + SHEET.count + " (" + SHEET.dynamicCount + " per frame), " + (used ? "GPU" : "CPU");
  }

  /**
   * {@code turn = yaw * pitch}, column-major: {@code NH.d} rotates each corner by the pitch quaternion, then by the yaw
   * one (both as their {@code Quat.factors}, row-major).
   */
  static float[] turnMatrix(Particle.Camera camera) {
    float[] y = camera.yaw, p = camera.pitch, m = new float[9];
    for (int col = 0; col < 3; col++)
      for (int row = 0; row < 3; row++)
        m[col * 3 + row] = y[row * 3] * p[col] + y[row * 3 + 1] * p[3 + col] + y[row * 3 + 2] * p[6 + col];
    return m;
  }
}
