package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;
import java.nio.*;

/**
 * The harness's LWJGL 2 {@code GL20} (see GL11). Records into {@link GlRecorder} instead of reaching a driver; generated from
 * every GL20 call in Badlion's client, Badlion's Minecraft, Feather's Minecraft and the mod. Calls that change nothing
 * the harness compares (queries, pixel transfer, fog, lights) are no-ops returning 0. Shaders compile as on a Mac's GL
 * 2.1 context (GLSL 1.20 and lower) and uniforms are recorded ({@link GlRecorder#uniform}), so the #version 120 effect
 * programs (cape 891, shield 250, bandana 345) are compared with their GLSL and uniforms (audit 6 H4).
 */
@SuppressWarnings("unused")
public final class GL20 {
  private GL20() {}

  public static void glAttachShader(int a0, int a1) { GlRecorder.attach(a0, a1); }
  public static void glBindAttribLocation(int a0, int a1, CharSequence a2) { GlRecorder.bindAttrib(a0, a1, a2.toString()); }
  public static void glCompileShader(int a0) {  }
  public static int glCreateProgram() { return GlRecorder.createProgram(); }
  public static int glCreateShader(int a0) { return GlRecorder.createShader(); }
  public static void glDeleteProgram(int a0) {  }
  public static void glDeleteShader(int a0) {  }
  public static void glDisableVertexAttribArray(int a0) { GlRecorder.attribArray(a0, false); }
  public static void glDrawBuffers(int a0) {  }
  public static void glDrawBuffers(IntBuffer a0) {  }
  public static void glEnableVertexAttribArray(int a0) { GlRecorder.attribArray(a0, true); }
  public static int glGetAttribLocation(int a0, CharSequence a1) { return GlRecorder.attribLocation(a0, a1.toString()); }
  public static String glGetProgramInfoLog(int a0, int a1) { return "badlionDiff: no shaders"; }
  public static int glGetProgrami(int a0, int a1) { return a1 == 35714 ? (GlRecorder.links(a0) ? 1 : 0) : 0; }
  public static String glGetShaderInfoLog(int a0, int a1) { return "badlionDiff: no shaders"; }
  public static int glGetShaderi(int a0, int a1) { return a1 == 35713 ? (GlRecorder.compiles(a0) ? 1 : 0) : 0; }
  public static int glGetUniformLocation(int a0, CharSequence a1) { return GlRecorder.uniformLocation(a0, a1); }
  public static void glLinkProgram(int a0) {  }
  public static void glShaderSource(int a0, CharSequence a1) { GlRecorder.shaderSource(a0, a1); }
  public static void glShaderSource(int a0, ByteBuffer a1) { ByteBuffer b = a1.duplicate(); byte[] x = new byte[b.remaining()]; b.get(x); GlRecorder.shaderSource(a0, new String(x, java.nio.charset.StandardCharsets.UTF_8)); }
  public static void glUniform1(int a0, FloatBuffer a1) {  }
  public static void glUniform1(int a0, IntBuffer a1) {  }
  public static void glUniform1f(int a0, float a1) { GlRecorder.uniform(a0, String.format("%.4f", a1)); GlRecorder.raw(a0, new float[] {a1}); }
  public static void glUniform1i(int a0, int a1) { GlRecorder.uniform(a0, Integer.toString(a1)); }
  public static void glUniform2(int a0, FloatBuffer a1) {  }
  public static void glUniform2(int a0, IntBuffer a1) {  }
  public static void glUniform2f(int a0, float a1, float a2) { GlRecorder.uniform(a0, String.format("%.4f,%.4f", a1, a2)); GlRecorder.raw(a0, new float[] {a1, a2}); }
  public static void glUniform2i(int a0, int a1, int a2) {  }
  public static void glUniform3(int a0, FloatBuffer a1) {  }
  public static void glUniform3(int a0, IntBuffer a1) {  }
  public static void glUniform3f(int a0, float a1, float a2, float a3) { GlRecorder.uniform(a0, String.format("%.4f,%.4f,%.4f", a1, a2, a3)); }
  public static void glUniform4(int a0, FloatBuffer a1) { float[] v = new float[a1.remaining()]; a1.duplicate().get(v); GlRecorder.raw(a0, v); }
  public static void glUniform4(int a0, IntBuffer a1) {  }
  public static void glUniform4f(int a0, float a1, float a2, float a3, float a4) { GlRecorder.uniform(a0, String.format("%.4f,%.4f,%.4f,%.4f", a1, a2, a3, a4)); GlRecorder.raw(a0, new float[] {a1, a2, a3, a4}); }
  public static void glUniformMatrix2(int a0, boolean a1, FloatBuffer a2) {  }
  public static void glUniformMatrix3(int a0, boolean a1, FloatBuffer a2) {  }
  public static void glUniformMatrix4(int a0, boolean a1, FloatBuffer a2) { FloatBuffer b = a2.duplicate(); StringBuilder v = new StringBuilder(); while (b.hasRemaining()) v.append(String.format("%.4f,", b.get())); GlRecorder.uniform(a0, v.toString()); }
  public static void glUseProgram(int a0) { GlRecorder.set(s -> s.program = a0); }
  public static void glValidateProgram(int a0) {  }
  public static void glVertexAttribPointer(int a0, int a1, int a2, boolean a3, int a4, long a5) { GL15.attribPointer(a0, a1, a2, a3, a4, a5); }
  public static void glVertexAttribPointer(int a0, int a1, int a2, boolean a3, int a4, ByteBuffer a5) { GlRecorder.attribPointer(a0, a1, a2, a3, a4, a5); }
  public static void glVertexAttribPointer(int a0, int a1, boolean a2, int a3, FloatBuffer a4) { GlRecorder.attribPointer(a0, a1, 0x1406, a2, a3, a4); }
  /** GL_VERTEX_ATTRIB_ARRAY_ENABLED (0x8622) per index; everything else reads 0. */
  public static int glGetVertexAttribi(int a0, int a1) { return a1 == 0x8622 && GlRecorder.attribEnabled(a0) ? 1 : 0; }
}
