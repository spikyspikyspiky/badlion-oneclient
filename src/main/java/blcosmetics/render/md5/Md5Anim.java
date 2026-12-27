package blcosmetics.render.md5;

import blcosmetics.render.md5.Md5Math.Quat;
import blcosmetics.render.md5.Md5Math.Vec3;
import blcosmetics.render.md5.Md5Mesh.Joint;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * One {@code .md5anim} file with every frame's absolute joint poses precomputed ({@code aho_0}, parsed by
 * {@code ahl_0.lJ}, research/src/net/badlion/a/ahl_0.java:40-108 and aho_0.java:27-63). Immutable and shared by every
 * {@link Md5Playback} of it.
 */
public final class Md5Anim {
  /** {@code byh()}, {@code byi()}, {@code byg()}. */
  final int numFrames, numJoints, frameRate;
  /** {@code byj()}: per frame, per joint. */
  final Joint[][] frames;

  private Md5Anim(int numFrames, int numJoints, int frameRate, Joint[][] frames) {
    this.numFrames = numFrames;
    this.numJoints = numJoints;
    this.frameRate = frameRate;
    this.frames = frames;
  }

  /**
   * {@code ahl_0.lJ}. Trimmed tokens, so indices are one less than Badlion's. Like Badlion, it returns once the
   * {@code numFrames}-th frame is read; a file with fewer frames is an error (Badlion returns null and the cosmetic never
   * gets a playback).
   */
  public static Md5Anim parse(byte[] bytes) throws IOException {
    int numFrames = 0, numJoints = 0, frameRate = 0, numComponents = 0;
    List<int[]> hierarchy = new ArrayList<>(); // parent, flags, startIndex
    List<float[]> baseframe = new ArrayList<>(); // px,py,pz, qx,qy,qz
    List<float[]> frames = new ArrayList<>();
    try (BufferedReader r = Md5Mesh.reader(bytes)) {
      String line;
      while ((line = r.readLine()) != null) {
        line = line.trim();
        if (line.isEmpty() || line.startsWith("commandline") || line.startsWith("}")) continue;
        String[] s = line.split("\\s+");
        if (line.startsWith("numFrames")) numFrames = Integer.parseInt(s[1]);
        else if (line.startsWith("numJoints")) numJoints = Integer.parseInt(s[1]);
        else if (line.startsWith("frameRate")) frameRate = Integer.parseInt(s[1]);
        else if (line.startsWith("numAnimatedComponents")) numComponents = Integer.parseInt(s[1]);
        else if (line.startsWith("hierarchy {")) {
          // "name" parent flags startIndex   (aho_0.d)
          for (int i = 0; i < numJoints; i++) {
            String[] t = r.readLine().trim().split("\\s+");
            hierarchy.add(new int[] {Integer.parseInt(t[1]), Integer.parseInt(t[2]), Integer.parseInt(t[3])});
          }
        } else if (line.startsWith("baseframe {")) {
          // ( px py pz ) ( qx qy qz )   (aho_0.a)
          for (int i = 0; i < numJoints; i++) {
            String[] t = r.readLine().trim().split("\\s+");
            baseframe.add(new float[] {Md5Mesh.f(t, 1), Md5Mesh.f(t, 2), Md5Mesh.f(t, 3), Md5Mesh.f(t, 6), Md5Mesh.f(t, 7), Md5Mesh.f(t, 8)});
          }
        } else if (line.startsWith("frame ")) {
          List<Float> comps = new ArrayList<>();
          while (comps.size() != numComponents) {
            for (String tok : r.readLine().trim().split("\\s+")) {
              try {
                comps.add(Float.parseFloat(tok));
              } catch (NumberFormatException ignored) {
                // Badlion skips non-numbers ("}" and empty tokens) the same way.
              }
            }
          }
          float[] arr = new float[comps.size()];
          for (int i = 0; i < arr.length; i++) arr[i] = comps.get(i);
          frames.add(arr);
          if (frames.size() == numFrames) return new Md5Anim(numFrames, numJoints, frameRate, build(frames, hierarchy, baseframe, numJoints));
        }
      }
    }
    throw new IOException("MD5 anim has " + frames.size() + " of " + numFrames + " frames");
  }

  /**
   * {@code aho_0.byf}: each frame's absolute joint poses. Six components are read per joint from its start index
   * regardless of the flags, and each child is composed with its parent (rotate, add, multiply, normalize).
   */
  private static Joint[][] build(List<float[]> frames, List<int[]> hierarchy, List<float[]> baseframe, int numJoints) {
    Joint[][] out = new Joint[frames.size()][];
    for (int f = 0; f < frames.size(); f++) {
      float[] c = frames.get(f);
      Joint[] poses = new Joint[numJoints];
      for (int i = 0; i < numJoints; i++) {
        int[] h = hierarchy.get(i);
        float[] base = baseframe.get(i);
        // new ahp_0(baseframe pos, baseframe quat-xyz) then overwritten by the frame's six components.
        Joint p = new Joint(h[0], new Vec3(base[0], base[1], base[2]), new Quat(base[3], base[4], base[5], 0.0f));
        int s = h[2], n = 0;
        p.pos.x = c[s + n++];
        p.pos.y = c[s + n++];
        p.pos.z = c[s + n++];
        p.quat.x = c[s + n++];
        p.quat.y = c[s + n++];
        p.quat.z = c[s + n++];
        poses[i] = p;
        float t = 1.0f - p.quat.x * p.quat.x - p.quat.y * p.quat.y - p.quat.z * p.quat.z;
        p.quat.w = t < 0.0f ? 0.0f : (float) (-Math.sqrt(t));
        if (p.parent < 0) continue;
        Joint parent = poses[p.parent];
        Vec3 rotated = parent.quat.rotate(p.pos, new Vec3());
        p.pos = parent.pos.add(rotated, new Vec3());
        p.quat = parent.quat.mul(p.quat, new Quat()).normalize();
      }
      out[f] = poses;
    }
    return out;
  }
}
