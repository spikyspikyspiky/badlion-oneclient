package org.lwjgl.opengl;

import blcosmetics.diff.GlRecorder;
import java.nio.*;

/**
 * The harness's LWJGL 2 {@code GL11} (the fixed-function core). Records into {@link GlRecorder} instead of reaching a driver; generated from
 * every GL11 call in Badlion's client, Badlion's Minecraft, Feather's Minecraft and the mod. Calls that change nothing
 * the harness compares (queries, pixel transfer, fog, lights) are no-ops returning 0; shaders never compile, so both
 * sides take their fixed-function paths.
 */
@SuppressWarnings("unused")
public final class GL11 {
  private GL11() {}

  public static final int GL_FLOAT = 0x1406, GL_MODELVIEW_STACK_DEPTH = 0x0BA3, GL_MODELVIEW = 0x1700, GL_PROJECTION = 0x1701;
  public static final int GL_TEXTURE_2D = 0x0DE1, GL_BLEND = 0x0BE2, GL_ALPHA_TEST = 0x0BC0, GL_CULL_FACE = 0x0B44,
      GL_DEPTH_TEST = 0x0B71, GL_LIGHTING = 0x0B50, GL_NORMALIZE = 0x0BA1, GL_RESCALE_NORMAL = 0x803A, GL_COLOR_MATERIAL = 0x0B57,
      GL_FOG = 0x0B60, GL_LIGHT0 = 0x4000, GL_LIGHT1 = 0x4001, GL_POLYGON_OFFSET_FILL = 0x8037;
  public static final int GL_QUADS = 7, GL_TRIANGLES = 4, GL_TRIANGLE_STRIP = 5, GL_TRIANGLE_FAN = 6, GL_QUAD_STRIP = 8, GL_POLYGON = 9,
      GL_LINES = 1, GL_LINE_STRIP = 3, GL_LINE_LOOP = 2, GL_POINTS = 0;

  public static void glAlphaFunc(int a0, float a1) { GlRecorder.set(s -> { s.alphaFunc = a0; s.alphaRef = a1; }); }
  public static void glBegin(int a0) { GlRecorder.begin(a0); }
  public static void glBindTexture(int a0, int a1) { GlRecorder.bindTexture(a0, a1); }
  public static void glBlendFunc(int a0, int a1) { GlRecorder.set(s -> { s.blendSrc = s.blendSrcA = a0; s.blendDst = s.blendDstA = a1; }); }
  public static void glCallList(int a0) { GlRecorder.callList(a0); }
  public static void glClear(int a0) {  }
  public static void glClearColor(float a0, float a1, float a2, float a3) {  }
  public static void glClearDepth(double a0) {  }
  public static void glColor4f(float a0, float a1, float a2, float a3) { GlRecorder.color(a0, a1, a2, a3); }
  public static void glColorMask(boolean a0, boolean a1, boolean a2, boolean a3) {  }
  public static void glColorMaterial(int a0, int a1) {  }
  public static void glColorPointer(int a0, int a1, int a2, long a3) { GL15.pointer("color", a0, a1, a2, a3); }
  public static void glColorPointer(int a0, int a1, int a2, ByteBuffer a3) { GlRecorder.pointer("color", a0, a1, a2, a3); }
  public static void glCopyTexImage2D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7) {  }
  public static void glCopyTexSubImage2D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7) {  }
  public static void glCullFace(int a0) { GlRecorder.set(s -> s.cullFace = a0); }
  public static void glDeleteLists(int a0, int a1) { GlRecorder.deleteLists(a0, a1); }
  public static void glDeleteTextures(int a0) {  }
  public static void glDeleteTextures(IntBuffer a0) {  }
  public static void glDepthFunc(int a0) { GlRecorder.set(s -> s.depthFunc = a0); }
  public static void glDepthMask(boolean a0) { GlRecorder.set(s -> s.depthMask = a0); }
  public static void glDepthRange(double a0, double a1) {  }
  public static void glDisable(int a0) { GlRecorder.disable(a0); }
  public static void glDisableClientState(int a0) { GlRecorder.clientState(a0, false); }
  public static void glDrawArrays(int a0, int a1, int a2) { GlRecorder.drawArrays(a0, a1, a2); }
  public static void glDrawBuffer(int a0) {  }
  public static void glDrawElements(int a0, int a1, int a2, long a3) { GL15.drawElements(a0, a1, a2, a3); }
  public static void glDrawElements(int a0, IntBuffer a1) { GlRecorder.drawElements(a0, a1); }
  public static void glEnable(int a0) { GlRecorder.enable(a0); }
  public static void glEnableClientState(int a0) { GlRecorder.clientState(a0, true); }
  public static void glEnd() { GlRecorder.end(); }
  public static void glEndList() { GlRecorder.endList(); }
  public static void glFinish() {  }
  public static void glFog(int a0, FloatBuffer a1) {  }
  public static void glFogf(int a0, float a1) {  }
  public static void glFogi(int a0, int a1) {  }
  public static int glGenLists(int a0) { return GlRecorder.genLists(a0); }
  public static int glGenTextures() { return GlRecorder.genTexture(); }
  public static void glGenTextures(IntBuffer a0) {  }
  public static int glGetError() { return 0; }
  public static void glGetFloat(int a0, FloatBuffer a1) { GlRecorder.getFloat(a0, a1); }
  public static int glGetInteger(int a0) { return a0 == 0x0D33 ? 16384 : a0 == GL_MODELVIEW_STACK_DEPTH ? GlRecorder.depth(GlRecorder.MODELVIEW) : a0 == 0x0BA0 ? GlRecorder.matrixMode() : a0 == 0x0BA5 ? GlRecorder.getInteger(a0) : a0 == 0x8069 ? GlRecorder.state.textures.getOrDefault(GlRecorder.state.activeTexture, 0) : GlRecorder.getInteger(a0); }
  public static float glGetFloat(int a0) { return a0 == 0x0BC2 ? GlRecorder.state.alphaRef : 0; }
  public static boolean glGetBoolean(int a0) { return a0 == 0x0B72 && GlRecorder.state.depthMask; }
  public static void glGetInteger(int a0, IntBuffer a1) { a1.put(a1.position(), glGetInteger(a0)); }
  public static String glGetString(int a0) { return a0 == 0x8B8C ? "1.20" : "badlionDiff"; } // GLSL: as a Mac's GL 2.1 context
  public static void glGetTexImage(int a0, int a1, int a2, int a3, long a4) {  }
  public static void glGetTexImage(int a0, int a1, int a2, int a3, ByteBuffer a4) {  }
  public static void glGetTexImage(int a0, int a1, int a2, int a3, IntBuffer a4) {  }
  public static int glGetTexLevelParameteri(int a0, int a1, int a2) { return 0; }
  public static int glGetTexParameteri(int a0, int a1) { return GlRecorder.textureParams.getOrDefault(GlRecorder.state.textures.getOrDefault(GlRecorder.state.activeTexture, 0), java.util.Map.of()).getOrDefault(a1, 0); }
  public static void glHint(int a0, int a1) {  }
  public static boolean glIsEnabled(int a0) { return GlRecorder.isEnabled(a0); }
  public static void glLight(int a0, int a1, FloatBuffer a2) {  }
  public static void glLightModel(int a0, FloatBuffer a1) {  }
  public static void glLineWidth(float a0) {  }
  public static void glLoadIdentity() { GlRecorder.loadIdentity(); }
  public static void glLoadMatrix(FloatBuffer a0) { GlRecorder.loadMatrix(a0); }
  public static void glLogicOp(int a0) {  }
  public static void glMatrixMode(int a0) { GlRecorder.matrixMode(a0); }
  public static void glMultMatrix(FloatBuffer a0) { GlRecorder.multiply(a0); }
  public static void glNewList(int a0, int a1) { GlRecorder.newList(a0); }
  public static void glNormal3f(float a0, float a1, float a2) { GlRecorder.normal(a0, a1, a2); }
  public static void glNormalPointer(int a0, int a1, long a2) { GL15.pointer("normal", 3, a0, a1, a2); }
  public static void glNormalPointer(int a0, int a1, ByteBuffer a2) { GlRecorder.pointer("normal", 3, a0, a1, a2); }
  public static void glNormalPointer(int a0, FloatBuffer a1) { GlRecorder.pointer("normal", 3, GL_FLOAT, a0, a1); }
  public static void glOrtho(double a0, double a1, double a2, double a3, double a4, double a5) { GlRecorder.ortho(a0, a1, a2, a3, a4, a5); }
  public static void glPixelStorei(int a0, int a1) {  }
  public static void glPointSize(float a0) {  }
  public static void glPolygonMode(int a0, int a1) { GlRecorder.polygonMode = a1; }
  public static void glFrontFace(int a0) { GlRecorder.set(st -> st.frontFace = a0); }
  public static void glPolygonOffset(float a0, float a1) {  }
  public static void glPopAttrib() { GlRecorder.popAttrib(); }
  public static void glPopMatrix() { GlRecorder.pop(); }
  public static void glPushAttrib(int a0) { GlRecorder.pushAttrib(a0); }
  public static void glPushMatrix() { GlRecorder.push(); }
  public static void glReadBuffer(int a0) {  }
  public static void glReadPixels(int a0, int a1, int a2, int a3, int a4, int a5, long a6) {  }
  public static void glReadPixels(int a0, int a1, int a2, int a3, int a4, int a5, ByteBuffer a6) {  }
  public static void glReadPixels(int a0, int a1, int a2, int a3, int a4, int a5, IntBuffer a6) {  }
  public static void glRotatef(float a0, float a1, float a2, float a3) { GlRecorder.rotate(a0, a1, a2, a3); }
  public static void glScaled(double a0, double a1, double a2) { GlRecorder.scale(a0, a1, a2); }
  public static void glScalef(float a0, float a1, float a2) { GlRecorder.scale(a0, a1, a2); }
  public static void glScissor(int a0, int a1, int a2, int a3) {  }
  public static void glShadeModel(int a0) { GlRecorder.set(s -> s.shadeModel = a0); }
  public static void glTexCoord2f(float a0, float a1) { GlRecorder.texCoord(a0, a1); }
  public static void glTexCoordPointer(int a0, int a1, int a2, long a3) { GL15.pointer("uv", a0, a1, a2, a3); }
  public static void glTexCoordPointer(int a0, int a1, int a2, ByteBuffer a3) { GlRecorder.pointer("uv", a0, a1, a2, a3); }
  public static void glTexCoordPointer(int a0, int a1, FloatBuffer a2) { GlRecorder.pointer("uv", a0, GL_FLOAT, a1, a2); }
  public static void glTexEnv(int a0, int a1, FloatBuffer a2) {  }
  public static void glTexEnvi(int a0, int a1, int a2) {  }
  public static void glTexGen(int a0, int a1, FloatBuffer a2) {  }
  public static void glTexGeni(int a0, int a1, int a2) {  }
  public static void glTexImage2D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, long a8) {  }
  public static void glTexImage2D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, ByteBuffer a8) {  }
  public static void glTexImage2D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, IntBuffer a8) {  }
  public static void glTexParameter(int a0, int a1, FloatBuffer a2) {  }
  public static void glTexParameterf(int a0, int a1, float a2) { GlRecorder.texParameter(a1, (int) a2); }
  public static void glTexParameteri(int a0, int a1, int a2) { GlRecorder.texParameter(a1, a2); }
  public static void glTexSubImage2D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, ByteBuffer a8) {  }
  public static void glTexSubImage2D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, IntBuffer a8) {  }
  public static void glTranslated(double a0, double a1, double a2) { GlRecorder.translate(a0, a1, a2); }
  public static void glTranslatef(float a0, float a1, float a2) { GlRecorder.translate(a0, a1, a2); }
  public static void glVertex2f(float a0, float a1) { GlRecorder.vertex(a0, a1, 0); }
  public static void glVertex3f(float a0, float a1, float a2) { GlRecorder.vertex(a0, a1, a2); }
  public static void glVertexPointer(int a0, int a1, int a2, long a3) { GL15.pointer("pos", a0, a1, a2, a3); }
  public static void glVertexPointer(int a0, int a1, int a2, ByteBuffer a3) { GlRecorder.pointer("pos", a0, a1, a2, a3); }
  public static void glVertexPointer(int a0, int a1, FloatBuffer a2) { GlRecorder.pointer("pos", a0, GL_FLOAT, a1, a2); }
  public static void glViewport(int a0, int a1, int a2, int a3) {  }
}
