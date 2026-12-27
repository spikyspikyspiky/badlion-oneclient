package blcosmetics.render;

import blcosmetics.ModColor;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;

/**
 * A Badlion OBJ mesh: {@code aDF.e} parses (research/src/net/badlion/a/aDF.java:83-126) and {@code aEE} flattens
 * (aEE.java:24-48) it into 8 floats per vertex ({@code x y z u v nx ny nz}), drawn as GL_TRIANGLES. Only {@code v},
 * {@code vt} ({@code flipUVs} turns v into 1 - v), {@code vn} and {@code f} are read; faces are triangles
 * {@code v/vt/vn} with 1-based indices, and only their first three corners count.
 */
public final class ObjMesh {
  final float[] vertices;
  /** {@code aDD.java:304-317}: Badlion draws from a VBO. OneClient's macOS path has no VBOs here, so one display
   * list per mesh replaces the per-vertex immediate-mode calls (M4): built once on the render thread, then called. */
  private int displayList = -1;

  ObjMesh(float[] vertices) {
    this.vertices = vertices;
  }

  public int vertexCount() {
    return vertices.length / 8;
  }

  public static ObjMesh parse(byte[] obj, boolean flipUVs) throws IOException {
    List<float[]> v = new ArrayList<>(), vt = new ArrayList<>(), vn = new ArrayList<>();
    List<int[]> faces = new ArrayList<>();
    try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(obj), StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        if (line.isEmpty() || line.charAt(0) == '#') continue;
        String[] s = line.split(" ");
        switch (s[0]) {
          case "v" -> v.add(new float[] {Float.parseFloat(s[1]), Float.parseFloat(s[2]), Float.parseFloat(s[3])});
          case "vn" -> vn.add(new float[] {Float.parseFloat(s[1]), Float.parseFloat(s[2]), Float.parseFloat(s[3])});
          case "vt" -> {
            float y = Float.parseFloat(s[2]);
            vt.add(new float[] {Float.parseFloat(s[1]), flipUVs ? 1.0f - y : y});
          }
          case "f" -> {
            // aDF.a: positions always; with UVs present, UV and normal indices; with only normals, the normal at [2].
            int[] face = new int[9];
            for (int i = 0; i < 3; i++) {
              String[] parts = s[i + 1].split("/");
              face[i] = Integer.parseInt(parts[0]);
              face[3 + i] = !vt.isEmpty() && parts.length > 1 && !parts[1].isEmpty() ? Integer.parseInt(parts[1]) : -1;
              // L17: a v/vt face with no normal index (parts.length < 3) defaults to the up normal, as aDF handles it.
              face[6 + i] = parts.length > 2 && !parts[2].isEmpty() ? Integer.parseInt(parts[2]) : -1;
            }
            faces.add(face);
          }
          default -> {}
        }
      }
    } catch (RuntimeException bad) {
      throw new IOException("Bad OBJ: " + bad, bad);
    }
    float[] out = new float[faces.size() * 3 * 8];
    int p = 0;
    float[] up = {0.0f, 1.0f, 0.0f};
    for (int[] f : faces) {
      for (int i = 0; i < 3; i++) {
        float[] pos = v.get(f[i] - 1);
        float[] uv = f[3 + i] > 0 ? vt.get(f[3 + i] - 1) : ZERO_UV;
        float[] n = f[6 + i] > 0 ? vn.get(f[6 + i] - 1) : up; // L17: default normal when the face has none
        out[p++] = pos[0];
        out[p++] = pos[1];
        out[p++] = pos[2];
        out[p++] = uv[0];
        out[p++] = uv[1];
        out[p++] = n[0];
        out[p++] = n[1];
        out[p++] = n[2];
      }
    }
    return new ObjMesh(out);
  }

  private static final float[] ZERO_UV = {0.0f, 0.0f};

  /**
   * Draws the triangles. Badlion's macOS path ({@code aDD.b}, aDD.java:263-321) uses client arrays with normals and the
   * entity's lightmap coordinate on unit 1; every caller has lighting off, so the normals only matter to lit callers.
   * A normal per vertex is sent so it reaches OneClient's fixed-function lighting (see DESIGN.md).
   *
   * <p>{@code chroma} is Badlion's {@code aDD.cvz} flag paired with the cosmetic's mod colour ({@code aDD.b(aCV, aCO)}
   * takes {@code aCV.getModColor()}, aDD.java:229-231): pass the colour where Badlion sets {@code cvz = true}, else null.
   * Per-vertex chroma ({@link #drawChroma}) then happens exactly when {@code aDD.M} would (aDD.java:325-333): the flag is
   * set and the colour's mode is CHROMA.
   */
  public void draw(ModColor chroma) {
    if (chroma != null && chroma.chroma()) {
      drawChroma(chroma.speed(), chroma.saturation());
      return;
    }
    if (displayList == -1) {
      displayList = GL11.glGenLists(1);
      GL11.glNewList(displayList, GL11.GL_COMPILE);
      try {
        drawImmediate();
      } finally {
        GL11.glEndList();
      }
    }
    GL11.glCallList(displayList);
  }

  /** Deletes the display list, if any (render thread); a later {@link #draw} compiles a new one. */
  void release() {
    if (displayList != -1) GL11.glDeleteLists(displayList, 1);
    displayList = -1;
  }

  private void drawImmediate() {
    GL11.glBegin(GL11.GL_TRIANGLES);
    try {
      float[] v = vertices;
      for (int i = 0; i < v.length; i += 8) {
        GL11.glNormal3f(v[i + 5], v[i + 6], v[i + 7]);
        GL11.glTexCoord2f(v[i + 3], v[i + 4]);
        GL11.glVertex3f(v[i], v[i + 1], v[i + 2]);
      }
    } finally {
      GL11.glEnd(); // A2-L12: never leave GL in Begin state, or the caller's popMatrix is illegal
    }
  }

  /**
   * {@code aDD.M} (aDD.java:325-371): per-vertex chroma. Each vertex's colour is a hue sweep across the mesh in the
   * normalized combined space Badlion uses: {@code combined = modelview * projection} (its multiply order, aDD.java:343)
   * of its own matrix mirror {@code aF}, which holds the camera transform, not the entity's ({@link CameraMatrices};
   * badlionDiff "Cosmetic draws" found the GL modelview used before),
   * each vertex transformed and normalized, {@code hue = frac(x + y + phase)}, {@code phase = (tick % period)/period}
   * with {@code period = (0.99 - speed) * 200}, saturation {@code W.O} of the base colour, value 1. Per frame, so no
   * display list.
   *
   * <p>GL state as {@code aDD.b} (aDD.java:276-277, 314-317): smooth shading while the colour array draws, flat after,
   * so each triangle blends its corners' hues. Badlion's colour array leaves GL's current colour undefined; here the
   * current colour (and normal/texcoord) is saved and restored around the draw instead, so GlStateManager's colour cache
   * stays true and the next draw isn't tinted by the last vertex's hue (A2-M4).
   */
  private void drawChroma(float speed, float saturation) {
    float[] m = mulColumnMajor(CameraMatrices.modelview, CameraMatrices.projection); // modelview * projection, Badlion's order
    float period = (0.99f - speed) * 200.0f;
    float phase = period == 0 ? 0 : ((float) chromaTicks() % period) / period;
    GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
    GlStateManager.shadeModel(GL11.GL_SMOOTH);
    GL11.glBegin(GL11.GL_TRIANGLES);
    try {
      float[] v = vertices;
      for (int i = 0; i < v.length; i += 8) {
        float x = m[0] * v[i] + m[4] * v[i + 1] + m[8] * v[i + 2] + m[12];
        float y = m[1] * v[i] + m[5] * v[i + 1] + m[9] * v[i + 2] + m[13];
        float z = m[2] * v[i] + m[6] * v[i + 1] + m[10] * v[i + 2] + m[14];
        float w = m[3] * v[i] + m[7] * v[i + 1] + m[11] * v[i + 2] + m[15];
        float len = (float) Math.sqrt(x * x + y * y + z * z + w * w);
        if (len != 0) { x /= len; y /= len; }
        float hue = frac(x + y + phase);
        int argb = hsvToRgb(hue, saturation, 1.0f);
        GL11.glColor4f((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, 1.0f);
        GL11.glNormal3f(v[i + 5], v[i + 6], v[i + 7]);
        GL11.glTexCoord2f(v[i + 3], v[i + 4]);
        GL11.glVertex3f(v[i], v[i + 1], v[i + 2]);
      }
    } finally {
      GL11.glEnd(); // A2-L12
      GlStateManager.shadeModel(GL11.GL_FLAT);
      GL11.glPopAttrib();
    }
  }

  /** The chroma clock, {@code hooks/f.KQ()}: client ticks, paused or not ({@link FrameClock#clientTicks()}). */
  static int chromaTicks() {
    return FrameClock.clientTicks();
  }

  private static float frac(float f) {
    return f - (float) Math.floor(f); // XH.N(f, 1.0f)
  }

  /** {@code W.g}: HSV (value model) to packed RGB, matching Badlion's branchless conversion. */
  static int hsvToRgb(float h, float s, float v) {
    float r = clamp(Math.abs(frac(h + 1.0f) * 6.0f - 3.0f) - 1.0f);
    float g = clamp(Math.abs(frac(h + 0.6666667f) * 6.0f - 3.0f) - 1.0f);
    float b = clamp(Math.abs(frac(h + 0.33333334f) * 6.0f - 3.0f) - 1.0f);
    int ri = (int) ((1.0f + (r - 1.0f) * s) * v * 255.0f);
    int gi = (int) ((1.0f + (g - 1.0f) * s) * v * 255.0f);
    int bi = (int) ((1.0f + (b - 1.0f) * s) * v * 255.0f);
    return 0xFF000000 | ri << 16 | gi << 8 | bi;
  }

  private static float clamp(float f) {
    return f < 0 ? 0 : (f > 1 ? 1 : f);
  }

  /** a * b for two column-major 4x4 GL matrices. */
  private static float[] mulColumnMajor(float[] a, float[] b) {
    float[] r = new float[16];
    for (int c = 0; c < 4; c++)
      for (int row = 0; row < 4; row++) {
        float sum = 0;
        for (int k = 0; k < 4; k++) sum += a[k * 4 + row] * b[c * 4 + k];
        r[c * 4 + row] = sum;
      }
    return r;
  }
}
