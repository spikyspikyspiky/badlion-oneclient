package blcosmetics.render.particle;

import blcosmetics.render.particle.Vec.Quat;
import blcosmetics.render.particle.Vec.V3;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;

/**
 * Stage 17: the world particles' quads as written now (the camera turn once per batch, two corners turned and two
 * negated, bone rotation factors and rolled corners kept between frames, batched into {@code vertices(int[])} calls by
 * {@link ParticleManager.QuadWriter}) are what stage 16's draw wrote through the buffer's per-element calls
 * ({@link #reference}, copied from that draw with its {@code renderPosition}). Particles live over several frames, sharing bones that move between frames, some changing
 * size or roll axis, a third not rolling; random cameras and buffer translations. Positions compare as floats (+0 equals
 * -0), the rest byte for byte.
 */
public final class ParticleQuadTest {
  public static void main(String[] args) {
    Random r = new Random(17);
    int quads = 0;
    for (int round = 0; round < 60; round++) {
      Quat[] bones = {Quat.axisAngle(r.nextFloat() * 6, r.nextFloat(), 1, r.nextFloat()), Quat.axisAngle(r.nextFloat() * 6, 1, r.nextFloat(), 0), new Quat()};
      float cx = r.nextFloat() * 2000 - 1000, cy = r.nextFloat() * 256, cz = r.nextFloat() * 2000 - 1000;
      List<Particle> live = new ArrayList<>();
      for (int i = 0; i < 40; i++) live.add(particle(r, cx, cy, cz, bones[r.nextInt(bones.length)]));
      for (int frame = 0; frame < 4; frame++) {
        if (frame > 0) { // between frames: a bone moves, some particles grow or change axis
          bones[r.nextInt(2)].setAngleAxis(r.nextFloat() * 6, r.nextFloat(), 1, r.nextFloat());
          for (Particle p : live) {
            if (r.nextInt(5) == 0) p.size *= 0.95f;
            if (r.nextInt(9) == 0) p.rollAxis = new V3(0, 1, 0);
          }
        }
        float yaw = (float) Math.toRadians(-(r.nextFloat() * 720 - 360)), pitch = (float) Math.toRadians(r.nextFloat() * 180 - 90);
        double ox = round % 3 == 0 ? 0 : r.nextGaussian() * 50, oy = round % 3 == 0 ? 0 : r.nextGaussian(), oz = round % 3 == 0 ? 0 : r.nextGaussian() * 50;
        BufferBuilder old = new BufferBuilder(4096), now = new BufferBuilder(4096);
        old.begin(7, DefaultVertexFormat.PARTICLE);
        now.begin(7, DefaultVertexFormat.PARTICLE);
        old.offset(ox, oy, oz);
        Particle.Camera camera = new Particle.Camera().set(yaw, pitch, cx, cy, cz);
        ParticleManager.QuadWriter writer = new ParticleManager.QuadWriter(1 + r.nextInt(16)); // full batches and a tail
        float partial = r.nextFloat();
        for (Particle p : live) {
          reference(p, old, partial, yaw, pitch, cx, cy, cz);
          p.corners(camera, partial);
          writer.add(p, now, ox, oy, oz);
          quads++;
        }
        writer.flush(now);
        compare(old, now, "round " + round + " frame " + frame);
      }
    }
    System.out.println("ParticleQuadTest ok: " + quads + " quads identical");
  }

  private static void compare(BufferBuilder old, BufferBuilder now, String where) {
    if (old.getVertexCount() != now.getVertexCount()) throw new AssertionError(where + ": vertex count " + old.getVertexCount() + " vs " + now.getVertexCount());
    ByteBuffer a = old.getBuffer(), b = now.getBuffer();
    for (int k = 0, n = old.getVertexCount() * 28; k < n; k += 4) {
      // positions as floats: two corners are the others negated, equal up to the sign of an exact zero
      boolean same = k % 28 < 12 ? a.getFloat(k) == b.getFloat(k) : a.getInt(k) == b.getInt(k);
      if (!same) throw new AssertionError(where + ": vertex " + k / 28 + ", offset " + k % 28 + ": " + a.getInt(k) + " vs " + b.getInt(k));
    }
  }

  /** A particle with every field the draw reads set at random; attached to a bone (live rotation and offset) or not. */
  private static Particle particle(Random r, float cx, float cy, float cz, Quat bone) {
    Emitters.currentLight = r.nextInt(16) * 16 | r.nextInt(16) * 16 << 16;
    Particle p = new Particle(false) {
      @Override void place(V3 o) {}
    };
    p.moveTo(cx + r.nextFloat() * 40 - 20, cy + r.nextFloat() * 10 - 5, cz + r.nextFloat() * 40 - 20);
    p.position.add(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f);
    p.size = r.nextFloat() * 0.5f;
    boolean still = r.nextInt(3) == 0; // most particles don't roll (the zero-angle path)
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

  /** Stage 16's {@code Particle.draw(b, partial, true)} and {@code renderPosition}, the camera given instead of read. */
  private static void reference(Particle p, BufferBuilder b, float partial, float yaw, float pitch, float cx, float cy, float cz) {
    float h = p.size / 2.0f;
    V3 c0 = new V3(h, h, 0.0f), c1 = new V3(h, -h, 0.0f), c2 = new V3(-h, -h, 0.0f), c3 = new V3(-h, h, 0.0f);
    V3 at = p.prevPosition.lerp(p.position, partial, new V3());
    at.rotate(p.rotation);
    at.add(p.offset);
    Quat qYaw = new Quat().setAngleAxis(yaw, 0.0f, 1.0f, 0.0f), qPitch = new Quat().setAngleAxis(pitch, 1.0f, 0.0f, 0.0f);
    float angle = p.prevRoll + partial * (p.roll - p.prevRoll);
    float s = (float) Math.sin(angle * 0.5f);
    Quat qRoll = new Quat().set(p.rollAxis.x * s, p.rollAxis.y * s, p.rollAxis.z * s, (float) Math.cos(angle * 0.5f));
    V3 camera = new V3(cx, cy, cz);
    for (V3 c : new V3[] {c0, c1, c2, c3}) c.rotate(qRoll).rotate(qPitch).rotate(qYaw).add(at).sub(camera);
    vertex(p, b, c0, p.uv.x, p.uv.y);
    vertex(p, b, c1, p.uv.x, p.uv.w);
    vertex(p, b, c2, p.uv.z, p.uv.w);
    vertex(p, b, c3, p.uv.z, p.uv.y);
  }

  private static void vertex(Particle p, BufferBuilder b, V3 c, float u, float v) {
    b.vertex(c.x, c.y, c.z).texture(u, v).color(p.color.x, p.color.y, p.color.z, p.color.w);
    b.texture(p.light >> 16 & 0xFFFF, p.light & 0xFFFF);
    b.nextVertex();
  }
}
