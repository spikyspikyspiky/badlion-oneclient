package blcosmetics.diff;

import blcosmetics.BadlionConfig;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.asset.AssetSource;
import blcosmetics.avif.AvifBridge;
import blcosmetics.render.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;

/**
 * Every cosmetic in Badlion's catalog drawn by both sides' whole cosmetic path, per wearer state: Badlion's dispatcher
 * {@code aCY.a(list, ada, model)} (aCY.java:926-1069) with its renderers, its catalog ({@code aCY.load}: cosmetics.json,
 * models.json, every OBJ model through {@code adf}/{@code adm}), its texture binds ({@code load/a}) and its settings
 * ({@code dF}), on its own {@code ModelPlayer} ({@code bbr}) through {@code aPF}; against the mod's
 * {@code CosmeticRenderer.renderPreview} → {@code dispatch} on Feather's {@code PlayerModel}. Both models get the same
 * pose (vanilla's {@code setupAnimation}, run on the mod's and copied part by part). Draws are compared triangle by
 * triangle in eye space, with texture coordinates, normals, colours, lightmap coordinates and GL state, including which
 * cosmetic file and frame is bound (textures are named frames: both sides bind the same id for the same file and frame).
 * Particles, MD5 cosmetics' animation state and capes' physics have their own comparisons; this one draws each from
 * a fresh wearer.
 */
final class DiffRender implements BadlionDiff.Comparison {
  @Override public String name() { return "Cosmetic draws"; }

  /**
   * A wearer state (skin model, sneaking, armour pieces, vanilla pose inputs), the item's data and global data (JSON) for
   * the types it applies to (null: every type; {@code chroma}: cosmetics that allow a colour), and settings changed from
   * Badlion's defaults (both sides' names: Badlion's {@code dF} field, the mod's {@code BadlionConfig} field).
   */
  record Scenario(String name, boolean slim, boolean sneaking, boolean helmet, boolean chest, boolean legs, boolean boots,
                  float limbSwing, float limbAmount, float age, float headYaw, float headPitch,
                  Set<String> types, boolean chroma, String data, String global, Map<String, Object> settings, String emote, float emoteTime) {
    Scenario(String name, boolean slim, boolean sneaking, boolean helmet, boolean chest, boolean legs, boolean boots,
             float limbSwing, float limbAmount, float age, float headYaw, float headPitch) {
      this(name, slim, sneaking, helmet, chest, legs, boots, limbSwing, limbAmount, age, headYaw, headPitch, null, false, "{}", "{}", Map.of(), null, 0);
    }

    Scenario(String name, boolean slim, boolean sneaking, boolean helmet, boolean chest, boolean legs, boolean boots,
             float limbSwing, float limbAmount, float age, float headYaw, float headPitch,
             Set<String> types, boolean chroma, String data, String global, Map<String, Object> settings) {
      this(name, slim, sneaking, helmet, chest, legs, boots, limbSwing, limbAmount, age, headYaw, headPitch, types, chroma, data, global, settings, null, 0);
    }

    /** This wearer mid-emote: posed at {@code action}'s frame {@code time}, cosmetics on the emote's bones. */
    Scenario emoting(String action, float time) {
      return new Scenario(name + ", " + action + " frame " + time, slim, sneaking, helmet, chest, legs, boots, limbSwing, limbAmount, age,
          headYaw, headPitch, types, chroma, data, global, settings, action, time);
    }

    /** This wearer with other item data, for some types. */
    Scenario with(String label, Set<String> forTypes, boolean forChroma, String itemData, String itemGlobal) {
      return new Scenario(name + ", " + label, slim, sneaking, helmet, chest, legs, boots, limbSwing, limbAmount, age, headYaw, headPitch,
          forTypes, forChroma, itemData, itemGlobal, settings, emote, emoteTime);
    }

    /** This wearer with a setting changed. */
    Scenario setting(String key, Object value) {
      return new Scenario(name + ", " + key + "=" + value, slim, sneaking, helmet, chest, legs, boots, limbSwing, limbAmount, age, headYaw,
          headPitch, types, chroma, data, global, Map.of(key, value), emote, emoteTime);
    }

    boolean appliesTo(String type, boolean allowsChroma) {
      return (types == null || types.contains(type)) && (!chroma || allowsChroma);
    }
  }

  static final Scenario STANDING = new Scenario("standing", false, false, false, false, false, false, 0, 0, 0, 0, 0);
  static final Scenario ARMOUR = new Scenario("full armour", false, false, true, true, true, true, 0.7f, 0.5f, 5, 10, 10);

  static final List<Scenario> SCENARIOS = scenarios();

  private static List<Scenario> scenarios() {
    List<Scenario> out = new ArrayList<>(List.of(
        STANDING,
        new Scenario("walking, slim, head turned", true, false, false, false, false, false, 1.3f, 0.8f, 37.5f, 30, -20),
        new Scenario("sneaking", false, true, false, false, false, false, 0.4f, 0.2f, 12, -15, 25),
        ARMOUR,
        new Scenario("sneaking, chestplate, slim", true, true, false, true, false, false, 2.1f, 1.0f, 80, -40, -35)));
    // Item data (aCV.cosmeticData / globalData), as the menus write it.
    Set<String> cape = Set.of("CAPE");
    for (String style : new String[] {"RECTANGLE", "CURVED_RECTANGLE", "DYNAMIC_CURVE"})
      for (boolean shoulders : new boolean[] {true, false})
        out.add(STANDING.with(style + (shoulders ? " with shoulders" : ""), cape, false, "{}",
            "{\"cloakRenderType\":\"" + style + "\",\"shoulders\":" + shoulders + "}"));
    out.add(ARMOUR.with("CURVED_RECTANGLE with shoulders", cape, false, "{}", "{\"cloakRenderType\":\"CURVED_RECTANGLE\",\"shoulders\":true}"));
    out.add(STANDING.with("on the back", Set.of("SHIELD", "BOW"), false, "{}", "{\"location\":\"BACK\"}"));
    out.add(ARMOUR.with("on the back", Set.of("SHIELD", "BOW"), false, "{}", "{\"location\":\"BACK\"}"));
    out.add(STANDING.with("location 0.6", Set.of("BANDANA", "MASK", "NOSE", "EYES"), false, "{}", "{\"location\":0.6}"));
    out.add(STANDING.with("location -0.4", Set.of("BANDANA", "MASK", "NOSE", "EYES"), false, "{}", "{\"location\":-0.4}"));
    out.add(STANDING.with("left hand", Set.of("ARM_BAND"), false, "{\"armBandData\":\"{\\\"hand\\\":\\\"LEFT\\\"}\"}", "{}"));
    for (String pet : new String[] {
        "{\\\"side\\\":\\\"LEFT\\\",\\\"pose\\\":\\\"SHOULDER\\\"}",
        "{\\\"side\\\":\\\"RIGHT\\\",\\\"pose\\\":\\\"AIR\\\",\\\"offsetX\\\":0.1,\\\"offsetY\\\":0.05,\\\"offsetZ\\\":0.1}",
        "{\\\"side\\\":\\\"LEFT\\\",\\\"pose\\\":\\\"AIR\\\"}",
        "{\\\"side\\\":\\\"RIGHT\\\",\\\"pose\\\":\\\"HEAD\\\",\\\"animationEnabled\\\":false}"})
      out.add(STANDING.with("companion " + pet.replace("\\\"", ""), Set.of("PET"), false, "{\"petData\":\"" + pet + "\"}", "{}"));
    // Cape glint (premium+ viewer): the default colour and a stored colour. (Its RAINBOW/BREATHING modes move per tick on
    // a persistent item, aCV.awr; Badlion's item here is built afresh for each draw, so they aren't posed here.)
    for (String g : new String[] {"{\\\"glint\\\":true}",
        "{\\\"glint\\\":true,\\\"glintColor\\\":{\\\"color\\\":{\\\"red\\\":10,\\\"green\\\":-56,\\\"blue\\\":90,\\\"alpha\\\":-1}}}"})
      out.add(STANDING.with("glint " + g.replace("\\\"", ""), Set.of("CAPE"), false, "{\"glintData\":\"" + g + "\"}", "{}"));
    out.add(STANDING.with("green", null, true, "{\"color\":-16711936}", "{}"));
    out.add(STANDING.with("chroma", null, true, "{\"color\":\"CHROMA\"}", "{}"));
    // Settings: what decides whether a cosmetic draws (aCY.java:931-939, aem_0.java:120-122), and the wings' size.
    for (String toggle : new String[] {"showCloaks", "showWings", "showShield", "showHats", "showPets", "showBoots", "showItemCosmetics",
        "headCosmeticsWithHelmet"})
      out.add(ARMOUR.setting(toggle, false));
    out.add(STANDING.setting("wingsScale", 2.0));
    // Mid-emote (ada.cB(), Badlion's p_0 wrapper on the emote's bones): three emotes at two frames, default and slim.
    Scenario slim = new Scenario("slim", true, false, false, false, false, false, 0, 0, 0, 0, 0);
    for (String[] e : new String[][] {{"emote_dab", "9"}, {"emote_floss", "17"}, {"emote_orange_justice", "31"}}) {
      out.add(STANDING.emoting(e[0], Float.parseFloat(e[1])));
      out.add(slim.emoting(e[0], Float.parseFloat(e[1]) + 5));
    }
    out.add(ARMOUR.with("CURVED_RECTANGLE with shoulders", Set.of("CAPE"), false, "{}", "{\"cloakRenderType\":\"CURVED_RECTANGLE\",\"shoulders\":true}").emoting("emote_floss", 12));
    return out;
  }

  private Env env;
  private Pass.Gl blGl;
  /** Badlion's lookup thread (aBx, allocated: only its L(aCV) runs) and the wearer bridge (UQ) ada reads. */
  private Object lookup, wearer;
  /** The scenario being drawn (the wearer's equipment the world lookup answers). */
  private Scenario worn = STANDING;
  private Object matrices;
  private Pass pass = Pass.ENTITY;
  /** Whether the scenario draws in the world (db.minecraft.kA() present) rather than in a menu. */
  static boolean inWorld = true;
  /** The fog colour both sides' FX programs read (a daytime sky's). */
  static final float[] FOG = {0.627f, 0.749f, 0.957f};
  /** The wearer's packed light (block | sky << 16): block 64, sky 200, so swapped coordinates show. */
  static final int LIGHT = 200 << 16 | 64;
  /** The wearer's skin texture path (a player skin's resource path; bandanas that redraw the head bind it). */
  static final String SKIN = "skins/0123456789abcdef0123456789abcdef01234567";
  private Object cosmetics; // aCY
  private final Map<String, Integer> frameCounts = new ConcurrentHashMap<>();
  private AssetSource assets;

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`aCY.a(list, ada, model)` and its renderers (`aDX`, `aem`, `aFR`, `aFP`/`aFQ`, `aFH`, `aDT`, `aep`, `aDV`/`aDU`, `aDI`/`aDR`/`aDN`/`aDP`), `load/a`",
        "`CosmeticRenderer.dispatch` and its renderers, `Binder`, `Models`");
    DiffRender d = ready(env);
    d.compare(r, args);
  }

  /** Both sides set up for drawing (Badlion booted, the mod's renderer on named textures), once per run. */
  static DiffRender ready(Env env) throws Exception {
    cosmetics(env);
    DiffRender d = env.render;
    if (d.mod == null) {
      d.lookup = R.allocate(env.type("aBx"));
      // The wearer as Badlion's renderers ask it (ada.Rc()): skin layers shown (a(UV)), no UUID (head offsets need the
      // skin file; see the hat comparison).
      Map<String, java.util.function.Function<Object[], Object>> player = new HashMap<>();
      player.put("a", a -> true);
      player.put("WM", a -> null);
      // Its walk as Mini Me copies it (aDC: cd/bZ/cb/cc/Xd/Yt/Yv/Yw), at rest: the mod's wearer, looked up in a world
      // the harness doesn't have, is at rest too.
      player.put("cd", a -> 0.0f);
      player.put("bZ", a -> 0.0f);
      player.put("cb", a -> 0.0f);
      player.put("cc", a -> 0.0f);
      player.put("Xd", a -> 0);
      player.put("Yv", a -> 0.0f);
      player.put("Yw", a -> false);
      player.put("Yt", a -> R.construct(env.bl.type("org.joml.Vector3d"), new Class<?>[0]));
      // Its equipment by slot (cI: 1 boots, 2 leggings, 3 chestplate, 4 helmet), as the helmet checks look it up through
      // the world (db.minecraft.kA().q(uuid).cI(4), aem_0.java:122, aDN.java:85).
      player.put("cI", a -> {
        int slot = (Integer) a[0];
        boolean worn = slot == 4 ? d.worn.helmet() : slot == 3 ? d.worn.chest() : slot == 2 ? d.worn.legs() : slot == 1 && d.worn.boots();
        Map<String, java.util.function.Function<Object[], Object>> stack = new HashMap<>();
        stack.put("isEmpty", x -> !worn);
        return env.proxy(env.type("Vh"), stack);
      });
      d.wearer = env.proxy(env.type("UQ"), player);
      Map<String, java.util.function.Function<Object[], Object>> world = new HashMap<>();
      world.put("q", a -> d.wearer);
      Object worldProxy = env.proxy(env.type("Yd"), world);
      env.minecraft.put("kA", a -> inWorld ? worldProxy : null);
      // Both chroma clocks (hooks/f.Xk, FrameClock.clientTicks) from the same tick.
      R.setStatic(env.bl.type("net.badlion.clientcommon.hooks.f"), "Xk", 37); // past 0, as after a few seconds of play
      R.setStatic(FrameClock.class, "clientTicks", 37);
      // Both colour-mode clocks (db.eW(), the mod's ColorClock), 1.234 s of frames.
      Object clock = R.construct(env.bl.type("net.badlion.clientcommon.util.o"), new Class<?>[0]);
      R.set(env.instance, "kc", clock);
      for (int i = 0; i < 2; i++) {
        R.call(clock, "tick");
        blcosmetics.ColorClock.frameTick(Hooks.nanos());
        Hooks.millis += 1234;
      }
      d.mod = d.new ModSide();
      R.callStatic(env.type("VR"), "y", FOG[0], FOG[1], FOG[2], 1.0f); // bfk.java:1549: setupFog's colour, for FogColor
      // The FX programs' iTime clocks start when Badlion's aDZ / aDD load; the mod's start from the same moments.
      R.setStatic(FxShaders.class, "stripStart", R.getStatic(env.type("aEd"), "startTime"));
      R.setStatic(FxShaders.class, "dynamicStart", R.getStatic(env.type("aDZ"), "startTime"));
      R.setStatic(FxShaders.class, "itemStart", R.getStatic(env.type("aDD"), "startTime"));
      CosmeticGlint.viewerPremiumPlus = true;
      DiffItems.boot(env); // before any draw reaches aeq_0's stacks (the back bow's diamond sword, cards' swords)
      ItemCosmetics.systemTime = () -> Hooks.millis;
      env.minecraft.put("Ve", a -> Hooks.millis);
      // The item renderers' clocks (aes_0.ckr: when each was built or last drawn as an item): the mod's start when its
      // renderer is built here, Badlion's at its catalog load; both from Badlion's, as if built at the same moment.
      for (Map.Entry<?, ?> e : ((Map<?, ?>) R.getStatic(env.type("aEr"), "cxH")).entrySet()) {
        CosmeticType t = CosmeticType.valueOf(R.call(e.getKey(), "brw").toString());
        Object r = d.mod.renderer.items().renderer(new Equipped((int) R.call(e.getKey(), "brv"), t, null, null));
        if (r != null) R.set(r, "clock", R.get(e.getValue(), "ckr"));
      }
      // The mod's statics its menus and particles read (BadlionCosmetics holds them in the game).
      R.setStatic(blcosmetics.BadlionCosmetics.class, "catalog", d.mod.catalog);
      R.setStatic(blcosmetics.BadlionCosmetics.class, "renderer", d.mod.renderer);
      R.setStatic(blcosmetics.BadlionCosmetics.class, "binder", R.get(d.mod.renderer, "binder"));
      // The particle atlas (NJ / ParticleAtlas): both pack sprites on first use, so the layout follows use order; packed
      // here in one order on both sides, the same packer (PL / AtlasPacker) puts each sprite at the same UVs.
      Class<?> nj = env.type("NJ");
      for (String sprite : PARTICLE_SPRITES) R.callStatic(nj, "dk", sprite);
      GlRecorder.name((Integer) R.get(R.get(R.callStatic(nj, "QZ"), "aCE"), "aaS"), "particle atlas");
      GlRecorder.name(blcosmetics.render.particle.ParticleBridge.preload(d.assets, PARTICLE_SPRITES), "particle atlas");
      // The sheet NQ particles use: Badlion binds it as a resource (named by its path), the mod uploads it itself.
      GlRecorder.name(blcosmetics.render.particle.ParticleBridge.sheet(), "res:minecraft:blc/textures/slideout/emotes/mc-particles.png");
    }
    return d;
  }

  ModSide mod;

  /** Every sprite Badlion's particles load ({@code NJ.dk} call sites), in name order. */
  private static final List<String> PARTICLE_SPRITES = List.of("blur", "bubble_boots", "bubble_boots_pop", "fire", "fire_boots",
      "flower_pixel_1", "flower_pixel_2", "flower_pixel_3", "heart_dot", "heart_double_dot", "heart_pixel", "lightning_boots",
      "lightning_boots_bolt", "lightning_boots_cloud", "money", "moon_smoke_1", "moon_smoke_2", "moon_star_1", "moon_star_2",
      "skull_fire", "skull_smoke", "snow", "snowflake", "sun_square", "water_drop", "water_splash",
      "sonic_boom_0", "sonic_boom_1", "sonic_boom_2", "sonic_boom_3", "sonic_boom_4", "sonic_boom_5", "sonic_boom_6", "sonic_boom_7",
      "sonic_boom_8", "sonic_boom_9", "sonic_boom_10", "sonic_boom_11", "sonic_boom_12", "sonic_boom_13", "sonic_boom_14", "sonic_boom_15");

  private void compare(Report r, BadlionDiff.Args args) throws Exception {
    Map<?, ?> registry = (Map<?, ?>) R.get(cosmetics, "registeredCosmetics");
    List<Object[]> entries = new ArrayList<>();
    for (Map.Entry<?, ?> e : registry.entrySet()) {
      Object key = e.getKey();
      entries.add(new Object[] {R.call(key, "brw").toString(), (int) R.call(key, "brv")});
    }
    entries.sort(Comparator.comparing((Object[] o) -> (String) o[0]).thenComparing(o -> (Integer) o[1]));
    r.count("catalog entries", entries.size());
    for (Object[] e : entries) {
      String type = (String) e[0];
      int id = (Integer) e[1];
      String where = type + " " + id;
      if (!args.asset(type + "#" + id + "#")) continue; // asset=HAT#159# picks one
      CosmeticType mt;
      try {
        mt = CosmeticType.valueOf(type);
      } catch (IllegalArgumentException ex) {
        r.diff("cosmetic types", type + " is unknown to the mod");
        continue;
      }
      if (mod.catalog.def(mt, id) == null) {
        r.diff("catalog", where + " is missing from the mod's catalog");
        continue;
      }
      boolean first = true, drewAny = false;
      for (Scenario s : SCENARIOS) {
        if (!s.appliesTo(type, mod.catalog.def(mt, id).allowChroma)) continue;
        List<GlRecorder.Draw> bd, md;
        try {
          settings(s);
          int warmups = first ? 8 : 2;
          first = false;
          bd = badlion(type, id, s, warmups);
          md = mod.draw(mt, id, s, warmups);
        } catch (Exception | LinkageError ex) {
          r.diff("harness error: " + ex, where + " " + s.name());
          if (Report.DUMP) ex.printStackTrace();
          break;
        }
        if (bd.isEmpty() && md.isEmpty()) {
          r.count("draws neither side makes (" + type + ")");
          continue;
        }
        drewAny = true;
        long n = Draws.compare(r, type, where + " " + s.name(), bd, md, Draws.Options.ALL);
        r.count("triangles", n);
        r.count("cosmetic × state draws");
        if (n == 0) break; // one report per cosmetic
      }
      if (!drewAny) neverDrawn.computeIfAbsent(type + ": " + whyNeverDrawn(mt, id), k -> new ArrayList<>()).add(id);
    }
    // Audit 6 H6: entries neither side draws in any scenario, by reason, so "neither draws" can't hide a broken one.
    for (Map.Entry<String, List<Integer>> e : new TreeMap<>(neverDrawn).entrySet()) {
      r.count("never drawn by either side: " + e.getKey(), e.getValue().size());
      r.note("Never drawn by either side, " + e.getKey() + ": " + e.getValue());
      if (e.getKey().endsWith(UNEXPLAINED)) r.diff("never drawn", e.getKey() + " " + e.getValue());
    }
  }

  private final Map<String, List<Integer>> neverDrawn = new HashMap<>();
  private static final String UNEXPLAINED = "no reason found";

  /**
   * Why an entry draws in no player scenario: its type draws elsewhere, it has no model, or its files are missing.
   * Nametag and Tab icons aren't compared anywhere: their placement deliberately follows the Lunar mod's layout, not
   * Badlion's (the user's choice, stage 10; see Icons and DESIGN.md "Nametag and Tab icons").
   */
  private String whyNeverDrawn(CosmeticType t, int id) {
    switch (t) {
      case SPRAY, EMOTE, INSIDER_NAMETAG_ICON, BLC_NAMETAG_ICON, SUPPORTER_PASS_ICON, INSIDER_NAMETAG_BORDER, INSIDER_NAMETAG_MESSAGE,
           HD_SKIN, SWORD, PROJECTILE -> { return "drawn elsewhere (world, name tag, item or menu paths)"; }
      default -> {}
    }
    Catalog.Def def = mod.catalog.def(t, id);
    if (def != null && !def.hasModel) return "no model (hasModel false)";
    if (t == CosmeticType.AURA || t == CosmeticType.BOOTS) // particle cosmetics (particleSupplier, ParticleCatalog)
      return "particles only (spawned, not drawn by the dispatch; see Integration)";
    if (t != CosmeticType.CAPE && t != CosmeticType.SHIELD && t != CosmeticType.PET && t != CosmeticType.PLAYER_PET && def != null
        && mod.catalog.model(def) == null) return "no model in models.json for its modelName";
    if (def != null && mod.models.isMd5(def)) {
      // aDM.a (aDM.java:72-92, 127-131) loads the entry and every sub-model as <dir><entry>/<sub>.md5mesh; one missing
      // file throws out of ahm_0.lK (a null stream into InputStreamReader), so the cosmetic is never marked loaded and
      // aDH.a (aDH.java:72) never draws it. deviltail_v2 lists its .md5anim files as sub-models (audit 7 M2).
      Catalog.ModelDef md = mod.catalog.model(def);
      if (md != null && md.subModels != null)
        for (Catalog.ModelDef part : md.subModels) {
          String path = blcosmetics.render.Md5Cosmetics.modelDir(t) + md.modelName + "/" + part.modelName + ".md5mesh";
          if (!assets.exists(path)) return "an MD5 sub-model with no mesh file (" + part.modelName + ".md5mesh): aDM's loader throws and never marks it loaded";
        }
    }
    if (t == CosmeticType.CAPE && id <= 1) return "the vanilla cape slot (ids 0-1)";
    if (t == CosmeticType.BOW) return "a held item; on the back only with location BACK";
    String base = Binder.basePath(def);
    if (base == null || !assets.exists(CosmeticTextures.ROOT + base)) return "no texture file";
    return UNEXPLAINED;
  }

  // ---- Loadouts (audit 6 H2) ----

  /**
   * Whole loadouts, as a player wears them: type, id, and the item's global data. The first is the audit's nine-item
   * loadout; the second carries the three shader cosmetics (cape 891, shield 250, bandana 345); the third has two items
   * on the back and a left arm band.
   */
  static final String[][][] LOADOUTS = {
      {{"CAPE", "313", "{}"}, {"WINGS", "8", "{}"}, {"HAT", "18", "{}"}, {"BANDANA", "345", "{}"}, {"SHIELD", "2", "{}"},
          {"BOOTS", "1", "{}"}, {"PET", "1", "{}"}, {"PLAYER_PET", "1", "{}"}, {"ARM_BAND", "3", "{}"}},
      {{"CAPE", "891", "{}"}, {"SHIELD", "250", "{}"}, {"BANDANA", "345", "{}"}, {"AURA", "1", "{}"}, {"TAIL", "108", "{}"},
          {"BELT", "1", "{}"}, {"MASK", "64", "{}"}, {"BACK", "1", "{}"}},
      {{"CAPE", "147", "{\"cloakRenderType\":\"CURVED_RECTANGLE\",\"shoulders\":true}"}, {"WINGS", "1", "{}"}, {"HAT", "2", "{}"},
          {"BOOTS", "3", "{}"}, {"BOW", "3", "{\"location\":\"BACK\"}"}, {"SHIELD", "5", "{\"location\":\"BACK\"}"}, {"AURA", "2", "{}"},
          {"ARM_BAND", "1", "{}"}}};

  /**
   * Each loadout, in order and reversed, for a few wearers: both sides draw it twice in a row from one start state (the
   * second dispatch sees what the first left, as the next player in a frame does), then the GL state left behind is
   * compared ({@link GlRecorder#endState}), the state Minecraft's next draw starts from.
   */
  void loadouts(Report r) throws Exception {
    Scenario[] wearers = {STANDING, SCENARIOS.get(1), SCENARIOS.get(2), ARMOUR};
    for (String[][] loadout : LOADOUTS)
      for (boolean reversed : new boolean[] {false, true}) {
        List<String[]> items = new ArrayList<>(List.of(loadout));
        if (reversed) Collections.reverse(items);
        String label = (reversed ? "reversed " : "") + items.stream().map(i -> i[0] + " " + i[1]).toList();
        for (Scenario s : wearers) {
          settings(s);
          worn = s;
          List<Object> bl = new ArrayList<>();
          List<Equipped> md = new ArrayList<>();
          for (String[] i : items) {
            Scenario per = s.with("loadout", Set.of(i[0]), false, "{}", i[2]);
            bl.add(item(i[0], Integer.parseInt(i[1]), per));
            md.add(mod.item(CosmeticType.valueOf(i[0]), Integer.parseInt(i[1]), per));
          }
          Object ada = ada(s);
          RenderContext c = mod.context(s);
          for (int w = 0; w < 8; w++) { // first draws start the loads on both sides
            drawBadlion(bl, ada, s);
            mod.drawMod(md, c, s);
            Direct.flush();
          }
          pass.enter(blGl, Pass.MOD);
          R.set(matrices, "cBt", 0);
          Method dispatch = R.method(cosmetics.getClass(), "a", List.class, env.type("aDa"), env.type("Wb"));
          // Each player's render starts with vanilla's LivingEntityRenderer.render (bfl.p(): disableCull) on both sides.
          for (int n = 0; n < 2; n++) {
            R.callStatic(env.mc("bfl"), "p");
            R.invoke(dispatch, cosmetics, new ArrayList<>(bl), ada, blModel(s));
          }
          List<GlRecorder.Draw> bd = new ArrayList<>(GlRecorder.draws);
          String bEnd = withoutCull(GlRecorder.endState());
          pass.enter(blGl, Pass.MOD);
          c.model = modelFor(s);
          for (int n = 0; n < 2; n++) {
            net.minecraft.client.render.platform.GlStateManager.disableCull();
            mod.renderer.renderPreview(c, md);
          }
          List<GlRecorder.Draw> mdr = new ArrayList<>(GlRecorder.draws);
          String mEnd = withoutCull(GlRecorder.endState());
          String where = label + " " + s.name();
          r.count("triangles", Draws.compare(r, "loadout", where, bd, mdr, Draws.Options.ALL));
          if (!bEnd.equals(mEnd)) r.diff("loadout: state left behind", where + ": Badlion {" + bEnd + "} mod {" + mEnd + "}");
          r.count("loadout × wearer sequences");
        }
      }
  }

  /**
   * The end state without face culling: the mod turns GL_CULL_FACE off after a player's cosmetics (DESIGN, stage 2
   * audit L1: layers other mods add after the cape slot inherit it), where Badlion leaves it as its last cosmetic set
   * it. Vanilla's player render turns culling back on as it finishes, so only those added layers see the difference.
   */
  static String withoutCull(String endState) {
    return endState.replaceAll("2884(, )?", "").replaceAll(" cull=[0-9a-f]+/[0-9a-f]+", "");
  }

  // ---- Badlion ----

  /** Badlion's cosmetic manager, booted once per run (shared with {@link DiffFrames}). */
  static Object cosmetics(Env env) throws Exception {
    if (env.cosmetics == null) {
      DiffRender d = new DiffRender();
      d.env = env;
      d.assets = env.modAssets();
      d.bootBadlion();
      env.cosmetics = d.cosmetics;
      env.render = d;
    }
    return env.cosmetics;
  }

  private void bootBadlion() throws Exception {
    // db.getWrapper() (dh) → getActiveModProfile() (Ym) → getBetterframesConfig(): Badlion's settings at their defaults.
    Object profile = R.allocate(env.type("Ym"));
    R.set(profile, "betterframesConfig", R.construct(env.type("dF"), new Class<?>[0]));
    R.set(profile, "replay", R.allocate(env.type("agg"))); // the Replay module, idle (no recording)
    R.set(env.instance, "jC", R.allocate(env.type("aP"))); // db.fC(), the replay player: not playing (ayw() false)
    R.set(profile, "fullbright", R.allocate(env.bl.type("net.badlion.clientcommon.mods.render.aL"))); // Fullbright, off
    // The Skins mod (Mini Me's wear layers, afx_0.a): off, as by default.
    java.lang.reflect.Field skins = null;
    for (Class<?> k = profile.getClass(); k != null && skins == null; k = k.getSuperclass())
      for (java.lang.reflect.Field f : k.getDeclaredFields()) if (f.getName().equals("skinsMod")) skins = f;
    if (skins != null) R.set(profile, "skinsMod", R.allocate(skins.getType()));
    Map<String, java.util.function.Function<Object[], Object>> wrapper = new HashMap<>();
    wrapper.put("getActiveModProfile", a -> profile);
    // Wrapper.loadResource(avif, info), the native AVIF decoder (the particle atlas, NJ.dl): the file's size into info
    // and blank frames (pixels aren't compared; the atlas is a named texture).
    wrapper.put("loadResource", a -> {
      java.nio.ByteBuffer in = ((java.nio.ByteBuffer) a[0]).duplicate();
      if (in.position() > 0) in.flip(); // j.i(stream) leaves the file before the position (the native reads by address)
      byte[] bytes = new byte[in.remaining()];
      in.get(bytes);
      try {
        int[] size = blcosmetics.avif.AvifBridge.size(bytes);
        R.set(a[1], "width", size[0]);
        R.set(a[1], "height", size[1]);
        java.nio.ByteBuffer[] frames = new java.nio.ByteBuffer[blcosmetics.avif.AvifBridge.frames(bytes)];
        for (int i = 0; i < frames.length; i++) frames[i] = java.nio.ByteBuffer.allocate(size[0] * size[1] * 4);
        return frames;
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    });
    wrapper.put("deleteResource", a -> null);
    // Wrapper.getPermissions(): a premium+ viewer, so capes with glint data draw their glint (aCV.brp); the mod's
    // viewer flag matches (DiffRender.ready).
    java.util.List<String> permissions = new java.util.ArrayList<>(java.util.List.of("premiumplus"));
    wrapper.put("getPermissions", a -> permissions);
    R.set(env.instance, "ka", env.proxy(env.type("dh"), wrapper));
    // db.fI() (yQ, the menu manager): no menu open (Ab() peeks an empty stack).
    Object menus = R.allocate(env.type("yQ"));
    R.set(menus, "UH", new ArrayDeque<>());
    R.set(menus, "UG", new java.util.concurrent.CopyOnWriteArrayList<>());
    R.set(env.instance, "kz", menus);
    // db.getActiveModProfile() goes through the mod profile manager (YD) to the same profile.
    Object profiles = R.allocate(env.type("YD"));
    R.set(profiles, "aRz", profile);
    R.set(env.instance, "kQ", profiles);
    // The world (db.minecraft.kA()) comes with the wearer (ready()); in menus it's absent (aDD.b then forces fullbright).
    // The entity's lightmap coordinate (aF.cGe, set by Badlion's entity render) and the lightmap texture (aF.cGd).
    Class<?> af = env.bl.type("net.badlion.clientcommon.util.aF");
    R.setStatic(af, "cGd", GlRecorder.named("lightmap"));
    Object coords = R.getStatic(af, "cGe");
    R.set(coords, "x", LIGHT & 0xFFFF);
    R.set(coords, "y", LIGHT >> 16);
    blGl = Pass.badlion(env);
    // db.minecraft.UN(), the texture manager: q(WK) binds a resource location's texture (both sides name it "res:<domain>:<path>").
    Map<String, java.util.function.Function<Object[], Object>> textureManager = new HashMap<>();
    textureManager.put("q", a -> {
      R.callStatic(env.mc("bfl"), "i", GlRecorder.named("res:" + R.call(a[0], "aiu") + ":" + R.call(a[0], "ait")));
      return null;
    });
    Object tm = env.proxy(env.type("VC"), textureManager);
    env.minecraft.put("UN", a -> tm);
    matrices = R.getStatic(af, "cFX");
    // db.minecraft.US(), the game timer: the render partial tick (akf) is the scenario's, 0.
    Map<String, java.util.function.Function<Object[], Object>> timer = new HashMap<>();
    timer.put("akf", a -> 0.0f);
    Object timerProxy = env.proxy(env.type("XC"), timer);
    env.minecraft.put("US", a -> timerProxy);
    // Badlion's texture registry, db.jl (cC, allocated: its maps only). Registering a key (j.a(key, path, ...)) marks it
    // registered (the cCE sentinel in cCJ) and, when the file exists, holds its frames (cCK, a dx of named ids), as a
    // finished load would; binds then run through j's own lZ/mb/mc/ma/md.
    Class<?> j = env.bl.type("net.badlion.clientcommon.util.j");
    Object registry = R.allocate(env.type("cC"));
    Map<Object, Object> loaded = new ConcurrentHashMap<>(), marks = new ConcurrentHashMap<>();
    R.set(registry, "cCJ", marks);
    R.set(registry, "cCK", loaded);
    R.setStatic(env.client, "jl", registry);
    Object sentinel = R.getStatic(j, "cCE");
    Class<?> info = env.bl.type("net.badlion.clientcommon.util.j$a");
    Hooks.overrides.put("blTextureRegister", a -> {
      String key = (String) a[1], path = (String) a[2];
      marks.put(key, sentinel);
      String file = path.substring(path.indexOf("cosmetics/") + 10);
      int n = frames(file);
      if (n > 0) {
        int[] ids = new int[n];
        for (int i2 = 0; i2 < n; i2++) ids[i2] = GlRecorder.named(file + "#" + i2);
        loaded.put(key, R.construct(env.type("dx"), new Class<?>[] {int[].class, info}, ids, R.construct(info, new Class<?>[] {int.class, int.class}, 64, 64)));
      }
      return key;
    });
    cosmetics = R.construct(env.type("aCY"), new Class<?>[0]);
    R.set(env.instance, "kd", cosmetics);
    R.call(cosmetics, "load");
    Direct.flush();
    R.call(cosmetics, "fw");
  }

  /** The frame count of a cosmetic texture (relative to {@code cosmetics/}), 0 when the file doesn't exist. */
  private int frames(String file) {
    return frameCounts.computeIfAbsent(file, f -> {
      try {
        Optional<byte[]> b = assets.read(CosmeticTextures.ROOT + f);
        return b.isEmpty() ? 0 : AvifBridge.frames(b.get());
      } catch (Exception e) {
        return 0;
      }
    });
  }

  private final Map<Boolean, Object> blModels = new HashMap<>();

  /** Both sides' settings at Badlion's defaults, then the scenario's changes. */
  private void settings(Scenario s) {
    Object config = R.get(R.get(R.get(env.instance, "kQ"), "aRz"), "betterframesConfig");
    Method set = R.method(R.get(config, "showCloaks").getClass(), "setValue", boolean.class); // MutableBoolean.setValue
    String[][] toggles = {{"showCloaks", "showCloaks"}, {"showWings", "showWings"}, {"showShield", "showShield"}, {"showHats", "showHats"},
        {"showPets", "showPets"}, {"showBoots", "showBoots"}, {"showItemCosmetics", "showItemCosmetics"},
        {"headCosmeticsWithHelmet", "headCosmeticsWithHelmet2"}};
    for (String[] t : toggles) {
      boolean on = !Boolean.FALSE.equals(s.settings().get(t[0]));
      R.invoke(set, R.get(config, t[1]), on);
      R.setStatic(BadlionConfig.class, t[0], on);
    }
    double wings = ((Number) s.settings().getOrDefault("wingsScale", 5.0)).doubleValue();
    Object scaling = R.get(config, "wingsScaling");
    R.invoke(R.method(scaling.getClass(), "setValue", double.class), scaling, wings);
    BadlionConfig.wingsScale = (float) wings;
  }

  /** Wearer motion, as {@code ap_2.a(ada, bet, f)} interpolates it and the mod's {@code RenderContext.of} copies it. */
  record Motion(double capeDx, double capeDy, double capeDz, float bodyYaw, float bob, double walk, double motionX, double motionY,
                double motionZ, float prevBodyYaw, float headYaw, float pitch) {
    static final Motion REST = new Motion(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    void apply(Object ada) {
      R.call(ada, "a", capeDx, capeDy, capeDz, bodyYaw, bob, walk, motionX, motionY, motionZ, prevBodyYaw, bodyYaw, headYaw, pitch);
    }

    void apply(RenderContext c) {
      c.capeDx = capeDx; c.capeDy = capeDy; c.capeDz = capeDz;
      c.bodyYaw = bodyYaw; c.bob = bob; c.walk = walk;
      c.motionX = motionX; c.motionY = motionY; c.motionZ = motionZ;
      c.headYaw = headYaw; c.pitch = pitch;
    }
  }

  /** Badlion's item (aCV) for a scenario, as Badlion receives one (aBx.L parses a cape's global data into its settings). */
  Object item(String type, int id, Scenario s) {
    Class<?> json = env.bl.type("com.google.gson.JsonObject"), parser = env.bl.type("com.google.gson.JsonParser");
    Object p = R.construct(parser, new Class<?>[0]);
    Object data = R.call(R.call(p, "parse", s.data()), "getAsJsonObject"), global = R.call(R.call(p, "parse", s.global()), "getAsJsonObject");
    Object aCV = R.construct(env.type("aCV"), new Class<?>[] {int.class, env.type("aNI"), json, json},
        id, R.enumValue(env.type("aNI"), type), data, global);
    R.call(lookup, "L", aCV); // aCY.java:311/671 and the lookup thread
    return aCV;
  }

  /** Badlion's render data for a wearer (aDa), filled as ap_2.a(bet, bl) fills it, in the world. */
  Object ada(Scenario s) {
    return R.construct(env.type("aDa"), new Class<?>[] {env.type("UQ"), String.class, boolean.class, boolean.class, boolean.class,
        boolean.class, boolean.class, boolean.class, boolean.class, boolean.class, boolean.class, boolean.class},
        wearer, SKIN, s.sneaking(), s.boots(), s.legs(), s.chest(), s.helmet(), s.slim(), false, false, s.emote() != null, true);
  }

  /**
   * Badlion's emote wrapper for a scenario mid-emote ({@code p}, over an emote controller {@code o} allocated with only
   * its model {@code cm}): the default or slim model's armature posed at the action's frame as {@code o.a(bln, bet, ...)}
   * poses it (bones reset, {@code ew.a(armature, partial)}, skin matrices {@code eB.kh()}).
   */
  private Object emoteWrapper(Scenario s) {
    Object ek = DiffEmotes.emotes(env), model = R.get(ek, s.slim() ? "oQ" : "oP");
    Object data = R.get(model, "oY"), arm = ((Map<?, ?>) R.get(data, "qb")).get("Armature");
    for (Object b : (List<?>) R.get(arm, "pG")) R.call(b, "reset");
    Object player = R.construct(env.type("ew"), new Class<?>[] {env.type("ez")}, ((Map<?, ?>) R.get(data, "qa")).get(s.emote()));
    R.set(player, "pt", s.emoteTime());
    R.call(player, "a", arm, 0.0f);
    Object[] skin = (Object[]) R.get(arm, "pH");
    for (Object b : (List<?>) R.get(arm, "pG")) skin[(int) R.get(b, "index")] = R.call(b, "kh");
    Object controller = R.allocate(env.type("o"));
    R.set(controller, "cm", model);
    return R.construct(env.type("p"), new Class<?>[] {env.type("o")}, controller);
  }

  /** One recorded dispatch of Badlion's items for a wearer, on its posed model ({@code aCY.a(list, ada, aPF(bbr))}). */
  List<GlRecorder.Draw> drawBadlion(List<Object> items, Object ada, Scenario s) {
    Object model = blModels.computeIfAbsent(s.slim(), slim -> R.construct(env.mc("bbr"), new Class<?>[] {float.class, boolean.class}, 0.0f, slim));
    pose(model, s);
    Object wrapper = s.emote() != null ? emoteWrapper(s) : R.construct(env.type("aPF"), new Class<?>[] {env.mc("bbo")}, model);
    draw(R.method(cosmetics.getClass(), "a", List.class, env.type("aDa"), env.type("Wb")), new ArrayList<>(items), ada, wrapper);
    return new ArrayList<>(GlRecorder.draws);
  }

  /**
   * One cosmetic for a fresh wearer: the first draws register textures and start loads (OBJ meshes through aDD.buP, MD5
   * meshes and animations through aDM), as on Badlion's first frames, the loads finishing between draws
   * ({@link Direct#flush}); aDm.bun() starts one mesh's load per call (it stops at the first unloaded one), so an
   * animated OBJ needs a draw per frame file. Then one recorded draw.
   */
  private List<GlRecorder.Draw> badlion(String type, int id, Scenario s, int warmups) {
    worn = s;
    Object aCV = item(type, id, s), ada = ada(s);
    for (int i = 0; i < warmups; i++) {
      drawBadlion(List.of(aCV), ada, s);
      Direct.flush();
    }
    List<GlRecorder.Draw> out = drawBadlion(List.of(aCV), ada, s);
    if (Report.DUMP) System.out.println("  Badlion item " + type + " " + id + " " + s.name() + ": colour " + ((Enum<?>) R.call(R.call(aCV, "getModColor"), "bqV")).name()
        + " data " + R.call(aCV, "brx"));
    return out;
  }

  /** Badlion's model wrapper ({@code aPF} over {@code bbr}) posed for {@code s}, as the dispatch gets it. */
  Object blModel(Scenario s) {
    Object model = blModels.computeIfAbsent(s.slim(), slim -> R.construct(env.mc("bbr"), new Class<?>[] {float.class, boolean.class}, 0.0f, slim));
    pose(model, s);
    return R.construct(env.type("aPF"), new Class<?>[] {env.mc("bbo")}, model);
  }

  /** The mod's model for {@code s}, posed. */
  PlayerModel modelFor(Scenario s) {
    return modModel(s);
  }

  /** Both sides into the entity layer pass (Badlion's aF matrix mirror reset too). */
  void entityPass() {
    Pass.ENTITY.enter(blGl, Pass.MOD);
    R.set(matrices, "cBt", 0);
  }

  /** Both sides into the menu pass (Badlion's aF matrix mirror reset too). */
  void guiPass() {
    Pass.GUI.enter(blGl, Pass.MOD);
    R.set(matrices, "cBt", 0);
  }

  private void draw(Method dispatch, List<Object> list, Object ada, Object wrapper) {
    pass.enter(blGl, Pass.MOD);
    R.set(matrices, "cBt", 0); // aF's own matrix stack mirror, in case a failed draw left it pushed
    R.invoke(dispatch, cosmetics, list, ada, wrapper);
  }

  /** Copies the mod model's pose (vanilla setupAnimation) onto Badlion's bbr, part by part. */
  private void pose(Object bl, Scenario s) {
    PlayerModel m = modModel(s);
    String[][] parts = {{"e", "head"}, {"f", "hat"}, {"g", "body"}, {"h", "rightArm"}, {"i", "leftArm"}, {"j", "rightLeg"}, {"k", "leftLeg"}};
    for (String[] p : parts) copy(m, p[1], R.get(bl, p[0]));
    R.set(bl, "n", s.sneaking()); // isSneak
  }

  private static void copy(PlayerModel m, String field, Object part) {
    ModelPart src = (ModelPart) R.get(m, field);
    R.set(part, "c", src.x);
    R.set(part, "d", src.y);
    R.set(part, "e", src.z);
    R.set(part, "f", src.rotationX);
    R.set(part, "g", src.rotationY);
    R.set(part, "h", src.rotationZ);
  }

  // ---- the mod ----

  private final Map<Boolean, PlayerModel> modModels = new HashMap<>();
  private static final java.lang.invoke.MethodHandle HUMANOID_POSE;

  static {
    try {
      Class<?> h = net.minecraft.client.render.model.entity.HumanoidModel.class;
      HUMANOID_POSE = java.lang.invoke.MethodHandles.privateLookupIn(PlayerModel.class, java.lang.invoke.MethodHandles.lookup())
          .findSpecial(h, "setupAnimation", java.lang.invoke.MethodType.methodType(void.class, float.class, float.class, float.class,
              float.class, float.class, float.class, net.minecraft.entity.Entity.class), PlayerModel.class);
    } catch (ReflectiveOperationException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  /** The mod's model for {@code s}, posed by vanilla's setupAnimation. */
  private PlayerModel modModel(Scenario s) {
    PlayerModel m = modModels.computeIfAbsent(s.slim(), slim -> new PlayerModel(0.0f, slim));
    m.sneaking = s.sneaking();
    pose(m, s);
    return m;
  }

  /** HumanoidModel.setupAnimation (PlayerModel's adds only the wear layers and the cape pivot, from the entity). */
  static void pose(PlayerModel m, Scenario s) {
    try {
      HUMANOID_POSE.invoke(m, s.limbSwing(), s.limbAmount(), s.age(), s.headYaw(), s.headPitch(), 0.0625f, (net.minecraft.entity.Entity) null);
    } catch (Throwable t) {
      throw new IllegalStateException(t);
    }
  }

  final class ModSide {
    final Catalog catalog;
    final CosmeticRenderer renderer;
    final Models models;

    ModSide() throws Exception {
      // Vanilla's block and item registries (what Bootstrap.init registers first; its stats and recipes need Fabric's
      // access widening), for the cosmetics' item lookups.
      if (!net.minecraft.Bootstrap.isInitialized()) {
        R.setStatic(net.minecraft.Bootstrap.class, "initialized", true); // set first, as init() does
        net.minecraft.block.Block.init();
        net.minecraft.block.FireBlock.init();
        net.minecraft.item.Item.init();
      }
      // An unstarted Minecraft (allocated, not constructed) as Minecraft.getInstance(): not paused, no world.
      if (net.minecraft.client.Minecraft.getInstance() == null)
        R.setStatic(net.minecraft.client.Minecraft.class, "INSTANCE", R.allocate(net.minecraft.client.Minecraft.class));
      FrameClock.clock = Hooks::millis;
      // Its texture manager: every resource location already loaded, as the named texture "res:<namespace>:<path>";
      // binds deferred as Argentum 1.1.1+ defers them while the dirty-state section opens a capture (Argentum.Textures).
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      net.minecraft.client.render.texture.TextureManager tm = R.allocate(Argentum.Textures.class);
      R.set(tm, "textures", new HashMap<net.minecraft.resource.Identifier, net.minecraft.client.render.texture.Texture>() {
        @Override public net.minecraft.client.render.texture.Texture get(Object key) {
          net.minecraft.resource.Identifier id = (net.minecraft.resource.Identifier) key;
          return computeIfAbsent(id, k -> new NamedTexture("res:" + k.getNamespace() + ":" + k.getPath()));
        }
      });
      R.set(mc, "textureManager", tm);
      // Blank settings (no anaglyph), every skin layer shown (as Badlion's preview is told, DiffCards).
      net.minecraft.client.options.GameOptions options = R.allocate(net.minecraft.client.options.GameOptions.class);
      R.set(options, "playerModelParts", java.util.EnumSet.allOf(net.minecraft.client.render.model.PlayerModelPart.class));
      R.set(mc, "options", options);
      R.set(mc, "timer", R.allocate(R.field(net.minecraft.client.Minecraft.class, "timer").getType())); // partial tick 0
      R.set(mc, "tasks", new java.util.ArrayDeque<java.util.concurrent.FutureTask<?>>()); // executeTask queues (never run here)
      // A game renderer holding the fog colour (the FX programs' FogColor uniform); Badlion's side gets the same colour
      // through VR.y, as setupFog hands it over (DiffRender.ready).
      net.minecraft.client.render.GameRenderer gr = R.allocate(net.minecraft.client.render.GameRenderer.class);
      R.set(gr, "fogRed", FOG[0]);
      R.set(gr, "fogGreen", FOG[1]);
      R.set(gr, "fogBlue", FOG[2]);
      R.set(mc, "gameRenderer", gr);
      byte[] c = assets.read("blc/cosmetics/cosmetics.json").orElseThrow(), mj = assets.read("blc/cosmetics/models.json").orElseThrow();
      catalog = Catalog.parse(c, mj);
      CosmeticTextures textures = new CosmeticTextures(assets, null);
      namedTextures(textures);
      models = new Models(catalog, assets);
      renderer = new CosmeticRenderer(new Binder(catalog, textures), models, assets);
      // The mod's model and MD5 loaders run their tasks at once (Direct), like Badlion's here.
      R.set(models, "loader", Direct.INSTANCE);
      R.set(R.get(renderer, "md5"), "loader", Direct.INSTANCE);
    }

    /** Replaces the texture cache with one whose every file is loaded, its frames the named ids (see {@link #frames}). */
    private void namedTextures(CosmeticTextures textures) throws Exception {
      Class<?> ready = Class.forName("blcosmetics.render.CosmeticTextures$Ready"), missing = Class.forName("blcosmetics.render.CosmeticTextures$Missing");
      Constructor<?> readyC = ready.getDeclaredConstructor(CosmeticTextures.Frames.class), missingC = missing.getDeclaredConstructor();
      readyC.setAccessible(true);
      missingC.setAccessible(true);
      Map<String, Object> slots = new ConcurrentHashMap<>() {
        @Override public Object get(Object key) {
          return computeIfAbsent((String) key, path -> {
            int n = frames(path);
            try {
              if (n == 0) return missingC.newInstance();
              int[] ids = new int[n];
              for (int i = 0; i < n; i++) ids[i] = GlRecorder.named(path + "#" + i);
              // Particle sprites at their real size (the atlas packs by it); other files' size isn't used.
              int[] size = path.startsWith("particles/") ? AvifBridge.size(assets.read(CosmeticTextures.ROOT + path).orElseThrow()) : new int[] {64, 64};
              return readyC.newInstance(new CosmeticTextures.Frames(ids, size[0], size[1], 0x2600, 0x2600));
            } catch (ReflectiveOperationException | java.io.IOException e) {
              throw new IllegalStateException(e);
            }
          });
        }
      };
      R.set(textures, "slots", slots);
    }

    /** The mod's item for a scenario. */
    Equipped item(CosmeticType type, int id, Scenario s) {
      return new Equipped(id, type, com.google.gson.JsonParser.parseString(s.data()).getAsJsonObject(),
          com.google.gson.JsonParser.parseString(s.global()).getAsJsonObject());
    }

    /** The mod's render context for a wearer, in the world. */
    RenderContext context(Scenario s) {
      RenderContext c = new RenderContext(); // its own: the preview context is shared (afx_0.cyp)
      c.model = modModel(s);
      c.skinPath = SKIN;
      c.slim = s.slim();
      c.sneaking = s.sneaking();
      c.hatLayer = true; // the wearer bridge answers a(UV) with true
      c.inWorld = true;
      c.helmet = s.helmet();
      c.chest = s.chest();
      c.legs = s.legs();
      c.boots = s.boots();
      c.light = LIGHT;
      c.wearerFound = true; // Badlion's world lookup answers the wearer (at rest)
      return c;
    }

    /** One recorded dispatch of the mod's items for a wearer on its posed model. */
    List<GlRecorder.Draw> drawMod(List<Equipped> items, RenderContext c, Scenario s) throws java.io.IOException {
      c.model = modModel(s);
      c.emoting = s.emote() != null;
      c.bones = c.emoting ? DiffEmotes.modEmotes(env).posed(s.slim(), s.emote(), s.emoteTime()) : null;
      pass.enter(blGl, Pass.MOD);
      renderer.renderPreview(c, items);
      return new ArrayList<>(GlRecorder.draws);
    }

    List<GlRecorder.Draw> draw(CosmeticType type, int id, Scenario s, int warmups) throws java.io.IOException {
      Equipped e = item(type, id, s);
      RenderContext c = context(s);
      for (int i = 0; i < warmups; i++) {
        drawMod(List.of(e), c, s);
        Direct.flush();
      }
      return drawMod(List.of(e), c, s);
    }
  }
}
