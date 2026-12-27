package blcosmetics.diff;

import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.render.FrameClock;
import java.util.*;

/**
 * Texture animation frames over every animated cosmetic in Badlion's catalog: Badlion's frame function
 * {@code aCY.a(aNN, aNI, int)} (the {@code frames}/{@code frameDelay} rule and the per-id {@code customFrameDelay} tables
 * on the wall clock and the tick counters {@code csM}/{@code csL}) and its tick {@code aCY.brZ}, against the mod's
 * {@code FrameClock.frame}/{@code tick}; plus each entry's animation data as both catalogs parse it. 400 ticks, the
 * clock advancing an irregular 0-120 ms per sample, 3 samples per tick.
 */
final class DiffFrames implements BadlionDiff.Comparison {
  @Override public String name() { return "Texture animation frames"; }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`aCY.a(aNN, aNI, int)`, `aCY.brZ`, `aNN.bHI()` (`aNx`)", "`FrameClock.frame`/`tick`, `Catalog.Animation`");
    Object cosmetics = DiffRender.cosmetics(env);
    blcosmetics.asset.AssetSource assets = env.modAssets();
    Catalog catalog = Catalog.parse(assets.read("blc/cosmetics/cosmetics.json").orElseThrow(), assets.read("blc/cosmetics/models.json").orElseThrow());
    Map<?, ?> registry = (Map<?, ?>) R.get(cosmetics, "registeredCosmetics");
    record Entry(Object def, Object type, int id, Catalog.Def mod, CosmeticType modType) {}
    List<Entry> animated = new ArrayList<>();
    for (Map.Entry<?, ?> e : registry.entrySet()) {
      Object def = e.getValue(), anim = R.call(def, "bHI");
      String type = R.call(e.getKey(), "brw").toString();
      int id = (int) R.call(e.getKey(), "brv");
      if (!args.asset(type + "#" + id + "#")) continue;
      CosmeticType mt;
      try {
        mt = CosmeticType.valueOf(type);
      } catch (IllegalArgumentException ex) {
        continue;
      }
      Catalog.Def md = catalog.def(mt, id);
      if ((anim == null) != (md == null || md.animationData == null)) {
        r.diff("animation data", type + " " + id + ": Badlion " + (anim != null) + ", mod " + (md != null && md.animationData != null));
        continue;
      }
      if (anim == null) continue;
      Catalog.Animation ma = md.animationData;
      if ((int) R.call(anim, "btP") != ma.frames || (int) R.call(anim, "bHy") != ma.frameDelay || (boolean) R.call(anim, "btO") != ma.customFrameDelay)
        r.diff("animation data", type + " " + id + ": Badlion frames " + R.call(anim, "btP") + " delay " + R.call(anim, "bHy") + " custom "
            + R.call(anim, "btO") + ", mod " + ma.frames + " " + ma.frameDelay + " " + ma.customFrameDelay);
      animated.add(new Entry(def, R.call(def, "buJ"), id, md, mt));
    }
    r.count("animated cosmetics", animated.size());
    // Both clocks from zero.
    for (String f : new String[] {"csL", "csM", "adj"}) R.set(cosmetics, f, 0);
    for (String f : new String[] {"ticks", "csM", "csL"}) R.setStatic(FrameClock.class, f, 0);
    FrameClock.clock = Hooks::millis;
    Random rnd = new Random(7);
    long start = Hooks.millis;
    java.lang.reflect.Method frame = R.method(cosmetics.getClass(), "a", env.type("aNN"), env.type("aNI"), int.class);
    for (int tick = 0; tick < 400; tick++) {
      for (int sample = 0; sample < 3; sample++) {
        Hooks.millis += rnd.nextInt(120);
        for (Entry e : animated) {
          int b = (int) R.invoke(frame, cosmetics, e.def, e.type, e.id), m = FrameClock.frame(e.mod, e.modType, e.id);
          if (b != m) r.diff("frame", e.modType + " " + e.id + " tick " + tick + " at " + (Hooks.millis - start) + " ms: Badlion " + b + ", mod " + m);
          r.count("frame samples");
        }
      }
      R.call(cosmetics, "brZ");
      FrameClock.tick();
    }
  }
}
