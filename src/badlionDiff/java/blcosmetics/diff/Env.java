package blcosmetics.diff;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Badlion's client, booted only as far as its cosmetic, emote and menu code needs, without starting the game:
 * <ul>
 *   <li>its version bridges are the 1.8.9 implementations, as {@code Wrapper}'s constructor sets them: the GL wrapper
 *       {@code db_2.iW} is {@code aPE}, which calls the patched Minecraft's GlStateManager {@code bfl} (the fake GL);</li>
 *   <li>{@code db_2.iU}, the client singleton, is allocated without its constructor (which starts the client), with only
 *       the fields the compared code reads: the version ({@code mcVersion = aBT.v1_8}) and whatever a comparison sets.</li>
 * </ul>
 * Badlion's class names here are the real (case-sensitive) ones; CFR's research/src renames collisions to {@code x_0}.
 */
final class Env {
  final DiffBadlion bl;
  final Class<?> client;
  final Object instance;

  Env(DiffBadlion bl) {
    this.bl = bl;
    client = bl.type("net.badlion.a.db");
    // Wrapper.<init> (net/badlion/client/Wrapper.java:147-163): the 1.8.9 implementations of Badlion's version bridges,
    // set line for line (nothing else of the constructor runs).
    for (String[] f : new String[][] {{"iW", "aPE"}, {"iY", "aPN"}, {"iZ", "aQJ"}, {"ja", "aPL"}, {"je", "aPC"}, {"jI", "E"},
        {"jf", "aPt"}, {"jg", "M"}, {"jh", "aPD"}, {"ji", "t"}, {"jj", "aQj"}})
      R.setStatic(client, f[0], R.construct(type(f[1]), new Class<?>[0]));
    // db.jd (Vt), resource locations and text: the 1.8.9 implementation aOW (set where the game starts).
    R.setStatic(client, "jd", R.construct(type("aOW"), new Class<?>[0]));
    R.setStatic(client, "jb", R.construct(type("Wj"), new Class<?>[] {R.field(client, "ja").getType()}, R.getStatic(client, "ja")));
    instance = R.allocate(client);
    R.set(instance, "mcVersion", R.enumValue(bl.type("net.badlion.a.aBT"), "v1_8"));
    R.setStatic(client, "iU", instance);
    // db_2.minecraft (Us), the version bridge to Minecraft: q(Runnable) runs on the main thread, here at once.
    minecraft.put("q", a -> {
      ((Runnable) a[0]).run();
      return null;
    });
    minecraft.put("isMainThread", a -> true);
    // UO(), the resource manager: resources by location (WK: ait() path, aiu() domain) from Badlion's classpath, as its
    // default resource pack serves them (assets/<domain>/<path>).
    Map<String, Function<Object[], Object>> resources = new HashMap<>();
    resources.put("o", a -> {
      String path = "assets/" + R.call(a[0], "aiu") + "/" + R.call(a[0], "ait");
      byte[] bytes = bl.resource(path);
      if (bytes == null) return null;
      Map<String, Function<Object[], Object>> res = new HashMap<>();
      res.put("getInputStream", x -> new java.io.ByteArrayInputStream(bytes));
      res.put("air", x -> false);
      res.put("ais", x -> "default");
      return proxy(type("WJ"), res);
    });
    Object resourceManager = proxy(type("Vy"), resources);
    minecraft.put("UO", a -> resourceManager);
    // Everything else db.minecraft answers comes from Badlion's own 1.8.9 bridge (aOm) over an unstarted Minecraft (ave,
    // allocated without its constructor): only what a compared path reads is set (see mc).
    game = R.allocate(mc("ave"));
    R.setStatic(mc("ave"), "S", game); // Minecraft.theMinecraft
    // ave.g, the world renderer: Badlion's patched ModelRenderer asks it whether tile entities are batching (no).
    R.set(game, "g", R.allocate(R.field(mc("ave"), "g").getType()));
    Object bridge = R.allocate(type("aOm"));
    R.set(bridge, "minecraft", game);
    R.setStatic(client, "minecraft", proxy(type("Us"), minecraft, bridge));
    // OpenGlHelper.initializeTextures() (bqs.a) on a GL 1.3 context: the texture units (bqs.q/r/s), on both sides.
    R.setStatic(mc("bqs"), "q", 33984);
    R.setStatic(mc("bqs"), "r", 33985);
    R.setStatic(mc("bqs"), "s", 33986);
    net.minecraft.client.render.platform.GLX.GL_TEXTURE0 = 33984;
    net.minecraft.client.render.platform.GLX.GL_TEXTURE1 = 33985;
    net.minecraft.client.render.platform.GLX.GL_TEXTURE2 = 33986;
    // Badlion's worker pools (db.jp: Ly.arQ/arO, OBJ loads aDD.cvB) run their tasks when the harness flushes (Direct).
    Object jp = R.getStatic(client, "jp");
    R.set(jp, "arQ", Direct.INSTANCE);
    R.set(jp, "arO", Direct.INSTANCE);
    R.setStatic(type("aDD"), "cvB", Direct.INSTANCE);
    // aHs.buO(): the GPU-skinning shader was tried and isn't there, as on a Mac's GL 2.1 context (DESIGN, MD5).
    R.setStatic(type("aHs"), "cvg", true);
    R.setStatic(type("aDD"), "cvg", true); // the same for OBJ meshes' shader path
  }

  /** What db_2.minecraft answers, by method name; anything else fails loudly. */
  final java.util.Map<String, java.util.function.Function<Object[], Object>> minecraft = new java.util.HashMap<>();

  /** Badlion's unstarted Minecraft ({@code ave}) behind db.minecraft's fallback. */
  final Object game;

  /** A proxy of one of Badlion's interfaces answering from {@code answers} by method name. */
  Object proxy(Class<?> itf, java.util.Map<String, java.util.function.Function<Object[], Object>> answers) {
    return proxy(itf, answers, null);
  }

  /** As {@link #proxy(Class, java.util.Map)}, with unanswered methods going to {@code fallback} (or failing without one). */
  Object proxy(Class<?> itf, java.util.Map<String, java.util.function.Function<Object[], Object>> answers, Object fallback) {
    return java.lang.reflect.Proxy.newProxyInstance(bl, new Class<?>[] {itf}, (p, m, a) -> {
      if (m.getDeclaringClass() == Object.class) return m.getName().equals("hashCode") ? System.identityHashCode(p) : m.getName().equals("equals") ? p == a[0] : itf.getSimpleName();
      java.util.function.Function<Object[], Object> f = answers.get(m.getName());
      if (f != null) return f.apply(a == null ? new Object[0] : a);
      if (fallback == null) throw new IllegalStateException("badlionDiff: " + itf.getName() + "." + m.getName() + " isn't answered");
      try {
        return m.invoke(fallback, a);
      } catch (java.lang.reflect.InvocationTargetException e) {
        throw e.getCause();
      }
    });
  }

  /** A class of Badlion's patched Minecraft (root package, notch names). */
  private blcosmetics.asset.AssetSource modAssets;
  /** Badlion's booted cosmetic manager (aCY) and the comparison that booted it ({@link DiffRender#cosmetics}). */
  Object cosmetics;
  DiffRender render;
  /** Both sides' emote models, loaded once ({@link DiffEmotes#emotes}). */
  Object emotes;
  blcosmetics.emote.EmoteBridge modEmotes;

  /** The same install's assets as the mod reads them ({@code LocalBadlionAssets}). */
  blcosmetics.asset.AssetSource modAssets() throws java.io.IOException {
    if (modAssets == null) modAssets = blcosmetics.asset.LocalBadlionAssets.find().orElseThrow();
    return modAssets;
  }

  /** A proxy of one of Badlion's interfaces whose every method returns null/0/false: for lookups nothing compared reads. */
  Object nullProxy(Class<?> itf) {
    return java.lang.reflect.Proxy.newProxyInstance(bl, new Class<?>[] {itf}, (p, m, a) -> {
      Class<?> t = m.getReturnType();
      if (!t.isPrimitive() || t == void.class) return null;
      return t == boolean.class ? false : t == float.class ? 0f : t == double.class ? 0d : t == long.class ? 0L : t == char.class ? (char) 0 : t == byte.class ? (byte) 0 : t == short.class ? (short) 0 : 0;
    });
  }

  /** A class of Badlion's patched Minecraft (root package, notch names). */
  Class<?> mc(String notch) {
    return bl.type(notch);
  }

  /** A Badlion class by its simple (real) name in {@code net.badlion.a}, or a full name. */
  Class<?> type(String simple) {
    return bl.type(simple.contains(".") ? simple : "net.badlion.a." + simple);
  }
}
