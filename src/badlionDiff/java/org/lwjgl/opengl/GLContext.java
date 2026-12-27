package org.lwjgl.opengl;

/** The harness's LWJGL 2 {@code GLContext}: one context, a Mac's GL 2.1 ({@link ContextCapabilities}). */
public final class GLContext {
  private GLContext() {}

  private static ContextCapabilities CAPABILITIES = new ContextCapabilities();

  /** A context with {@code caps} too, from now on (the dirty-state fuzz: GL 3.0 and instanced arrays). */
  public static void extend(String... caps) {
    ContextCapabilities.add(caps);
    CAPABILITIES = new ContextCapabilities();
  }

  public static ContextCapabilities getCapabilities() { return CAPABILITIES; }
}
