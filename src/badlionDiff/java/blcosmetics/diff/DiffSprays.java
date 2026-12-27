package blcosmetics.diff;

import blcosmetics.spray.Spray;
import blcosmetics.spray.SprayRenderer;
import blcosmetics.spray.Sprays;
import java.util.*;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Sprays on block faces: Badlion's {@code aFI.a(x, y, z, side, center, aFK, index, ghost)} (aFI.java:31-178 with its
 * quads {@code aFN}) against the mod's {@code SprayRenderer.draw}, both over the same scripted blocks. Badlion's block
 * lookup is {@code ar_2.a(min, max)} on the live world; here a subclass of {@code aFI} (bytecode the harness builds in
 * Badlion's loader) answers it from the script, in {@code BlockPos.iterateRegion}'s order, and the mod gets the same
 * script as its {@code Blocks}. Every catalog spray, the six faces, hit points at block centres, edges and corners,
 * placed and ghost, three block layouts (a wall, a floor with a gap, a step), camera offsets.
 */
final class DiffSprays implements BadlionDiff.Comparison {
  @Override public String name() { return "Sprays"; }

  /** The scripted solid blocks. */
  private static Set<List<Integer>> solid = Set.of();

  private static boolean solid(int x, int y, int z) {
    return solid.contains(List.of(x, y, z));
  }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`aFI.a(x, y, z, Xf, Xl, aFK, int, boolean)`, `aFN`, `ar_2.a(Xl, Xl)` (scripted world)", "`SprayRenderer.draw`, `covered`, `Quad`");
    DiffRender d = DiffRender.ready(env);
    Object renderer = subclass(env).getConstructor().newInstance();
    Class<?> cj = env.mc("cj"), aqu = env.type("aQu"), afk = env.type("aFK"), xf = env.type("Xf"), xl = env.type("Xl");
    // ar_2.a(min, max): the box's blocks, x fastest, then y, then z (BlockPos.getAllInBox), the solid ones as aQu.
    Hooks.overrides.put("sprayBlocks", a -> {
      int[] lo = pos(a[0]), hi = pos(a[1]);
      List<Object> out = new ArrayList<>();
      for (int z = Math.min(lo[2], hi[2]); z <= Math.max(lo[2], hi[2]); z++)
        for (int y = Math.min(lo[1], hi[1]); y <= Math.max(lo[1], hi[1]); y++)
          for (int x = Math.min(lo[0], hi[0]); x <= Math.max(lo[0], hi[0]); x++)
            if (solid(x, y, z)) out.add(R.construct(aqu, new Class<?>[] {cj}, R.construct(cj, new Class<?>[] {int.class, int.class, int.class}, x, y, z)));
      return out;
    });
    double[] camera = new double[3];
    Map<String, java.util.function.Function<Object[], Object>> rm = new HashMap<>();
    rm.put("act", a -> camera[0]);
    rm.put("acu", a -> camera[1]);
    rm.put("acv", a -> camera[2]);
    Object renderManager = env.proxy(env.type("Vx"), rm);
    env.minecraft.put("getRenderManager", a -> renderManager);
    java.lang.reflect.Method draw = R.method(renderer.getClass(), "a", double.class, double.class, double.class, xf, xl, afk, int.class, boolean.class);
    Sprays.load(d.mod.catalog);
    List<int[]> hits = new ArrayList<>();
    // Hit points on the face of block (0, 64, 0): centre, near an edge, a corner (the square spills onto neighbours).
    double[][] offsets = {{0.5, 0.5}, {0.1, 0.5}, {0.93, 0.07}, {0.5, 0.98}};
    List<Set<List<Integer>>> layouts = List.of(layout(false, false), layout(true, false), layout(false, true));
    double[][] cameras = {{0, 0, 0}, {3.25, 65.62, -7.5}};
    for (Sprays.Def def : allDefs()) {
      { // load/a.a registers the texture on the first bind and binds from the next frame (load/a.java:44-49)
        solid = layouts.get(0);
        Object center = R.construct(aqu, new Class<?>[] {cj}, R.construct(cj, new Class<?>[] {int.class, int.class, int.class}, 0, 64, 0));
        Object bl = R.construct(afk, new Class<?>[] {int.class, String.class, double.class, double.class}, def.id(), def.name(), 1.5, 1.5);
        d.entityPass();
        R.invoke(draw, renderer, 0.5, 65.0, 0.5, R.enumValue(xf, "UP"), center, bl, 0, false);
        Direct.flush();
      }
      for (Spray.Face face : Spray.Face.values())
        for (int li = 0; li < layouts.size(); li++)
          for (double[] off : offsets)
            for (boolean ghost : new boolean[] {false, true})
              for (double[] cam : cameras) {
                // keep the sweep tractable: every spray on one layout/offset, all combinations on a few sprays
                if (def.id() % 25 != 0 && (li > 0 || off != offsets[0] || cam != cameras[0])) continue;
                solid = layouts.get(li);
                System.arraycopy(cam, 0, camera, 0, 3);
                double[] hit = hit(face, off);
                String where = "spray " + def.id() + " " + face + " layout " + li + " at " + Arrays.toString(off) + (ghost ? " ghost" : "") + " camera " + Arrays.toString(cam);
                Object side = R.enumValue(xf, face.name());
                Object center = R.construct(aqu, new Class<?>[] {cj}, R.construct(cj, new Class<?>[] {int.class, int.class, int.class}, 0, 64, 0));
                Object bl = R.construct(afk, new Class<?>[] {int.class, String.class, double.class, double.class}, def.id(), def.name(), 1.5, 1.5);
                d.entityPass();
                boolean bDrew = (boolean) R.invoke(draw, renderer, hit[0], hit[1], hit[2], side, center, bl, 0, ghost);
                List<GlRecorder.Draw> bd = new ArrayList<>(GlRecorder.draws);
                d.entityPass();
                boolean mDrew = SprayRenderer.draw(hit[0], hit[1], hit[2], face, 0, 64, 0, def, ghost, DiffSprays::solid,
                    new SprayRenderer.Camera(cam[0], cam[1], cam[2]));
                List<GlRecorder.Draw> md = new ArrayList<>(GlRecorder.draws);
                if (bDrew != mDrew) r.diff("sprays: drawn", where + ": Badlion " + bDrew + ", mod " + mDrew);
                if (bDrew && !ghost) request(env, r, where, hit, face, def.id());
                if (bd.isEmpty() && md.isEmpty()) {
                  r.count("placements neither side draws");
                  continue;
                }
                r.count("triangles", Draws.compare(r, "sprays", where, bd, md, Draws.Options.ALL));
                r.count("spray placements");
              }
    }
    Hooks.overrides.remove("sprayBlocks");
  }

  private static Object gson;

  /**
   * The {@code playCosmetic} argument a placement sends (aFM.java:104-116): Badlion's
   * {@code db_2.iR.toJson(new request.e(SPRAY, id, (JsonObject) db_2.iR.toJsonTree(new aFL(...))))}, with {@code iR}
   * built as {@code db_2}'s static block builds it ({@code aO.bBD().create()}, db_2.java:1028-1029), against the mod's
   * {@code BadlionApi.playRequest(SPRAY, id, Spray.json())} text. (audit 7 M4)
   */
  private static void request(Env env, Report r, String where, double[] hit, Spray.Face face, int id) {
    if (gson == null) gson = R.call(R.callStatic(env.type("net.badlion.clientcommon.util.aO"), "bBD"), "create");
    Class<?> afl = env.type("aFL"), xf = env.type("Xf"), ani = env.type("aNI");
    Object spray = R.construct(afl, new Class<?>[] {double.class, double.class, double.class, xf, int.class, int.class, int.class, int.class},
        hit[0], hit[1], hit[2], R.enumValue(xf, face.name()), 0, 64, 0, id);
    Object tree = R.call(gson, "toJsonTree", spray);
    Class<?> e = env.type("net.badlion.clientcommon.type.cosmetics.request.e");
    Object req = R.construct(e, new Class<?>[] {ani, int.class, tree.getClass()}, R.enumValue(ani, "SPRAY"), id, tree);
    String badlion = (String) R.call(gson, "toJson", req);
    String mod = blcosmetics.net.BadlionApi.playRequest("SPRAY", id, new Spray(hit[0], hit[1], hit[2], face, 0, 64, 0, id).json()).toString();
    if (!badlion.equals(mod)) r.diff("sprays: playCosmetic JSON", where + ": Badlion " + badlion + ", mod " + mod);
    r.count("playCosmetic bodies compared");
    r.count("playCosmetic body chars", mod.length());
  }

  /** Every catalog spray (aFM.a(aCY)). */
  private static List<Sprays.Def> allDefs() {
    List<Sprays.Def> out = new ArrayList<>();
    for (int id : Sprays.ids()) out.add(Sprays.def(id));
    return out;
  }

  /** A wall/floor around (0, 64, 0) in every direction; with a gap or a step so some covered blocks are missing. */
  private static Set<List<Integer>> layout(boolean gap, boolean step) {
    Set<List<Integer>> out = new HashSet<>();
    for (int x = -2; x <= 2; x++)
      for (int y = 62; y <= 66; y++)
        for (int z = -2; z <= 2; z++) {
          if (gap && (x + z + y) % 3 == 0 && !(x == 0 && y == 64 && z == 0)) continue;
          if (step && x > 0 && y > 64) continue;
          out.add(List.of(x, y, z));
        }
    return out;
  }

  /** The hit point on {@code face} of block (0, 64, 0) at in-face offsets (u, v). */
  private static double[] hit(Spray.Face face, double[] off) {
    double u = off[0], v = off[1];
    return switch (face) {
      case DOWN -> new double[] {u, 64, v};
      case UP -> new double[] {u, 65, v};
      case NORTH -> new double[] {u, 64 + v, 0};
      case SOUTH -> new double[] {u, 64 + v, 1};
      case WEST -> new double[] {0, 64 + v, u};
      case EAST -> new double[] {1, 64 + v, u};
    };
  }

  private static int[] pos(Object xl) {
    return new int[] {(int) R.call(xl, "getX"), (int) R.call(xl, "getY"), (int) R.call(xl, "getZ")};
  }

  /** {@code net.badlion.a.DiffSprayBlocks extends aFI}: {@code cZ()} null, {@code a(Xl, Xl)} → {@code Hooks.answer("sprayBlocks", ...)}. */
  private static Class<?> subclass(Env env) {
    String name = "net/badlion/a/DiffSprayBlocks";
    ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    w.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, name, null, "net/badlion/a/aFI", null);
    MethodVisitor init = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
    init.visitVarInsn(Opcodes.ALOAD, 0);
    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "net/badlion/a/aFI", "<init>", "()V", false);
    init.visitInsn(Opcodes.RETURN);
    init.visitMaxs(0, 0);
    init.visitEnd();
    MethodVisitor cz = w.visitMethod(Opcodes.ACC_PUBLIC, "cZ", "()Lnet/badlion/a/aFL;", null, null);
    cz.visitInsn(Opcodes.ACONST_NULL);
    cz.visitInsn(Opcodes.ARETURN);
    cz.visitMaxs(0, 0);
    cz.visitEnd();
    MethodVisitor a = w.visitMethod(Opcodes.ACC_PUBLIC, "a", "(Lnet/badlion/a/Xl;Lnet/badlion/a/Xl;)Ljava/util/List;", null, null);
    a.visitLdcInsn("sprayBlocks");
    a.visitInsn(Opcodes.ICONST_2);
    a.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
    a.visitInsn(Opcodes.DUP);
    a.visitInsn(Opcodes.ICONST_0);
    a.visitVarInsn(Opcodes.ALOAD, 1);
    a.visitInsn(Opcodes.AASTORE);
    a.visitInsn(Opcodes.DUP);
    a.visitInsn(Opcodes.ICONST_1);
    a.visitVarInsn(Opcodes.ALOAD, 2);
    a.visitInsn(Opcodes.AASTORE);
    a.visitMethodInsn(Opcodes.INVOKESTATIC, "blcosmetics/diff/Hooks", "answer", "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/Object;", false);
    a.visitTypeInsn(Opcodes.CHECKCAST, "java/util/List");
    a.visitInsn(Opcodes.ARETURN);
    a.visitMaxs(0, 0);
    a.visitEnd();
    w.visitEnd();
    try {
      return env.bl.loadClass(name.replace('/', '.'));
    } catch (ClassNotFoundException absent) {
      return env.bl.define(name.replace('/', '.'), w.toByteArray());
    }
  }
}
