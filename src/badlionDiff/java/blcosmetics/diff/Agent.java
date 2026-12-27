package blcosmetics.diff;

import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * The harness's Java agent ({@code -javaagent}, see the badlionDiff task), standing in for what Fabric and Mixin do in the
 * game, for the mod's side:
 * <ul>
 *   <li>the mod's {@code @Accessor}/{@code @Invoker} mixins ({@code blcosmetics.mixin.*Accessor}/{@code *Invoker}): the
 *       target class gets the interface and its methods;</li>
 *   <li>the mod's static {@code @Inject(at = @At("HEAD"))} handlers on static targets ({@code GlStateManagerMixin}, which
 *       mirrors GL state into {@code GlMirror}): the handler is called first, with a null CallbackInfo;</li>
 *   <li>Argentum 1.1.1+'s HEAD hooks on {@code GlStateManager.bindTexture} and {@code callList} and on
 *       {@code BufferUploader.end}, and (stage 23) Argentum 1.3's cancellable ones on GlStateManager's matrix calls and
 *       {@code getFloat} ({@link Argentum}), idle unless the dirty-state section opens a capture. HEAD callbacks run in
 *       Mixin's order: lowest priority first (the mod's {@code @Mixin} priority, Argentum's default 1000); at equal
 *       priority Mixin's order is undefined and Argentum's runs first here, the order that hides a call from the mod;</li>
 *   <li>the mod's clock and unseeded randomness ({@code System.currentTimeMillis}/{@code nanoTime}, {@code Math.random},
 *       {@code ThreadLocalRandom}) go to {@link Hooks}, the same scripted clock and stream Badlion's code gets
 *       ({@link Redirect}).</li>
 * </ul>
 * Nothing else of the mod or Minecraft changes; the mod's other mixins hook the game loop, which the harness replaces.
 */
public final class Agent {
  private Agent() {}

  private static final String MIXINS = "blcosmetics/mixin/";
  /** Target class (internal name) → accessor/invoker interfaces. */
  private static final Map<String, List<String>> ACCESSORS = new HashMap<>();
  /**
   * Target class → static HEAD injections: {target method name, mixin class, handler name, handler descriptor, priority}.
   * A handler returning boolean cancels the (void) target when it returns true, as a cancellable callback does.
   */
  private static final Map<String, List<String[]>> HEADS = new HashMap<>();

  public static void premain(String args, Instrumentation inst) throws Exception {
    for (String m : new String[] {"BoxAccessor", "EntityRendererInvoker", "GameRendererAccessor", "MinecraftAccessor", "TimerAccessor", "BufferBuilderAccessor",
        "GlStateManagerMixin"}) scan(MIXINS + m);
    // Argentum 1.1.1+'s deferred texture binds (the dirty-state section's capture): its GlStateManager hooks, and the
    // apply at the Tesselator's upload (BufferUploaderMixin).
    String gsm = "net/minecraft/client/render/platform/GlStateManager", o = "Ljava/lang/Object;";
    for (String m : new String[] {"bindTexture", "callList", "matrixMode"}) argentum(gsm, m, m, "(I" + o + ")V");
    argentum("net/minecraft/client/render/vertex/BufferUploader", "end", "upload", "(Lnet/minecraft/client/render/vertex/BufferBuilder;" + o + ")V");
    // Argentum 1.3's deferred modelview (features.matrix.GlStateManagerMixin)
    for (String m : new String[] {"pushMatrix", "popMatrix", "loadIdentity"}) argentum(gsm, m, m, "(" + o + ")Z");
    for (String m : new String[] {"translatef", "scalef"}) argentum(gsm, m, m, "(FFF" + o + ")Z");
    for (String m : new String[] {"translated", "scaled"}) argentum(gsm, m, m, "(DDD" + o + ")Z");
    argentum(gsm, "rotatef", "rotatef", "(FFFF" + o + ")Z");
    argentum(gsm, "multMatrix", "multMatrix", "(Ljava/nio/FloatBuffer;" + o + ")Z");
    argentum(gsm, "getFloat", "getFloat", "(ILjava/nio/FloatBuffer;" + o + ")V");
    inst.addTransformer(new ClassFileTransformer() {
      @Override
      public byte[] transform(ClassLoader loader, String name, Class<?> cls, ProtectionDomain pd, byte[] bytes) {
        try {
          if (name == null) return null;
          if (ACCESSORS.containsKey(name) || HEADS.containsKey(name)) return mixin(name, bytes);
          if (name.startsWith("blcosmetics/") && !name.startsWith("blcosmetics/diff/") && !name.startsWith(MIXINS)) return clocks(bytes);
          if (name.equals(MIXINS + "GlStateManagerMixin")) return publicMethods(bytes);
          return null;
        } catch (Throwable t) {
          t.printStackTrace();
          return null;
        }
      }
    });
  }

  /** One of Argentum's HEAD hooks (priority 1000, Mixin's default) on {@code target}, handled by {@link Argentum}. */
  private static void argentum(String target, String method, String handler, String desc) {
    HEADS.computeIfAbsent(target, k -> new ArrayList<>()).add(new String[] {method, "blcosmetics/diff/Argentum", handler, desc, "1000"});
  }

  /** Reads a mixin's target and its accessors or HEAD injections. */
  private static void scan(String mixin) throws Exception {
    ClassNode n = node(Agent.class.getClassLoader().getResourceAsStream(mixin + ".class"));
    String target = null;
    int priority = 1000;
    for (AnnotationNode a : annotations(n.invisibleAnnotations, n.visibleAnnotations))
      if (a.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) {
        target = ((Type) ((List<?>) value(a, "value")).get(0)).getInternalName();
        if (value(a, "priority") instanceof Integer p) priority = p;
      }
    if (target == null) throw new IllegalStateException("no @Mixin on " + mixin);
    if ((n.access & Opcodes.ACC_INTERFACE) != 0) {
      ACCESSORS.computeIfAbsent(target, k -> new ArrayList<>()).add(mixin);
      return;
    }
    for (MethodNode m : n.methods)
      for (AnnotationNode a : annotations(m.invisibleAnnotations, m.visibleAnnotations))
        if (a.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) {
          String method = (String) ((List<?>) value(a, "method")).get(0);
          AnnotationNode at = (AnnotationNode) ((List<?>) value(a, "at")).get(0);
          if (!"HEAD".equals(value(at, "value")) || (m.access & Opcodes.ACC_STATIC) == 0) throw new IllegalStateException("unsupported injection " + mixin + "." + m.name);
          HEADS.computeIfAbsent(target, k -> new ArrayList<>()).add(new String[] {method, mixin, m.name, m.desc, String.valueOf(priority)});
        }
  }

  private static List<AnnotationNode> annotations(List<AnnotationNode> a, List<AnnotationNode> b) {
    List<AnnotationNode> out = new ArrayList<>();
    if (a != null) out.addAll(a);
    if (b != null) out.addAll(b);
    return out;
  }

  private static Object value(AnnotationNode a, String key) {
    for (int i = 0; a.values != null && i < a.values.size(); i += 2) if (a.values.get(i).equals(key)) return a.values.get(i + 1);
    return null;
  }

  private static ClassNode node(InputStream in) throws Exception {
    try (in) {
      ClassNode n = new ClassNode();
      new ClassReader(in.readAllBytes()).accept(n, 0);
      return n;
    }
  }

  private static ClassNode node(byte[] bytes) {
    ClassNode n = new ClassNode();
    new ClassReader(bytes).accept(n, 0);
    return n;
  }

  private static byte[] write(ClassNode n) {
    ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    n.accept(w);
    return w.toByteArray();
  }

  /** Applies the accessors and HEAD injections aimed at {@code name}. */
  private static byte[] mixin(String name, byte[] bytes) throws Exception {
    ClassNode n = node(bytes);
    for (String itf : ACCESSORS.getOrDefault(name, List.of())) {
      n.interfaces.add(itf);
      ClassNode a = node(Agent.class.getClassLoader().getResourceAsStream(itf + ".class"));
      for (MethodNode m : a.methods)
        for (AnnotationNode an : annotations(m.invisibleAnnotations, m.visibleAnnotations)) {
          String target = (String) value(an, "value");
          MethodNode impl = new MethodNode(Opcodes.ACC_PUBLIC, m.name, m.desc, null, null);
          Type t = Type.getMethodType(m.desc);
          impl.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
          if (an.desc.endsWith("Accessor;")) {
            FieldNode f = n.fields.stream().filter(x -> x.name.equals(target)).findFirst().orElseThrow(() -> new IllegalStateException("no field " + target + " in " + name));
            impl.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, name, f.name, f.desc));
          } else {
            MethodNode tm = n.methods.stream().filter(x -> x.name.equals(target) && x.desc.equals(m.desc)).findFirst()
                .orElseThrow(() -> new IllegalStateException("no method " + target + " in " + name));
            int slot = 1;
            for (Type arg : t.getArgumentTypes()) {
              impl.instructions.add(new VarInsnNode(arg.getOpcode(Opcodes.ILOAD), slot));
              slot += arg.getSize();
            }
            impl.instructions.add(new MethodInsnNode((tm.access & Opcodes.ACC_PRIVATE) != 0 ? Opcodes.INVOKESPECIAL : Opcodes.INVOKEVIRTUAL, name, tm.name, tm.desc, false));
          }
          impl.instructions.add(new InsnNode(t.getReturnType().getOpcode(Opcodes.IRETURN)));
          n.methods.add(impl);
        }
    }
    // Each injection goes in at the method's start, so the last inserted runs first: insert the highest priority first,
    // and at equal priority the mod's before Argentum's (Argentum's then runs first; see the class comment).
    List<String[]> heads = new ArrayList<>(HEADS.getOrDefault(name, List.of()));
    heads.sort(Comparator.comparingInt((String[] h) -> -Integer.parseInt(h[4])).thenComparing(h -> h[1].equals("blcosmetics/diff/Argentum")));
    for (String[] h : heads) {
      // the target by name (a "name(desc)" selector names its overload) and by the handler's arguments before its CallbackInfo
      String target = h[0].contains("(") ? h[0].substring(0, h[0].indexOf('(')) : h[0];
      Type[] handlerArgs = Type.getArgumentTypes(h[3]);
      Type[] wanted = Arrays.copyOf(handlerArgs, handlerArgs.length - 1);
      MethodNode tm = n.methods.stream().filter(x -> x.name.equals(target) && Arrays.equals(Type.getArgumentTypes(x.desc), wanted)).findFirst()
          .orElseThrow(() -> new IllegalStateException("no method " + h[0] + " in " + name));
      InsnList call = new InsnList();
      int slot = (tm.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1; // an instance target's arguments start after `this`
      for (Type arg : Type.getArgumentTypes(tm.desc)) {
        call.add(new VarInsnNode(arg.getOpcode(Opcodes.ILOAD), slot));
        slot += arg.getSize();
      }
      call.add(new InsnNode(Opcodes.ACONST_NULL));
      call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, h[1], h[2], h[3], false));
      if (h[3].endsWith(")Z")) { // cancellable: true returns from the (void) target
        if (!Type.getReturnType(tm.desc).equals(Type.VOID_TYPE)) throw new IllegalStateException("cancellable hook on non-void " + h[0]);
        LabelNode go = new LabelNode();
        call.add(new JumpInsnNode(Opcodes.IFEQ, go));
        call.add(new InsnNode(Opcodes.RETURN));
        call.add(go);
        // the verifier's frame there: the method's arguments, an empty stack (the same as the start's)
        boolean frames = (n.version & 0xFFFF) >= 51 || Arrays.stream(tm.instructions.toArray()).anyMatch(x -> x instanceof FrameNode);
        if (frames) call.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
      }
      tm.instructions.insert(call);
    }
    return write(n);
  }

  /** Makes a mixin class's handlers public, so the targets can call them. */
  private static byte[] publicMethods(byte[] bytes) {
    ClassNode n = node(bytes);
    n.access = n.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED) | Opcodes.ACC_PUBLIC;
    for (MethodNode m : n.methods) m.access = m.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED) | Opcodes.ACC_PUBLIC;
    return write(n);
  }

  /** The java.util.Random calls {@link Hooks} answers (as {@link Redirect} sends Badlion's). */
  private static final java.util.Set<String> RANDOM = java.util.Set.of("nextFloat()F", "nextDouble()D", "nextInt(I)I", "nextInt()I",
      "nextBoolean()Z", "nextGaussian()D", "nextInt(II)I", "nextDouble(DD)D");

  /** The mod's clock and unseeded randomness to {@link Hooks}. */
  private static byte[] clocks(byte[] bytes) {
    ClassNode n = node(bytes);
    boolean changed = false;
    for (MethodNode m : n.methods)
      for (AbstractInsnNode i : m.instructions.toArray())
        if (i instanceof MethodInsnNode c) {
          String key = c.owner + "." + c.name + c.desc;
          String[] hook = switch (key) {
            case "java/lang/System.currentTimeMillis()J" -> new String[] {"millis", "()J"};
            case "java/lang/System.nanoTime()J" -> new String[] {"nanos", "()J"};
            case "java/lang/Math.random()D" -> new String[] {"random", "()D"};
            // ThreadLocalRandom's, and java.util.Random's that Badlion's side also sends to the stream (Redirect): the
            // emotes' own code draws from a Random (Emote.rand) on both sides.
            default -> c.owner.equals("java/util/concurrent/ThreadLocalRandom") && !c.name.equals("current")
                || c.owner.equals("java/util/Random") && RANDOM.contains(c.name + c.desc)
                ? new String[] {c.name, "(Ljava/util/Random;" + c.desc.substring(1)} : null;
          };
          if (hook == null) continue;
          m.instructions.set(c, new MethodInsnNode(Opcodes.INVOKESTATIC, "blcosmetics/diff/Hooks", hook[0], hook[1], false));
          changed = true;
        }
    return changed ? write(n) : null;
  }
}
