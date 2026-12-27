package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;
import java.nio.*;

/**
 * The harness's LWJGL 2 {@code GL13} (see GL11). Records into {@link GlRecorder} instead of reaching a driver; generated from
 * every GL13 call in Badlion's client, Badlion's Minecraft, Feather's Minecraft and the mod. Calls that change nothing
 * the harness compares (queries, pixel transfer, fog, lights) are no-ops returning 0; shaders never compile, so both
 * sides take their fixed-function paths.
 */
@SuppressWarnings("unused")
public final class GL13 {
  private GL13() {}

  public static void glActiveTexture(int a0) { GlRecorder.activeTexture(a0); }
  public static void glClientActiveTexture(int a0) { GlRecorder.clientActive(a0); }
  public static void glMultiTexCoord2f(int a0, float a1, float a2) { GlRecorder.multiTexCoord(a0, a1, a2); }
}
