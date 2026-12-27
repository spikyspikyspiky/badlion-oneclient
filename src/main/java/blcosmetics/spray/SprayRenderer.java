package blcosmetics.spray;

import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Drawing sprays on block faces: {@code aFI} with its 1.8.9 implementation {@code ar_2} and the per-block quad
 * {@code aFN} (research/src/net/badlion/a/aFI.java, ar_2.java, aFN.java). A spray is a 1.5 x 1.5 square centred on the
 * hit point, cut into one quad per solid block it covers, each quad's UVs the part of the image over that block, pushed
 * 0.001 off the face.
 */
public final class SprayRenderer {
  private SprayRenderer() {}

  /** Which blocks a spray may cover: {@code ar_2.a(min, max)}'s test, from the world in game, scripted in badlionDiff. */
  @FunctionalInterface
  public interface Blocks {
    boolean covers(int x, int y, int z);
  }

  /** The camera, {@code getRenderManager().act()/acu()/acv()} (the dispatcher's render position). */
  public record Camera(double x, double y, double z) {}

  /**
   * {@code ar_2.a(min, max)}: the blocks in the box ({@code BlockPos.iterateRegion}: x fastest, then y, then z) whose
   * render type isn't -1 ({@code afh.b()}) and that are full cubes ({@code afh.d()}).
   */
  static List<int[]> covered(int x0, int y0, int z0, int x1, int y1, int z1, Blocks blocks) {
    List<int[]> out = new ArrayList<>();
    for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
      for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
          if (blocks.covers(x, y, z)) out.add(new int[] {x, y, z});
    return out;
  }

  /** The world's test for {@link #covered}. */
  public static Blocks world(World w) {
    return (x, y, z) -> {
      Block b = w.getBlockState(new BlockPos(x, y, z)).getBlock();
      return b.getRenderType() != -1 && b.isCube();
    };
  }

  /**
   * {@code aFI.a(x, y, z, side, center, aFK, index, ghost)} (aFI.java:31-100): the spray's square on the face, one quad
   * per covered block, bound as {@code aCY.Q} binds the spray (no draw when it doesn't bind); the ghost (the spray
   * you're aiming) at alpha 0.25. Returns whether any quad was drawn.
   */
  public static boolean draw(double x, double y, double z, Spray.Face side, int cx, int cy, int cz, Sprays.Def def,
      boolean ghost, Blocks blocks, Camera camera) {
    blcosmetics.render.GlGuard.enter(); // stage 20: each spray (and the ghost) in the GL state guard
    try {
      return drawGuarded(x, y, z, side, cx, cy, cz, def, ghost, blocks, camera);
    } finally {
      blcosmetics.render.GlGuard.exit();
    }
  }

  private static boolean drawGuarded(double x, double y, double z, Spray.Face side, int cx, int cy, int cz, Sprays.Def def,
      boolean ghost, Blocks blocks, Camera camera) {
    float w = (float) def.width(), h = (float) def.height();
    double ax = x, ay = y, az = z, bx = ax, by = ay, bz = az;
    int[] min, max;
    int n3 = (int) Math.ceil(Math.max(w, h) / 2.0f);
    int rotation = 0; // aFI's n4: always 0 in 1.8.9 (the width/height swap for 1 and 3 never runs)
    switch (side) {
      case DOWN, UP -> {
        bx = (ax -= w / 2.0f) + w;
        bz = (az -= h / 2.0f) + h;
        min = new int[] {cx - n3, cy, cz - n3};
        max = new int[] {cx + n3, cy, cz + n3};
      }
      case WEST, EAST -> {
        by = (ay -= h / 2.0f) + h;
        bz = (az -= w / 2.0f) + w;
        min = new int[] {cx, cy - n3, cz - n3};
        max = new int[] {cx, cy + n3, cz + n3};
      }
      default -> { // NORTH, SOUTH
        bx = (ax -= w / 2.0f) + w;
        by = (ay -= h / 2.0f) + h;
        min = new int[] {cx - n3, cy - n3, cz};
        max = new int[] {cx + n3, cy + n3, cz};
      }
    }
    List<int[]> list = covered(min[0], min[1], min[2], max[0], max[1], max[2], blocks);
    if (list.isEmpty()) return false;
    GlStateManager.enableTexture();
    GlStateManager.enableAlphaTest();
    float alpha = ghost ? 0.25f : 1.0f;
    boolean drawn = false;
    if (BadlionCosmetics.binder() != null && BadlionCosmetics.binder().bind(new Equipped(def.id(), CosmeticType.SPRAY, null, null))) {
      GlStateManager.color4f(1.0f, 1.0f, 1.0f, alpha);
      GlStateManager.enableBlend();
      BufferBuilder b = Tesselator.getInstance().getBuffer();
      b.begin(7, DefaultVertexFormat.POSITION_TEX);
      for (int[] block : list)
        if (quad(b, block, ax, ay, az, bx, by, bz, w, h, side, rotation, camera)) drawn = true;
      Tesselator.getInstance().end();
      GlStateManager.enableBlend();
      GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    }
    return drawn;
  }

  /**
   * {@code aFI.a(aFL, aFK, index)}: a placed spray (aFI.java:22-28). Badlion passes the spray's draw index down to
   * {@code aFN}, which never uses it (see {@link Quad}).
   */
  static boolean draw(Spray s, Sprays.Def def, Blocks blocks, Camera camera) {
    return draw(s.x, s.y, s.z, s.side, s.blockX, s.blockY, s.blockZ, def, false, blocks, camera);
  }

  /**
   * {@code aFI.a(Wg, block, ...)} (aFI.java:102-178): the part of the square over this block and its UVs, then
   * {@code aFN} in camera space.
   */
  private static boolean quad(BufferBuilder b, int[] block, double ax, double ay, double az, double bx, double by, double bz, double w,
      double h, Spray.Face side, int rotation, Camera camera) {
    double x0 = block[0], y0 = block[1], z0 = block[2], x1 = x0 + 1.0, y1 = y0 + 1.0, z1 = z0 + 1.0;
    if (x0 > bx || x1 < ax) return false;
    if (y0 > by || y1 < ay) return false;
    if (z0 > bz || z1 < az) return false;
    double qx0 = Math.max(x0, ax), qx1 = Math.min(x1, bx), qy0 = Math.max(y0, ay), qy1 = Math.min(y1, by);
    double qz0 = Math.max(z0, az), qz1 = Math.min(z1, bz);
    double d22 = Math.abs(qx0 - ax), d23 = Math.abs(qz0 - az), d24 = Math.abs(qy0 - ay);
    double d25 = Math.abs(qx1 - ax), d26 = Math.abs(qz1 - az), d27 = Math.abs(qy1 - ay);
    float u0 = 0, v0 = 0, u1 = 0, v1 = 0;
    boolean flip = side.flipped();
    switch (side.axis) {
      case X -> {
        u0 = (float) (d23 / w);
        v0 = (float) (d24 / h);
        u1 = (float) (d26 / w);
        v1 = (float) (d27 / h);
      }
      case Y -> {
        u0 = (float) (d22 / w);
        v0 = (float) (d23 / h);
        u1 = (float) (d25 / w);
        v1 = (float) (d26 / h);
      }
      case Z -> {
        if (rotation == 0 || rotation == 2) {
          u0 = (float) (d22 / w);
          v0 = (float) (d24 / h);
          u1 = (float) (d25 / w);
          v1 = (float) (d27 / h);
        } else if (rotation == 1) {
          u0 = (float) (d24 / h);
          v0 = 1.0f - (float) (d25 / w);
          u1 = (float) (d27 / h);
          v1 = 1.0f - (float) (d22 / w);
        } else if (rotation == 3) {
          u0 = (float) (d24 / h);
          v0 = 1.0f - (float) (d22 / w);
          u1 = (float) (d27 / h);
          v1 = 1.0f - (float) (d22 / w);
        }
      }
    }
    if (rotation == 2) {
      u0 = 1.0f - u0;
      u1 = 1.0f - u1;
      v0 = 1.0f - v0;
      v1 = 1.0f - v1;
    }
    v0 = 1.0f - v0;
    v1 = 1.0f - v1;
    if (flip) {
      u0 = 1.0f - u0;
      u1 = 1.0f - u1;
    }
    new Quad(qx0 - camera.x, qx1 - camera.x, qy0 - camera.y, qy1 - camera.y, qz0 - camera.z, qz1 - camera.z, side, u0, v0, u1, v1).emit(b);
    return true;
  }

  /** {@code aFN}: one block's quad, nudged off the face, its four corners in Badlion's order. */
  private static final class Quad {
    private double x1, x2, y1, y2, z1, z2;
    private final Spray.Face face;
    private final float uA, uB, vA, vB; // aFN's cyX, cyY, cyZ, cza

    Quad(double x1, double x2, double y1, double y2, double z1, double z2, Spray.Face face, float u0, float v0, float u1, float v1) {
      this.x1 = x1;
      this.x2 = x2;
      this.y1 = y1;
      this.y2 = y2;
      this.z1 = z1;
      this.z2 = z2;
      this.face = face;
      nudge(0); // aFN's constructor calls bwM() before it sets czc (the index), so the offset never grows (aFN.java:24-26)
      uA = u0;
      uB = u1;
      vA = v0;
      vB = v1;
    }

    /** {@code aFN.bwM()} through {@code aFO.aND}: UP +y, DOWN -y, NORTH -z, EAST +x, SOUTH +z, WEST -x. */
    private void nudge(int depth) {
      double d = 0.001 + 1.0E-4 * (double) depth;
      switch (face) {
        case UP -> { y1 += d; y2 += d; }
        case DOWN -> { y1 -= d; y2 -= d; }
        case NORTH -> { z1 -= d; z2 -= d; }
        case EAST -> { x1 += d; x2 += d; }
        case SOUTH -> { z1 += d; z2 += d; }
        case WEST -> { x1 -= d; x2 -= d; }
      }
    }

    void emit(BufferBuilder b) {
      boolean flip = face.flipped();
      for (int n = 0; n < 4; n++) {
        double px, py, pz;
        if (n == 0) {
          px = x1;
          py = y1;
          pz = z1;
        } else switch (face.axis) {
          case X -> { px = x1; py = pick(n, flip, y1, y2, false); pz = pick(n, flip, z1, z2, true); }
          case Y -> { px = pick(n, flip, x1, x2, true); py = y1; pz = pick(n, flip, z1, z2, false); }
          default -> { px = pick(n, flip, x1, x2, true); py = pick(n, flip, y1, y2, false); pz = z1; }
        }
        b.vertex(px, py, pz);
        float u, v;
        if (flip) {
          switch (n) {
            case 0 -> { u = uA; v = vA; }
            case 1 -> { u = uA; v = vB; }
            case 2 -> { u = uB; v = vB; }
            default -> { u = uB; v = vA; }
          }
        } else {
          switch (n) {
            case 0 -> { u = uA; v = vA; }
            case 1 -> { u = uB; v = vA; }
            case 2 -> { u = uB; v = vB; }
            default -> { u = uA; v = vB; }
          }
        }
        b.texture(u, v).nextVertex();
      }
    }

    /** {@code aFN.a(n, flip, lo, hi, first)}. */
    private static double pick(int n, boolean flip, double lo, double hi, boolean first) {
      if (first == flip) return n > 1 ? hi : lo;
      return n == 1 || n == 2 ? hi : lo;
    }
  }

  /** The camera as Badlion's render manager has it ({@code apc_0.act}: the dispatcher's render offset). */
  public static Camera camera() {
    var d = (blcosmetics.mixin.EntityRenderDispatcherAccessor) Minecraft.getInstance().getEntityRenderDispatcher();
    return new Camera(d.blcosmetics$offsetX(), d.blcosmetics$offsetY(), d.blcosmetics$offsetZ());
  }
}
