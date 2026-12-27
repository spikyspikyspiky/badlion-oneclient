package blcosmetics.render.md5;

import java.nio.charset.StandardCharsets;

/**
 * MD5 parsing, skinning and frame blending against Badlion's math ({@code ahs_0.a}, {@code aho_0.byf},
 * {@code ahq_0.i}, {@code aht_0.b}, JOML's {@code Quaternionf.transform}), with hand-written fixtures so the numbers are
 * known. No GL, no assets.
 */
public final class Md5Test {
  public static void main(String[] args) throws Exception {
    bindPose();
    animatedLerp();
    rotatedJoints();
    skinningMatchesStage16();
    System.out.println("Md5Test ok");
  }

  private static Md5Mesh mesh(String joints, String weights, int numWeights, int numVerts) throws Exception {
    StringBuilder verts = new StringBuilder();
    for (int i = 0; i < numVerts; i++) verts.append("\tvert ").append(i).append(" ( 0 0 ) ").append(i).append(" 1\n");
    String text = "MD5Version 10\nnumJoints 1\nnumMeshes 1\njoints {\n" + joints + "}\n"
        + "mesh {\n\tshader \"x\"\n\tnumverts " + numVerts + "\n" + verts
        + "\tnumtris 1\n\ttri 0 0 0 0\n\tnumweights " + numWeights + "\n" + weights + "}\n";
    return Md5Mesh.parse(text.getBytes(StandardCharsets.UTF_8));
  }

  /** One joint at (10,0,0), identity rotation; a weight at local (1,2,3), bias 1 -> skinned (11,2,3). */
  private static void bindPose() throws Exception {
    Md5Mesh m = mesh("\t\"root\" -1 ( 10 0 0 ) ( 0 0 0 )\n", "\tweight 0 0 1 ( 1 2 3 )\n", 1, 1);
    float[] v = new Md5Instance(m).vertex(0, 0);
    near(v[0], 11, "bind x");
    near(v[1], 2, "bind y");
    near(v[2], 3, "bind z");
  }

  /**
   * Two frames moving the joint along x from 0 to 10, 6 animated components. Blending frames 0 and 1 at 0.5 puts the
   * joint at x=5, so the vertex (weight local (1,0,0), bias 1) skins to x=6.
   */
  private static void animatedLerp() throws Exception {
    Md5Mesh m = mesh("\t\"root\" -1 ( 0 0 0 ) ( 0 0 0 )\n", "\tweight 0 0 1 ( 1 0 0 )\n", 1, 1);
    String anim = "MD5Version 10\nnumFrames 2\nnumJoints 1\nframeRate 24\nnumAnimatedComponents 6\n"
        + "hierarchy {\n\t\"root\" -1 63 0\n}\n"
        + "bounds {\n\t( 0 0 0 ) ( 0 0 0 )\n\t( 0 0 0 ) ( 0 0 0 )\n}\n"
        + "baseframe {\n\t( 0 0 0 ) ( 0 0 0 )\n}\n"
        + "frame 0 {\n\t0 0 0 0 0 0\n}\n"
        + "frame 1 {\n\t10 0 0 0 0 0\n}\n";
    Md5Anim a = Md5Anim.parse(anim.getBytes(StandardCharsets.UTF_8));
    Md5Instance inst = new Md5Instance(m);
    Md5Playback p = Md5Playback.of(a, new Md5Playback.Spec("x.md5anim"));
    inst.poseForTest(p, 0, 1, 0.0f);
    near(inst.vertex(0, 0)[0], 1, "frame 0 x");
    inst.poseForTest(p, 0, 1, 0.5f);
    near(inst.vertex(0, 0)[0], 6, "frame 0.5 x (joint lerped to 5, + weight 1)");
    inst.poseForTest(p, 0, 1, 1.0f);
    near(inst.vertex(0, 0)[0], 11, "frame 1 x");
  }

  /**
   * A joint turned 90 degrees about z: MD5 stores xyz (0, 0, sin 45) and derives w = -cos 45, which is a -90 degree
   * turn, so local (1,0,0) skins to (0,-1,0). A second mesh whose joint has |xyz| > 1 gets w = 0; JOML's transform
   * divides by |q|^2, so (0,0,2,0) is a plain 180 degree turn: (1,0,0) -> (-1,0,0), not scaled by 4.
   */
  private static void rotatedJoints() throws Exception {
    float s = (float) Math.sqrt(0.5);
    Md5Mesh quarter = mesh("\t\"root\" -1 ( 0 0 0 ) ( 0 0 " + s + " )\n", "\tweight 0 0 1 ( 1 0 0 )\n", 1, 1);
    float[] v = new Md5Instance(quarter).vertex(0, 0);
    near(v[0], 0, "90 x");
    near(v[1], -1, "90 y");
    near(v[2], 0, "90 z");
    Md5Mesh clamped = mesh("\t\"root\" -1 ( 0 0 0 ) ( 0 0 2 )\n", "\tweight 0 0 1 ( 1 0 0 )\n", 1, 1);
    float[] w = new Md5Instance(clamped).vertex(0, 0);
    near(w[0], -1, "|q|>1 x");
    near(w[1], 0, "|q|>1 y");
  }

  /**
   * Stage 17 skins from per-joint rotation factors into flat arrays; the positions and normals must be the same floats as
   * stage 16's per-weight {@code Quat.rotate} on {@code Vec3}s ({@link #stage16}, copied from that code), over random
   * meshes (1-4 weights a vertex, two sub-meshes), poses with non-unit quaternions, and hidden joints; half of them skinned
   * as an unlit draw does (positions only) with the normals filled in afterwards, as the next lit draw does.
   */
  private static void skinningMatchesStage16() throws Exception {
    java.util.Random r = new java.util.Random(17);
    int checked = 0;
    for (int round = 0; round < 60; round++) {
      int joints = 2 + r.nextInt(8);
      StringBuilder text = new StringBuilder("MD5Version 10\nnumJoints " + joints + "\nnumMeshes 2\njoints {\n");
      for (int j = 0; j < joints; j++) {
        float qx = r.nextFloat() - 0.5f, qy = r.nextFloat() - 0.5f, qz = j == 1 ? 1.5f : r.nextFloat() - 0.5f;
        text.append("\t\"j").append(j).append("\" ").append(j - 1).append(" ( ").append(r.nextFloat() * 4 - 2).append(' ')
            .append(r.nextFloat() * 4 - 2).append(' ').append(r.nextFloat() * 4 - 2).append(" ) ( ").append(qx).append(' ')
            .append(qy).append(' ').append(qz).append(" )\n");
      }
      text.append("}\n");
      for (int m = 0; m < 2; m++) {
        int verts = 5 + r.nextInt(40);
        StringBuilder vs = new StringBuilder(), ws = new StringBuilder(), ts = new StringBuilder();
        int w = 0;
        for (int v = 0; v < verts; v++) {
          int n = 1 + r.nextInt(4);
          vs.append("\tvert ").append(v).append(" ( ").append(r.nextFloat()).append(' ').append(r.nextFloat()).append(" ) ").append(w)
              .append(' ').append(n).append('\n');
          for (int k = 0; k < n; k++, w++)
            ws.append("\tweight ").append(w).append(' ').append(r.nextInt(joints)).append(' ').append(r.nextFloat()).append(" ( ")
                .append(r.nextFloat() * 2 - 1).append(' ').append(r.nextFloat() * 2 - 1).append(' ').append(r.nextFloat() * 2 - 1).append(" )\n");
        }
        int tris = 1 + r.nextInt(verts);
        for (int t = 0; t < tris; t++)
          ts.append("\ttri ").append(t).append(' ').append(r.nextInt(verts)).append(' ').append(r.nextInt(verts)).append(' ')
              .append(r.nextInt(verts)).append('\n');
        text.append("mesh {\n\tshader \"x\"\n\tnumverts ").append(verts).append('\n').append(vs).append("\tnumtris ").append(tris)
            .append('\n').append(ts).append("\tnumweights ").append(w).append('\n').append(ws).append("}\n");
      }
      Md5Mesh mesh = Md5Mesh.parse(text.toString().getBytes(StandardCharsets.UTF_8));
      Md5Instance inst = new Md5Instance(mesh);
      float[][] bind = stage16(mesh, null, new java.util.BitSet());
      compare(inst, bind, "bind pose round " + round);
      for (int pose = 0; pose < 5; pose++) {
        Md5Mesh.Joint[] poses = new Md5Mesh.Joint[joints];
        for (int j = 0; j < joints; j++) {
          Md5Math.Quat q = r.nextInt(5) == 0 ? new Md5Math.Quat(r.nextFloat() * 3, r.nextFloat(), r.nextFloat(), 0)
              : new Md5Math.Quat(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat()).normalize();
          poses[j] = new Md5Mesh.Joint(j - 1, new Md5Math.Vec3(r.nextFloat() * 4 - 2, r.nextFloat() * 4 - 2, r.nextFloat() * 4 - 2), q);
        }
        java.util.BitSet hidden = new java.util.BitSet();
        for (int j = 0; j < joints; j++) {
          boolean h = r.nextInt(6) == 0;
          inst.hideJoint(j, h);
          hidden.set(j, h);
        }
        if (pose % 2 == 0) inst.skinForTest(poses);
        else inst.skinUnlitThenLitForTest(poses); // an unlit draw's skin, then a lit draw freshening the normals
        checked += compare(inst, stage16(mesh, poses, hidden), "round " + round + " pose " + pose);
      }
    }
    System.out.println("  skinning: " + checked + " vertices identical to stage 16's");
  }

  private static int compare(Md5Instance inst, float[][] expected, String where) {
    int n = 0;
    for (int m = 0; m < expected.length; m++)
      for (int v = 0; v < expected[m].length / 6; v++, n++) {
        float[] got = inst.vertex(m, v);
        for (int k = 0; k < 6; k++)
          if (Float.floatToRawIntBits(got[k]) != Float.floatToRawIntBits(expected[m][v * 6 + k]))
            throw new AssertionError("Md5Test skinning " + where + " mesh " + m + " vertex " + v + " component " + k + ": " + got[k]
                + " != " + expected[m][v * 6 + k]);
      }
    return n;
  }

  /**
   * Stage 16's {@code Md5Instance}: {@code bindPose}, {@code initNormals} and {@code skin} as written then, per sub-mesh x y z
   * nx ny nz per vertex; {@code poses} null for the bind pose.
   */
  private static float[][] stage16(Md5Mesh mesh, Md5Mesh.Joint[] poses, java.util.BitSet hidden) {
    float[][] out = new float[mesh.subMeshes.length][];
    for (int m = 0; m < out.length; m++) {
      Md5Mesh.SubMesh s = mesh.subMeshes[m];
      int n = s.vertexCount();
      Md5Math.Vec3[] positions = new Md5Math.Vec3[n], normals = new Md5Math.Vec3[n], awk = new Md5Math.Vec3[n];
      Md5Math.Vec3 t1 = new Md5Math.Vec3(), t2 = new Md5Math.Vec3(), t3 = new Md5Math.Vec3();
      for (int v = 0; v < n; v++) {
        positions[v] = new Md5Math.Vec3();
        awk[v] = new Md5Math.Vec3();
        for (int k = 0; k < s.weightCount[v]; k++) {
          int w = s.weightStart[v] + k;
          Md5Mesh.Joint j = mesh.joints[s.weightJoint[w]];
          Md5Math.Vec3 rr = j.quat.rotate(s.weightPos[w], t1.zero());
          positions[v].add(j.pos.add(rr, t2.zero()).mul(s.weightBias[w]));
        }
      }
      for (int t = 0; t < s.tris.length; t += 3) {
        Md5Math.Vec3 a = positions[s.tris[t]], bb = positions[s.tris[t + 1]], c = positions[s.tris[t + 2]];
        Md5Math.Vec3 nn = c.sub(a, t1.zero()).cross(bb.sub(a, t2.zero()), t3.zero());
        awk[s.tris[t]].add(nn);
        awk[s.tris[t + 1]].add(nn);
        awk[s.tris[t + 2]].add(nn);
      }
      for (int v = 0; v < n; v++) {
        Md5Math.Vec3 normal = awk[v].normalize(new Md5Math.Vec3());
        normals[v] = normal;
        awk[v].zero();
        for (int k = 0; k < s.weightCount[v]; k++) {
          int w = s.weightStart[v] + k;
          Md5Mesh.Joint j = mesh.joints[s.weightJoint[w]];
          awk[v].add(j.quat.rotate(normal, new Md5Math.Vec3()).mul(s.weightBias[w]));
        }
      }
      if (poses != null)
        for (int v = 0; v < n; v++) {
          Md5Math.Vec3 p = positions[v].zero(), nn = normals[v].zero();
          for (int k = 0; k < s.weightCount[v]; k++) {
            int w = s.weightStart[v] + k;
            int joint = s.weightJoint[w];
            Md5Mesh.Joint j = poses[joint];
            j.quat.rotate(s.weightPos[w], t1.zero());
            if (!hidden.get(joint)) p.add(j.pos.add(t1, t2.zero()).mul(s.weightBias[w]));
            else p.zero();
            nn.add(j.quat.rotate(awk[v], t2.zero()).mul(s.weightBias[w]));
          }
        }
      out[m] = new float[n * 6];
      for (int v = 0; v < n; v++) {
        out[m][v * 6] = positions[v].x;
        out[m][v * 6 + 1] = positions[v].y;
        out[m][v * 6 + 2] = positions[v].z;
        out[m][v * 6 + 3] = normals[v].x;
        out[m][v * 6 + 4] = normals[v].y;
        out[m][v * 6 + 5] = normals[v].z;
      }
    }
    return out;
  }

  private static void near(float actual, float expected, String what) {
    if (Math.abs(actual - expected) > 1.0e-3f) throw new AssertionError("Md5Test " + what + ": " + actual + " != " + expected);
  }
}
