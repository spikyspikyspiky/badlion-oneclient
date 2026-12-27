package blcosmetics.diff;

import java.util.*;
import org.objectweb.asm.*;

/**
 * Rewrites call sites in Badlion's classes as they are defined, to {@link Hooks}: the clocks, unseeded random draws, and
 * the few calls into the live client a compared path makes beside what is compared (texture binds, the settings
 * singleton, sounds). Everything else is Badlion's bytecode as shipped. Rules are {@code owner.name+descriptor} of the
 * call; an instance call's receiver becomes the hook's first argument.
 */
final class Redirect {
  private Redirect() {}

  private static final String HOOKS = "blcosmetics/diff/Hooks";

  /** Call → {hook name, hook descriptor}. Filled before Badlion's classes load (comparisons add their own). */
  static final Map<String, String[]> CALLS = new HashMap<>();
  /** Static fields read as null instead (owner.name), so their class's static initializer never runs. */
  static final Set<String> NULL_STATICS = new HashSet<>();

  static {
    call("java/lang/System.currentTimeMillis()J", "millis", "()J");
    call("java/lang/System.nanoTime()J", "nanos", "()J");
    call("java/lang/Math.random()D", "random", "()D");
    for (String owner : new String[] {"java/util/Random", "java/util/concurrent/ThreadLocalRandom"}) {
      String o = "Ljava/util/Random;";
      call(owner + ".nextFloat()F", "nextFloat", "(" + o + ")F");
      call(owner + ".nextDouble()D", "nextDouble", "(" + o + ")D");
      call(owner + ".nextInt(I)I", "nextInt", "(" + o + "I)I");
      call(owner + ".nextInt()I", "nextInt", "(" + o + ")I");
      call(owner + ".nextBoolean()Z", "nextBoolean", "(" + o + ")Z");
      call(owner + ".nextGaussian()D", "nextGaussian", "(" + o + ")D");
      call(owner + ".nextInt(II)I", "nextInt", "(" + o + "II)I");
      call(owner + ".nextDouble(DD)D", "nextDouble", "(" + o + "DD)D");
    }
    // The Replay module's recorder state (agg.azo/azp), read by the frame clock (aCY.a(aNN, aNI, int)): no recording.
    call("net/badlion/a/agg.azo()Lnet/badlion/a/agC;", "nothing", "(Ljava/lang/Object;)Ljava/lang/Object;", "net/badlion/a/agC");
    call("net/badlion/a/agg.azp()Lnet/badlion/a/aie;", "nothing", "(Ljava/lang/Object;)Ljava/lang/Object;", "net/badlion/a/aie");
    // The FX shaders of shield 250 / bandana 345 (aDD.buS) and cape 891 (aDZ.buS) now build in the fake GL like any
    // #version 120 program, so their GLSL and uniforms are compared (audit 6 H4).
    // SkyBlock Addons' green-bow check from the back-bow renderer (aEu.c): its manager's static initializer loads the
    // mod's saved state. Not a cosmetic feature (SkyBlock only); answered "no".
    NULL_STATICS.add("net/badlion/a/ait.bho");
    call("net/badlion/clientcommon/mods/misc/skyblockaddons/manager/F.shouldRenderGreenBow(Lnet/badlion/a/Vh;Lnet/badlion/clientcommon/util/aV;Z)Z",
        "no", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Z)Z");
    // Badlion's texture registry (clientcommon/util/j, db.jl) loads files through its natives (Wrapper.loadResource);
    // here registering a key fills the registry with the comparison's named frames at once (DiffRender).
    call("net/badlion/clientcommon/util/j.a(Ljava/lang/String;Ljava/lang/String;ZZZ)Ljava/lang/String;", "blTextureRegister",
        "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;ZZZ)Ljava/lang/String;");
    // j.ad(key, path): the same registry for icons (the item cosmetics' inventory textures, aCY.a(aEB)).
    call("net/badlion/clientcommon/util/j.ad(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", "blTextureRegisterIcon",
        "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;");
  }

  static void call(String site, String hook, String descriptor) {
    CALLS.put(site, new String[] {hook, descriptor});
  }

  /** A redirect whose hook returns {@code Object}, cast back to {@code cast} (an internal name). */
  static void call(String site, String hook, String descriptor, String cast) {
    CALLS.put(site, new String[] {hook, descriptor, cast});
  }

  /** Class names (dotted prefixes) whose calls are rewritten: Badlion's own code and its patched Minecraft. */
  private static boolean rewritten(String className) {
    return className.startsWith("net.badlion.") || !className.contains(".");
  }

  static byte[] rewrite(String className, byte[] bytes) {
    if (!rewritten(className)) return bytes;
    ClassReader r = new ClassReader(bytes);
    ClassWriter w = new ClassWriter(0);
    boolean[] changed = {false};
    r.accept(new ClassVisitor(Opcodes.ASM9, w) {
      @Override
      public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
        return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, desc, sig, ex)) {
          @Override
          public void visitFieldInsn(int op, String owner, String fname, String fdesc) {
            if (op == Opcodes.GETSTATIC && NULL_STATICS.contains(owner + "." + fname)) {
              changed[0] = true;
              super.visitInsn(Opcodes.ACONST_NULL);
              return;
            }
            super.visitFieldInsn(op, owner, fname, fdesc);
          }

          @Override
          public void visitMethodInsn(int op, String owner, String mname, String mdesc, boolean itf) {
            String[] hook = CALLS.get(owner + "." + mname + mdesc);
            if (hook != null) {
              changed[0] = true;
              super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS, hook[0], hook[1], false);
              if (hook.length > 2) super.visitTypeInsn(Opcodes.CHECKCAST, hook[2]);
              return;
            }
            super.visitMethodInsn(op, owner, mname, mdesc, itf);
          }
        };
      }
    }, 0);
    return changed[0] ? w.toByteArray() : bytes;
  }
}
