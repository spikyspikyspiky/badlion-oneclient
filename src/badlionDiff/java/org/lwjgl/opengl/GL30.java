package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;

/**
 * The harness's LWJGL {@code GL30}: vertex array objects ({@link GlRecorder#bindVertexArray}) and the framebuffer calls
 * the beam glow makes. Off in the context ({@link ContextCapabilities}) except in the dirty-state fuzz (DiffGlState), so
 * the other comparisons never reach it. Framebuffers are names only (complete, nothing drawn into them is compared).
 */
@SuppressWarnings("unused")
public final class GL30 {
  private GL30() {}

  private static int next = 1;

  public static void glBindVertexArray(int a0) { GlRecorder.bindVertexArray(a0); }
  public static int glGenVertexArrays() { return 5000 + next++; }
  public static void glDeleteVertexArrays(int a0) {  }
  public static void glBindFramebuffer(int a0, int a1) {  }
  public static int glGenFramebuffers() { return next++; }
  public static void glDeleteFramebuffers(int a0) {  }
  public static void glBlitFramebuffer(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, int a8, int a9) {  }
  public static int glCheckFramebufferStatus(int a0) { return 0x8CD5; } // GL_FRAMEBUFFER_COMPLETE
  public static void glBindRenderbuffer(int a0, int a1) {  }
  public static int glGenRenderbuffers() { return next++; }
  public static void glDeleteRenderbuffers(int a0) {  }
  public static void glRenderbufferStorage(int a0, int a1, int a2, int a3) {  }
  public static void glFramebufferRenderbuffer(int a0, int a1, int a2, int a3) {  }
  public static void glFramebufferTexture2D(int a0, int a1, int a2, int a3, int a4) {  }
  public static void glGenerateMipmap(int a0) {  }
}
