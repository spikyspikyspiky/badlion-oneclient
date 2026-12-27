package blcosmetics.render.md5;

import blcosmetics.render.GlBuffers;
import blcosmetics.render.GlGuard;
import blcosmetics.render.GlMirror;
import blcosmetics.render.GpuPrograms;
import blcosmetics.render.Modelview;
import blcosmetics.render.RenderFlags;
import blcosmetics.render.md5.Md5Mesh.SubMesh;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;

/**
 * Stage 19: MD5 models skinned on the GPU, with one program bind per frame. Inside the world's entity pass
 * ({@link #open} to {@link #flush}, {@code WorldRendererMixin}) an MD5 draw that can go to the GPU is recorded instead of
 * drawn: its pose (each joint's rotation factors and position, the same floats the CPU skinning reads), the modelview,
 * the bound texture, colour, lightmap coordinate, cull, shade, blend, alpha-test and depth state, and (lit draws only)
 * the lighting switches (stage 20-21: all from CPU mirrors, no glGet per draw). When
 * the pass returns, the records draw in recorded order under one program: a GLSL 1.20 vertex shader skins each vertex
 * from a static buffer of its weights ({@code aht_0.b}'s sums, same order) and applies the fixed-function vertex stage
 * (lighting with colour material as {@code RenderHelper} sets it, rescaled normals, fog distance, texture matrices).
 * The fragment stage stays fixed function. Positions differ from the CPU path by float rounding.
 *
 * <p>Not exact: the records draw after the rest of the entity pass instead of inside each player's layer. They are
 * depth-tested and depth-written, so only blending where a model's semi-transparent texels overlap something drawn later
 * in the pass can differ ({@link RenderFlags#gpuMd5} reverts it).
 *
 * <p>The CPU path ({@link Md5Instance}) draws instead: outside the entity pass (menus, previews, first person), while
 * entity outlines render, with the cape glint, with a hidden joint, more than 8 weights a vertex or a pose missing a
 * joint, the setting or flag off, or when the program doesn't compile or link here.
 */
public final class Md5Gpu {
  private Md5Gpu() {}

  /** Most joints a pose may have (the catalog's meshes have at most 50). */
  static final int JOINTS = 64;
  /** Floats per vertex in the static buffer: 8 weights (x y z bias), 8 joint indices, the joint-space normal, uv. */
  static final int FLOATS = 8 * 4 + 8 + 3 + 2;

  static final String SHADER = """
      #version 120
      attribute vec4 w0;
      attribute vec4 w1;
      attribute vec4 w2;
      attribute vec4 w3;
      attribute vec4 w4;
      attribute vec4 w5;
      attribute vec4 w6;
      attribute vec4 w7;
      attribute vec4 ja;
      attribute vec4 jb;
      attribute vec3 awk;
      attribute vec2 uv;
      // Per joint three rows (r0 r1 r2 x) (r3 r4 r5 y) (r6 r7 r8 z): Quat.factors and the joint's position.
      uniform vec4 bones[JOINTS * 3];
      uniform vec4 color;
      uniform vec2 light;
      // x: lighting, y: light 0, z: light 1, w: colour material (ambient and diffuse)
      uniform vec4 lit;
      // x: GL_RESCALE_NORMAL's factor for this modelview (1 when off), y: GL_NORMALIZE
      uniform vec2 normals;

      vec3 p;
      vec3 n;

      // aht_0.b: (pos + R w) * bias summed in weight order; the normal R awk * bias.
      void weight(float j, vec4 w) {
        if (j < 0.0) return;
        int b = int(j + 0.5) * 3;
        vec4 r0 = bones[b], r1 = bones[b + 1], r2 = bones[b + 2];
        p += vec3(r0.w + dot(r0.xyz, w.xyz), r1.w + dot(r1.xyz, w.xyz), r2.w + dot(r2.xyz, w.xyz)) * w.w;
        n += vec3(dot(r0.xyz, awk), dot(r1.xyz, awk), dot(r2.xyz, awk)) * w.w;
      }

      // One light's ambient and diffuse terms (Minecraft's lights have no specular, attenuation or spot).
      vec3 shade(vec4 q, vec4 la, vec4 ld, vec3 en, vec3 eye, vec4 ambient, vec4 diffuse) {
        vec3 l = normalize(q.xyz - eye * q.w);
        return (la * ambient + ld * diffuse * max(dot(en, l), 0.0)).rgb;
      }

      void main() {
        p = vec3(0.0);
        n = vec3(0.0);
        weight(ja.x, w0); weight(ja.y, w1); weight(ja.z, w2); weight(ja.w, w3);
        weight(jb.x, w4); weight(jb.y, w5); weight(jb.z, w6); weight(jb.w, w7);
        vec4 eye = gl_ModelViewMatrix * vec4(p, 1.0);
        gl_Position = gl_ProjectionMatrix * eye;
        vec4 c = color;
        if (lit.x != 0.0) {
          vec3 en = gl_NormalMatrix * n * normals.x;
          if (normals.y != 0.0) { float l = length(en); if (l > 0.0) en = en / l; }
          vec4 ambient = gl_FrontMaterial.ambient;
          vec4 diffuse = gl_FrontMaterial.diffuse;
          if (lit.w != 0.0) { ambient = color; diffuse = color; }
          vec3 s = gl_FrontMaterial.emission.rgb + (gl_LightModel.ambient * ambient).rgb;
          if (lit.y != 0.0) s += shade(gl_LightSource[0].position, gl_LightSource[0].ambient, gl_LightSource[0].diffuse, en, eye.xyz, ambient, diffuse);
          if (lit.z != 0.0) s += shade(gl_LightSource[1].position, gl_LightSource[1].ambient, gl_LightSource[1].diffuse, en, eye.xyz, ambient, diffuse);
          c = vec4(s, diffuse.a);
        }
        c = clamp(c, 0.0, 1.0);
        gl_FrontColor = c;
        gl_BackColor = c;
        gl_TexCoord[0] = gl_TextureMatrix[0] * vec4(uv, 0.0, 1.0);
        gl_TexCoord[1] = gl_TextureMatrix[1] * vec4(light, 0.0, 1.0);
        gl_FogFragCoord = abs(eye.z);
      }
      """.replace("JOINTS * 3", Integer.toString(JOINTS * 3));
  static final String[] ATTRIBUTES = {"w0", "w1", "w2", "w3", "w4", "w5", "w6", "w7", "ja", "jb", "awk", "uv"};

  /** -1: not tried yet; 0: unavailable for the session. */
  private static int program = -1;
  private static int bonesAt, colorAt, lightAt, litAt, normalsAt;

  /** One recorded draw. Its pose is {@code bones[at .. at + joints * 12)} of {@link #pool}. */
  private static final class Record {
    SubMesh sub;
    float[] awk;
    int at, joints, texture, shade, light;
    boolean cull;
    final float[] modelview = new float[16];
    float r, g, b, a;
    float lighting, light0, light1, colorMaterial, rescale, normalize;
    /** The fragment state the draw had: blending, the alpha test and depth (read back from GL at the draw). */
    boolean blend, alpha, depth, depthMask;
    int srcRgb, dstRgb, srcAlpha, dstAlpha, alphaFunc, depthFunc;
    float alphaRef;
  }

  private static boolean open;
  /** Stage 21: the record whose mirrored modelview {@link Modelview#check}s against GL this pass (a different one each frame). */
  private static int checkAt, lastCount, passes;
  private static Record[] records = new Record[0];
  private static int count;
  private static float[] pool = new float[JOINTS * 12 * 8];
  private static int used;
  private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
  private static final FloatBuffer BONES = BufferUtils.createFloatBuffer(JOINTS * 12);
  private static final FloatBuffer COLOR = BufferUtils.createFloatBuffer(16);

  /** The entity pass starts; {@code batch} false (entity outlines render in it) leaves every draw on the CPU path. */
  public static void open(boolean batch) {
    checkAt = passes++ % Math.max(1, lastCount);
    count = 0;
    used = 0;
    open = batch && RenderFlags.gpuMd5 && RenderFlags.gpu() && program != 0;
  }

  /**
   * Whether an MD5 draw now may be recorded (the window is open and the program built). Render thread. Stage 19 drew on
   * the CPU when another program was bound, so it went through that program; stage 20's {@link GlGuard} unbinds any
   * other program for every cosmetic path, so both paths draw without it and the GPU one is kept.
   */
  static boolean recording() {
    if (!open) return false;
    if (program < 0 && (program = link()) == 0) return open = false;
    return true;
  }

  /** Whether {@code sub} can be skinned by the shader under a pose of {@code joints} joints, none hidden. */
  static boolean fits(SubMesh sub, int joints, boolean[] hidden) {
    if (sub.maxWeights > 8 || sub.maxJoint >= joints || joints > JOINTS) return false;
    for (int i = 0; i < joints; i++) if (hidden[i]) return false;
    return true;
  }

  /**
   * Records one draw of {@code sub} (see the class comment): the pose copied, the modelview from {@link Modelview} (stage
   * 21: followed on the CPU, no glGet; one record a pass is checked against GL), the rest of the state taken from
   * {@link GlMirror} (GlStateManager's cache; stage 20: no per-draw glGet storm), and {@code tint} (or, when empty, the
   * current colour: chroma draws only, GlMirror's, read back only after a draw with per-vertex colours) is its colour.
   */
  static void record(SubMesh sub, float[] awk, float[] rot, float[] pos, int joints, java.util.OptionalInt tint, int light) {
    if (count == records.length) {
      records = java.util.Arrays.copyOf(records, Math.max(16, count * 2));
      for (int i = count; i < records.length; i++) records[i] = new Record();
    }
    Record rec = records[count++];
    rec.sub = sub;
    rec.awk = awk;
    rec.joints = joints;
    int need = used + joints * 12;
    if (need > pool.length) pool = java.util.Arrays.copyOf(pool, Math.max(need, pool.length * 2));
    rec.at = used;
    for (int j = 0; j < joints; j++) {
      int o = used + j * 12, r = j * 9, q = j * 3;
      pool[o] = rot[r]; pool[o + 1] = rot[r + 1]; pool[o + 2] = rot[r + 2]; pool[o + 3] = pos[q];
      pool[o + 4] = rot[r + 3]; pool[o + 5] = rot[r + 4]; pool[o + 6] = rot[r + 5]; pool[o + 7] = pos[q + 1];
      pool[o + 8] = rot[r + 6]; pool[o + 9] = rot[r + 7]; pool[o + 10] = rot[r + 8]; pool[o + 11] = pos[q + 2];
    }
    used = need;
    if (!Modelview.copy(rec.modelview)) {
      MATRIX.clear();
      GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX); // the mirror isn't following GL (see Modelview)
      MATRIX.get(rec.modelview);
    } else if (count - 1 == checkAt || RenderFlags.checkModelview) Modelview.check(rec.modelview);
    rec.texture = GlMirror.BOUND[0]; // the paths draw on unit 0 (GlGuard)
    rec.cull = GlMirror.cull;
    rec.shade = GlMirror.shadeModel;
    if (tint.isPresent()) {
      int c = tint.getAsInt();
      rec.r = (c >> 16 & 255) / 255f;
      rec.g = (c >> 8 & 255) / 255f;
      rec.b = (c & 255) / 255f;
      rec.a = (c >>> 24) / 255f;
    } else if (GlMirror.colorKnown) { // chroma: the current colour, as GlStateManager's cache holds it (stage 21)
      rec.r = GlMirror.red;
      rec.g = GlMirror.green;
      rec.b = GlMirror.blue;
      rec.a = GlMirror.alpha;
      if (RenderFlags.checkModelview) Modelview.checkColor(rec.r, rec.g, rec.b, rec.a);
    } else {
      COLOR.clear();
      GL11.glGetFloat(GL11.GL_CURRENT_COLOR, COLOR); // after a draw with per-vertex colours: what GL was left with
      rec.r = COLOR.get(0);
      rec.g = COLOR.get(1);
      rec.b = COLOR.get(2);
      rec.a = COLOR.get(3);
    }
    rec.light = light;
    rec.blend = GlMirror.blend;
    rec.srcRgb = GlMirror.blendSrc;
    rec.dstRgb = GlMirror.blendDst;
    rec.srcAlpha = GlMirror.blendSrcAlpha;
    rec.dstAlpha = GlMirror.blendDstAlpha;
    rec.alpha = GlMirror.alphaTest;
    rec.alphaFunc = GlMirror.alphaFunc;
    rec.alphaRef = GlMirror.alphaRef;
    rec.depth = GlMirror.depthTest;
    rec.depthMask = GlMirror.depthMask;
    rec.depthFunc = GlMirror.depthFunc;
    boolean lit = GlMirror.lighting;
    rec.lighting = lit ? 1 : 0;
    rec.light0 = lit && GlMirror.light0 ? 1 : 0;
    rec.light1 = lit && GlMirror.light1 ? 1 : 0;
    rec.colorMaterial = lit && GlMirror.colorMaterial ? 1 : 0;
    rec.rescale = lit && GlMirror.rescaleNormal ? rescale(rec.modelview) : 1;
    rec.normalize = lit && GlMirror.normalize ? 1 : 0;
  }

  /**
   * GL_RESCALE_NORMAL's factor (GL 2.1 section 2.11.3): one over the length of the third row of the inverse of the
   * modelview's upper 3x3 (column-major {@code m}).
   */
  static float rescale(float[] m) {
    // third row of the inverse = third column of the cofactor matrix over the determinant
    double a = m[0], b = m[4], c = m[8], d = m[1], e = m[5], f = m[9], g = m[2], h = m[6], i = m[10];
    double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
    double r0 = (d * h - e * g) / det, r1 = -(a * h - b * g) / det, r2 = (a * e - b * d) / det;
    return (float) (1.0 / Math.sqrt(r0 * r0 + r1 * r1 + r2 * r2));
  }

  private static int link() {
    int id = GpuPrograms.link("MD5 skinning", SHADER, ATTRIBUTES);
    if (id == 0) return 0;
    bonesAt = GL20.glGetUniformLocation(id, "bones");
    colorAt = GL20.glGetUniformLocation(id, "color");
    lightAt = GL20.glGetUniformLocation(id, "light");
    litAt = GL20.glGetUniformLocation(id, "lit");
    normalsAt = GL20.glGetUniformLocation(id, "normals");
    return id;
  }

  /** Harness hook (badlionDiff): draws recorded since {@link #open}. */
  public static int recordedForTest() {
    return count;
  }

  /** The mod switched off: the program goes (the meshes' buffers go with {@link GlBuffers#releaseAll}). */
  public static void release() {
    if (program > 0) GL20.glDeleteProgram(program);
    program = -1;
    open = false;
    count = 0;
  }

  /**
   * The entity pass returned: every record drawn in order under the program, each in the state its draw had (blending,
   * alpha test, depth, texture, cull and shade model as recorded; front faces culled where culling was on, as
   * {@code aht_0} sets it; the lightmap on unit 1); everything set here is put back afterwards, through GlStateManager so
   * its cache stays true. Inside {@link GlGuard}: no other program, vertex array or buffer is bound and generic arrays
   * 0-11 are off while this draws (so the attribute pointers go into the default vertex array, and nothing an instancing
   * mod enabled is read), and they come back after.
   */
  public static void flush() {
    open = false;
    lastCount = count;
    if (count == 0) return;
    GlGuard.enter();
    try {
      draw(count);
    } finally {
      count = 0;
      GlGuard.exit();
    }
  }

  private static void draw(int n) {
    // what this changes, to put back (once per pass; the program and buffers are the guard's: none)
    boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), alpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST), depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
    boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE), mask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
    int srcRgb = GL11.glGetInteger(0x80C9), dstRgb = GL11.glGetInteger(0x80C8); // GL_BLEND_SRC_RGB, GL_BLEND_DST_RGB
    int srcAlpha = GL11.glGetInteger(0x80CB), dstAlpha = GL11.glGetInteger(0x80CA);
    int alphaFunc = GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC), depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
    float alphaRef = GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF);
    int cullMode = GL11.glGetInteger(GL11.GL_CULL_FACE_MODE), shade = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
    int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    boolean lightmap = GlMirror.TEXTURE[1], unit2 = GlMirror.TEXTURE[2];
    GlStateManager.cullFace(GL11.GL_FRONT);
    // The lightmap on unit 1 (its texture and matrix stay as vanilla's enableLightMap left them), and unit 2 on as aht_0
    // turns it on around its draws (nothing is bound there: it changes nothing drawn).
    if (!lightmap || !unit2) {
      GlStateManager.activeTexture(GLX.GL_TEXTURE1);
      GlStateManager.enableTexture();
      GlStateManager.activeTexture(GLX.GL_TEXTURE2);
      GlStateManager.enableTexture();
      GlStateManager.activeTexture(GLX.GL_TEXTURE0);
    }
    GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    GlStateManager.pushMatrix();
    GL20.glUseProgram(program);
    for (int a = 0; a < ATTRIBUTES.length; a++) GL20.glEnableVertexAttribArray(a);
    SubMesh bound = null;
    try {
      for (int i = 0; i < n; i++) {
        Record rec = records[i];
        if (rec.sub != bound) {
          bind(rec.sub, rec.awk);
          bound = rec.sub;
        }
        draw(rec);
      }
    } finally {
      for (int a = 0; a < ATTRIBUTES.length; a++) GL20.glDisableVertexAttribArray(a);
      GL20.glUseProgram(0); // the guard's (it puts back an inherited program)
      GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
      GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
      GlStateManager.popMatrix();
      if (!lightmap || !unit2) {
        GlStateManager.activeTexture(GLX.GL_TEXTURE1);
        if (!lightmap) GlStateManager.disableTexture();
        GlStateManager.activeTexture(GLX.GL_TEXTURE2);
        if (!unit2) GlStateManager.disableTexture();
        GlStateManager.activeTexture(GLX.GL_TEXTURE0);
      }
      GlStateManager.bindTexture(texture);
      GlStateManager.shadeModel(shade);
      GlStateManager.cullFace(cullMode);
      if (cull) GlStateManager.enableCull(); else GlStateManager.disableCull();
      GlStateManager.depthFunc(depthFunc);
      GlStateManager.depthMask(mask);
      if (depth) GlStateManager.enableDepthTest(); else GlStateManager.disableDepthTest();
      GlStateManager.alphaFunc(alphaFunc, alphaRef);
      if (alpha) GlStateManager.enableAlphaTest(); else GlStateManager.disableAlphaTest();
      GlStateManager.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
      if (blend) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
      for (int i = 0; i < n; i++) records[i].sub = null; // nothing kept alive past the frame
    }
  }

  private static void draw(Record rec) {
    // the draw's own fragment state (GlStateManager skips what is already set: consecutive records share it)
    if (rec.blend) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
    GlStateManager.blendFuncSeparate(rec.srcRgb, rec.dstRgb, rec.srcAlpha, rec.dstAlpha);
    if (rec.alpha) GlStateManager.enableAlphaTest(); else GlStateManager.disableAlphaTest();
    GlStateManager.alphaFunc(rec.alphaFunc, rec.alphaRef);
    if (rec.depth) GlStateManager.enableDepthTest(); else GlStateManager.disableDepthTest();
    GlStateManager.depthMask(rec.depthMask);
    GlStateManager.depthFunc(rec.depthFunc);
    GlStateManager.bindTexture(rec.texture);
    if (rec.cull) GlStateManager.enableCull(); else GlStateManager.disableCull();
    GlStateManager.shadeModel(rec.shade);
    MATRIX.clear();
    MATRIX.put(rec.modelview).flip();
    GL11.glLoadMatrix(MATRIX);
    BONES.clear();
    BONES.put(pool, rec.at, rec.joints * 12).flip();
    GL20.glUniform4(bonesAt, BONES);
    GL20.glUniform4f(colorAt, rec.r, rec.g, rec.b, rec.a);
    GlStateManager.color4f(rec.r, rec.g, rec.b, rec.a); // the current colour the CPU draw had (fixed function ignores it here)
    GL20.glUniform2f(lightAt, rec.light & 0xFFFF, rec.light >>> 16);
    GL20.glUniform4f(litAt, rec.lighting, rec.light0, rec.light1, rec.colorMaterial);
    GL20.glUniform2f(normalsAt, rec.rescale, rec.normalize);
    GL11.glDrawElements(GL11.GL_TRIANGLES, rec.sub.tris.length, GL11.GL_UNSIGNED_INT, 0L);
  }

  /** {@code sub}'s static weights buffer (made on first use) and its element buffer, with the attribute pointers. */
  private static void bind(SubMesh sub, float[] awk) {
    if (GlBuffers.ensure(sub.gpuVertices)) {
      GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, sub.gpuVertices.id);
      GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices(sub, awk), GL15.GL_STATIC_DRAW);
    } else GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, sub.gpuVertices.id);
    int stride = FLOATS * 4;
    for (int k = 0; k < 8; k++) GL20.glVertexAttribPointer(k, 4, GL11.GL_FLOAT, false, stride, k * 16L);
    GL20.glVertexAttribPointer(8, 4, GL11.GL_FLOAT, false, stride, 128L);
    GL20.glVertexAttribPointer(9, 4, GL11.GL_FLOAT, false, stride, 144L);
    GL20.glVertexAttribPointer(10, 3, GL11.GL_FLOAT, false, stride, 160L);
    GL20.glVertexAttribPointer(11, 2, GL11.GL_FLOAT, false, stride, 172L);
    boolean fresh = GlBuffers.ensure(sub.elements);
    GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, sub.elements.id);
    if (fresh) {
      IntBuffer indices = ByteBuffer.allocateDirect(sub.tris.length * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
      indices.put(sub.tris).flip();
      GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, indices, GL15.GL_STATIC_DRAW);
    }
  }

  /**
   * The static vertex data ({@link #FLOATS} per vertex): weight k as (x, y, z, bias), unused weights (0, 0, 0, 0)
   * with joint -1, the joint indices, the joint-space normal {@code awk} and the texcoord.
   */
  static FloatBuffer vertices(SubMesh sub, float[] awk) {
    int nv = sub.vertexCount();
    FloatBuffer out = ByteBuffer.allocateDirect(nv * FLOATS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    float[] v = new float[FLOATS];
    for (int i = 0; i < nv; i++) {
      java.util.Arrays.fill(v, 0.0f);
      for (int k = 0; k < 8; k++) v[32 + k] = -1.0f;
      for (int k = 0; k < sub.weightCount[i]; k++) {
        int w = sub.weightStart[i] + k;
        v[k * 4] = sub.weightXyz[w * 3];
        v[k * 4 + 1] = sub.weightXyz[w * 3 + 1];
        v[k * 4 + 2] = sub.weightXyz[w * 3 + 2];
        v[k * 4 + 3] = sub.weightBias[w];
        v[32 + k] = sub.weightJoint[w];
      }
      v[40] = awk[i * 3];
      v[41] = awk[i * 3 + 1];
      v[42] = awk[i * 3 + 2];
      v[43] = sub.u[i];
      v[44] = sub.v[i];
      out.put(v);
    }
    return out.flip();
  }

  /** Test mirror: the shader's skinning of vertex {@code i} under {@code bones} (12 floats a joint), as x y z nx ny nz. */
  static float[] skin(SubMesh sub, float[] awk, float[] bones, int i) {
    float px = 0, py = 0, pz = 0, nx = 0, ny = 0, nz = 0;
    float ax = awk[i * 3], ay = awk[i * 3 + 1], az = awk[i * 3 + 2];
    for (int k = 0; k < sub.weightCount[i]; k++) {
      int w = sub.weightStart[i] + k, b = sub.weightJoint[w] * 12;
      float x = sub.weightXyz[w * 3], y = sub.weightXyz[w * 3 + 1], z = sub.weightXyz[w * 3 + 2], f = sub.weightBias[w];
      px += (bones[b + 3] + (bones[b] * x + bones[b + 1] * y + bones[b + 2] * z)) * f;
      py += (bones[b + 7] + (bones[b + 4] * x + bones[b + 5] * y + bones[b + 6] * z)) * f;
      pz += (bones[b + 11] + (bones[b + 8] * x + bones[b + 9] * y + bones[b + 10] * z)) * f;
      nx += (bones[b] * ax + bones[b + 1] * ay + bones[b + 2] * az) * f;
      ny += (bones[b + 4] * ax + bones[b + 5] * ay + bones[b + 6] * az) * f;
      nz += (bones[b + 8] * ax + bones[b + 9] * ay + bones[b + 10] * az) * f;
    }
    return new float[] {px, py, pz, nx, ny, nz};
  }
}
