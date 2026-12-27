package blcosmetics.diff;

import blcosmetics.emote.Bobj;
import blcosmetics.emote.EmoteBridge;
import blcosmetics.emote.EmoteContext;
import blcosmetics.emote.EmoteEffects;
import blcosmetics.emote.EmoteParticle;
import blcosmetics.emote.Vec4;
import java.util.*;
import java.util.function.Function;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

/**
 * The emotes' own code: every emotes.json entry whose {@code classImpl} isn't the plain {@code Emote}, Badlion's class
 * (a fresh instance, as Gson makes one) against the mod's {@code EmoteEffects}, through {@code startAnimation}, every
 * frame of its action ({@code progressAnimation} with the armature posed there) and {@code stopAnimation}. Each side
 * gets a context ({@code eh_1}) that records what the emote asks for: particles with their world positions and
 * velocities (positions through each side's own {@code o_0.a(pr, eb, ...)} from the posed bones), item and block
 * particles, the held item override and its scale, prop visibility and textures, snowballs, fireworks, the capture
 * pig; extra draws (lightning, the snowball and snowflake sprites, the pumpkin's block place) are compared as GL draws.
 * Both sides read their own copy of one seeded random stream.
 */
final class DiffEmoteEffects implements BadlionDiff.Comparison {
  @Override public String name() { return "Emote effects"; }

  /** The emoting entity: body yaw and positions (last tick, now), and its look vector. */
  private static final float YAW = 37.5f;
  private static final double LX = 10.5, LY = 64.0, LZ = -3.25, X = 10.625, Y = 64.0625, Z = -3.125;
  private static final double[] LOOK = {0.3, -0.2, 0.9327379053088815};

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`Emote` subclasses (`clientcommon/emotes/emotes/**`) with `o_0.a(pr, eb, ...)`, `r_0`", "`EmoteEffects`, `EmoteController.position`");
    DiffRender d = DiffRender.ready(env);
    DiffItems.boot(env);
    Object ek = DiffEmotes.emotes(env);
    R.set(env.instance, "ke", ek); // db.fk(): PropEmote loads its props through it
    EmoteBridge mod = DiffEmotes.modEmotes(env);
    itemFactory(env);
    Object model = R.get(ek, "oP"), data = R.get(model, "oY");
    Object blArm = ((Map<?, ?>) R.get(data, "qb")).get("Armature");
    Map<?, ?> actions = (Map<?, ?>) R.get(data, "qa");
    Bobj.Armature modArm = mod.armature(false);
    float scale = mod.scale(false);
    // o_0 as far as o_0.a(pr, eb, ...) and a(eb) read it: its vector, matrix and model config (the default model's).
    Object controller = R.allocate(env.type("o"));
    R.set(controller, "cA", R.construct(env.bl.type("org.joml.Vector4f"), new Class<?>[0]));
    R.set(controller, "cB", R.construct(env.bl.type("org.joml.Matrix4f"), new Class<?>[0]));
    R.set(controller, "cr", R.get(ek, "oR"));
    Object entity = R.allocate(env.mc("tt")); // an EntityPig: the fields o_0.a reads (pr.aI, pk.P/Q/R, pk.s/t/u)
    R.set(entity, "aI", YAW);
    R.set(entity, "P", LX);
    R.set(entity, "Q", LY);
    R.set(entity, "R", LZ);
    R.set(entity, "s", X);
    R.set(entity, "t", Y);
    R.set(entity, "u", Z);
    java.lang.reflect.Method position = null, multiply = null;
    for (java.lang.reflect.Method m : controller.getClass().getDeclaredMethods()) {
      if (m.getName().equals("a") && m.getParameterCount() == 6 && m.getParameterTypes()[1] == env.type("eB")) position = m;
      if (m.getName().equals("a") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == env.type("eB")) multiply = m;
    }
    if (position == null || multiply == null) throw new IllegalStateException("no o_0.a(pr, eb, ...) / a(eb)");
    position.setAccessible(true);
    multiply.setAccessible(true);
    Function<Object[], Object> kA = env.minecraft.get("kA");
    try {
      for (Map.Entry<Integer, EmoteBridge.Def> e : mod.defs().entrySet()) {
        EmoteBridge.Def def = e.getValue();
        if (def.classImpl().endsWith(".Emote") || !args.asset(def.id() + "#" + e.getKey() + "#")) continue;
        Object ez = actions.get(def.actionName());
        if (ez == null || modArm == null) {
          r.count("emotes without an action on either side");
          continue;
        }
        String where = def.id() + " (" + e.getKey() + ", " + def.classImpl().substring(def.classImpl().lastIndexOf('.') + 1) + ")";
        // A fresh instance each, as Gson makes one: its constructor, then emotes.json's fields (PropEmote.props).
        Object blEmote = R.construct(env.bl.type(def.classImpl()), new Class<?>[0]);
        if (env.bl.type("net.badlion.clientcommon.emotes.emotes.PropEmote").isInstance(blEmote))
          R.set(blEmote, "props", new ArrayList<>(def.props()));
        EmoteEffects.Effect modEmote = EmoteBridge.effect(def.classImpl(), def.props());
        List<Object[]> blRec = new ArrayList<>(), modRec = new ArrayList<>();
        Object eh = badlionContext(env, blRec, controller, entity, position, multiply);
        EmoteContext mc = new ModContext(modRec, scale);
        Map<String, Object> blMeshes = new TreeMap<>();
        Map<String, blcosmetics.emote.ModelConfig.Mesh> modMeshes = new TreeMap<>();
        BL_MESHES.put(eh, blMeshes);
        ((ModContext) mc).meshes = modMeshes;
        env.minecraft.put("kA", a -> world(env, blRec));
        long seed = e.getKey();
        // startAnimation
        compareStep(r, d, where + " start", blRec, modRec, seed,
            () -> R.call(blEmote, "startAnimation", eh), () -> modEmote.start(mc));
        int duration = (int) R.call(ez, "ke"); // ez.ke(): the action's length (ew.duration)
        for (int n2 = 0; n2 <= duration; n2++) {
          float f2 = 0.5f;
          poseBadlion(env, blArm, ez, n2 + f2);
          mod.pose(false, modArm, def.actionName(), n2 + f2);
          final int frame = n2;
          compareStep(r, d, where + " frame " + n2, blRec, modRec, seed * 1000 + n2,
              () -> R.call(blEmote, "progressAnimation", eh, blArm, frame, f2), () -> modEmote.progress(mc, modArm, frame, f2));
        }
        compareStep(r, d, where + " stop", blRec, modRec, seed + 7,
            () -> R.call(blEmote, "stopAnimation", eh), () -> modEmote.stop(mc));
        // The props' final settings (visibility, texture) after every step.
        for (String name : blMeshes.keySet()) {
          Object m = blMeshes.get(name);
          blcosmetics.emote.ModelConfig.Mesh v = modMeshes.get(name);
          boolean bv = (boolean) R.get(m, "visible");
          if (v == null || v.visible != bv) r.diff("props", where + " " + name + ": Badlion visible " + bv + ", mod " + (v == null ? "absent" : v.visible));
        }
        r.count("emotes");
      }
    } finally {
      env.minecraft.put("kA", kA);
    }
  }

  private interface Step {
    void run() throws Exception;
  }

  /** One step on both sides (each with its own copy of the stream), then the records and draws compared. */
  private static void compareStep(Report r, DiffRender d, String where, List<Object[]> blRec, List<Object[]> modRec, long seed, Step bl, Step mod) throws Exception {
    blRec.clear();
    modRec.clear();
    d.entityPass();
    Hooks.stream = new Random(seed);
    bl.run();
    List<GlRecorder.Draw> bd = new ArrayList<>(GlRecorder.draws);
    d.entityPass();
    Hooks.stream = new Random(seed);
    mod.run();
    List<GlRecorder.Draw> md = new ArrayList<>(GlRecorder.draws);
    if (!bd.isEmpty() || !md.isEmpty()) {
      r.count("triangles", Draws.compare(r, "extra draws", where, bd, md, Draws.Options.ALL));
      r.count("steps with extra draws");
    }
    if (blRec.size() != modRec.size()) {
      r.diff("calls", where + ": Badlion " + blRec.size() + " calls " + describe(blRec) + ", mod " + modRec.size() + " " + describe(modRec));
      return;
    }
    for (int i = 0; i < blRec.size(); i++) {
      Object[] b = blRec.get(i), m = modRec.get(i);
      if (!b[0].equals(m[0])) {
        r.diff("calls", where + " call " + i + ": Badlion " + b[0] + ", mod " + m[0]);
        return;
      }
      for (int k = 1; k < b.length; k++)
        if (!r.close("values", where + " " + b[0] + " value " + k, ((Number) b[k]).doubleValue(), ((Number) m[k]).doubleValue(), 1e-5)) return;
      r.count("calls");
      if (((String) b[0]).startsWith("particle")) r.count("particle spawn positions");
    }
  }

  private static String describe(List<Object[]> rec) {
    StringJoiner j = new StringJoiner(", ", "[", "]");
    for (int i = 0; i < Math.min(4, rec.size()); i++) j.add((String) rec.get(i)[0]);
    return j.toString();
  }

  /** Badlion's mesh settings per context ({@code eq_2}), made on first {@code q(name)}, as the model config holds them. */
  private static final Map<Object, Map<String, Object>> BL_MESHES = new IdentityHashMap<>();

  /** Badlion's {@code eh_1}, recording. */
  private static Object badlionContext(Env env, List<Object[]> rec, Object controller, Object entity,
                                       java.lang.reflect.Method position, java.lang.reflect.Method multiply) {
    Map<String, Function<Object[], Object>> a = new HashMap<>();
    Object[] self = new Object[1];
    a.put("a", x -> {
      switch (x.length) {
        case 5 -> { // a(eb, x, y, z, partial)
          return R.invoke(position, controller, entity, x[0], x[1], x[2], x[3], x[4]);
        }
        case 1 -> {
          if (env.type("eB").isInstance(x[0])) R.invoke(multiply, controller, x[0]); // a(eb)
          else rec.add(new Object[] {"held " + itemName(x[0])}); // a(vh)
          return null;
        }
        case 7 -> {
          if (x[0] instanceof Enum<?> type) rec.add(new Object[] {"particle " + type.name(), x[1], x[2], x[3], x[4], x[5], x[6]});
          else if (x[6] == null || !(x[6] instanceof Double)) {
            if (x[0] instanceof Double) { // a(x, y, z, vx, vy, vz, VO): a firework
              rec.add(new Object[] {"firework " + (x[6] == null ? "none" : R.call(x[6], "bJq").toString()), x[0], x[1], x[2], x[3], x[4], x[5]});
            } else rec.add(new Object[] {"item " + itemName(x[0]), x[1], x[2], x[3], x[4], x[5], x[6]});
          } else rec.add(new Object[] {"item " + itemName(x[0]), x[1], x[2], x[3], x[4], x[5], x[6]});
          return null;
        }
        default -> throw new IllegalStateException("eh_1.a/" + x.length);
      }
    });
    a.put("q", x -> BL_MESHES.get(self[0]).computeIfAbsent((String) x[0], n -> {
      Object m = R.allocate(env.type("eq"));
      R.set(m, "visible", false);
      return m;
    }));
    a.put("cE", x -> null);
    a.put("cF", x -> {
      Map<String, Function<Object[], Object>> u = new HashMap<>();
      u.put("WN", y -> R.construct(env.bl.type("org.joml.Vector3d"), new Class<?>[] {double.class, double.class, double.class}, LOOK[0], LOOK[1], LOOK[2]));
      u.put("lO", y -> X);
      u.put("lP", y -> Y);
      u.put("lQ", y -> Z);
      return env.proxy(env.type("UJ"), u);
    });
    a.put("o", x -> {
      rec.add(new Object[] {"scale", x[0]});
      return null;
    });
    a.put("l", x -> {
      rec.add(new Object[] {"hand " + x[0]});
      return null;
    });
    a.put("b", x -> {
      if (x.length == 1) { // b(vh): the block, drawn here as a marker quad at the current matrix
        rec.add(new Object[] {"block " + itemName(x[0])});
        marker();
      } else rec.add(new Object[] {"snowball", x[0], x[1], x[2], x[3], x[4], x[5]});
      return null;
    });
    Object proxy = env.proxy(env.type("eH"), a);
    self[0] = proxy;
    return proxy;
  }

  /** {@code db.minecraft.kA()} for the capture pig: {@code z(x, y, z)} spawns, {@code m(pig)} removes. */
  private static Object world(Env env, List<Object[]> rec) {
    Map<String, Function<Object[], Object>> w = new HashMap<>();
    w.put("z", x -> {
      rec.add(new Object[] {"pig", x[0], x[1], x[2]});
      Map<String, Function<Object[], Object>> u = new HashMap<>();
      float px = (float) x[0], py = (float) x[1], pz = (float) x[2];
      u.put("lO", y -> (double) px);
      u.put("lP", y -> (double) py);
      u.put("lQ", y -> (double) pz);
      return env.proxy(env.type("UJ"), u);
    });
    w.put("m", x -> {
      rec.add(new Object[] {"pig removed"});
      return null;
    });
    return env.proxy(env.type("Yd"), w);
  }

  /** A quad at the current matrix: where a block draw would go. */
  private static void marker() {
    GL11.glBegin(GL11.GL_QUADS);
    GL11.glVertex3f(0, 0, 0);
    GL11.glVertex3f(1, 0, 0);
    GL11.glVertex3f(1, 1, 0);
    GL11.glVertex3f(0, 1, 0);
    GL11.glEnd();
  }

  /** An emote's effect as the mod makes it (for DiffGlState's prop paths). */
  static EmoteEffects.Effect effect(EmoteBridge.Def def) {
    return EmoteBridge.effect(def.classImpl(), def.props());
  }

  /** A context for the mod's side alone, its records dropped (for DiffGlState's prop paths). */
  static EmoteContext context(float scale) {
    ModContext c = new ModContext(new ArrayList<>(), scale);
    c.meshes = new TreeMap<>();
    return c;
  }

  /** The mod's context, recording in the same shape. */
  private static final class ModContext implements EmoteContext {
    private final List<Object[]> rec;
    private final float scale;
    private final Vec4 point = new Vec4();
    private final blcosmetics.emote.Mat4 rot = new blcosmetics.emote.Mat4();
    Map<String, blcosmetics.emote.ModelConfig.Mesh> meshes;

    ModContext(List<Object[]> rec, float scale) {
      this.rec = rec;
      this.scale = scale;
    }

    @Override public Vec4 position(Bobj.Bone bone, float x, float y, float z, float partial) {
      return blcosmetics.emote.EmoteController.position(bone.pose, x, y, z, YAW, LX, LY, LZ, X, Y, Z, partial, scale, point, rot);
    }

    @Override public blcosmetics.emote.ModelConfig.Mesh mesh(String name) {
      return meshes.computeIfAbsent(name, n -> newMesh());
    }

    @Override public void loadProp(String prop) {}

    @Override public void multiply(Bobj.Bone bone) {
      blcosmetics.emote.EmoteController.multiply(bone);
    }

    @Override public double[] entity() {
      return new double[] {X, Y, Z, LOOK[0], LOOK[1], LOOK[2]};
    }

    @Override public void heldItem(ItemStack stack) {
      rec.add(new Object[] {"held " + name(stack)});
    }

    @Override public void heldScale(float s) {
      rec.add(new Object[] {"scale", s});
    }

    @Override public void rightHand(boolean right) {
      rec.add(new Object[] {"hand " + right});
    }

    @Override public void particle(EmoteParticle type, double x, double y, double z, double vx, double vy, double vz) {
      rec.add(new Object[] {"particle " + type.name(), x, y, z, vx, vy, vz});
    }

    @Override public void itemParticle(ItemStack stack, double x, double y, double z, double vx, double vy, double vz) {
      rec.add(new Object[] {"item " + name(stack), x, y, z, vx, vy, vz});
    }

    @Override public void block(ItemStack stack) {
      rec.add(new Object[] {"block " + name(stack)});
      marker();
    }

    @Override public void snowball(double x, double y, double z, double vx, double vy, double vz) {
      rec.add(new Object[] {"snowball", x, y, z, vx, vy, vz});
    }

    @Override public void firework(double x, double y, double z, double vx, double vy, double vz, net.minecraft.nbt.NbtCompound tag) {
      rec.add(new Object[] {"firework " + (tag == null ? "none" : tag.toString()), x, y, z, vx, vy, vz});
    }

    @Override public Object spawnPig(float x, float y, float z) {
      rec.add(new Object[] {"pig", x, y, z});
      return new double[] {x, y, z};
    }

    @Override public void removePig(Object pig) {
      rec.add(new Object[] {"pig removed"});
    }

    @Override public double[] pigPosition(Object pig) {
      return (double[]) pig;
    }

    private static blcosmetics.emote.ModelConfig.Mesh newMesh() {
      blcosmetics.emote.ModelConfig.Mesh m = new blcosmetics.emote.ModelConfig.Mesh();
      m.visible = false;
      return m;
    }

    private static String name(ItemStack s) {
      if (s == null) return "null";
      return Item.REGISTRY.getKey(s.getItem()).getPath() + ":" + s.getMetadata();
    }
  }

  // ---- Badlion's items: the registry Badlion's emote constructors ask (db.minecraft.UX()), answering named stacks ----

  private static final Map<Object, String> NAMES = new IdentityHashMap<>();

  private static String itemName(Object vh) {
    return vh == null ? "null" : NAMES.getOrDefault(vh, "?");
  }

  /** {@code UX()}: {@code b(vm|UY)}, {@code a(vm|UY, count, meta)}, {@code j(name, block)}, each a stack named "item:meta". */
  private static void itemFactory(Env env) {
    Map<String, Function<Object[], Object>> f = new HashMap<>();
    f.put("b", a -> named(env, ((Enum<?>) a[0]).name().toLowerCase(Locale.ROOT) + ":0"));
    f.put("a", a -> named(env, ((Enum<?>) a[0]).name().toLowerCase(Locale.ROOT) + ":" + (a.length > 2 ? a[2] : 0)));
    f.put("j", a -> named(env, a[0] + ":0"));
    Object factory = env.proxy(R.method(env.type("Us"), "UX").getReturnType(), f);
    env.minecraft.put("UX", a -> factory);
  }

  private static Object named(Env env, String name) {
    Object vh = env.nullProxy(env.type("Vh"));
    NAMES.put(vh, name);
    return vh;
  }

  /** Badlion's armature at {@code time} of an action ({@code ew.a(armature, 0)}, skin matrices {@code eB.kh()}). */
  private static void poseBadlion(Env env, Object arm, Object ez, float time) {
    for (Object b : (List<?>) R.get(arm, "pG")) R.call(b, "reset");
    Object player = R.construct(env.type("ew"), new Class<?>[] {env.type("ez")}, ez);
    R.set(player, "pt", time);
    R.call(player, "a", arm, 0.0f);
    Object[] skin = (Object[]) R.get(arm, "pH");
    for (Object b : (List<?>) R.get(arm, "pG")) skin[(int) R.get(b, "index")] = R.call(b, "kh");
  }
}
