package blcosmetics.diff;

import blcosmetics.emote.Bobj;
import blcosmetics.emote.EmoteBridge;
import blcosmetics.emote.Mat4;
import java.util.*;

/**
 * Emotes: Badlion's own emote loader ({@code ek.load()}: emotes.json through its Gson, every BOBJ through {@code eF}, the
 * models {@code el} with their mesh order) beside the mod's {@code EmoteModels.load()}, then over every action of the
 * merged catalog: bone curves and matrices ({@code ew.a} → {@code eB.kh()}, with the head look {@code o.a(bln, bet, ...)}
 * sets) on the default and slim armatures, the playback clock ({@code ew.update}/{@code u}) as {@code o.a(pr, Emote, Float)}
 * configures it per emote, props ({@code ek.ah}), and the skinning shaders ({@code er.C}/{@code D}; skinning itself runs
 * on the GPU in both, from the compared joint matrices and arrays).
 */
final class DiffEmotes implements BadlionDiff.Comparison {
  @Override public String name() { return "Emotes"; }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`ek.load`/`ah`, `eF`, `el`/`em`, `ew`, `eA`/`eB`, `er`, emotes.json `Emote`",
        "`EmoteModels`, `Bobj`, `SkinnedMesh`, `ActionPlayer`, `EmoteDef`, `SkinShader`");
    Object ek = emotes(env);
    EmoteBridge mod = modEmotes(env);

    definitions(r, ek, mod);
    for (boolean slim : new boolean[] {false, true}) meshes(r, R.get(ek, slim ? "oQ" : "oP"), mod.meshes(slim), slim ? "slim" : "default");
    shaders(env, r);
    for (boolean slim : new boolean[] {false, true}) poses(env, r, args, R.get(ek, slim ? "oQ" : "oP"), mod.data(slim), slim ? "slim" : "default");
    clock(env, r, args, ek, mod);
    props(r, ek, mod);
  }

  /** Badlion's emote models ({@code ek}, loaded once per run; the cosmetic draws pose wearers with them too). */
  static Object emotes(Env env) {
    if (env.emotes == null) {
      // Emote constructors look up the blocks and items of their extra draws (progressAnimation, stage 6) in Minecraft's
      // registry (RisingFromDeadEmote: db.minecraft.UX().b(DIRT)); nothing compared reads them.
      Object registry = env.nullProxy(env.type("Vg"));
      env.minecraft.put("UX", a -> registry);
      Object ek = R.construct(env.type("ek"), new Class<?>[0]);
      R.call(ek, "load");
      Direct.flush();
      R.call(ek, "fw"); // waits for the "emote-model-manager" task
      Object error = R.getStatic(env.client, "jZ");
      if (error != null && !error.toString().isEmpty()) throw new IllegalStateException("Badlion's emote loader: " + error);
      if (R.get(ek, "oQ") == null) throw new IllegalStateException("Badlion's emote loader didn't finish");
      env.emotes = ek;
    }
    return env.emotes;
  }

  /** The mod's emote models, loaded once per run. */
  static EmoteBridge modEmotes(Env env) throws java.io.IOException {
    if (env.modEmotes == null) env.modEmotes = new EmoteBridge(env.modAssets());
    return env.modEmotes;
  }

  /** emotes.json as each side parsed it, the playable set and the id maps. */
  private void definitions(Report r, Object ek, EmoteBridge mod) throws Exception {
    Set<?> playable = (Set<?>) R.get(ek, "oT");
    if (!playable.equals(mod.playable())) r.diff("playable emotes", "Badlion " + new TreeSet<>(playable.stream().map(String::valueOf).toList()) + ", mod " + new TreeSet<>(mod.playable()));
    r.count("playable emotes", playable.size());
    Map<?, ?> ids = (Map<?, ?>) R.get(ek, "oU");
    if (!new TreeMap<>(stringKeys(ids)).equals(new TreeMap<>(mod.idsByName()))) r.diff("emote ids by name", "differ");
    Map<?, ?> byId = (Map<?, ?>) R.get(ek, "oV");
    Map<Integer, EmoteBridge.Def> defs = mod.defs();
    if (!new TreeSet<>(byId.keySet().stream().map(k -> (Integer) k).toList()).equals(defs.keySet()))
      r.diff("emote cosmetic ids", "Badlion " + new TreeSet<>(byId.keySet().stream().map(k -> (Integer) k).toList()) + ", mod " + defs.keySet());
    for (Map.Entry<?, ?> e : byId.entrySet()) {
      EmoteBridge.Def d = defs.get((Integer) e.getKey());
      if (d == null) continue;
      Object emote = e.getValue();
      String where = "emote " + e.getKey() + " (" + d.id() + ")";
      eq(r, where + " classImpl", R.get(emote, "classImpl"), d.classImpl());
      eq(r, where + " id", R.get(emote, "id"), d.id());
      eq(r, where + " title", R.get(emote, "title"), d.title());
      eq(r, where + " looping", R.get(emote, "looping"), d.looping());
      eq(r, where + " supportsRunning", R.get(emote, "supportsRunning"), d.supportsRunning());
      eq(r, where + " nextId", R.get(emote, "nextId"), d.nextId());
      eq(r, where + " action name", R.call(emote, "getActionName"), d.actionName());
      eq(r, where + " repetitions", R.call(emote, "getRepetitions"), d.repetitions());
      Object props = hasField(emote, "props") ? R.get(emote, "props") : null;
      eq(r, where + " props", props == null ? List.of() : new ArrayList<>((Collection<?>) props), d.props());
      r.count("emote definitions");
    }
  }

  private static Map<String, List<Integer>> stringKeys(Map<?, ?> m) {
    Map<String, List<Integer>> out = new HashMap<>();
    m.forEach((k, v) -> out.put((String) k, ((List<?>) v).stream().map(x -> (Integer) x).toList()));
    return out;
  }

  private static boolean hasField(Object o, String name) {
    try {
      R.field(o.getClass(), name);
      return true;
    } catch (IllegalStateException e) {
      return false;
    }
  }

  private static void eq(Report r, String where, Object badlion, Object mod) {
    if (!Objects.equals(badlion, mod)) r.diff("emote definition", where + ": Badlion " + badlion + ", mod " + mod);
  }

  /** The model's meshes: draw order and arrays (positions, UVs, normals, weights, joints, indices), bit for bit. */
  private void meshes(Report r, Object el, List<Map.Entry<String, Bobj.Arrays4>> mod, String model) {
    List<?> bl = (List<?>) R.get(el, "oZ");
    List<String> bn = bl.stream().map(m -> (String) R.get(m, "name")).toList(), mn = mod.stream().map(Map.Entry::getKey).toList();
    if (!bn.equals(mn)) {
      r.diff("mesh order", model + ": Badlion " + bn + ", mod " + mn);
      return;
    }
    for (int i = 0; i < bl.size(); i++) arrays(r, model + " " + bn.get(i), R.get(bl.get(i), "pb"), mod.get(i).getValue());
  }

  private void arrays(Report r, String where, Object c, Bobj.Arrays4 m) {
    if (m == null) {
      r.diff("mesh arrays", where + ": the mod's were already uploaded");
      return;
    }
    String[][] pairs = {{"kj", "positions"}, {"kk", "uvs"}, {"kl", "normals"}, {"km", "weights"}};
    float[][] mod = {m.positions(), m.uvs(), m.normals(), m.weights()};
    for (int k = 0; k < 4; k++)
      if (!Arrays.equals((float[]) R.call(c, pairs[k][0]), mod[k])) r.diff("mesh arrays", where + " " + pairs[k][1] + " differ");
    if (!Arrays.equals((int[]) R.call(c, "kn"), m.joints())) r.diff("mesh arrays", where + " joints differ");
    if (!Arrays.equals((int[]) R.call(c, "ko"), m.indices())) r.diff("mesh arrays", where + " indices differ");
    r.count("mesh corners", m.positions().length / 4);
  }

  /** {@code er.C}/{@code er.D}: the GLSL both skin with, in both language versions. */
  private void shaders(Env env, Report r) throws Exception {
    Object er = R.allocate(env.type("er"));
    for (boolean core : new boolean[] {false, true}) {
      String[] mod = EmoteBridge.shaderSources(core);
      if (!mod[0].equals(R.call(er, "C", core))) r.diff("skinning shader", "vertex shader (" + (core ? "150" : "120") + ") differs");
      if (!mod[1].equals(R.call(er, "D", core))) r.diff("skinning shader", "fragment shader (" + (core ? "150" : "120") + ") differs");
      r.count("shader sources", 2);
    }
  }

  /**
   * Every action of the merged catalog, at every tick to its end and four partials, with three head looks: every bone's
   * pose ({@code eB.pM}) and skin matrix ({@code eB.kh()}), as {@code o.a(bln, bet, ...)} computes them each frame.
   */
  private void poses(Env env, Report r, BadlionDiff.Args args, Object el, Bobj.Data mod, String model) {
    Object data = R.get(el, "oY");
    Map<?, ?> actions = (Map<?, ?>) R.get(data, "qa");
    Object arm = ((Map<?, ?>) R.get(data, "qb")).get("Armature");
    Bobj.Armature marm = mod.armatures.get("Armature");
    List<?> bones = (List<?>) R.get(arm, "pG");
    if (!new TreeSet<>(actions.keySet().stream().map(k -> (String) k).toList()).equals(new TreeSet<>(mod.actions.keySet())))
      r.diff("actions", model + ": the action sets differ");
    Class<?> ew = env.type("ew"), ez = env.type("ez");
    float[][] looks = {{0, 0}, {25, 30}, {-40, -75}};
    for (Map.Entry<?, ?> a : new TreeMap<>(actions).entrySet()) {
      String name = (String) a.getKey();
      if (!args.asset(name)) continue;
      Bobj.Action ma = mod.actions.get(name);
      if (ma == null) continue;
      Object bp = R.construct(ew, new Class<?>[] {ez}, a.getValue());
      EmoteBridge.Player mp = EmoteBridge.player(ma, -1, false);
      int dur = (int) R.get(bp, "duration");
      if (dur != mp.duration()) r.diff("action duration", model + " " + name + ": Badlion " + dur + ", mod " + mp.duration());
      r.count(model + " actions");
      outer:
      for (int t = 0; t <= dur + 1; t++)
        for (float partial : new float[] {0, 0.25f, 0.5f, 0.75f})
          for (float[] look : looks) {
            for (Object b : bones) R.call(b, "reset");
            for (Bobj.Bone b : marm.ordered) b.reset();
            Object head = ((Map<?, ?>) R.get(arm, "pF")).get("head");
            Bobj.Bone mhead = marm.bones.get("head");
            float pitch = look[0] / 180f * (float) Math.PI, yaw = look[1] / 180f * (float) Math.PI;
            if (head != null) { R.set(head, "pA", pitch); R.set(head, "pB", yaw); }
            if (mhead != null) { mhead.rx = pitch; mhead.ry = yaw; }
            R.set(bp, "pt", (float) t);
            mp.setTime(t);
            R.call(bp, "a", arm, partial);
            mp.apply(marm, partial);
            for (Object b : bones) {
              String bn = (String) R.get(b, "name");
              Bobj.Bone mb = marm.bones.get(bn);
              Object skin = R.call(b, "kh");
              Mat4 mskin = mb.skin();
              String where = model + " " + name + " t=" + (t + partial) + " look " + look[0] + "/" + look[1] + " bone " + bn;
              if (!matrix(r, "bone skin matrix", where, skin, mskin) || !matrix(r, "bone pose matrix", where, R.get(b, "pM"), mb.pose)) break outer;
              r.count("bone matrices", 2);
            }
          }
    }
  }

  private static boolean matrix(Report r, String kind, String where, Object joml, Mat4 m) {
    float[] a = (float[]) R.call(joml, "get", (Object) new float[16]);
    float[] b = {m.m00, m.m01, m.m02, m.m03, m.m10, m.m11, m.m12, m.m13, m.m20, m.m21, m.m22, m.m23, m.m30, m.m31, m.m32, m.m33};
    for (int i = 0; i < 16; i++) if (!r.close(kind, where + " [" + i + "]", a[i], b[i], 1e-5)) return false;
    return true;
  }

  /**
   * The playback clock per emote, configured as {@code o.a(pr, Emote, Float)} does for a remote player (repetitions,
   * looping when more than one, the emote's running flag): 3× the action's length in ticks, with the frame time at four
   * partials and the finished flag each tick; and once more played backwards ({@code pv = -1}).
   */
  private void clock(Env env, Report r, BadlionDiff.Args args, Object ek, EmoteBridge mod) throws Exception {
    Map<?, ?> byId = (Map<?, ?>) R.get(ek, "oV");
    Map<?, ?> actions = (Map<?, ?>) R.get(R.get(R.get(ek, "oP"), "oY"), "qa");
    Class<?> ew = env.type("ew"), ez = env.type("ez");
    for (Map.Entry<?, ?> e : byId.entrySet()) {
      Object emote = e.getValue();
      String action = (String) R.call(emote, "getActionName");
      if (!args.asset(action)) continue;
      Object act = actions.get(action);
      Bobj.Action ma = mod.data(false).actions.get(action);
      if (act == null || ma == null) {
        if ((act == null) != (ma == null)) r.diff("emote action", action + ": Badlion " + (act != null) + ", mod " + (ma != null));
        continue;
      }
      for (float speed : new float[] {1, -1}) {
        Object bp = R.construct(ew, new Class<?>[] {ez}, act);
        int reps = (int) R.call(emote, "getRepetitions");
        R.set(bp, "px", reps);
        R.set(bp, "supportsRunning", R.get(emote, "supportsRunning"));
        if (reps > 1) R.set(bp, "pw", true);
        R.set(bp, "pv", speed);
        EmoteBridge.Player mp = EmoteBridge.player(ma, reps, (boolean) R.get(emote, "supportsRunning"));
        mp.speed(speed);
        int dur = (int) R.get(bp, "duration");
        String where = "emote " + e.getKey() + " " + action + (speed < 0 ? " backwards" : "");
        for (int tick = 0; tick < 3 * dur + 10; tick++) {
          for (float partial : new float[] {0, 0.3f, 0.7f, 0.99f})
            if (!r.close("playback frame", where + " tick " + tick + " partial " + partial, (float) R.call(bp, "u", partial), mp.time(partial), 0)) break;
          if (!r.close("playback repetitions", where + " tick " + tick, (int) R.get(bp, "px"), mp.repeats(), 0)) break;
          if ((boolean) R.call(bp, "isFinished") != mp.finished()) {
            r.diff("playback finished", where + " tick " + tick);
            break;
          }
          R.call(bp, "update");
          mp.update();
          r.count("clock ticks");
        }
      }
    }
  }

  /** Every prop a PropEmote names, loaded into both models ({@code ek.ah}), then the models' meshes again. */
  private void props(Report r, Object ek, EmoteBridge mod) throws Exception {
    Set<String> props = new TreeSet<>();
    for (Object emote : ((Map<?, ?>) R.get(ek, "oV")).values())
      if (hasField(emote, "props") && R.get(emote, "props") != null) for (Object p : (Collection<?>) R.get(emote, "props")) props.add((String) p);
    for (String p : props) {
      R.call(ek, "ah", p);
      mod.loadProp(p);
      r.count("props");
    }
    for (boolean slim : new boolean[] {false, true}) meshes(r, R.get(ek, slim ? "oQ" : "oP"), mod.meshes(slim), (slim ? "slim" : "default") + " with props");
  }
}
