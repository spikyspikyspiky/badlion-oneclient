package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;
import java.nio.*;

/**
 * The harness's LWJGL 2 {@code GL12} (see GL11). Records into {@link GlRecorder} instead of reaching a driver; generated from
 * every GL12 call in Badlion's client, Badlion's Minecraft, Feather's Minecraft and the mod. Calls that change nothing
 * the harness compares (queries, pixel transfer, fog, lights) are no-ops returning 0; shaders never compile, so both
 * sides take their fixed-function paths.
 */
@SuppressWarnings("unused")
public final class GL12 {
  private GL12() {}

  public static void glTexImage3D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, int a8, ByteBuffer a9) {  }
}
