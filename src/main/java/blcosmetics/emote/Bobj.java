package blcosmetics.emote;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Badlion's BOBJ emote format: parser {@code ef_1} (research/src/net/badlion/a/ef_1.java:19-202) and its data classes
 * (armature {@code ea_1}, bone {@code eb_1}, action {@code ez_2}, bone channel group {@code ed_1}, channel {@code ec_1},
 * keyframe {@code ee_1}), ported as written.
 */
public final class Bobj {
  private Bobj() {}

  /** {@code ef_1.a}: parsed file. Objects bind to their armature by {@code o_arm} name. */
  public static final class Data {
    public List<Vertex> vertices;
    public List<float[]> uvs;
    public List<float[]> normals;
    public List<Obj> objects;
    public final Map<String, Action> actions;
    public final Map<String, Armature> armatures;

    Data(List<Vertex> v, List<float[]> uv, List<float[]> n, List<Obj> o, Map<String, Action> actions, Map<String, Armature> arms) {
      vertices = v;
      uvs = uv;
      normals = n;
      objects = o;
      this.actions = actions;
      this.armatures = arms;
      for (Obj b : o) b.armature = arms.get(b.armatureName);
    }

    public void release() {
      vertices = null;
      uvs = null;
      normals = null;
      objects = null;
    }
  }

  /** {@code ef_1.f}: a position and its weights. */
  public static final class Vertex {
    final float x, y, z;
    final List<Weight> weights = new ArrayList<>();

    Vertex(float x, float y, float z) {
      this.x = x;
      this.y = y;
      this.z = z;
    }

    /** {@code kq()} (ef_1.java:366-384): drop weights under 0.05; if the rest sum below 1, the last one takes the gap. */
    void finish() {
      for (Iterator<Weight> it = weights.iterator(); it.hasNext(); ) if ((double) it.next().weight < 0.05) it.remove();
      if (!weights.isEmpty()) {
        float sum = 0;
        for (Weight w : weights) sum += w.weight;
        if (sum < 1.0f) weights.get(weights.size() - 1).weight += 1.0f - sum;
      }
    }
  }

  static final class Weight {
    final String bone;
    float weight;

    Weight(String bone, float weight) {
      this.bone = bone;
      this.weight = weight;
    }
  }

  /** {@code ef_1.e}: one face corner's 0-based position/uv/normal indices, -1 when absent. */
  record Corner(int pos, int uv, int normal) {}

  /** {@code ef_1.b}: one object (mesh) and the armature it is skinned to. */
  public static final class Obj {
    public final String name;
    final List<Corner[]> faces = new ArrayList<>();
    String armatureName;
    Armature armature;

    Obj(String name) {
      this.name = name;
    }

    /** {@code b.j(n2, n3, n4)} via {@code d.k}: a copy with indices offset (pos + vOff, uv + uvOff, normal + nOff). */
    Obj offset(int vOff, int nOff, int uvOff) {
      Obj o = new Obj(name);
      o.armatureName = armatureName;
      o.armature = armature;
      for (Corner[] f : faces) {
        Corner[] c = new Corner[3];
        for (int i = 0; i < 3; i++) c[i] = new Corner(f[i].pos + vOff, f[i].uv + uvOff, f[i].normal + nOff);
        o.faces.add(c);
      }
      return o;
    }
  }

  /** {@code ea_1}. */
  public static final class Armature {
    public final String name;
    public final Map<String, Bone> bones = new HashMap<>();
    public final List<Bone> ordered = new ArrayList<>();
    public Mat4[] skin;
    public boolean enabled;
    private boolean initialized;

    Armature(String name) {
      this.name = name;
    }

    /** {@code kf()} (ea_1.java:41-55): rest-local matrices {@code inverse(parent.bind) * bind}, bones sorted by index. */
    public void init() {
      if (initialized) return;
      for (Bone b : bones.values()) {
        if (!b.parentName.isEmpty()) {
          b.parent = bones.get(b.parentName);
          b.restLocal.set(b.parent.bind).invert().mul(b.bind);
        } else b.restLocal.set(b.bind);
      }
      ordered.sort(Comparator.comparingInt(b -> b.index));
      skin = new Mat4[ordered.size()];
      initialized = true;
    }
  }

  /** {@code eb_1}: pose values (location, rotation radians, scale) and matrices. */
  public static final class Bone {
    public final int index;
    public final String name;
    final String parentName;
    Bone parent;
    public float x, y, z, rx, ry, rz, sx = 1, sy = 1, sz = 1;
    /** {@code pM}: the bone's current global pose. */
    public final Mat4 pose = new Mat4();
    final Mat4 bind;
    final Mat4 inverseBind = new Mat4();
    final Mat4 restLocal = new Mat4();

    Bone(int index, String name, String parent, Mat4 bind) {
      this.index = index;
      this.name = name;
      this.parentName = parent;
      this.bind = bind;
      inverseBind.set(bind).invert();
    }

    /**
     * {@code kh()} -> {@code i(0,0)} -> {@code a(m, 0, 0)} (eb_1.java:50-79): {@code pM = parent.pM * restLocal * T *
     * S * Rz * Ry * Rx} (zero rotations skipped), skin = {@code pM * inverse(bind)}. Parents first (index order).
     */
    public Mat4 skin() {
      pose.set(restLocal);
      pose.translate(x, y, z);
      pose.scale(sx, sy, sz);
      if (rz != 0.0f) pose.rotateZ(rz);
      if (ry != 0.0f) pose.rotateY(ry);
      if (rx != 0.0f) pose.rotateX(rx);
      Mat4 m = new Mat4();
      if (parent != null) m.set(parent.pose);
      m.mul(pose);
      pose.set(m);
      return m.mul(inverseBind);
    }

    /** {@code reset()} (eb_1.java:81-90). */
    public void reset() {
      x = y = z = rx = ry = rz = 0;
      sx = sy = sz = 1;
    }
  }

  /** {@code ez_2}. */
  public static final class Action {
    final List<Group> groups = new ArrayList<>();

    /** {@code ke()}: the last keyframe frame over all channels. */
    int duration() {
      int n = 0;
      for (Group g : groups) n = Math.max(n, g.duration());
      return n;
    }
  }

  /** {@code ed_1}: one bone's channels. */
  static final class Group {
    final String bone;
    final List<Channel> channels = new ArrayList<>();

    Group(String bone) {
      this.bone = bone;
    }

    void apply(Bone b, float t) {
      for (Channel c : channels) c.apply(b, t);
    }

    int duration() {
      int n = 0;
      for (Channel c : channels) if (!c.keys.isEmpty()) n = Math.max(n, c.keys.get(c.keys.size() - 1).frame);
      return n;
    }
  }

  /** {@code ec_1}: kind 1 location, 2 rotation, 3 scale; axis 0-2. */
  static final class Channel {
    final byte kind, axis;
    final List<Key> keys = new ArrayList<>();

    Channel(String kind, int axis) {
      this.kind = switch (kind) {
        case "location" -> (byte) 1;
        case "rotation" -> (byte) 2;
        case "scale" -> (byte) 3;
        default -> (byte) 0;
      };
      this.axis = (byte) axis;
    }

    /** {@code v(f)} (ec_1.java:39-59). */
    float sample(float t) {
      int n = keys.size();
      if (n <= 0) return 0.0f;
      if (n == 1) return keys.get(0).value;
      Key k = keys.get(0);
      if ((float) k.frame > t) return k.value;
      for (int i = 0; i < n; ++i) {
        k = keys.get(i);
        if (!((float) k.frame > t) || i == 0) continue;
        Key prev = keys.get(i - 1);
        return prev.to((t - (float) prev.frame) / (float) (k.frame - prev.frame), k);
      }
      return k.value;
    }

    /** {@code a(eb_1, f)} (ec_1.java:78-104): absolute values. */
    void apply(Bone b, float t) {
      float v = sample(t);
      switch (kind) {
        case 1 -> { if (axis == 0) b.x = v; else if (axis == 1) b.y = v; else if (axis == 2) b.z = v; }
        case 2 -> { if (axis == 0) b.rx = v; else if (axis == 1) b.ry = v; else if (axis == 2) b.rz = v; }
        case 3 -> { if (axis == 0) b.sx = v; else if (axis == 1) b.sy = v; else if (axis == 2) b.sz = v; }
        default -> { }
      }
    }
  }

  /** {@code ee_1}: interp 1 CONSTANT, 2 BEZIER, else linear; Bezier uses the handle values only. */
  static final class Key {
    final short frame;
    final float value;
    final byte interp;
    final float leftValue, rightValue;

    Key(int frame, float value, byte interp, float leftValue, float rightValue) {
      this.frame = (short) frame;
      this.value = value;
      this.interp = interp;
      this.leftValue = leftValue;
      this.rightValue = rightValue;
    }

    /** {@code ee_1.d(List)} (ee_1.java:19-35): 3, 4 or 8 tokens (token 0 is "kf"). */
    static Key parse(String[] t) {
      if (t.length == 8) return new Key(Integer.parseInt(t[1]), Float.parseFloat(t[2]), interp(t[3]), Float.parseFloat(t[5]), Float.parseFloat(t[7]));
      if (t.length == 4) return new Key(Integer.parseInt(t[1]), Float.parseFloat(t[2]), interp(t[3]), 0, 0);
      if (t.length == 3) return new Key(Integer.parseInt(t[1]), Float.parseFloat(t[2]), (byte) 0, 0, 0);
      return null;
    }

    private static byte interp(String s) {
      return s.equals("CONSTANT") ? (byte) 1 : s.equals("BEZIER") ? (byte) 2 : (byte) 0;
    }

    private static float lerp(float a, float b, float t) {
      return a + (b - a) * t;
    }

    /** {@code a(f, next)} (ee_1.java:66-79): de Casteljau on (value, rightValue, next.leftValue, next.value). */
    float to(float s, Key next) {
      if (interp == 1) return value;
      if (interp == 2) {
        float a = lerp(value, rightValue, s), b = lerp(rightValue, next.leftValue, s), c = lerp(next.leftValue, next.value, s);
        return lerp(lerp(a, b, s), lerp(b, c, s), s);
      }
      return lerp(value, next.value, s);
    }
  }

  /** {@code eg_1}: the token after {@code pos[0]}, splitting on single spaces (empty tokens kept). */
  private static String next(String line, int[] pos) {
    int start = pos[0] + 1;
    int end = line.indexOf(' ', start);
    if (end == -1) {
      pos[0] = line.length();
      return line.substring(start);
    }
    pos[0] = end;
    return line.substring(start, end);
  }

  /** {@code ef_1.c(InputStream)} (ef_1.java:57-177). */
  public static Data parse(InputStream in) throws IOException {
    List<Vertex> vertices = new ArrayList<>();
    List<float[]> uvs = new ArrayList<>();
    List<float[]> normals = new ArrayList<>();
    List<Obj> objects = new ArrayList<>();
    Map<String, Action> actions = new HashMap<>();
    Map<String, Armature> armatures = new HashMap<>();
    Obj obj = null;
    Action action = null;
    Group group = null;
    Channel channel = null;
    Armature armature = null;
    Vertex vertex = null;
    int boneIndex = 0;
    try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      String line;
      int[] p = new int[1];
      while ((line = r.readLine()) != null) {
        p[0] = -1;
        switch (next(line, p)) {
          case "o" -> {
            obj = new Obj(next(line, p));
            objects.add(obj);
            armature = null;
            vertex = null;
          }
          case "o_arm" -> obj.armatureName = next(line, p);
          case "v" -> {
            if (vertex != null) vertex.finish();
            vertex = new Vertex(Float.parseFloat(next(line, p)), Float.parseFloat(next(line, p)), Float.parseFloat(next(line, p)));
            vertices.add(vertex);
          }
          case "vw" -> {
            String bone = next(line, p);
            float w = Float.parseFloat(next(line, p));
            if (w != 0.0f) vertex.weights.add(new Weight(bone, w));
          }
          case "vt" -> uvs.add(new float[] {Float.parseFloat(next(line, p)), Float.parseFloat(next(line, p))});
          case "vn" -> normals.add(new float[] {Float.parseFloat(next(line, p)), Float.parseFloat(next(line, p)), Float.parseFloat(next(line, p))});
          case "f" -> obj.faces.add(new Corner[] {corner(next(line, p)), corner(next(line, p)), corner(next(line, p))});
          case "arm_name" -> {
            boneIndex = 0;
            armature = new Armature(next(line, p));
            armatures.put(armature.name, armature);
          }
          case "arm_action" -> next(line, p);
          case "arm_bone" -> {
            String name = next(line, p), parent = next(line, p);
            next(line, p);
            next(line, p);
            next(line, p); // tail, unused
            float[] m = new float[16];
            for (int i = 0; i < 16; i++) m[i] = Float.parseFloat(next(line, p));
            Bone b = new Bone(boneIndex++, name, parent, new Mat4().set(m).transpose());
            armature.bones.put(b.name, b);
            armature.ordered.add(b);
          }
          case "an" -> {
            action = new Action();
            actions.put(next(line, p), action);
          }
          case "ao" -> {
            group = new Group(next(line, p));
            action.groups.add(group);
          }
          case "ag" -> {
            channel = new Channel(next(line, p), Integer.parseInt(next(line, p)));
            group.channels.add(channel);
          }
          case "kf" -> channel.keys.add(Key.parse(line.split(" ", -1)));
          default -> { }
        }
      }
    }
    return new Data(vertices, uvs, normals, objects, actions, armatures);
  }

  /** {@code ef_1.d.al} (ef_1.java:414-429): {@code pos/uv/normal}, 1-based, uv or normal may be empty. */
  private static Corner corner(String s) {
    int a = s.indexOf('/');
    int pos = Integer.parseInt(s.substring(0, a)) - 1, uv = -1, normal = -1;
    int b = s.indexOf('/', a + 1);
    if (b != -1) {
      if (b != a + 1) uv = Integer.parseInt(s.substring(a + 1, b)) - 1;
      int c = s.indexOf('/', b);
      if (c != -1) normal = Integer.parseInt(s.substring(c + 1)) - 1;
    }
    return new Corner(pos, uv, normal);
  }

  /** {@code ef_1.a(a, list)} (ef_1.java:20-35): appends other files' geometry (the armor) with index offsets. */
  public static void merge(Data into, List<Data> others) {
    for (Data o : others) {
      int vOff = into.vertices.size(), nOff = into.normals.size(), uvOff = into.uvs.size();
      into.vertices.addAll(o.vertices);
      into.normals.addAll(o.normals);
      into.uvs.addAll(o.uvs);
      into.armatures.putAll(o.armatures);
      for (Obj b : o.objects) {
        Obj c = b.offset(vOff, nOff, uvOff);
        c.armature = into.armatures.get(c.armatureName);
        into.objects.add(c);
      }
    }
  }

  /** {@code ef_1.c}: one object's GPU arrays. Every face corner is its own vertex; indices are 0..3F-1. */
  public record Arrays4(float[] positions, float[] uvs, float[] normals, float[] weights, int[] joints, int[] indices, Armature armature) {}

  /** {@code ef_1.c(a)} (ef_1.java:179-202, 224-254): per object, in a HashMap like Badlion's (its draw order). */
  public static Map<String, Arrays4> meshes(Data d) {
    Map<String, Arrays4> out = new HashMap<>();
    for (Obj b : d.objects) {
      int n = b.faces.size() * 3;
      int[] joints = new int[n * 4];
      float[] weights = new float[n * 4], pos = new float[n * 4], uv = new float[n * 2], nor = new float[n * 3];
      int[] idx = new int[n];
      Arrays.fill(joints, -1);
      Arrays.fill(weights, -1.0f);
      int i = 0;
      for (Corner[] f : b.faces) {
        for (Corner c : f) {
          idx[i] = i;
          if (c.pos >= 0) {
            Vertex v = d.vertices.get(c.pos);
            pos[i * 4] = v.x;
            pos[i * 4 + 1] = v.y;
            pos[i * 4 + 2] = v.z;
            pos[i * 4 + 3] = 1.0f;
            int k = Math.min(v.weights.size(), 4);
            for (int w = 0; w < k; ++w) {
              Weight wt = v.weights.get(w);
              weights[i * 4 + w] = wt.weight;
              joints[i * 4 + w] = b.armature.bones.get(wt.bone).index;
            }
          }
          if (c.uv >= 0) {
            float[] t = d.uvs.get(c.uv);
            uv[i * 2] = t[0];
            uv[i * 2 + 1] = 1.0f - t[1];
          }
          if (c.normal >= 0) {
            float[] t = d.normals.get(c.normal);
            nor[i * 3] = t[0];
            nor[i * 3 + 1] = t[1];
            nor[i * 3 + 2] = t[2];
          }
          i++;
        }
      }
      out.put(b.name, new Arrays4(pos, uv, nor, weights, joints, idx, b.armature));
    }
    return out;
  }
}
