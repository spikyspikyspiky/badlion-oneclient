package blcosmetics.render.md5;

import blcosmetics.render.Glsl;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Stage 19: {@link Md5Gpu}'s vertex shader skins what {@link Md5Instance}'s CPU skinning does (which {@code Md5Test} ties
 * to stage 16's), and lights as GL 2.1's fixed function does under Minecraft's item lighting.
 * <ul>
 *   <li>Random meshes (1 to 8 weights a vertex, two sub-meshes, non-unit quaternions) and poses: every vertex through
 *       the shader's GLSL source (run by {@link Glsl}, attributes read from {@link Md5Gpu#vertices}' static buffer, bones
 *       as {@link Md5Gpu#record} packs them, identity matrices) against the CPU skin: positions and normals within
 *       float rounding.</li>
 *   <li>Lit vertices under a scaled, rotated modelview with GL_RESCALE_NORMAL (and once GL_NORMALIZE): the shader's
 *       colour against GL 2.1's lighting equations written out here (two directional lights, colour material, light
 *       model ambient), Minecraft's {@code RenderHelper} light setup.</li>
 * </ul>
 */
public final class Md5GpuTest {
  public static void main(String[] args) throws Exception {
    Glsl shader = new Glsl(Md5Gpu.SHADER);
    Random r = new Random(19);
    int vertices = 0, lit = 0;
    float worstPos = 0, worstNormal = 0, worstColor = 0;
    for (int round = 0; round < 40; round++) {
      int joints = 2 + r.nextInt(10);
      Md5Mesh mesh = Md5Mesh.parse(meshText(r, joints).getBytes(StandardCharsets.UTF_8));
      Md5Instance inst = new Md5Instance(mesh);
      for (int pose = 0; pose < 3; pose++) {
        Md5Mesh.Joint[] poses = new Md5Mesh.Joint[joints];
        for (int j = 0; j < joints; j++) {
          Md5Math.Quat q = r.nextInt(5) == 0 ? new Md5Math.Quat(r.nextFloat() * 3, r.nextFloat(), r.nextFloat(), 0)
              : new Md5Math.Quat(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat()).normalize();
          poses[j] = new Md5Mesh.Joint(j - 1, new Md5Math.Vec3(r.nextFloat() * 4 - 2, r.nextFloat() * 4 - 2, r.nextFloat() * 4 - 2), q);
        }
        inst.skinForTest(poses);
        float[] bones = inst.gpuBonesForTest();
        float[] uniformBones = new float[Md5Gpu.JOINTS * 12];
        System.arraycopy(bones, 0, uniformBones, 0, bones.length);
        float[] mv = modelview(r);
        boolean normalize = round == 7;
        for (int s = 0; s < mesh.subMeshes.length; s++) {
          Md5Mesh.SubMesh sub = inst.subForTest(s);
          if (!Md5Gpu.fits(sub, joints, new boolean[joints])) throw new AssertionError("mesh doesn't fit the shader");
          FloatBuffer data = Md5Gpu.vertices(sub, inst.awkForTest(s));
          for (int v = 0; v < sub.vertexCount(); v++, vertices++) {
            float[] cpu = inst.vertex(s, v);
            // unlit, identity matrices: the skinned position itself
            Map<String, float[]> out = run(shader, data, v, uniformBones, identity(), false, normalize);
            float[] pos = out.get("gl_Position");
            for (int k = 0; k < 3; k++) worstPos = Math.max(worstPos, check(pos[k], cpu[k], 1e-5f, "position", round, v));
            float[] mirror = Md5Gpu.skin(sub, inst.awkForTest(s), bones, v);
            for (int k = 0; k < 6; k++) worstNormal = Math.max(worstNormal, check(mirror[k], cpu[k], 1e-5f, k < 3 ? "mirror position" : "mirror normal", round, v));
            if (Float.isNaN(cpu[3])) continue; // in no triangle (see check)
            // lit, under a scaled and rotated modelview
            out = run(shader, data, v, uniformBones, mv, true, normalize);
            float[] want = fixedFunction(mv, cpu[3], cpu[4], cpu[5], normalize);
            float[] got = out.get("gl_FrontColor");
            for (int k = 0; k < 4; k++) worstColor = Math.max(worstColor, check(got[k], want[k], 1e-5f, "lit colour", round, v));
            lit++;
          }
        }
      }
    }
    System.out.println("Md5GpuTest ok: " + vertices + " vertices through the GLSL (positions within " + worstPos + ", mirror within "
        + worstNormal + " of the CPU skin), " + lit + " lit (colour within " + worstColor + " of GL 2.1's equations)");
  }

  private static final float[] TINT = {0.9f, 0.7f, 0.5f, 0.8f};
  /** Minecraft's RenderHelper: two directional lights, diffuse 0.6, ambient 0, light model ambient 0.4. */
  private static final float[] L0 = norm(0.2f, 1.0f, -0.7f), L1 = norm(-0.2f, 1.0f, 0.7f);

  private static Map<String, float[]> run(Glsl shader, FloatBuffer data, int v, float[] bones, float[] mv, boolean lit, boolean normalize) {
    Map<String, float[]> m = new HashMap<>();
    int o = v * Md5Gpu.FLOATS;
    for (int k = 0; k < 8; k++) m.put("w" + k, new float[] {data.get(o + k * 4), data.get(o + k * 4 + 1), data.get(o + k * 4 + 2), data.get(o + k * 4 + 3)});
    m.put("ja", new float[] {data.get(o + 32), data.get(o + 33), data.get(o + 34), data.get(o + 35)});
    m.put("jb", new float[] {data.get(o + 36), data.get(o + 37), data.get(o + 38), data.get(o + 39)});
    m.put("awk", new float[] {data.get(o + 40), data.get(o + 41), data.get(o + 42)});
    m.put("uv", new float[] {data.get(o + 43), data.get(o + 44)});
    m.put("bones", bones);
    m.put("color", TINT.clone());
    m.put("light", new float[] {240, 96});
    m.put("lit", new float[] {lit ? 1 : 0, 1, 1, 1});
    m.put("normals", new float[] {Md5Gpu.rescale(mv), normalize ? 1 : 0});
    m.put("p", new float[3]);
    m.put("n", new float[3]);
    m.put("gl_ModelViewMatrix", mv);
    m.put("gl_ProjectionMatrix", identity());
    m.put("gl_NormalMatrix", normalMatrix(mv));
    m.put("gl_TextureMatrix_0", identity());
    m.put("gl_TextureMatrix_1", identity());
    m.put("gl_LightSource_0_position", new float[] {L0[0], L0[1], L0[2], 0});
    m.put("gl_LightSource_1_position", new float[] {L1[0], L1[1], L1[2], 0});
    m.put("gl_LightSource_0_ambient", new float[] {0, 0, 0, 1});
    m.put("gl_LightSource_1_ambient", new float[] {0, 0, 0, 1});
    m.put("gl_LightSource_0_diffuse", new float[] {0.6f, 0.6f, 0.6f, 1});
    m.put("gl_LightSource_1_diffuse", new float[] {0.6f, 0.6f, 0.6f, 1});
    m.put("gl_LightModel_ambient", new float[] {0.4f, 0.4f, 0.4f, 1});
    m.put("gl_FrontMaterial_ambient", new float[] {0.2f, 0.2f, 0.2f, 1});
    m.put("gl_FrontMaterial_diffuse", new float[] {0.8f, 0.8f, 0.8f, 1});
    m.put("gl_FrontMaterial_emission", new float[] {0, 0, 0, 1});
    for (String out : new String[] {"gl_Position", "gl_FrontColor", "gl_BackColor", "gl_TexCoord_0", "gl_TexCoord_1"}) m.put(out, new float[4]);
    m.put("gl_FogFragCoord", new float[1]);
    shader.run(m, null);
    return m;
  }

  /**
   * GL 2.1's lit colour (section 2.14.1) for the object-space normal under {@code mv} (column-major), written out
   * independently of the shader: the normal by the inverse transpose, rescaled ({@code GL_RESCALE_NORMAL}: one over the
   * length of the inverse's third row), optionally normalized; colour material ambient and diffuse = the tint.
   */
  private static float[] fixedFunction(float[] mv, float nx, float ny, float nz, boolean normalize) {
    double[][] a = new double[3][3];
    for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) a[row][col] = mv[col * 4 + row];
    double[][] inv = inverse(a);
    double ex = inv[0][0] * nx + inv[1][0] * ny + inv[2][0] * nz; // n' = n M^-1 (row vector)
    double ey = inv[0][1] * nx + inv[1][1] * ny + inv[2][1] * nz;
    double ez = inv[0][2] * nx + inv[1][2] * ny + inv[2][2] * nz;
    double f = 1 / Math.sqrt(inv[2][0] * inv[2][0] + inv[2][1] * inv[2][1] + inv[2][2] * inv[2][2]);
    ex *= f; ey *= f; ez *= f;
    if (normalize) {
      double l = Math.sqrt(ex * ex + ey * ey + ez * ez);
      ex /= l; ey /= l; ez /= l;
    }
    double d = Math.max(0, ex * L0[0] + ey * L0[1] + ez * L0[2]) + Math.max(0, ex * L1[0] + ey * L1[1] + ez * L1[2]);
    float[] c = new float[4];
    for (int k = 0; k < 3; k++) c[k] = (float) Math.min(1, Math.max(0, 0.4 * TINT[k] + 0.6 * TINT[k] * d));
    c[3] = TINT[3];
    return c;
  }

  private static float check(float got, float want, float tol, String what, int round, int v) {
    if (Float.isNaN(got) && Float.isNaN(want)) return 0; // a vertex in no triangle: its normal is 0/0 either way, never drawn
    float d = Math.abs(got - want), allowed = tol * Math.max(1, Math.abs(want));
    if (!(d <= allowed)) throw new AssertionError("Md5GpuTest round " + round + " vertex " + v + " " + what + ": " + got + " vs " + want);
    return d;
  }

  /** A random rotation, scaled by 0.05 to 0.3 (MD5 cosmetics draw scaled down), translated. */
  private static float[] modelview(Random r) {
    Md5Math.Quat q = new Md5Math.Quat(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat()).normalize();
    float x = q.x, y = q.y, z = q.z, w = q.w, s = 0.05f + r.nextFloat() * 0.25f;
    float[] m = identity();
    m[0] = (1 - 2 * (y * y + z * z)) * s; m[4] = 2 * (x * y - z * w) * s; m[8] = 2 * (x * z + y * w) * s;
    m[1] = 2 * (x * y + z * w) * s; m[5] = (1 - 2 * (x * x + z * z)) * s; m[9] = 2 * (y * z - x * w) * s;
    m[2] = 2 * (x * z - y * w) * s; m[6] = 2 * (y * z + x * w) * s; m[10] = (1 - 2 * (x * x + y * y)) * s;
    m[12] = r.nextFloat() * 4 - 2; m[13] = r.nextFloat() * 4 - 2; m[14] = -3 - r.nextFloat() * 4;
    return m;
  }

  /** gl_NormalMatrix: the inverse transpose of the modelview's upper 3x3, column-major. */
  private static float[] normalMatrix(float[] mv) {
    double[][] a = new double[3][3];
    for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) a[row][col] = mv[col * 4 + row];
    double[][] inv = inverse(a);
    float[] n = new float[9];
    for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) n[col * 3 + row] = (float) inv[col][row];
    return n;
  }

  private static double[][] inverse(double[][] a) {
    double det = a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1]) - a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0])
        + a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0]);
    double[][] r = new double[3][3];
    for (int i = 0; i < 3; i++)
      for (int j = 0; j < 3; j++) {
        int i1 = (j + 1) % 3, i2 = (j + 2) % 3, j1 = (i + 1) % 3, j2 = (i + 2) % 3;
        r[i][j] = (a[i1][j1] * a[i2][j2] - a[i1][j2] * a[i2][j1]) / det;
      }
    return r;
  }

  private static float[] identity() {
    return new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
  }

  private static float[] norm(float x, float y, float z) {
    float l = (float) Math.sqrt(x * x + y * y + z * z);
    return new float[] {x / l, y / l, z / l};
  }

  /** A random two-mesh MD5 text: 1 to 8 weights a vertex, any joint, as {@code Md5Test} builds them. */
  private static String meshText(Random r, int joints) {
    StringBuilder text = new StringBuilder("MD5Version 10\nnumJoints " + joints + "\nnumMeshes 2\njoints {\n");
    for (int j = 0; j < joints; j++)
      text.append("\t\"j").append(j).append("\" ").append(j - 1).append(" ( ").append(r.nextFloat() * 4 - 2).append(' ')
          .append(r.nextFloat() * 4 - 2).append(' ').append(r.nextFloat() * 4 - 2).append(" ) ( ").append(r.nextFloat() - 0.5f).append(' ')
          .append(r.nextFloat() - 0.5f).append(' ').append(r.nextFloat() - 0.5f).append(" )\n");
    text.append("}\n");
    for (int m = 0; m < 2; m++) {
      int verts = 5 + r.nextInt(30);
      StringBuilder vs = new StringBuilder(), ws = new StringBuilder(), ts = new StringBuilder();
      int w = 0;
      for (int v = 0; v < verts; v++) {
        int n = 1 + r.nextInt(8);
        vs.append("\tvert ").append(v).append(" ( ").append(r.nextFloat()).append(' ').append(r.nextFloat()).append(" ) ").append(w).append(' ').append(n).append('\n');
        for (int k = 0; k < n; k++, w++)
          ws.append("\tweight ").append(w).append(' ').append(r.nextInt(joints)).append(' ').append(r.nextFloat()).append(" ( ")
              .append(r.nextFloat() * 2 - 1).append(' ').append(r.nextFloat() * 2 - 1).append(' ').append(r.nextFloat() * 2 - 1).append(" )\n");
      }
      int tris = 1 + r.nextInt(verts);
      for (int t = 0; t < tris; t++)
        ts.append("\ttri ").append(t).append(' ').append(r.nextInt(verts)).append(' ').append(r.nextInt(verts)).append(' ').append(r.nextInt(verts)).append('\n');
      text.append("mesh {\n\tshader \"x\"\n\tnumverts ").append(verts).append('\n').append(vs).append("\tnumtris ").append(tris)
          .append('\n').append(ts).append("\tnumweights ").append(w).append('\n').append(ws).append("}\n");
    }
    return text.toString();
  }
}
