package org.lwjgl.opengl;

/** The harness's {@code ARB_draw_instanced}: instanced draws from the element buffer, recorded as program draws. */
@SuppressWarnings("unused")
public final class ARBDrawInstanced {
  private ARBDrawInstanced() {}

  public static void glDrawElementsInstancedARB(int a0, int a1, int a2, long a3, int a4) { GL15.drawElementsInstanced(a0, a1, a2, a3, a4); }
}
