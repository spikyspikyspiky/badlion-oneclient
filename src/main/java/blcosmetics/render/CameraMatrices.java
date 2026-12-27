package blcosmetics.render;

import org.lwjgl.opengl.GL11;

/**
 * Badlion's own matrix mirror ({@code clientcommon/util/aF}) as cosmetic code reads it: Badlion's patched EntityRenderer
 * sets the projection and the camera transform through {@code aF} (research/src/bfk.java:544-560, setupCameraTransform),
 * while the entity and model transforms after it go to GL only ({@code bfl} reaches {@code aF} only in its capture mode),
 * so during a cosmetic draw {@code aF.getMatrix(5888/5889)} hold the camera transform and the projection of the last world
 * frame, also in menus drawn over the world. Captured where vanilla sets up the camera; identity before any world frame.
 */
public final class CameraMatrices {
  private CameraMatrices() {}

  /** Column-major, as GL returns them. */
  static final float[] modelview = identity(), projection = identity();

  static float[] identity() {
    return new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
  }

  /** One direct buffer for both reads (stage 14: no allocation per frame). Render thread only. */
  private static final java.nio.FloatBuffer BUF = org.lwjgl.BufferUtils.createFloatBuffer(16);

  /**
   * At the end of GameRenderer.setupCamera (EntityRenderer.setupCameraTransform). The arrays are overwritten in place:
   * their only reader ({@code ObjMesh}) uses them at once and keeps no reference.
   */
  public static void capture() {
    read(GL11.GL_MODELVIEW_MATRIX, modelview);
    read(GL11.GL_PROJECTION_MATRIX, projection);
  }

  private static void read(int which, float[] into) {
    BUF.clear();
    GL11.glGetFloat(which, BUF);
    BUF.get(into);
  }
}
