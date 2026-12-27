package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;

/** The harness's {@code ARB_instanced_arrays}: per-attribute divisors, kept in the bound vertex array. */
@SuppressWarnings("unused")
public final class ARBInstancedArrays {
  private ARBInstancedArrays() {}

  public static void glVertexAttribDivisorARB(int a0, int a1) { GlRecorder.attribDivisor(a0, a1); }
}
