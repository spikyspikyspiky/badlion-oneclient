package blcosmetics.diff;

import blcosmetics.render.md5.*;
import java.util.*;

/**
 * MD5 models over every {@code .md5mesh} in Badlion's assets and every {@code .md5anim} beside it: Badlion's loader
 * ({@code aHm}, {@code aHl}), playback ({@code aHq} with the driver spec its file name gets, {@code aDM.b}) and
 * instance ({@code aHt}: bind pose, normals, transitions, hidden joints, CPU skinning) drawn through the fake GL, against
 * the mod's {@code Md5Mesh}/{@code Md5Anim}/{@code Md5Playback}/{@code Md5Instance}. Each scenario runs 600 frames with
 * irregular time steps, rewinds (capes), paused frames (hats, pets), a transition to the folder's next animation at
 * frame 300 and joints hidden for a while; every third frame's draws are compared triangle by triangle (positions,
 * normals, texture coordinates, GL state).
 */
final class DiffMd5 implements BadlionDiff.Comparison {
  @Override public String name() { return "MD5 models and animation"; }

  /** {@code aDM.b} per animation file name, as the drivers declare them (aDI, aDR, aDN, aDP). */
  static Object[] spec(String anim) {
    return switch (anim) {
      case "rect.md5anim", "curved.md5anim" -> new Object[] {anim, 30};
      case "dynamic.md5anim" -> new Object[] {anim, 30, 45, 36};
      case "flapping.md5anim" -> new Object[] {anim, 80, false};
      default -> new Object[] {anim};
    };
  }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`aHm`, `aHl`, `aHq`, `aHt` (`d`, cloak `a`)", "`Md5Mesh`, `Md5Anim`, `Md5Playback`, `Md5Instance`");
    Class<?> meshLoader = env.type("aHm"), animLoader = env.type("aHl"), playback = env.type("aHq"), instance = env.type("aHt");
    Class<?> spec = env.type("aDM$b"), ahn = env.type("aHn");
    Object meshes = R.construct(meshLoader, new Class<?>[0]), anims = R.construct(animLoader, new Class<?>[0]);
    Object white = R.getStatic(env.type("aCO"), "afV");
    List<String> files = env.bl.assets("assets/minecraft/blc/textures/cosmetics/", ".md5mesh");
    for (String meshPath : files) {
      if (!args.asset(meshPath)) continue;
      String dir = meshPath.substring(0, meshPath.lastIndexOf('/') + 1);
      List<String> animFiles = env.bl.assets(dir, ".md5anim").stream().filter(a -> a.lastIndexOf('/') + 1 == dir.length()).toList();
      Object blMesh = R.call(meshes, "lK", meshPath);
      Md5Mesh modMesh;
      try {
        modMesh = Md5Mesh.parse(env.bl.resource(meshPath));
      } catch (Exception e) {
        modMesh = null;
      }
      if ((blMesh == null) != (modMesh == null)) {
        r.diff("mesh loads", meshPath + ": Badlion " + (blMesh != null) + ", mod " + (modMesh != null));
        continue;
      }
      if (blMesh == null) {
        r.count("meshes neither loads");
        continue;
      }
      R.call(blMesh, "init");
      r.count("meshes");
      boolean cloak = meshPath.contains("/cloak/");
      for (int a = 0; a < animFiles.size(); a++) {
        String animPath = animFiles.get(a), name = animPath.substring(dir.length());
        String next = animFiles.get((a + 1) % animFiles.size()), nextName = next.substring(dir.length());
        Object blAnim = R.call(anims, "lJ", animPath), blNext = R.call(anims, "lJ", next);
        Md5Anim modAnim, modNext;
        try {
          modAnim = Md5Anim.parse(env.bl.resource(animPath));
          modNext = Md5Anim.parse(env.bl.resource(next));
        } catch (Exception e) {
          modAnim = modNext = null;
        }
        if ((blAnim == null || blNext == null) != (modAnim == null || modNext == null)) {
          r.diff("animation loads", animPath + ": Badlion " + (blAnim != null) + ", mod " + (modAnim != null));
          continue;
        }
        if (blAnim == null || blNext == null) {
          r.count("animations neither loads");
          continue;
        }
        int joints = ((List<?>) R.call(blMesh, "byp")).size();
        if ((int) R.call(blAnim, "byi") != joints || (int) R.call(blNext, "byi") != joints) {
          r.count("animations with another skeleton (not drawn by either)");
          continue;
        }
        r.count("animations");
        String where = meshPath.substring(meshPath.indexOf("cosmetics/") + 10) + " " + name;
        Object blInst = R.construct(instance, new Class<?>[] {env.type("aHs")}, blMesh);
        R.call(blInst, "init", 0);
        Md5Instance modInst = new Md5Instance(modMesh);
        // stage 19: a second copy driven the same way, drawn through the GPU path (recorded, then flushed under the
        // skinning program, which GlRecorder evaluates), compared with Badlion's draws as well
        Md5Instance gpuInst = new Md5Instance(modMesh);
        Object blPlay = blPlayback(playback, spec, blAnim, spec(name));
        Md5Playback modPlay = modPlayback(modAnim, spec(name));
        R.invoke(R.method(instance, "a", ahn), blInst, blPlay);
        modInst.transitionTo(modPlay, 0.2f);
        gpuInst.transitionTo(modPlayback(modAnim, spec(name)), 0.2f);
        Random rnd = new Random(meshPath.hashCode() * 31L + a);
        boolean rewinds = cloak, pauses = !cloak && !name.equals("flapping.md5anim");
        for (int f = 0; f < 600; f++) {
          float dt = (float) (1 / 60.0 * (0.5 + rnd.nextDouble()));
          if (rewinds && (f / 120) % 2 == 1) dt = -1.6f * dt;
          boolean animate = !(pauses && f % 200 > 180);
          if (f == 300) {
            R.invoke(R.method(instance, "a", ahn, float.class), blInst, blPlayback(playback, spec, blNext, spec(nextName)), 0.2f);
            modInst.transitionTo(modPlayback(modNext, spec(nextName)), 0.2f);
            gpuInst.transitionTo(modPlayback(modNext, spec(nextName)), 0.2f);
          }
          boolean hide = f >= 400 && f < 450 && joints > 15;
          if (f == 400 && hide) { R.call(blInst, "hZ", 14); R.call(blInst, "hZ", 15); modInst.hideJoint(14, true); modInst.hideJoint(15, true); gpuInst.hideJoint(14, true); gpuInst.hideJoint(15, true); }
          if (f == 450 && joints > 15) { R.call(blInst, "ia", 14); R.call(blInst, "ia", 15); modInst.hideJoint(14, false); modInst.hideJoint(15, false); gpuInst.hideJoint(14, false); gpuInst.hideJoint(15, false); }
          boolean compare = f % 3 == 0;
          GlRecorder.reset();
          boolean sneak = (f / 50) % 2 == 1, shoulders = (f / 75) % 2 == 0;
          if (cloak) R.call(blInst, "a", shoulders, sneak, dt, null);
          else R.call(blInst, "b", dt, animate, white);
          List<GlRecorder.Draw> bd = new ArrayList<>(GlRecorder.draws);
          GlRecorder.reset();
          if (cloak) modInst.drawCloak(shoulders, sneak, dt, 0, java.util.OptionalInt.empty());
          else modInst.draw(dt, animate, OptionalInt.of(0xFFFFFFFF), 0);
          List<GlRecorder.Draw> md = new ArrayList<>(GlRecorder.draws);
          GlRecorder.reset();
          blcosmetics.render.Modelview.begin(); // as WorldRendererMixin brackets the entity pass (stage 21)
          Md5Gpu.open(true);
          if (cloak) gpuInst.drawCloak(shoulders, sneak, dt, 0, java.util.OptionalInt.empty());
          else gpuInst.draw(dt, animate, OptionalInt.of(0xFFFFFFFF), 0);
          int recorded = Md5Gpu.recordedForTest();
          blcosmetics.render.Modelview.end();
          Md5Gpu.flush();
          List<GlRecorder.Draw> gd = new ArrayList<>(GlRecorder.draws);
          if (!compare) continue;
          long n = Draws.compare(r, cloak ? "cloak" : "model", where + " frame " + f, bd, md, new Draws.Options(1e-4, true, true, true, false, false, false));
          r.count("triangles", n);
          r.count("frames");
          long g = Draws.compare(r, cloak ? "cloak (GPU path)" : "model (GPU path)", where + " frame " + f, bd, gd, new Draws.Options(1e-4, true, true, true, false, false, false));
          r.count("GPU-path triangles", g);
          r.count(recorded > 0 ? "GPU-path frames skinned by the shader" : "GPU-path frames left to the CPU (hidden joint)");
          if ((n == 0 || g == 0) && !bd.isEmpty()) break; // one report per scenario
        }
      }
    }
    r.count("GPU-path vertices also run as GLSL", GlRecorder.glslChecked);
  }

  private static Object blPlayback(Class<?> playback, Class<?> spec, Object anim, Object[] s) {
    Class<?>[] types = new Class<?>[s.length];
    for (int i = 0; i < s.length; i++) types[i] = s[i] instanceof String ? String.class : s[i] instanceof Boolean ? boolean.class : int.class;
    Object b = R.construct(spec, types, s);
    Object p = R.construct(playback, new Class<?>[] {anim.getClass(), spec}, anim, b);
    // aDM.java:112-119
    int cwe = (int) R.get(b, "cwe");
    if (cwe != -1) R.call(p, "u", cwe, (boolean) R.get(b, "cwi"));
    else if ((boolean) R.get(b, "cwj")) R.call(p, "init", (boolean) R.get(b, "cwi"));
    else R.call(p, "ap", (int) R.get(b, "cwf"), (int) R.get(b, "cwg"), (int) R.get(b, "cwh"));
    return p;
  }

  private static Md5Playback modPlayback(Md5Anim anim, Object[] s) {
    Md5Playback.Spec spec = switch (s.length) {
      case 1 -> new Md5Playback.Spec((String) s[0]);
      case 2 -> new Md5Playback.Spec((String) s[0], (int) s[1]);
      case 3 -> new Md5Playback.Spec((String) s[0], (int) s[1], (boolean) s[2]);
      default -> new Md5Playback.Spec((String) s[0], (int) s[1], (int) s[2], (int) s[3]);
    };
    return Md5Playback.of(anim, spec);
  }
}
