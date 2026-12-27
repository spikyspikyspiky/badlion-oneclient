package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;
import java.nio.*;

/**
 * The harness's LWJGL 2 {@code ARBMultitexture} (see GL11). Records into {@link GlRecorder} instead of reaching a driver; generated from
 * every ARBMultitexture call in Badlion's client, Badlion's Minecraft, Feather's Minecraft and the mod. Calls that change nothing
 * the harness compares (queries, pixel transfer, fog, lights) are no-ops returning 0; shaders never compile, so both
 * sides take their fixed-function paths.
 */
@SuppressWarnings("unused")
public final class ARBMultitexture {
  private ARBMultitexture() {}

  public static void glActiveTextureARB(int a0) { GlRecorder.activeTexture(a0); }
  public static void glClientActiveTextureARB(int a0) { GlRecorder.clientActive(a0); }
  public static void glMultiTexCoord2fARB(int a0, float a1, float a2) { GlRecorder.multiTexCoord(a0, a1, a2); }
}
