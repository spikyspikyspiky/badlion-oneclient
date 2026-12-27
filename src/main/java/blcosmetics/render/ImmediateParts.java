package blcosmetics.render;

import blcosmetics.mixin.BoxAccessor;
import net.minecraft.client.render.model.Box;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.Polygon;
import net.minecraft.client.render.model.Vertex;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;

/**
 * Draws a {@link ModelPart} in immediate mode with vanilla's transform and geometry (1.8.9 {@code ModelRenderer.render}
 * and {@code TexturedQuad.draw}), instead of through its display list and the Tessellator.
 *
 * <p>Why: on OneClient a model-batching mod (Argentum) defers vanilla {@code ModelPart.render} of parts on our own dummy
 * models and draws them later with whatever texture is bound then. Live, Badlion's dragon and flame wings came out
 * with the player's skin (or a hat's texture) and wrong shapes. Drawing them here, right where Badlion draws them,
 * keeps the texture, the transform and the GL state Badlion uses (aFP, aFQ, and the cape shoulders in aDX).
 */
public final class ImmediateParts {
  private ImmediateParts() {}

  /** {@code ModelRenderer.render(scale)}: offset, pivot, rotations Z then Y then X (degrees), boxes, children. */
  public static void render(ModelPart part, float scale) {
    if (part.invisible || !part.visible) return;
    GlStateManager.translatef(part.translateX, part.translateY, part.translateZ);
    boolean rotated = part.rotationX != 0 || part.rotationY != 0 || part.rotationZ != 0;
    if (!rotated && part.x == 0 && part.y == 0 && part.z == 0) {
      draw(part, scale);
    } else if (!rotated) {
      GlStateManager.translatef(part.x * scale, part.y * scale, part.z * scale);
      draw(part, scale);
      GlStateManager.translatef(-part.x * scale, -part.y * scale, -part.z * scale);
    } else {
      GlStateManager.pushMatrix();
      GlStateManager.translatef(part.x * scale, part.y * scale, part.z * scale);
      float deg = 180.0f / (float) Math.PI;
      if (part.rotationZ != 0) GlStateManager.rotatef(part.rotationZ * deg, 0, 0, 1);
      if (part.rotationY != 0) GlStateManager.rotatef(part.rotationY * deg, 0, 1, 0);
      if (part.rotationX != 0) GlStateManager.rotatef(part.rotationX * deg, 1, 0, 0);
      draw(part, scale);
      GlStateManager.popMatrix();
    }
    GlStateManager.translatef(-part.translateX, -part.translateY, -part.translateZ);
  }

  /** One {@code GL_QUADS} batch per part (A3-L7), then the children. */
  private static void draw(ModelPart part, float scale) {
    GL11.glBegin(GL11.GL_QUADS);
    try {
      for (Box box : part.boxes) {
        for (Polygon face : ((BoxAccessor) box).blcosmetics$faces()) quad(face, scale);
      }
    } finally {
      GL11.glEnd();
    }
    if (part.children != null) for (ModelPart child : part.children) render(child, scale);
  }

  /**
   * {@code TexturedQuad.draw}: the normal is {@code (v2 - v1) x (v0 - v1)}, normalized ({@code flipped} parts flip their
   * faces' winding when built, which flips this too), then the four corners.
   */
  private static void quad(Polygon face, float scale) {
    Vertex[] v = face.vertices;
    double ax = v[0].pos.x - v[1].pos.x, ay = v[0].pos.y - v[1].pos.y, az = v[0].pos.z - v[1].pos.z;
    double bx = v[2].pos.x - v[1].pos.x, by = v[2].pos.y - v[1].pos.y, bz = v[2].pos.z - v[1].pos.z;
    double nx = by * az - bz * ay, ny = bz * ax - bx * az, nz = bx * ay - by * ax;
    double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
    if (len < 1.0E-4) len = 1; // Vec3.normalize returns zero for degenerate faces (zero-thickness planes)
    GL11.glNormal3f((float) (nx / len), (float) (ny / len), (float) (nz / len));
    for (Vertex corner : v) {
      GL11.glTexCoord2f(corner.u, corner.v);
      GL11.glVertex3f((float) corner.pos.x * scale, (float) corner.pos.y * scale, (float) corner.pos.z * scale);
    }
  }
}
