package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;
import java.nio.*;

/**
 * The harness's LWJGL 2 {@code GL14} (see GL11). Records into {@link GlRecorder} instead of reaching a driver; generated from
 * every GL14 call in Badlion's client, Badlion's Minecraft, Feather's Minecraft and the mod. Calls that change nothing
 * the harness compares (queries, pixel transfer, fog, lights) are no-ops returning 0; shaders never compile, so both
 * sides take their fixed-function paths.
 */
@SuppressWarnings("unused")
public final class GL14 {
  private GL14() {}

  public static void glBlendEquation(int a0) {  }
  public static void glBlendFuncSeparate(int a0, int a1, int a2, int a3) { GlRecorder.set(s -> { s.blendSrc = a0; s.blendDst = a1; s.blendSrcA = a2; s.blendDstA = a3; }); }
  public static void glMultiDrawArrays(int a0, IntBuffer a1, IntBuffer a2) {  }
}
