package blcosmetics.diff;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.PlayerData;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.model.PlayerModelPart;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * The game-integration layer (audit 6 H1): both sides entered where a player's frame enters them, with a player entity
 * in motion and partial ticks other than 0, and the world particles that come out compared.
 * <ul>
 *   <li>Badlion: {@code ap_2.renderCosmetic(bln, bet, limb, amount, partial, age, yaw, pitch, scale, model)}
 *       (ap_2.java:41-73, from the cape layer {@code bkp}): its own {@code ada} per player ({@code ap_2.a(bet, bl)}), the
 *       motion interpolation with the first-frame-of-a-tick rule ({@code ap_2.a(ada, bet, f)}), the particle pose
 *       ({@code ada.a(wb, x, y, z, f)}) and the list from the lookup cache ({@code aCY.H(uuid)}). The player is Badlion's
 *       {@code bet}, a subclass built here whose state methods (sneaking, invisible, armour, skin, on fire, light) answer
 *       from the scenario and whose fields are set as the game sets them; its entity bridge is Badlion's own
 *       {@code aov_0}.</li>
 *   <li>The mod: {@code BadlionCosmetics.renderCosmetics(player, renderer, partial)}, the body of {@code CapeLayerMixin},
 *       with {@code RenderContext.of}, {@code Emitters.beginPlayer}/{@code PlayerPose.update} and the list from
 *       {@code CosmeticLookup}. The player is a {@code RemoteClientPlayerEntity} test double answering the same state.</li>
 * </ul>
 * Each frame both draws are compared, then each side's world particle list ({@code afj_0.particles} /
 * {@code ParticleManager}): count, positions, sizes, colours and the lightmap coordinate each captured. Particles tick
 * between frames; each side reads its own copy of one seeded stream.
 *
 * <p>Badlion is entered through its cape layer {@code bkp.a} (bkp.java:15-17, the 9-argument {@code ap_2.renderCosmetic}
 * with {@code new aPF(bln.g())}); the mod through {@code CapeLayerMixin}'s body followed, when it doesn't cancel, by
 * vanilla's own {@code CapeLayer.render} (the method that mixin injects into, here without the injection: mixins
 * aren't applied in this JVM). Three {@link Mode}s (audit 7 M1, M3): another player (the lookup cache), your own player
 * ({@code ave.h}, {@code aCY.bse()} / the account's list, given in a reply order that isn't type order), and a player
 * with a vanilla cape ({@code bet.a()} and {@code k()} answering, so {@code ap_2}'s fallback, ap_2.java:63-74, and
 * vanilla's cape layer both run when no Badlion cape drew).
 */
final class DiffIntegration implements BadlionDiff.Comparison {
  @Override public String name() { return "Integration"; }

  /** A player as the game holds it; {@code partials}: the frames drawn per tick. */
  record State(String name, double[] pos, double[] last, double[] cape, double[] lastCape, float bodyYaw, float lastBodyYaw,
               float headYaw, float lastHeadYaw, float pitch, float lastPitch, float bob, float lastBob, float walk, float lastWalk,
               double[] velocity, boolean sneaking, boolean[] armour, boolean slim, boolean onFire, boolean invisible, int light,
               float[] partials, DiffRender.Scenario pose) {}

  private static final int LIGHT = DiffRender.LIGHT;
  private static final State[] STATES = {
      new State("walking north-east, partial 0.37 then 0.81", new double[] {10.3, 64.0, -5.2}, new double[] {10.0, 64.0, -5.0},
          new double[] {9.9, 64.1, -4.8}, new double[] {9.6, 64.15, -4.6}, 30, 25, 45, 40, -10, -12, 0.1f, 0.08f, 3.3f, 3.1f,
          new double[] {0.3, 0.0, -0.2}, false, new boolean[4], false, false, false, LIGHT, new float[] {0.37f, 0.81f},
          DiffRender.SCENARIOS.get(1)),
      new State("sneaking in full armour, slim, partial 0.5", new double[] {-2.0, 70.0, 3.0}, new double[] {-2.05, 70.0, 3.02},
          new double[] {-2.2, 70.3, 3.1}, new double[] {-2.25, 70.32, 3.15}, -120, -118, -100, -104, 25, 24, 0.02f, 0.03f, 8.0f, 7.95f,
          new double[] {-0.05, 0.0, 0.02}, true, new boolean[] {true, true, true, true}, true, false, false, LIGHT, new float[] {0.5f, 0.92f},
          DiffRender.SCENARIOS.get(4)),
      new State("standing, burning, partial 0.13", new double[] {0.5, 65.0, 0.5}, new double[] {0.5, 65.0, 0.5},
          new double[] {0.5, 65.0, 0.5}, new double[] {0.5, 65.0, 0.5}, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
          new double[3], false, new boolean[4], false, true, false, 0xF000F0, new float[] {0.13f, 0.64f}, DiffRender.STANDING),
      new State("invisible", new double[] {0.5, 65.0, 0.5}, new double[] {0.5, 65.0, 0.5}, new double[] {0.5, 65.0, 0.5},
          new double[] {0.5, 65.0, 0.5}, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, new double[3], false, new boolean[4], false, false, true, LIGHT,
          new float[] {0.4f}, DiffRender.STANDING)};

  /** The cosmetics worn: the audit's loadout and the particle ones (cape particles, MD5 hat/cape/wings/pets, boots, auras). */
  private static final String[][][] WORN = {
      {{"CAPE", "313"}, {"WINGS", "8"}, {"HAT", "288"}, {"BANDANA", "345"}, {"SHIELD", "2"}, {"BOOTS", "1"}, {"PET", "1"},
          {"PLAYER_PET", "1"}, {"ARM_BAND", "3"}},
      {{"CAPE", "891"}, {"AURA", "1"}, {"BOOTS", "4"}, {"HAT", "18"}},
      {{"CAPE", "147"}, {"AURA", "2"}, {"BOOTS", "7"}, {"PET", "95"}},
      // particle wings (aFt from the OBJ wings aFR) and the two pets whose driver spawns particles (aFq: NP, Ow)
      {{"WINGS", "89"}, {"PET", "19"}}, {{"WINGS", "108"}, {"PET", "70"}},
      // pet 95 with its "Draw Katana" emote started (ada.lx / RenderContext.petEmote), as the Pet Emote keybind does
      {{"PET", "95", "Draw Katana"}}};

  /** Whose list a frame draws and what follows the cosmetics in the cape layer. */
  enum Mode { LOOKUP, SELF, VANILLA_CAPE }

  /** The vanilla cape both sides bind in {@link Mode#VANILLA_CAPE} ("res:minecraft:diff/cape.png"). */
  private static final String CAPE = "diff/cape.png";

  private static final int FRAMES = 24;
  private State current;
  /** {@code bet.a()} / {@code hasInfo()} and a cape location: the player has a vanilla cape. */
  private boolean capeOn;
  private UUID uuid = new UUID(0x1234567890ab4cdeL, 0x8123456789abcdefL);

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`ap_2.renderCosmetic` (`ap_2.a(bet, bl)`, `ap_2.a(ada, bet, f)`, `ada.a(wb, x, y, z, f)`, `aCY.H`), `afj_0` particles",
        "`BadlionCosmetics.renderCosmetics` (`CapeLayerMixin`), `RenderContext.of`, `Emitters.beginPlayer`, `CosmeticLookup`, `ParticleManager`");
    DiffRender d = DiffRender.ready(env);
    // Another player is a bet; your own is a bew (ave.h's type), with the same answers
    Object blOther = blPlayer(env, "bet"), blSelf = blPlayer(env, "bew");
    answer(env);
    // the mod's other player is a remote player; your own is Minecraft.player's type (PlayerPose's sneak drop reads it,
    // as Badlion's ada.a reads db.minecraft.UQ(), ada_0.java:250)
    FakePlayer modOther = R.allocate(FakePlayer.class);
    FakeSelf modSelf = R.allocate(FakeSelf.class);
    for (Fake f : new Fake[] {modOther, modSelf}) {
      f.init(() -> current, () -> capeOn);
      R.set(f, "uuid", uuid);
    }
    Object cosmetics = DiffRender.cosmetics(env);
    Object cache = R.call(cosmetics, "bsb");
    PlayerRenderer renderer = R.allocate(PlayerRenderer.class);
    // vanilla's cape layer binds through the renderer's dispatcher (EntityRenderer.bindTexture)
    net.minecraft.client.render.entity.EntityRenderDispatcher dispatcher = R.allocate(net.minecraft.client.render.entity.EntityRenderDispatcher.class);
    dispatcher.textureManager = net.minecraft.client.Minecraft.getInstance().getTextureManager();
    R.set(renderer, "dispatcher", dispatcher);
    net.minecraft.client.render.entity.layer.CapeLayer capeLayer = new net.minecraft.client.render.entity.layer.CapeLayer(renderer);
    Object timer = R.get(net.minecraft.client.Minecraft.getInstance(), "timer");
    float[] partialNow = {0};
    Map<String, java.util.function.Function<Object[], Object>> t = new HashMap<>();
    t.put("akf", a -> partialNow[0]);
    Object timerProxy = env.proxy(env.type("XC"), t);
    env.minecraft.put("US", a -> timerProxy);
    // The render manager (ave.af() = ave.aa) answering the player's renderer (biu.a(pk): skinMap by skin type, biu.java:
    // 118-125), whose main model (bjl.f) is the frame's posed model: the wing particles (aFt) read the model through it.
    Object renderManager = R.allocate(env.mc("biu"));
    Object playerRenderer = R.allocate(env.mc("bln"));
    R.set(renderManager, "l", new HashMap<>(Map.of("default", playerRenderer, "slim", playerRenderer)));
    R.set(renderManager, "m", playerRenderer);
    R.set(env.game, "aa", renderManager);
    // Badlion's cape layer on that renderer (bkp.a -> ap_2.renderCosmetic(bln, bet, ...), bkp.java:15-17)
    Object blLayer = R.construct(env.mc("bkp"), new Class<?>[] {env.mc("bln")}, playerRenderer);
    Method layerRender = R.method(env.mc("bkp"), "a", env.mc("bet"), float.class, float.class, float.class, float.class,
        float.class, float.class, float.class);
    // The vanilla-cape fallback binds through a real texture manager (apl_0 over bmj, ap_2.java:67) whose every location
    // is the named texture "res:<domain>:<path>", as the other side's.
    Object bmj = R.allocate(env.mc("bmj"));
    R.set(bmj, "b", new HashMap<Object, Object>() {
      @Override public Object get(Object key) {
        return computeIfAbsent(key, k -> env.proxy(env.mc("bmk"), Map.of("b", a -> GlRecorder.named("res:" + R.call(k, "b") + ":" + R.call(k, "a")))));
      }
    });
    Object apl = R.construct(env.type("aPl"), new Class<?>[] {env.mc("bmj")}, bmj);
    Object blParticles = R.getStatic(env.type("db"), "jt"); // db.jt = new aFj() at start-up (db_2.java:443)
    if (blParticles == null) R.setStatic(env.type("db"), "jt", blParticles = R.construct(env.type("aFj"), new Class<?>[0]));
    Class<?> pm = Class.forName("blcosmetics.render.particle.ParticleManager");
    Object ownOriginal = R.get(cosmetics, "csP");
    java.util.function.Function<Object[], Object> tm = env.minecraft.get("UN");
    for (Mode mode : Mode.values())
    for (String[][] worn : WORN)
      for (State s : STATES) {
        // the sneaking vanilla cape is the documented N13d difference (WaveyCapes owns that cape in OneClient)
        if (mode == Mode.VANILLA_CAPE && s.sneaking) continue;
        current = s;
        capeOn = mode == Mode.VANILLA_CAPE;
        Object blPlayer = mode == Mode.SELF ? blSelf : blOther;
        Fake modPlayer = mode == Mode.SELF ? modSelf : modOther;
        net.minecraft.client.entity.living.player.ClientPlayerEntity modEntity = (net.minecraft.client.entity.living.player.ClientPlayerEntity) modPlayer;
        String label = mode + " " + Arrays.stream(worn).map(i -> i[0] + " " + i[1]).toList() + ", " + s.name;
        // the lists: Badlion's lookup cache (aCY.H) and the mod's (CosmeticLookup), the same items
        List<Object> bl = new ArrayList<>();
        List<Equipped> md = new ArrayList<>();
        for (String[] i : worn) {
          Object item = d.item(i[0], Integer.parseInt(i[1]), s.pose);
          R.call(item, "setActive", true); // response.c.bwU: every lookup record is active
          bl.add(item);
          md.add(new Equipped(Integer.parseInt(i[1]), CosmeticType.valueOf(i[0]), new com.google.gson.JsonObject(), new com.google.gson.JsonObject()));
        }
        // aCY.bsb(): a Caffeine cache (its put is an interface default method)
        Method put = env.bl.type("com.github.benmanes.caffeine.cache.Cache").getMethod("put", Object.class, Object.class);
        R.invoke(put, cache, uuid, R.construct(env.type("aDp"), new Class<?>[] {List.class}, bl));
        R.invoke(R.method(blcosmetics.net.CosmeticLookup.class, "put", UUID.class, List.class), blcosmetics.BadlionCosmetics.LOOKUP, uuid, md);
        if (mode == Mode.SELF) own(env, cosmetics, blSelf, modSelf, bl, md);
        else unown(env, cosmetics, ownOriginal);
        // fresh per-player data on both sides, particles cleared
        R.set(blPlayer, "cosmeticRenderData", null);
        modPlayer.reset();
        ((List<?>) R.get(blParticles, "particles")).clear();
        ((List<?>) R.get(blParticles, "cya")).clear();
        R.callStatic(pm, "clear");
        Random bStream = new Random(label.hashCode()), mStream = new Random(label.hashCode());
        int ticks = 100;
        // the pets' particles come at 5.7-6.7 s (dragon fire) and 6.3-6.4 s (sonic boom) into their animation: one tick in
        // three sweeps the clock across those windows (Hooks.millis drives both sides' MD5 clocks)
        // the warden's 0.1 s window needs a 50 ms sweep over its whole animation; the others step faster
        boolean sweep = Arrays.stream(worn).anyMatch(i -> i[0].equals("PET") && i[1].equals("70"));
        int frames = sweep ? 150 : FRAMES;
        for (int frame = -6; frame < frames; frame++) { // six first-sight frames load meshes and textures, then compared frames
          if (frame >= 0) Hooks.millis += sweep || frame % 3 != 0 ? 50 : 2_150;
          boolean compare = frame >= 0;
          if (frame == -5 && !s.invisible) for (String[] i : worn) if (i.length > 2) { // after the first draw made both players' data
            R.call(R.get(blPlayer, "cosmeticRenderData"), "lx", i[2]);
            modPlayer.blcosmetics$data().render.petEmote = i[2];
          }
          ticks++;
          set(blPlayer, modEntity, s, ticks);
          for (float partial : s.partials) {
            partialNow[0] = partial;
            R.set(timer, "partialTick", partial);
            boolean spawn = compare && partial == s.partials[0]; // the client tick's spawn flag (aCY.brY csV), cleared on WORLD_RENDER
            R.call(cosmetics, "hf", spawn);
            R.setStatic(blcosmetics.render.particle.Emitters.class, "spawnTick", spawn);
            d.blModel(s.pose); // poses the model bln.g() answers
            R.set(playerRenderer, "f", ((Map<?, ?>) R.get(d, "blModels")).get(s.pose.slim()));
            renderer = rendererFor(renderer, d.modelFor(s.pose));
            d.entityPass();
            setLight(env, s.light);
            Hooks.stream = bStream;
            if (mode == Mode.VANILLA_CAPE) env.minecraft.put("UN", a -> apl);
            R.invoke(layerRender, blLayer, blPlayer, s.pose.limbSwing(), s.pose.limbAmount(), partial, s.pose.age(),
                s.pose.headYaw(), s.pose.headPitch(), 0.0625f);
            if (mode == Mode.VANILLA_CAPE) env.minecraft.put("UN", tm);
            List<GlRecorder.Draw> bd = new ArrayList<>(GlRecorder.draws);
            d.entityPass();
            setLight(env, s.light);
            Hooks.stream = mStream;
            // CapeLayerMixin's HEAD callback, then the rest of CapeLayer.render unless it cancelled
            if (!blcosmetics.BadlionCosmetics.renderCosmetics(modEntity, renderer, partial))
              capeLayer.render(modEntity, s.pose.limbSwing(), s.pose.limbAmount(), partial, s.pose.age(), s.pose.headYaw(),
                  s.pose.headPitch(), 0.0625f);
            List<GlRecorder.Draw> mdr = new ArrayList<>(GlRecorder.draws);
            R.call(cosmetics, "hf", false);
            R.setStatic(blcosmetics.render.particle.Emitters.class, "spawnTick", false);
            Direct.flush();
            if (!compare) continue;
            String where = label + " frame " + frame + " partial " + partial;
            if (bd.isEmpty() && mdr.isEmpty()) r.count("frames neither side draws");
            // the vanilla cape after the cosmetics: face culling left off by the mod (stage 2 L1; an opaque box looks the same)
            else r.count("triangles", Draws.compare(r, "integration", where, bd, mdr,
                mode == Mode.VANILLA_CAPE ? Draws.Options.ALL.withoutCull() : Draws.Options.ALL));
            r.count("player frames");
            r.count("player frames: " + mode.name().toLowerCase(Locale.ROOT).replace('_', ' '));
            if (mode == Mode.VANILLA_CAPE && bd.stream().anyMatch(dr -> ("res:minecraft:" + CAPE).equals(GlRecorder.name(dr.state().textures.getOrDefault(0x84C0, 0)))))
              r.count("frames with the vanilla cape drawn");
            particles(r, where, (List<?>) R.get(blParticles, "particles"), (List<?>) R.getStatic(pm, "PARTICLES"));
          }
          Hooks.stream = bStream;
          R.call(blParticles, "tick");
          Hooks.stream = mStream;
          R.callStatic(pm, "tick");
        }
      }
    capeOn = false;
    unown(env, cosmetics, ownOriginal);
    crowd(env, r, d, cosmetics, cache, blLayer, layerRender, playerRenderer, renderer, capeLayer, timer, partialNow, blParticles, pm, blOther, modOther);
    env.minecraft.put("US", a -> timerProxy);
    R.callStatic(pm, "clear");
  }

  /** Two players drawn one after the other in a frame: {@code first}/{@code second} index {@link #WORN} and {@link #STATES}. */
  private static final int[][] CROWD = {{0, 0, 1, 1}, {1, 1, 0, 0}, {2, 1, 0, 2}, {3, 0, 4, 2}, {1, 3, 2, 0}, {4, 2, 3, 1}};

  /**
   * Audit 7 L6: different players back to back in one frame through the world path (Badlion's cape layer {@code bkp.a},
   * the mod's {@code CapeLayerMixin} body), with no state reset between them beyond what vanilla's
   * {@code LivingEntityRenderer.render} does ({@code bfl.p()} / {@code disableCull}), so whatever one player's cosmetics
   * leave set is what the next player's start from. Each pair's draws, the GL state left after both, and the world
   * particles are compared.
   */
  private void crowd(Env env, Report r, DiffRender d, Object cosmetics, Object cache, Object blLayer, Method layerRender,
                     Object playerRenderer, PlayerRenderer renderer, net.minecraft.client.render.entity.layer.CapeLayer capeLayer,
                     Object timer, float[] partialNow, Object blParticles, Class<?> pm, Object blFirst, FakePlayer modFirst) throws Exception {
    UUID[] ids = {uuid, new UUID(0x2234567890ab4cdeL, 0x8223456789abcdefL)};
    Object[] bl = {blFirst, blPlayer(env, "bet")};
    FakePlayer second = R.allocate(FakePlayer.class);
    second.init(() -> current, () -> capeOn);
    R.set(second, "uuid", ids[1]);
    FakePlayer[] mod = {modFirst, second};
    Method put = env.bl.type("com.github.benmanes.caffeine.cache.Cache").getMethod("put", Object.class, Object.class);
    for (int[] pair : CROWD) {
      State[] states = {STATES[pair[1]], STATES[pair[3]]};
      String[][][] worn = {WORN[pair[0]], WORN[pair[2]]};
      String label = "crowd " + Arrays.stream(worn[0]).map(i -> i[0] + " " + i[1]).toList() + " (" + states[0].name + ") then "
          + Arrays.stream(worn[1]).map(i -> i[0] + " " + i[1]).toList() + " (" + states[1].name + ")";
      for (int p = 0; p < 2; p++) {
        List<Object> items = new ArrayList<>();
        List<Equipped> md = new ArrayList<>();
        for (String[] i : worn[p]) {
          Object item = d.item(i[0], Integer.parseInt(i[1]), states[p].pose);
          R.call(item, "setActive", true);
          items.add(item);
          md.add(new Equipped(Integer.parseInt(i[1]), CosmeticType.valueOf(i[0]), new com.google.gson.JsonObject(), new com.google.gson.JsonObject()));
        }
        R.invoke(put, cache, ids[p], R.construct(env.type("aDp"), new Class<?>[] {List.class}, items));
        R.invoke(R.method(blcosmetics.net.CosmeticLookup.class, "put", UUID.class, List.class), blcosmetics.BadlionCosmetics.LOOKUP, ids[p], md);
        R.set(bl[p], "cosmeticRenderData", null);
        mod[p].reset();
      }
      ((List<?>) R.get(blParticles, "particles")).clear();
      ((List<?>) R.get(blParticles, "cya")).clear();
      R.callStatic(pm, "clear");
      Random bStream = new Random(label.hashCode()), mStream = new Random(label.hashCode());
      int ticks = 300;
      for (int frame = -6; frame < FRAMES; frame++) {
        if (frame >= 0) Hooks.millis += frame % 3 != 0 ? 50 : 2_150;
        boolean compare = frame >= 0;
        ticks++;
        for (int p = 0; p < 2; p++) {
          current = states[p];
          set(bl[p], mod[p], states[p], ticks);
        }
        float partial = states[0].partials[frame & 1 & (states[0].partials.length - 1)];
        partialNow[0] = partial;
        R.set(timer, "partialTick", partial);
        boolean spawn = compare;
        R.call(cosmetics, "hf", spawn);
        R.setStatic(blcosmetics.render.particle.Emitters.class, "spawnTick", spawn);
        d.entityPass();
        Hooks.stream = bStream;
        for (int p = 0; p < 2; p++) {
          State s = current = states[p];
          uuid = ids[p];
          d.blModel(s.pose);
          R.set(playerRenderer, "f", ((Map<?, ?>) R.get(d, "blModels")).get(s.pose.slim()));
          setLight(env, s.light);
          R.callStatic(env.mc("bfl"), "p"); // LivingEntityRenderer.render: disableCull
          R.invoke(layerRender, blLayer, bl[p], s.pose.limbSwing(), s.pose.limbAmount(), partial, s.pose.age(),
              s.pose.headYaw(), s.pose.headPitch(), 0.0625f);
        }
        List<GlRecorder.Draw> bd = new ArrayList<>(GlRecorder.draws);
        String bEnd = DiffRender.withoutCull(GlRecorder.endState());
        d.entityPass();
        Hooks.stream = mStream;
        for (int p = 0; p < 2; p++) {
          State s = current = states[p];
          renderer = rendererFor(renderer, d.modelFor(s.pose));
          setLight(env, s.light);
          net.minecraft.client.render.platform.GlStateManager.disableCull();
          if (!blcosmetics.BadlionCosmetics.renderCosmetics(mod[p], renderer, partial))
            capeLayer.render(mod[p], s.pose.limbSwing(), s.pose.limbAmount(), partial, s.pose.age(), s.pose.headYaw(),
                s.pose.headPitch(), 0.0625f);
        }
        List<GlRecorder.Draw> mdr = new ArrayList<>(GlRecorder.draws);
        String mEnd = DiffRender.withoutCull(GlRecorder.endState());
        uuid = ids[0];
        R.call(cosmetics, "hf", false);
        R.setStatic(blcosmetics.render.particle.Emitters.class, "spawnTick", false);
        Direct.flush();
        if (compare) {
          String where = label + " frame " + frame;
          r.count("triangles", Draws.compare(r, "integration crowd", where, bd, mdr, Draws.Options.ALL));
          if (!bEnd.equals(mEnd)) r.diff("integration crowd: state left behind", where + ": Badlion {" + bEnd + "} mod {" + mEnd + "}");
          r.count("crowd frames (two different players back to back)");
          particles(r, where, (List<?>) R.get(blParticles, "particles"), (List<?>) R.getStatic(pm, "PARTICLES"));
        }
        Hooks.stream = bStream;
        R.call(blParticles, "tick");
        Hooks.stream = mStream;
        R.callStatic(pm, "tick");
      }
    }
  }

  /**
   * Your own player for a frame: Badlion's {@code ave.h} and its own list ({@code aCY.csP}, a {@code response.a} whose
   * {@code bwQ().buF()} is {@code bse()}), the mod's session UUID and account list, both in {@code reply} order.
   */
  private void own(Env env, Object cosmetics, Object blSelf, FakeSelf modSelf, List<Object> blItems, List<Equipped> modItems) {
    List<Object> reply = new ArrayList<>(blItems);
    Collections.reverse(reply); // a reply order that isn't type order
    Object list = R.construct(env.type("net.badlion.clientcommon.type.cosmetics.response.a"), new Class<?>[0]);
    @SuppressWarnings("unchecked") List<Object> items = (List<Object>) R.call(list, "buL");
    items.addAll(reply);
    R.set(cosmetics, "csP", list);
    R.set(env.game, "h", blSelf);
    net.minecraft.client.Minecraft.getInstance().player = modSelf;
    R.set(net.minecraft.client.Minecraft.getInstance(), "session",
        new net.minecraft.client.Session("<player>", uuid.toString().replace("-", ""), "-", "mojang"));
    List<blcosmetics.account.Cosmetic> owned = new ArrayList<>();
    for (Equipped e : modItems)
      owned.add(new blcosmetics.account.Cosmetic(e.id, e.type, e.data, e.global, null, true, 0, null, 0, 0, null));
    Collections.reverse(owned);
    R.invoke(R.method(blcosmetics.account.Account.class, "set", blcosmetics.net.BadlionApi.Identity.class, List.class),
        blcosmetics.BadlionCosmetics.ACCOUNT, new blcosmetics.net.BadlionApi.Identity(uuid, "-"), owned);
  }

  /** Back to another player's view: no own player on either side. */
  private void unown(Env env, Object cosmetics, Object ownOriginal) {
    R.set(cosmetics, "csP", ownOriginal);
    R.set(env.game, "h", null);
    net.minecraft.client.Minecraft.getInstance().player = null;
    R.set(net.minecraft.client.Minecraft.getInstance(), "session", null);
    blcosmetics.BadlionCosmetics.ACCOUNT.clear();
  }

  /** A Badlion player of class {@code superName} (bet or bew) with the scenario's answers and a DataWatcher. */
  private static Object blPlayer(Env env, String superName) {
    Object player = R.allocate(betSubclass(env, superName));
    R.set(player, "controller", R.allocate(env.type("o"))); // not emoting (o.cB(): cn null)
    // Its DataWatcher (pk.ac) with what Entity/EntityLivingBase/EntityPlayer register: flags 0, air 1, health 6 (20),
    // the potion entries, arrows 9, skin layers 10, absorption 17, score 18.
    Object watcher = R.construct(env.mc("pz"), new Class<?>[] {env.mc("pk")}, player);
    Object[][] entries = {{0, (byte) 0}, {1, (short) 300}, {4, (byte) 0}, {6, 20.0f}, {7, 0}, {8, (byte) 0}, {9, (byte) 0},
        {10, (byte) 0x7F}, {16, (byte) 0}, {17, 0.0f}, {18, 0}};
    Method register = R.method(env.mc("pz"), "a", int.class, Object.class);
    for (Object[] e : entries) R.invoke(register, watcher, e[0], e[1]);
    R.set(player, "ac", watcher);
    return player;
  }

  /** Both entities to {@code s} at client tick {@code ticks}. */
  private static void set(Object bl, net.minecraft.client.entity.living.player.ClientPlayerEntity mod, State s, int ticks) {
    String[][] fields = {{"s", "x"}, {"t", "y"}, {"u", "z"}};
    for (int i = 0; i < 3; i++) {
      R.set(bl, fields[i][0], s.pos[i]);
      R.set(bl, new String[] {"p", "q", "r"}[i], s.last[i]);
      R.set(bl, new String[] {"bt", "bu", "bv"}[i], s.cape[i]);
      R.set(bl, new String[] {"bq", "br", "bs"}[i], s.lastCape[i]);
      R.set(bl, new String[] {"v", "w", "x"}[i], s.velocity[i]);
    }
    mod.x = s.pos[0]; mod.y = s.pos[1]; mod.z = s.pos[2];
    mod.lastX = s.last[0]; mod.lastY = s.last[1]; mod.lastZ = s.last[2];
    mod.capeX = s.cape[0]; mod.capeY = s.cape[1]; mod.capeZ = s.cape[2];
    mod.lastCapeX = s.lastCape[0]; mod.lastCapeY = s.lastCape[1]; mod.lastCapeZ = s.lastCape[2];
    mod.velocityX = s.velocity[0]; mod.velocityY = s.velocity[1]; mod.velocityZ = s.velocity[2];
    R.set(bl, "aI", s.bodyYaw); R.set(bl, "aJ", s.lastBodyYaw); mod.bodyYaw = s.bodyYaw; mod.lastBodyYaw = s.lastBodyYaw;
    R.set(bl, "aK", s.headYaw); R.set(bl, "aL", s.lastHeadYaw); mod.headYaw = s.headYaw; mod.lastHeadYaw = s.lastHeadYaw;
    R.set(bl, "z", s.pitch); R.set(bl, "B", s.lastPitch); mod.pitch = s.pitch; mod.lastPitch = s.lastPitch;
    R.set(bl, "bo", s.bob); R.set(bl, "bn", s.lastBob); mod.bob = s.bob; mod.lastBob = s.lastBob;
    R.set(bl, "M", s.walk); R.set(bl, "L", s.lastWalk); mod.walkDistance = s.walk; mod.lastWalkDistance = s.lastWalk;
    R.set(bl, "W", ticks); mod.ticks = ticks;
  }

  /**
   * The lightmap coordinate {@code RenderManager.renderEntityStatic} sets before the entity draws (biu.java:206-216: the
   * brightness, 0xF000F0 while burning) on unit 1 and in Badlion's tracker {@code aF.cGe}; the mod's tracker is what its
   * {@code LightmapMixin} records from the same call.
   */
  private static void setLight(Env env, int light) {
    float x = light & 0xFFFF, y = light >> 16;
    R.invoke(R.method(env.mc("bqs"), "a", int.class, float.class, float.class), null, 33985, x, y);
    Object tracked = R.getStatic(env.bl.type("net.badlion.clientcommon.util.aF"), "cGe");
    R.set(tracked, "x", (int) x);
    R.set(tracked, "y", (int) y);
    net.minecraft.client.render.platform.GLX.multiTexCoord2f(33985, x, y);
    blcosmetics.render.ItemCosmetics.lightX = (int) x;
    blcosmetics.render.ItemCosmetics.lightY = (int) y;
  }

  private static PlayerRenderer rendererFor(PlayerRenderer r, net.minecraft.client.render.model.entity.PlayerModel model) {
    R.set(r, "model", model);
    return r;
  }

  /** The two particle lists, in spawn order: count, then each particle's state. */
  private static void particles(Report r, String where, List<?> bl, List<?> mod) {
    if (bl.size() != mod.size()) {
      r.diff("integration: world particles", where + ": Badlion " + bl.size() + ", mod " + mod.size());
      return;
    }
    for (int i = 0; i < bl.size(); i++) {
      Object b = bl.get(i), m = mod.get(i);
      float[] bp = vec(R.get(b, "position")), mp = vec(R.get(m, "position"));
      float[] bq = vec(R.get(b, "aCi")), mq = vec(R.get(m, "prevPosition"));
      String at = where + " particle " + i + " (" + b.getClass().getSimpleName() + "/" + m.getClass().getSimpleName() + ")";
      for (int k = 0; k < 3; k++) {
        if (!r.close("integration: particle position", at, bp[k], mp[k], 1e-4)) return;
        if (!r.close("integration: particle position", at + " previous", bq[k], mq[k], 1e-4)) return;
      }
      if (!r.close("integration: particle size", at, (float) R.get(b, "size"), (float) R.get(m, "size"), 1e-5)) return;
      float[] bc = vec(R.get(b, "aCo")), mc = vec(R.get(m, "color"));
      for (int k = 0; k < 4; k++) if (!r.close("integration: particle colour", at, bc[k], mc[k], 1.5 / 255)) return;
      if ((int) R.get(b, "aCp") != (int) R.get(m, "light")) {
        r.diff("integration: particle light", at + ": Badlion " + Integer.toHexString((int) R.get(b, "aCp")) + ", mod " + Integer.toHexString((int) R.get(m, "light")));
        return;
      }
      r.count("world particles compared");
      String kind = b.getClass().getSimpleName();
      if (kind.equals("NP") || kind.equals("Ow")) r.count("of which pet particles (" + kind + ")");
    }
  }

  /** A JOML vector (Badlion) or the mod's V3/V4, as floats. */
  private static float[] vec(Object v) {
    if (v == null) return new float[4];
    float[] out = new float[4];
    String[] names = {"x", "y", "z", "w"};
    for (int i = 0; i < 4; i++) {
      try {
        out[i] = ((Number) R.get(v, names[i])).floatValue();
      } catch (RuntimeException absent) {
        out[i] = 0;
      }
    }
    return out;
  }

  /** The state the subclass's methods answer from. */
  private void answer(Env env) {
    Object stack = R.allocate(env.mc("zx"));
    Object skin = R.construct(env.mc("jy"), new Class<?>[] {String.class}, DiffRender.SKIN);
    Object cape = R.construct(env.mc("jy"), new Class<?>[] {String.class}, CAPE);
    Hooks.overrides.put("bet.hasInfo", a -> capeOn);
    Hooks.overrides.put("bet.k", a -> capeOn ? cape : null);
    Hooks.overrides.put("bet.ax", a -> current.invisible);
    Hooks.overrides.put("bet.av", a -> current.sneaking);
    Hooks.overrides.put("bet.q", a -> current.armour[(Integer) a[1]] ? stack : null); // q(0) boots .. q(3) helmet, as getArmor
    Hooks.overrides.put("bet.l", a -> current.slim ? "slim" : "default");
    Hooks.overrides.put("bet.i", a -> skin);
    Hooks.overrides.put("bet.aK", a -> uuid);
    Hooks.overrides.put("bet.at", a -> current.onFire);
    Hooks.overrides.put("bet.b", a -> current.light);
  }

  /** {@code DiffPlayer extends bet} / {@code DiffSelf extends bew}: the state methods above answer through {@link Hooks#answer}. */
  private static Class<?> betSubclass(Env env, String superName) {
    String name = superName.equals("bet") ? "DiffPlayer" : "DiffSelf"; // the root package, beside Badlion's patched Minecraft
    try {
      return env.bl.loadClass(name);
    } catch (ClassNotFoundException absent) {
      // build it below
    }
    ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    w.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, name, null, superName, null);
    String[][] overrides = {{"a", "()Z", "bet.hasInfo"}, {"ax", "()Z", "bet.ax"}, {"av", "()Z", "bet.av"}, {"q", "(I)Lzx;", "bet.q"},
        {"l", "()Ljava/lang/String;", "bet.l"}, {"i", "()Ljy;", "bet.i"}, {"k", "()Ljy;", "bet.k"}, {"aK", "()Ljava/util/UUID;", "bet.aK"},
        {"at", "()Z", "bet.at"}, {"b", "(F)I", "bet.b"},
        {"a", "(Lwo;)Z", "=true"}}; // every skin layer shown
    for (String[] o : overrides) {
      MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, o[0], o[1], null, null);
      Type ret = Type.getReturnType(o[1]);
      Type[] params = Type.getArgumentTypes(o[1]);
      if (o[2] == null) { // a constant: false / null
        if (ret.getSort() == Type.BOOLEAN) m.visitInsn(Opcodes.ICONST_0);
        else m.visitInsn(Opcodes.ACONST_NULL);
        m.visitInsn(ret.getOpcode(Opcodes.IRETURN));
      } else if (o[2].startsWith("=")) { // a given constant
        String v = o[2].substring(1);
        switch (ret.getSort()) {
          case Type.BOOLEAN -> m.visitInsn(Boolean.parseBoolean(v) ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
          case Type.FLOAT -> m.visitLdcInsn(Float.parseFloat(v));
          default -> m.visitLdcInsn(Integer.parseInt(v));
        }
        m.visitInsn(ret.getOpcode(Opcodes.IRETURN));
      } else {
        m.visitLdcInsn(o[2]);
        m.visitIntInsn(Opcodes.BIPUSH, params.length + 1);
        m.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
        m.visitInsn(Opcodes.DUP);
        m.visitInsn(Opcodes.ICONST_0);
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitInsn(Opcodes.AASTORE);
        int slot = 1;
        for (int p = 0; p < params.length; p++) {
          m.visitInsn(Opcodes.DUP);
          m.visitIntInsn(Opcodes.BIPUSH, p + 1);
          m.visitVarInsn(params[p].getOpcode(Opcodes.ILOAD), slot);
          box(m, params[p]);
          m.visitInsn(Opcodes.AASTORE);
          slot += params[p].getSize();
        }
        m.visitMethodInsn(Opcodes.INVOKESTATIC, "blcosmetics/diff/Hooks", "answer", "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/Object;", false);
        switch (ret.getSort()) {
          case Type.BOOLEAN -> {
            m.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Boolean");
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false);
          }
          case Type.INT -> {
            m.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Integer");
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false);
          }
          default -> m.visitTypeInsn(Opcodes.CHECKCAST, ret.getInternalName());
        }
        m.visitInsn(ret.getOpcode(Opcodes.IRETURN));
      }
      m.visitMaxs(0, 0);
      m.visitEnd();
    }
    w.visitEnd();
    return env.bl.define(name, w.toByteArray());
  }

  private static void box(MethodVisitor m, Type t) {
    switch (t.getSort()) {
      case Type.INT -> m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false);
      case Type.FLOAT -> m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;", false);
      case Type.BOOLEAN -> m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;", false);
      default -> {}
    }
  }

  /** The mod's test players: their state comes from the scenario. */
  interface Fake extends PlayerData.Holder {
    void init(java.util.function.Supplier<State> state, java.util.function.BooleanSupplier cape);
    /** Fresh per-player data, as a new wearer has. */
    void reset();
  }

  /**
   * The mod's other player: a remote player whose state methods answer from the scenario (allocated, no constructor).
   * {@link FakeSelf} answers the same for your own player; Java has no mixin for the shared overrides, so they repeat.
   */
  static final class FakePlayer extends RemoteClientPlayerEntity implements Fake {
    java.util.function.Supplier<State> state;
    java.util.function.BooleanSupplier cape;
    PlayerData data;

    FakePlayer() {
      super(null, null);
    }

    @Override public void init(java.util.function.Supplier<State> state, java.util.function.BooleanSupplier cape) { this.state = state; this.cape = cape; }
    @Override public void reset() { data = new PlayerData(); }
    @Override public PlayerData blcosmetics$data() { return data; }
    @Override public boolean isSneaking() { return state.get().sneaking; }
    @Override public boolean isInvisible() { return state.get().invisible; }
    @Override public ItemStack getArmor(int slot) { return armour(state.get(), slot); }
    @Override public String getModelType() { return state.get().slim ? "slim" : "default"; }
    @Override public Identifier getSkinTextureLocation() { return new Identifier(DiffRender.SKIN); }
    @Override public int getLightLevel(float partial) { return state.get().light; }
    @Override public boolean isOnFire() { return state.get().onFire; }
    @Override public boolean isModelPartVisible(PlayerModelPart part) { return true; }
    @Override public boolean isSleeping() { return false; }
    @Override public boolean isRiding() { return false; }
    @Override public UUID getUuid() { return (UUID) R.get(this, "uuid"); }
    @Override public boolean hasInfo() { return cape.getAsBoolean(); }
    @Override public Identifier getCapeTextureLocation() { return cape.getAsBoolean() ? new Identifier(CAPE) : null; }
  }

  /** The mod's own player ({@code Minecraft.player}'s type), with {@link FakePlayer}'s answers. */
  static final class FakeSelf extends net.minecraft.client.entity.living.player.LocalClientPlayerEntity implements Fake {
    java.util.function.Supplier<State> state;
    java.util.function.BooleanSupplier cape;
    PlayerData data;

    FakeSelf() {
      super(null, null, null, null);
    }

    @Override public void init(java.util.function.Supplier<State> state, java.util.function.BooleanSupplier cape) { this.state = state; this.cape = cape; }
    @Override public void reset() { data = new PlayerData(); }
    @Override public PlayerData blcosmetics$data() { return data; }
    @Override public boolean isSneaking() { return state.get().sneaking; }
    @Override public boolean isInvisible() { return state.get().invisible; }
    @Override public ItemStack getArmor(int slot) { return armour(state.get(), slot); }
    @Override public String getModelType() { return state.get().slim ? "slim" : "default"; }
    @Override public Identifier getSkinTextureLocation() { return new Identifier(DiffRender.SKIN); }
    @Override public int getLightLevel(float partial) { return state.get().light; }
    @Override public boolean isOnFire() { return state.get().onFire; }
    @Override public boolean isModelPartVisible(PlayerModelPart part) { return true; }
    @Override public boolean isSleeping() { return false; }
    @Override public boolean isRiding() { return false; }
    @Override public UUID getUuid() { return (UUID) R.get(this, "uuid"); }
    @Override public boolean hasInfo() { return cape.getAsBoolean(); }
    @Override public Identifier getCapeTextureLocation() { return cape.getAsBoolean() ? new Identifier(CAPE) : null; }
  }

  private static ItemStack stack;

  /** getArmor(0) boots .. (3) helmet. */
  private static ItemStack armour(State s, int slot) {
    if (stack == null) stack = R.allocate(ItemStack.class);
    return s.armour[slot] ? stack : null;
  }
}
