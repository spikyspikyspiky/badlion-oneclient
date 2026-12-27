package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;
import java.nio.*;

/**
 * The harness's LWJGL 2 {@code GL15} (vertex buffers: their data is kept, so buffer-backed array draws record their vertices). Records into {@link GlRecorder} instead of reaching a driver; generated from
 * every GL15 call in Badlion's client, Badlion's Minecraft, Feather's Minecraft and the mod. Calls that change nothing
 * the harness compares (queries, pixel transfer, fog, lights) are no-ops returning 0; shaders never compile, so both
 * sides take their fixed-function paths.
 */
@SuppressWarnings("unused")
public final class GL15 {
  private GL15() {}

  private static int next = 1, arrayBuffer;
  private static final java.util.Map<Integer, ByteBuffer> buffers = new java.util.HashMap<>();

  private static void store(int target, Buffer data) {
    ByteBuffer copy;
    if (data instanceof ByteBuffer b) copy = ByteBuffer.allocate(b.remaining()).order(b.order()).put(b.duplicate()).flip();
    else if (data instanceof FloatBuffer f) {
      copy = ByteBuffer.allocate(f.remaining() * 4).order(ByteOrder.nativeOrder());
      copy.asFloatBuffer().put(f.duplicate());
    } else {
      IntBuffer i = (IntBuffer) data;
      copy = ByteBuffer.allocate(i.remaining() * 4).order(ByteOrder.nativeOrder());
      copy.asIntBuffer().put(i.duplicate());
    }
    buffers.put(target == 0x8893 ? GlRecorder.elementBuffer() : arrayBuffer, copy);
  }

  private static void subData(int target, long offset, Buffer data) {
    ByteBuffer dst = buffers.get(target == 0x8893 ? GlRecorder.elementBuffer() : arrayBuffer);
    ByteBuffer src;
    if (data instanceof ByteBuffer b) src = b.duplicate();
    else if (data instanceof FloatBuffer f) {
      src = ByteBuffer.allocate(f.remaining() * 4).order(ByteOrder.nativeOrder());
      src.asFloatBuffer().put(f.duplicate());
    } else {
      IntBuffer i = (IntBuffer) data;
      src = ByteBuffer.allocate(i.remaining() * 4).order(ByteOrder.nativeOrder());
      src.asIntBuffer().put(i.duplicate());
    }
    dst.duplicate().position((int) offset).put(src);
  }

  /** gl*Pointer with an offset: into the bound array buffer (offsets without one aren't used by the compared paths). */
  public static void pointer(String which, int size, int type, int stride, long offset) {
    ByteBuffer b = buffers.get(arrayBuffer);
    if (b == null) throw new IllegalStateException(which + " pointer without an array buffer");
    GlRecorder.pointer(which, size, type, stride, b.duplicate().order(b.order()).position((int) offset), "buffer " + arrayBuffer + " +" + offset);
  }

  /** glVertexAttribPointer with an offset into the bound array buffer (stage 19: the GPU MD5 path). */
  public static void attribPointer(int index, int size, int type, boolean normalized, int stride, long offset) {
    ByteBuffer b = buffers.get(arrayBuffer);
    if (b == null) throw new IllegalStateException("attribute " + index + " pointer without an array buffer");
    GlRecorder.attribPointer(index, size, type, normalized, stride, b.duplicate().order(b.order()).position((int) offset), "buffer " + arrayBuffer + " +" + offset);
  }

  /** GL_ARRAY_BUFFER_BINDING / GL_ELEMENT_ARRAY_BUFFER_BINDING. */
  public static int binding(int pname) { return pname == 0x8894 ? arrayBuffer : GlRecorder.elementBuffer(); }

  /** No array buffer bound (GlRecorder.reset; the element buffer is the vertex array's). */
  public static void resetBinding() { arrayBuffer = 0; }

  /** glDrawElementsInstanced from the bound element buffer (the indices read here, the draw recorded by GlRecorder). */
  public static void drawElementsInstanced(int mode, int count, int type, long offset, int instances) {
    ByteBuffer b = buffers.get(GlRecorder.elementBuffer()).duplicate().order(ByteOrder.nativeOrder()).position((int) offset);
    int[] idx = new int[count];
    for (int i = 0; i < count; i++) idx[i] = type == 0x1405 ? b.getInt() : type == 0x1403 ? b.getShort() & 0xFFFF : b.get() & 0xFF;
    GlRecorder.drawElementsInstanced(mode, idx, instances);
  }

  /** glDrawElements from the bound element buffer. */
  public static void drawElements(int mode, int count, int type, long offset) {
    ByteBuffer b = buffers.get(GlRecorder.elementBuffer()).duplicate().order(ByteOrder.nativeOrder()).position((int) offset);
    Buffer idx = switch (type) {
      case 0x1405 -> b.asIntBuffer().limit(count);
      case 0x1403 -> b.asShortBuffer().limit(count);
      default -> b.slice().limit(count);
    };
    GlRecorder.fromElementBuffer = true;
    try {
      GlRecorder.drawElements(mode, idx);
    } finally {
      GlRecorder.fromElementBuffer = false;
    }
  }

  public static void glBeginQuery(int a0, int a1) {  }
  public static void glBindBuffer(int a0, int a1) { if (a0 == 0x8892) arrayBuffer = a1; else if (a0 == 0x8893) GlRecorder.elementBuffer(a1); }
  public static void glBufferData(int a0, long a1, int a2) { buffers.put(a0 == 0x8893 ? GlRecorder.elementBuffer() : arrayBuffer, ByteBuffer.allocate((int) a1).order(ByteOrder.nativeOrder())); }
  public static void glBufferData(int a0, ByteBuffer a1, int a2) { store(a0, a1); }
  public static void glBufferData(int a0, FloatBuffer a1, int a2) { store(a0, a1); }
  public static void glBufferData(int a0, IntBuffer a1, int a2) { store(a0, a1); }
  public static void glBufferSubData(int a0, long a1, ByteBuffer a2) { subData(a0, a1, a2); }
  public static void glBufferSubData(int a0, long a1, FloatBuffer a2) { subData(a0, a1, a2); }
  public static void glBufferSubData(int a0, long a1, IntBuffer a2) { subData(a0, a1, a2); }
  public static void glDeleteBuffers(int a0) { buffers.remove(a0); }
  public static void glDeleteQueries(int a0) {  }
  public static void glEndQuery(int a0) {  }
  public static int glGenBuffers() { return next++; }
  public static int glGenQueries() { return 0; }
  public static int glGetBufferParameteri(int a0, int a1) { return 0; }
  public static int glGetQueryObjecti(int a0, int a1) { return 0; }
  public static ByteBuffer glMapBuffer(int a0, int a1, long a2, ByteBuffer a3) { return null; }
  public static ByteBuffer glMapBuffer(int a0, int a1, ByteBuffer a2) { return null; }
  public static boolean glUnmapBuffer(int a0) { return false; }
}
