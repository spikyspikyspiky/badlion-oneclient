package blcosmetics.render.particle;

import blcosmetics.render.Glsl;
import blcosmetics.render.particle.Vec.Quat;
import blcosmetics.render.particle.Vec.V3;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Stage 19: the GPU particle path ({@link GpuParticles}) draws the CPU path's quads. Random particles (bones shared and
 * moving, rolled and still, random cameras and buffer translations) are written both ways: the CPU quad
 * ({@link Particle#corners} + {@link Particle#quad}, which {@code ParticleQuadTest} ties to stage 16's draw) and the GPU
 * record, both kinds: kept from the tick ({@link Particle#record}: positions lerped and the bone applied by the shader,
 * the bone a slot of the uniform array) and placed this frame ({@link Particle#recordNow}). The shader's own GLSL source
 * builds the four corners here (run by {@link Glsl} with identity matrices, so {@code gl_Position} is the vertex
 * position). Positions agree to float rounding (at most {@link #TOLERANCE} blocks); UVs, colour bytes and lightmap
 * coordinates exactly.
 */
public final class GpuParticleTest {
  /** Blocks: positions are camera-relative, the particles up to ~1000 blocks from the origin (float steps of 6e-5). */
  static final float TOLERANCE = 3e-4f;

  public static void main(String[] args) {
    Glsl shader = new Glsl(GpuParticles.SHADER);
    Random r = new Random(19);
    int quads = 0;
    float worst = 0;
    for (int round = 0; round < 40; round++) {
      Quat[] bones = {Quat.axisAngle(r.nextFloat() * 6, r.nextFloat(), 1, r.nextFloat()), new Quat()};
      float cx = r.nextFloat() * 2000 - 1000, cy = r.nextFloat() * 256, cz = r.nextFloat() * 2000 - 1000;
      Particle[] live = new Particle[30];
      for (int i = 0; i < live.length; i++) live[i] = particle(r, cx, cy, cz, bones[r.nextInt(bones.length)]);
      for (int frame = 0; frame < 3; frame++) {
        if (frame > 0) bones[0].setAngleAxis(r.nextFloat() * 6, r.nextFloat(), 1, r.nextFloat());
        float yaw = (float) Math.toRadians(-(r.nextFloat() * 720 - 360)), pitch = (float) Math.toRadians(r.nextFloat() * 180 - 90);
        double ox = round % 3 == 0 ? 0 : r.nextGaussian() * 50, oy = round % 3 == 0 ? 0 : r.nextGaussian(), oz = round % 3 == 0 ? 0 : r.nextGaussian() * 50;
        Particle.Camera camera = new Particle.Camera().set(yaw, pitch, cx, cy, cz);
        float[] turn = GpuParticles.turnMatrix(camera);
        float partial = r.nextFloat();
        for (Particle p : live) {
          int[] cpu = new int[Particle.QUAD_INTS];
          p.corners(camera, partial);
          p.quad(cpu, 0, ox, oy, oz);
          boolean kept = Float.floatToRawIntBits(p.prevRoll) == Float.floatToRawIntBits(p.roll);
          ByteBuffer gpu = ByteBuffer.allocate(Particle.RECORD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
          float[] bonesUniform = new float[GpuParticles.SLOTS * 12];
          bonesUniform[0] = bonesUniform[5] = bonesUniform[10] = 1;
          if (kept) { // the tick's record, its bone in slot 3 (or slot 0 when the particle has its own)
            int slot = p.liveBone ? 3 : 0;
            if (slot > 0) {
              float[] f = p.rotation.factors(new float[9]);
              float[] row = {f[0], f[1], f[2], p.offset.x, f[3], f[4], f[5], p.offset.y, f[6], f[7], f[8], p.offset.z};
              System.arraycopy(row, 0, bonesUniform, slot * 12, 12);
            }
            p.record(gpu, 0, slot);
          } else p.recordNow(gpu, 0, partial);
          for (int corner = 0; corner < 4; corner++) {
            Map<String, float[]> v = run(shader, gpu, corner, turn, bonesUniform, partial, camera, ox, oy, oz);
            float[] pos = v.get("gl_Position"), tex = v.get("gl_TexCoord_0"), color = v.get("gl_FrontColor"), light = v.get("gl_TexCoord_1");
            int at = corner * 7;
            for (int k = 0; k < 3; k++) {
              float want = Float.intBitsToFloat(cpu[at + k]), d = Math.abs(pos[k] - want);
              worst = Math.max(worst, d);
              if (d > TOLERANCE) fail(round, frame, corner, "position " + k + ": " + pos[k] + " vs " + want);
            }
            if (Float.floatToIntBits(tex[0]) != cpu[at + 3] || Float.floatToIntBits(tex[1]) != cpu[at + 4])
              fail(round, frame, corner, "uv " + tex[0] + "," + tex[1] + " vs " + Float.intBitsToFloat(cpu[at + 3]) + "," + Float.intBitsToFloat(cpu[at + 4]));
            for (int k = 0; k < 4; k++) {
              int b = cpu[at + 5] >> (8 * k) & 255;
              if (color[k] != b / 255.0f) fail(round, frame, corner, "colour " + k + ": " + color[k] + " vs byte " + b);
            }
            int lm = cpu[at + 6];
            if (light[0] != (short) lm || light[1] != (short) (lm >> 16)) fail(round, frame, corner, "lightmap " + light[0] + "," + light[1]);
            quads += corner == 3 ? 1 : 0;
          }
        }
      }
    }
    int lerped = lerps(shader, r);
    System.out.println("GpuParticleTest ok: " + quads + " quads through the GLSL, positions within " + worst
        + " blocks of the CPU path's; " + lerped + " kept Power Up-style records lerped by the shader to the CPU's colour bytes (within 1)");
  }

  /**
   * Power Up's kept record: its colour lerps toward its target by each frame's partial tick on the CPU ({@code V4.lerp});
   * the shader gets the record from before those frames and the product of their {@code 1 - partial}. Each channel's byte
   * (as {@code color(float...)} stores it) must match within one step (float rounding of the two orders).
   */
  private static int lerps(Glsl shader, Random r) {
    int n = 0;
    for (int i = 0; i < 2000; i++) {
      Vec.V4 target = new Vec.V4(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat() * 0.6f);
      Particle p = new Particle(false) {
        @Override void place(V3 o) {}
        @Override Vec.V4 lerpTarget() { return target; }
      };
      p.color.set(r.nextFloat(), r.nextFloat(), r.nextFloat(), 0.6f);
      p.uv.set(0, 0, 1, 1);
      Particle.Camera camera = new Particle.Camera().set(0.3f, -0.2f, 0, 0, 0);
      ByteBuffer gpu = ByteBuffer.allocate(Particle.RECORD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
      p.record(gpu, 0, 0);
      float keep = 1.0f;
      for (int f = 0, frames = r.nextInt(40); f < frames; f++) {
        float partial = r.nextFloat();
        p.color.lerp(target, partial);
        keep *= 1.0f - partial;
      }
      float[] bones = new float[GpuParticles.SLOTS * 12];
      bones[0] = bones[5] = bones[10] = 1;
      float[] got = run(shader, gpu, 0, GpuParticles.turnMatrix(camera), bones, 0.5f, camera, 0, 0, 0, keep).get("gl_FrontColor");
      float[] want = {p.color.x, p.color.y, p.color.z, p.color.w};
      for (int k = 0; k < 4; k++) {
        int a = Math.round(got[k] * 255.0f), b = (int) (want[k] * 255.0f) & 255;
        if (Math.abs(a - b) > 1) throw new AssertionError("GpuParticleTest lerp " + i + " channel " + k + ": shader byte " + a + ", CPU byte " + b);
      }
      n++;
    }
    return n;
  }

  /** The shader's outputs for one corner of the instance in {@code b} (attributes decoded as GL reads them). */
  private static Map<String, float[]> run(Glsl shader, ByteBuffer b, int corner, float[] turn, float[] bones, float partial,
                                         Particle.Camera camera, double ox, double oy, double oz) {
    return run(shader, b, corner, turn, bones, partial, camera, ox, oy, oz, 1.0f);
  }

  private static Map<String, float[]> run(Glsl shader, ByteBuffer b, int corner, float[] turn, float[] bones, float partial,
                                         Particle.Camera camera, double ox, double oy, double oz, float keep) {
    Map<String, float[]> v = new HashMap<>();
    v.put("corner", new float[] {corner});
    v.put("prev", new float[] {b.getFloat(0), b.getFloat(4), b.getFloat(8)});
    v.put("pos", new float[] {b.getFloat(12), b.getFloat(16), b.getFloat(20)});
    v.put("c0", new float[] {b.getFloat(24), b.getFloat(28), b.getFloat(32)});
    v.put("c1", new float[] {b.getFloat(36), b.getFloat(40), b.getFloat(44)});
    v.put("uv", new float[] {b.getFloat(48), b.getFloat(52), b.getFloat(56), b.getFloat(60)});
    v.put("color", new float[] {b.getFloat(64), b.getFloat(68), b.getFloat(72), b.getFloat(76)});
    v.put("target", new float[] {b.getFloat(80), b.getFloat(84), b.getFloat(88), b.getFloat(92)});
    v.put("light", new float[] {b.getShort(96), b.getShort(98)});
    v.put("bone", new float[] {b.getFloat(100)});
    v.put("keep", new float[] {keep});
    v.put("bones", bones);
    v.put("partial", new float[] {partial});
    v.put("camera", new float[] {camera.position.x, camera.position.y, camera.position.z});
    v.put("shift", new float[] {(float) ox, (float) oy, (float) oz});
    v.put("turn", turn);
    float[] identity = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    for (String m : new String[] {"gl_ModelViewMatrix", "gl_ProjectionMatrix", "gl_TextureMatrix_0", "gl_TextureMatrix_1"}) v.put(m, identity.clone());
    for (String o : new String[] {"gl_Position", "gl_FrontColor", "gl_BackColor", "gl_TexCoord_0", "gl_TexCoord_1"}) v.put(o, new float[4]);
    v.put("gl_FogFragCoord", new float[1]);
    shader.run(v, null);
    return v;
  }

  private static void fail(int round, int frame, int corner, String what) {
    throw new AssertionError("GpuParticleTest round " + round + " frame " + frame + " corner " + corner + ": " + what);
  }

  /** As {@code ParticleQuadTest.particle}. */
  private static Particle particle(Random r, float cx, float cy, float cz, Quat bone) {
    Emitters.currentLight = r.nextInt(16) * 16 | r.nextInt(16) * 16 << 16;
    Particle p = new Particle(false) {
      @Override void place(V3 o) {}
    };
    p.moveTo(cx + r.nextFloat() * 40 - 20, cy + r.nextFloat() * 10 - 5, cz + r.nextFloat() * 40 - 20);
    p.position.add(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f);
    p.size = r.nextFloat() * 0.5f;
    boolean still = r.nextInt(3) == 0;
    p.prevRoll = still ? 0 : r.nextFloat() * 7;
    p.roll = still ? 0 : r.nextBoolean() ? p.prevRoll : r.nextFloat() * 7;
    p.rollAxis = r.nextBoolean() ? new V3(0, 0, 1) : new V3(r.nextFloat(), r.nextFloat() * 16, r.nextFloat());
    p.uv.set(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat());
    p.color.set(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextInt(4) == 0 ? 1.0f : r.nextFloat());
    if (r.nextInt(4) != 0) {
      p.setRotation(bone);
      p.setOffset(new V3(r.nextFloat(), r.nextFloat(), r.nextFloat()));
    }
    return p;
  }
}
