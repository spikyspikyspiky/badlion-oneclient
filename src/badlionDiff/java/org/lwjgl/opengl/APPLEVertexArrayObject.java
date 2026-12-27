package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;

/** The harness's {@code APPLE_vertex_array_object} (a Mac's legacy context): the same objects as {@link GL30}'s. */
@SuppressWarnings("unused")
public final class APPLEVertexArrayObject {
  private APPLEVertexArrayObject() {}

  public static void glBindVertexArrayAPPLE(int a0) { GlRecorder.bindVertexArray(a0); }
}
