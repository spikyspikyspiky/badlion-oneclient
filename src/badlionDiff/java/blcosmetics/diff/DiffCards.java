package blcosmetics.diff;

import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.account.Cosmetic;
import java.lang.reflect.Method;
import java.util.*;

/**
 * The cosmetics menu's cards: every catalog cosmetic's thumbnail through Badlion's own card element ({@code bx.a(IR)}:
 * per-type size, offsets and angle, bows and shields moved to the back, then the preview renderer {@code aFx} in
 * {@code NONE} or {@code HEAD} mode with its preview particles {@code aFB}) against the mod's
 * {@code CosmeticsScreen.thumbnail} ({@code Preview.render}). The card is 60 px at (100, 50) in a GUI pass over a game
 * in progress (the world present, where the menu usually opens). Each card is drawn and ticked
 * ({@code bx.tick} → {@code aFx.tick}, the mod's card tick) for 30 frames, every 5th compared.
 */
final class DiffCards implements BadlionDiff.Comparison {
  @Override public String name() { return "Menu cards"; }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`bx.a(IR)`/`tick`, `aFx.a(list, mode, ...)`, `aFB`", "`CosmeticsScreen.thumbnail`, `Preview.render`");
    DiffRender d = DiffRender.ready(env);
    Object cosmetics = DiffRender.cosmetics(env);
    // What the preview asks Minecraft: the player's model parts (all shown) and the session's UUID.
    Map<String, java.util.function.Function<Object[], Object>> settings = new HashMap<>();
    Class<?> uv = env.type("UV");
    settings.put("ahF", a -> enumSetOf(uv));
    Object gameSettings = env.proxy(R.method(env.type("Us"), "getGameSettings").getReturnType(), settings);
    env.minecraft.put("getGameSettings", a -> gameSettings);
    Map<String, java.util.function.Function<Object[], Object>> session = new HashMap<>();
    session.put("getPlayerUUID", a -> new UUID(1, 2));
    Object sessionProxy = env.proxy(R.method(env.type("Us"), "lT").getReturnType(), session);
    env.minecraft.put("lT", a -> sessionProxy);
    // db.fo(), the skin manager: no skins known (model type default); db.fk(), the emote models (the preview builds its
    // emote model, afu, from them).
    Object skins = R.allocate(env.type("an")); // the 1.8.9 skin manager (Wrapper.<init>: new an())
    R.set(skins, "cCk", new java.util.concurrent.ConcurrentHashMap<>());
    R.set(env.instance, "kf", skins);
    R.set(env.instance, "ke", DiffEmotes.emotes(env));
    DiffItems.boot(env); // swords and bows draw as items (aFx: aer_0 with the PREVIEW transform)
    Method thumbnail = R.method(blcosmetics.ui.CosmeticsScreen.class, "thumbnail", Cosmetic.class, float.class, float.class, float.class, boolean.class);
    Map<?, ?> registry = (Map<?, ?>) R.get(cosmetics, "registeredCosmetics");
    List<Object[]> entries = new ArrayList<>();
    for (Object key : registry.keySet()) entries.add(new Object[] {R.call(key, "brw").toString(), (int) R.call(key, "brv")});
    entries.sort(Comparator.comparing((Object[] o) -> (String) o[0]).thenComparing(o -> (Integer) o[1]));
    // The menu over a game in progress (the world lookup present), where the cosmetics menu usually opens.
    try {
      for (Object[] e : entries) {
        String type = (String) e[0];
        int id = (Integer) e[1];
        if (!args.asset(type + "#" + id + "#")) continue;

        CosmeticType mt = CosmeticType.valueOf(type);
        Catalog.Def def = d.mod.catalog.def(mt, id);
        if (def == null) continue;
        Object item = d.item(type, id, DiffRender.STANDING);
        Object card = R.allocate(env.type("Bx"));
        R.set(card, "Cf", item);
        Object preview = R.construct(env.type("aFx"), new Class<?>[0]);
        R.call(preview, "ho", true);
        R.call(preview, "lF", "default");
        R.set(card, "ZQ", preview);
        R.set(card, "VW", true); // registered
        R.set(card, "x", 100f);
        R.set(card, "y", 50f);
        R.set(card, "width", 60f);
        R.set(card, "height", 60f);
        // One card on screen at a time: the earlier cards' particles go with them (Badlion's go with their aFx).
        ((Map<?, ?>) R.getStatic(blcosmetics.ui.CosmeticsScreen.class, "CARD_PARTICLES")).clear();
        Cosmetic mc = new Cosmetic(id, mt, new com.google.gson.JsonObject(), new com.google.gson.JsonObject(), null, false, 0, null, 0, 0, null);
        Method draw = R.method(card.getClass(), "a", env.type("IR"));
        // Each side reads its own copy of one seeded stream (the preview particles' spawns and motion), so equal code
        // draws equal numbers.
        java.util.Random bStream = new java.util.Random(id), mStream = new java.util.Random(id);
        // First sight, without the spawn flag: registers textures and loads meshes and animations (Badlion's MD5 cape
        // poses a frame after the mod's otherwise, and spawns its particles a frame later).
        for (int i = 0; i < 6; i++) {
          d.guiPass();
          R.invoke(draw, card, (Object) null);
          d.guiPass();
          R.invoke(thumbnail, null, mc, 100f, 50f, 60f, false);
          Direct.flush();
        }
        // Animated swords and bows: Badlion loads each animation frame's mesh when it's first drawn and draws it two draws
        // later (the mod loads them all at once); warmed up over the frames the comparison will show.
        if ((mt == CosmeticType.SWORD || mt == CosmeticType.BOW) && def.animationData != null) {
          long start = Hooks.millis;
          for (long t = 0; t <= 31 * 50; t += 50)
            for (int i = 0; i < 3; i++) {
              Hooks.millis = start + t;
              d.guiPass();
              R.invoke(draw, card, (Object) null);
              d.guiPass();
              R.invoke(thumbnail, null, mc, 100f, 50f, 60f, false);
              Direct.flush();
            }
          Hooks.millis = start;
        }
        for (int frame = 0; frame < 30; frame++) {
          Hooks.millis += 50;
          // One client tick per frame: aCY.brY sets the previews' spawn flag (csW), the menus clear it after drawing.
          R.call(cosmetics, "hg", true);
          blcosmetics.render.particle.Emitters.previewTick();
          List<GlRecorder.Draw> bd, md;
          try {
            d.guiPass();
            Hooks.stream = bStream;
            R.invoke(draw, card, (Object) null);
            bd = new ArrayList<>(GlRecorder.draws);
            d.guiPass();
            Hooks.stream = mStream;
            R.invoke(thumbnail, null, mc, 100f, 50f, 60f, false); // a card that doesn't clip (the Store's, ji_1)
            md = new ArrayList<>(GlRecorder.draws);
          } catch (RuntimeException | LinkageError ex) {
            r.diff("harness error: " + ex, type + " " + id + " card frame " + frame);
            if (Report.DUMP) ex.printStackTrace(System.out);
            break;
          }
          R.call(cosmetics, "hg", false);
          blcosmetics.render.particle.Emitters.menusDrawn();
          Direct.flush();
          Hooks.stream = bStream;
          R.call(card, "tick");
          Hooks.stream = mStream;
          blcosmetics.ui.CosmeticsScreen.tickCards();
          if (frame < 5 || frame % 5 != 0) continue;
          if (bd.isEmpty() && md.isEmpty()) {
            r.count("cards neither side draws (" + type + ")");
            break;
          }
          long n = Draws.compare(r, type, type + " " + id + " card frame " + frame, bd, md, Draws.Options.ALL);
          r.count("triangles", n);
          r.count("card frames");
          if (n == 0) break;
        }
      }
    } finally {
      R.call(cosmetics, "hg", false);
    }
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static Object enumSetOf(Class<?> e) {
    return EnumSet.allOf((Class) e);
  }
}
