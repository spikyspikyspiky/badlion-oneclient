package blcosmetics.render.md5;

import blcosmetics.render.md5.Md5Math.Quat;
import blcosmetics.render.md5.Md5Math.Vec3;
import blcosmetics.render.GlBuffers;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * One {@code .md5mesh} file: the bind-pose joints and the sub-meshes ({@code ahs_0}, parsed by {@code ahm_0.lK},
 * research/src/net/badlion/a/ahm_0.java:22-115 and ahs_0.java:227-312). Immutable once parsed; every wearer's
 * {@link Md5Instance} skins its own copy of the vertices.
 */
public final class Md5Mesh {
  final Joint[] joints;
  final SubMesh[] subMeshes;

  private Md5Mesh(Joint[] joints, SubMesh[] subMeshes) {
    this.joints = joints;
    this.subMeshes = subMeshes;
  }

  /** A bind-pose joint ({@code ahs_0.a}) or an animated one ({@code ahp_0}): parent, position, orientation. */
  static final class Joint {
    int parent;
    Vec3 pos;
    Quat quat;

    Joint() {}

    Joint(int parent, Vec3 pos, Quat quat) {
      this.parent = parent;
      this.pos = pos;
      this.quat = quat;
    }

    /** {@code ahp_0.a(ahp_0)}: copy into this joint's own vector and quaternion. */
    Joint copy(Joint o) {
      parent = o.parent;
      if (pos == null) pos = new Vec3();
      if (quat == null) quat = new Quat();
      pos.set(o.pos);
      quat.set(o.quat);
      return this;
    }

    /** {@code ahp_0.a(a, b, f, out)}: lerp the position and slerp the orientation from {@code a} to {@code b}. */
    static Joint blend(Joint a, Joint b, float f, Joint out) {
      out.copy(a);
      a.pos.lerp(b.pos, f, out.pos);
      a.quat.slerp(b.quat, f, out.quat);
      return out;
    }
  }

  /** {@code ahs_0.b}: per vertex its texcoord and weight range; triangles; weights (joint, bias, joint-space position). */
  static final class SubMesh {
    final float[] u, v;
    final int[] weightStart, weightCount;
    final int[] tris;
    final int[] weightJoint;
    final float[] weightBias;
    final Vec3[] weightPos;
    /** {@link #weightPos} flattened, x y z per weight (for skinning). */
    final float[] weightXyz;
    /** The triangles as a GL element buffer, shared by every wearer's copy (created when first drawn). */
    final GlBuffers.Buffer elements = GlBuffers.of(this);
    /** Stage 19: the weights, joint-space normals and texcoords as a static vertex buffer for {@link Md5Gpu}. */
    final GlBuffers.Buffer gpuVertices = GlBuffers.of(this);
    /** The highest joint a weight names, and the most weights a vertex has ({@link Md5Gpu} skins up to 8). */
    final int maxJoint, maxWeights;

    SubMesh(float[] u, float[] v, int[] weightStart, int[] weightCount, int[] tris, int[] weightJoint, float[] weightBias,
        Vec3[] weightPos) {
      this.u = u;
      this.v = v;
      this.weightStart = weightStart;
      this.weightCount = weightCount;
      this.tris = tris;
      this.weightJoint = weightJoint;
      this.weightBias = weightBias;
      this.weightPos = weightPos;
      int mj = -1, mw = 0;
      for (int j : weightJoint) mj = Math.max(mj, j);
      for (int c : weightCount) mw = Math.max(mw, c);
      maxJoint = mj;
      maxWeights = mw;
      weightXyz = new float[weightPos.length * 3];
      for (int i = 0; i < weightPos.length; i++) {
        weightXyz[i * 3] = weightPos[i].x;
        weightXyz[i * 3 + 1] = weightPos[i].y;
        weightXyz[i * 3 + 2] = weightPos[i].z;
      }
    }

    int vertexCount() {
      return u.length;
    }
  }

  /**
   * {@code ahm_0.lK}. Lines are trimmed before splitting, so each token index here is one less than Badlion's (which
   * splits the raw tab-indented line and so gets a leading empty token). Like Badlion, parsing ends at the
   * {@code numMeshes}-th mesh, and a file with fewer meshes is an error.
   */
  public static Md5Mesh parse(byte[] bytes) throws IOException {
    List<Joint> joints = new ArrayList<>();
    List<SubMesh> meshes = new ArrayList<>();
    int numMeshes = 0;
    try (BufferedReader r = reader(bytes)) {
      String line;
      while ((line = r.readLine()) != null) {
        line = line.trim();
        if (line.isEmpty() || line.startsWith("commandline") || line.startsWith("}")) continue;
        if (line.startsWith("numMeshes")) numMeshes = Integer.parseInt(line.split("\\s+")[1]);
        else if (line.startsWith("joints {")) {
          // "name" parent ( px py pz ) ( qx qy qz )   (ahs_0.a)
          while (!(line = r.readLine().trim()).startsWith("}")) {
            if (line.isEmpty()) continue;
            String[] t = line.split("\\s+");
            joints.add(new Joint(Integer.parseInt(t[1]), new Vec3(f(t, 3), f(t, 4), f(t, 5)), unitQuat(f(t, 8), f(t, 9), f(t, 10))));
          }
        } else if (line.startsWith("mesh {")) {
          meshes.add(parseSubMesh(r));
          if (meshes.size() == numMeshes) break;
        }
      }
    }
    if (meshes.isEmpty() || meshes.size() != numMeshes) throw new IOException("MD5 mesh has " + meshes.size() + " of " + numMeshes + " meshes");
    return new Md5Mesh(joints.toArray(new Joint[0]), meshes.toArray(new SubMesh[0]));
  }

  private static SubMesh parseSubMesh(BufferedReader r) throws IOException {
    List<String[]> verts = new ArrayList<>(), tris = new ArrayList<>(), weights = new ArrayList<>();
    String line;
    while (!(line = r.readLine().trim()).startsWith("}")) {
      if (line.isEmpty()) continue;
      String[] t = line.split("\\s+");
      switch (t[0]) {
        case "vert" -> verts.add(t);
        case "tri" -> tris.add(t);
        case "weight" -> weights.add(t);
        default -> {}
      }
    }
    // vert <i> ( u v ) weightStart weightCount   (ahs_0.d)
    int n = verts.size();
    float[] u = new float[n], v = new float[n];
    int[] ws = new int[n], wc = new int[n];
    for (int i = 0; i < n; i++) {
      String[] t = verts.get(i);
      u[i] = f(t, 3);
      v[i] = f(t, 4);
      ws[i] = Integer.parseInt(t[6]);
      wc[i] = Integer.parseInt(t[7]);
    }
    // tri <i> a b c   (ahs_0.c)
    int[] flat = new int[tris.size() * 3];
    for (int i = 0; i < tris.size(); i++) {
      for (int k = 0; k < 3; k++) flat[i * 3 + k] = Integer.parseInt(tris.get(i)[2 + k]);
    }
    // weight <i> joint bias ( x y z )   (ahs_0.e)
    int m = weights.size();
    int[] wj = new int[m];
    float[] wb = new float[m];
    Vec3[] wp = new Vec3[m];
    for (int i = 0; i < m; i++) {
      String[] t = weights.get(i);
      wj[i] = Integer.parseInt(t[2]);
      wb[i] = f(t, 3);
      wp[i] = new Vec3(f(t, 5), f(t, 6), f(t, 7));
    }
    return new SubMesh(u, v, ws, wc, flat, wj, wb, wp);
  }

  /** The MD5 unit quaternion from x,y,z: {@code w = -sqrt(1 - |xyz|^2)}, or 0 when that is negative (ahs_0.java:301-303). */
  static Quat unitQuat(float x, float y, float z) {
    float t = 1.0f - x * x - y * y - z * z;
    return new Quat(x, y, z, t < 0.0f ? 0.0f : (float) (-Math.sqrt(t)));
  }

  static float f(String[] t, int i) {
    return Float.parseFloat(t[i]);
  }

  static BufferedReader reader(byte[] bytes) {
    return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8));
  }
}
