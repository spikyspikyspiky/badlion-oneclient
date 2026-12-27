package blcosmetics.render.particle;

import blcosmetics.BadlionConfig;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.ModColor;
import blcosmetics.render.particle.Vec.Mat4;
import blcosmetics.render.particle.Vec.Quat;
import blcosmetics.render.particle.Vec.V3;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.entity.living.player.PlayerEntity;
import java.util.List;

/**
 * Badlion's particle spawners: the gate {@code aFh.o} and its subclasses (decoded.jar {@code net/badlion/a/aFh},
 * {@code aFm}, {@code aFn}, {@code aFo}, {@code aFp}, {@code aFs}, {@code aFt}; research/src lost {@code aFh/aFm/aFn} to
 * case collisions and has the others as {@code afo_0..aft_0}). The cosmetic renderers call these while they draw a
 * player, as Badlion's do, including the MD5 cape and pet drivers ({@code aFl}, {@code aFq}); projectiles
 * ({@code aFr}) spawn from their own hooks.
 */
public final class Emitters {
  private static ParticleCatalog catalog;
  private static Catalog cosmetics;
  /** {@code aCY.bsH}: set every client tick ({@code aCY.brY}), cleared after the world renders. */
  private static boolean spawnTick;
  /** {@code aF.cGe}: the lightmap coordinate current while the owner renders; new particles capture it. */
  static int currentLight;
  /** The player whose cosmetics are drawing ({@code aFk.cyc}'s entity) and its model. */
  private static ClientPlayerEntity current;
  private static blcosmetics.render.RenderContext.Attach emote;
  private static PlayerModel currentModel;
  /** {@code afx_0.cyo}: the preview drawing now, whose own list takes the particles (null in the world). */
  private static PreviewParticles sink;
  /** {@code aCY.bsI}: set every client tick, paused or not ({@code aCY.brY}); cleared once the menus have drawn. */
  private static boolean previewSpawnTick;

  private Emitters() {}

  /** What a spawner knows: Badlion's {@code aFk} ({@code aCV} + {@code aDa}) plus the catalog entries. */
  /** {@code owner} is null for a menu preview; {@code uuid} is the wearer's ({@code aDa.bsW()}, UUID(0, 0) in previews). */
  record Spawn(Equipped cosmetic, Catalog.Def def, ClientPlayerEntity owner, PlayerPose pose, java.util.UUID uuid) {
    /** {@code aCV.getModColor()} now, as ARGB. */
    int modColor() {
      return color().argb();
    }

    /** {@code aCY.X(aCV)}: the mod colour for cosmetics that allow chroma, else white. */
    int tint() {
      return def != null && def.allowChroma ? modColor() : -1;
    }

    boolean modColorChroma() {
      return color().chroma();
    }

    /** {@code W.getChromaColor(speed, x, y, z)} (clientcommon/util/W.java:162-169) at a particle, with the colour's alpha. */
    int chromaAt(V3 p) {
      ModColor c = color();
      double t = ((double) System.currentTimeMillis() * ((double) Math.round(10.0f * c.speed()) / 5.0) - p.x * 20.0 - p.y * 20.0
          - p.z * 20.0) % 2000.0 / 2000.0;
      int rgb = java.awt.Color.HSBtoRGB((float) t, 0.8f, 0.8f);
      return (c.base() & 0xFF000000) | (rgb & 0xFFFFFF);
    }

    private ModColor color() {
      return cosmetic.color(cosmetics);
    }
  }

  /** Set up once the catalogs are loaded ({@code aEK.a(aCY)} at startup). */
  public static void init(blcosmetics.asset.AssetSource assets, Catalog catalog) {
    cosmetics = catalog;
    ParticleAtlas.init(assets);
    try {
      assets.read("blc/cosmetics/cosmetics.json").ifPresent(json -> Emitters.catalog = new ParticleCatalog(json));
    } catch (Exception bad) {
      blcosmetics.BadlionCosmetics.LOG.warn("Badlion particle data unreadable: {}", bad.toString());
    }
  }

  /** Client tick: {@code aCY.brY} sets the spawn flag; {@code aFj.tick} moves the particles. */
  public static void clientTick() {
    spawnTick = true;
    ParticleManager.tick();
  }

  /** Every client tick, paused or not ({@code aCY.brY} sets {@code csW} before its pause check). */
  public static void previewTick() {
    previewSpawnTick = true;
  }

  /** After the menus have drawn ({@code yq_1}'s render, {@code aCY.hg(false)}). */
  public static void menusDrawn() {
    previewSpawnTick = false;
  }

  /**
   * Before a menu preview's cosmetics ({@code afx_0.a(list, ...)}): its particles go to {@code particles}, posed on the
   * preview's model at the origin turned by {@code angle} ({@code ada.a(wb, 0, 0, 0, 0)} on {@code afx_0.cyp}).
   */
  public static void beginPreview(PreviewParticles particles, PlayerModel model, float angle, boolean sneaking) {
    sink = particles;
    currentModel = model;
    PlayerPose.preview(model, angle, sneaking);
  }

  /** {@code aFx.cyo != null}: a preview is drawing its cosmetics. */
  static boolean previewing() {
    return sink != null;
  }

  public static void endPreview() {
    sink = null;
    currentModel = null;
  }

  /** After the translucent pass and clouds, before the hand ({@code bfk.java:1194}, the WORLD_RENDER event). */
  public static void renderWorld() {
    ParticleManager.render(partialTicks());
    spawnTick = false; // ym_0.java:808 clears aCY.bsH on WORLD_RENDER
  }

  /** {@code db.minecraft.US().akf()}: the timer's partial tick. */
  static float partialTicks() {
    return ((blcosmetics.mixin.TimerAccessor) Minecraft.getInstance()).blcosmetics$timer().partialTick;
  }

  /**
   * Per player, before its cosmetics ({@code list}): the pose ({@code aDa.a(Wb, ...)}) and the lightmap new particles
   * capture.
   */
  public static void beginPlayer(ClientPlayerEntity player, PlayerModel model, float partial, int light, List<blcosmetics.Equipped> list) {
    PlayerPose.update(player, model, partial, list);
    currentLight = light;
    current = player;
    currentModel = model;
  }

  /** Switched off ({@link blcosmetics.ModSwitch}): every particle goes, and the sprite atlas's textures (render thread). */
  public static void release() {
    clear();
    ParticleAtlas.release();
    GpuParticles.release();
  }

  /** World unload: drop every particle (they keep their owner and its live pose). */
  public static void clear() {
    ParticleManager.clear();
    current = null;
    currentModel = null;
  }

  /**
   * The emote pose of the player whose cosmetics draw now ({@code aDa.cB()}), set after {@link #beginPlayer}: the hat,
   * boots, wing and shield spawners return while it's set, the cape ones hang from its {@code low_body} bone (audit 18
   * N10).
   */
  public static void emoting(blcosmetics.render.RenderContext.Attach bones) {
    emote = bones;
  }

  /** After a player's cosmetics: forget the player, so no static holds it (A3-H1). */
  public static void endPlayer() {
    current = null;
    currentModel = null;
    emote = null;
  }

  /**
   * {@code aFh.o}: the gates, then the cosmetic's supplier; null when nothing may spawn. In a menu preview only the
   * per-tick flag {@code bsI} gates (aFh.java:28-30), and the pose is the preview's.
   */
  private static Spawn gate(Equipped e) {
    if (catalog == null || e.data != null && e.data.has("show_cloak_particles")
        && e.data.get("show_cloak_particles").isJsonPrimitive() && !e.data.get("show_cloak_particles").getAsBoolean())
      return null; // aCV.brJ
    if (sink != null)
      return previewSpawnTick ? new Spawn(e, cosmetics.def(e.type, e.id), null, PlayerPose.PREVIEW, new java.util.UUID(0L, 0L)) : null;
    ClientPlayerEntity player = current;
    if (player == null) return null;
    if (!BadlionConfig.cosmeticParticles || !spawnTick) return null;
    Minecraft mc = Minecraft.getInstance();
    if (!BadlionConfig.ownParticlesFirstPerson && mc.player != null && mc.player.getUuid().equals(player.getUuid())
        && mc.options.perspective == 0)
      return null;
    PlayerPose pose = PlayerPose.of(player);
    if (pose == null) return null;
    return new Spawn(e, cosmetics.def(e.type, e.id), player, pose, player.getUuid());
  }

  /**
   * {@code hooks/l.a(UQ, x, y, z)} → {@code afr_0.o(new afr_0.a(aCV, shooter.WB(), x, y, z))}: an arrow or fishing hook
   * a player shot spawns that player's projectile cosmetic's particles at the projectile ({@code particleSpawnRate} per
   * frame, gated as {@code aFh.o} gates the shooter's render data). {@code light} is the projectile's lightmap
   * coordinate, current while it renders ({@code biu.java:207-216}), which the particles capture.
   */
  public static void projectile(PlayerEntity shooter, float x, float y, float z, int light) {
    java.util.UUID id = shooter.getUuid();
    // aCY.a(uuid, PROJECTILE): your own list for your UUID, the lookup for version-4 UUIDs, else none.
    boolean own = blcosmetics.BadlionCosmetics.isSelf(id);
    List<Equipped> list = own || id.version() == 4 ? blcosmetics.BadlionCosmetics.cosmetics(id) : null;
    Equipped e = null;
    if (list != null) for (int ix = 0, nx = list.size(); ix < nx; ix++) { Equipped c = list.get(ix); if (c.type == CosmeticType.PROJECTILE) { e = c; break; } }
    if (e == null || catalog == null || !particlesShown(e)) return;
    if (!BadlionConfig.cosmeticParticles || !spawnTick) return;
    Minecraft mc = Minecraft.getInstance();
    if (!BadlionConfig.ownParticlesFirstPerson && mc.player != null && mc.player.getUuid().equals(id) && mc.options.perspective == 0) return;
    Function<Spawn, Particle> sup = supplier(e);
    if (sup == null) return;
    Spawn s = new Spawn(e, cosmetics.def(e.type, e.id), null, null, id);
    int saved = currentLight;
    currentLight = light;
    for (int i = 0, n = catalog.spawnRate(e.type, e.id); i < n; ++i) {
      Particle p = sup.apply(s);
      p.place(new V3(x, y, z));
      add(p);
    }
    currentLight = saved;
  }

  /** {@code afx_0.java:278-283}: a projectile card's preview spawns the projectile's particles at (0, 1, 0). */
  public static void previewProjectile(Equipped e) {
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    for (int i = 0, n = catalog.spawnRate(e.type, e.id); i < n; ++i) {
      Particle p = sup.apply(s);
      p.place(new V3(0.0f, 1.0f, 0.0f));
      add(p);
    }
  }

  /**
   * Whether any of {@code list} has a particle supplier ({@code aEK.g}: its own, or the cape particles of
   * {@code cloakParticleData}): only those spawn, and spawning is the only reader of a pose besides live particles
   * ({@link PlayerPose#update}). True while the catalog isn't loaded (nothing is skipped then).
   */
  static boolean mayEmit(List<blcosmetics.Equipped> list) {
    if (catalog == null) return true;
    if (list == null) return false;
    for (int i = 0, n = list.size(); i < n; i++) {
      blcosmetics.Equipped e = list.get(i);
      if (catalog.supplierKey(e.type, e.id) != null) return true;
    }
    return false;
  }

  static boolean catalogReady() {
    return catalog != null;
  }

  /** {@code aCV.brJ}: the item's {@code show_cloak_particles} isn't false. */
  private static boolean particlesShown(Equipped e) {
    return !(e.data != null && e.data.has("show_cloak_particles") && e.data.get("show_cloak_particles").isJsonPrimitive()
        && !e.data.get("show_cloak_particles").getAsBoolean());
  }

  private static Function<Spawn, Particle> supplier(Equipped e) {
    String key = catalog.supplierKey(e.type, e.id);
    if (key == null) return null;
    CloakData cloak = catalog.get(e.type, e.id).cloakParticleData;
    return Suppliers.get(key, cloak);
  }

  /** {@code aFh.a(NH)}: hand the particle to the preview drawing now, else to the manager. */
  private static void add(Particle p) {
    if (sink != null) sink.add(p);
    else ParticleManager.add(p);
  }

  /** {@code aFm.a}: AURA 1 (Power Up) once, AURA 2 (Money Rain) twice. */
  public static void aura(Equipped e) {
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    switch (e.id) {
      case 1 -> powerUp(s, sup);
      case 2 -> {
        moneyRain(s, sup);
        moneyRain(s, sup);
      }
      default -> {}
    }
  }

  /** {@code aFm.b}: at the feet plus (+-0.75, 1.78, +-0.75). */
  private static void moneyRain(Spawn s, Function<Spawn, Particle> sup) {
    ThreadLocalRandom r = ThreadLocalRandom.current();
    V3 feet = s.pose().feet(new V3());
    Particle p = sup.apply(s);
    p.place(feet);
    float dx = (r.nextFloat() * 6.0f - 3.0f) * 0.25f, dz = (r.nextFloat() * 6.0f - 3.0f) * 0.25f;
    p.setOffset(new V3(feet.x + dx, feet.y + 1.78f, feet.z + dz));
    add(p);
  }

  /** {@code aFm.c}: 17 particles on a 0.4 circle, rising. */
  private static void powerUp(Spawn s, Function<Spawn, Particle> sup) {
    V3 feet = s.pose().feet(new V3());
    double radius = 0.4, angle = 0.0;
    ThreadLocalRandom r = ThreadLocalRandom.current();
    for (int i = 16; i >= 0; --i) {
      Particle p = sup.apply(s);
      p.place(feet);
      float x = (float) (radius * Math.cos(angle += 0.39269908169872414)) + (float) (r.nextInt(100) - 50) * 0.001f;
      float z = (float) (radius * Math.sin(angle)) + (float) (r.nextInt(100) - 50) * 0.001f;
      p.age = r.nextInt(5) + 22;
      p.setOffset(new V3(x, 0.0f, z));
      p.setVelocity(x * 0.1f, 0.12f, z * 0.1f);
      add(p);
    }
  }

  /** {@code aFn.a} (called twice by {@code aDV}, right leg then left): {@code particleSpawnRate} per leg. */
  public static void boots(Equipped e, boolean right) {
    if (emote != null) return; // afn/afp/afs/aft: not while emoting
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    int n = catalog.spawnRate(e.type, e.id);
    for (int i = 0; i < n; ++i) {
      Particle p = sup.apply(s);
      p.place(new V3());
      p.setOffset(right ? s.pose().rightLeg : s.pose().leftLeg);
      p.setRotation(right ? s.pose().rightLegRot : s.pose().leftLegRot);
      add(p);
    }
  }

  /** {@code aFp.a}: hats and bandanas, at the head. */
  public static void head(Equipped e) {
    if (emote != null) return; // afn/afp/afs/aft: not while emoting
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    int n = catalog.spawnRate(e.type, e.id);
    for (int i = 0; i < n; ++i) {
      Particle p = sup.apply(s);
      p.place(new V3());
      p.setOffset(s.pose().head);
      p.setRotation(s.pose().headRot);
      add(p);
    }
  }

  /**
   * {@code aFs.a}: three per frame-of-tick around the shield ({@code aFH} passes the shield's location and
   * {@code THIRD_PERSON_LEFT_HAND}, not blocking; the 1.12+ rotations don't apply).
   */
  public static void shield(Equipped e, boolean back) {
    if (emote != null) return; // afn/afp/afs/aft: not while emoting
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    ThreadLocalRandom r = ThreadLocalRandom.current();
    for (int i = 0; i < 3; ++i) {
      V3 v = !back ? new V3(0.0f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f) : new V3(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, 0.0f);
      Particle p = sup.apply(s);
      p.place(v.mul(0.6f));
      p.setOffset(back ? s.pose().body : s.pose().leftArm);
      p.setRotation(back ? s.pose().bodyRot : s.pose().leftArmRot);
      add(p);
    }
  }

  /**
   * {@code aFq.a} (decoded.jar {@code net/badlion/a/aFq}), from the MD5 pet driver after the companion draws
   * ({@code aDP.java:206}, with its placement offsets): not while emoting; at {@code (x, -y, z)}, on the wearer's
   * {@code bodyTop} turned by {@code bodyRot3} ({@code ada.btw}/{@code btE}). Dragon fire ({@code NP}) only while the
   * animation is between 5.7 and 6.7 s: three, nudged to the mouth by joint 0 of the pose; the warden's sonic boom
   * ({@code Ow}) between 6.3 and 6.4 s: eight in a line 0.1 apart; any other supplier one per frame-of-tick.
   */
  public static void pet(Equipped e, float x, float y, float z, float time, float[] joint0) {
    if (emote != null) return; // a2.cyc.cB()
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    String key = catalog.supplierKey(e.type, e.id);
    V3 v = new V3(x, -y, z);
    PlayerPose pose = s.pose();
    if ("dragon_fire_particle".equals(key)) {
      if (time > 5.7 && time < 6.7 && joint0 != null) {
        v.x *= 0.95f;
        v.add(0.0f, 0.25f, 0.3f);
        v.add(joint0[0] * 0.1f, joint0[2] * 0.1f, joint0[1] * 0.1f);
        for (int i = 0; i < 3; ++i) {
          Particle p = sup.apply(s);
          p.setOffset(pose.bodyTop);
          p.setRotation(pose.bodyRot3);
          p.place(v);
          add(p);
        }
      }
    } else if ("warden_particle".equals(key)) {
      if (time > 6.3 && time < 6.4) {
        V3 v2 = new V3(v).add(0.025f, 0.45f, 0.0f);
        for (int i = 0; i < 8; ++i) {
          Particle p = sup.apply(s);
          p.setOffset(pose.bodyTop);
          p.setRotation(pose.bodyRot3);
          p.place(v2.add(0.0f, 0.0f, 0.1f));
          add(p);
        }
      }
    } else {
      Particle p = sup.apply(s);
      p.setOffset(pose.bodyTop);
      p.setRotation(pose.bodyRot3);
      p.place(v);
      add(p);
    }
  }

  /** {@code aFt.a}: once per wing, at the body offset by (0, offsetY, -0.75), turned by the wing angle and body yaw. */
  public static void wing(Equipped e, float angle, float offsetY, boolean first) {
    if (emote != null) return; // afn/afp/afs/aft: not while emoting
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    int n = catalog.spawnRate(e.type, e.id);
    PlayerPose pose = s.pose();
    V3 v = pose.position(currentModel.body, new V3());
    v.add(0.0f, offsetY, -0.75f);
    float f2 = 270.0f - angle;
    f2 = first ? f2 : -f2;
    Quat q = Quat.axisAngle((float) Math.toRadians(f2), 0.0f, 0.8f, 0.0f);
    float f = partialTicks();
    float yaw = pose.lastBodyYaw + (pose.bodyYaw - pose.lastBodyYaw) * f;
    Quat q2 = Quat.axisAngle((float) -Math.toRadians(yaw), 0.0f, 1.0f, 0.0f);
    v.rotate(q);
    v.rotate(q2);
    v.add((float) pose.x, (float) pose.y, (float) pose.z);
    for (int i = 0; i < n; ++i) {
      Particle p = sup.apply(s);
      p.place(new V3(v));
      add(p);
    }
  }

  /**
   * {@code aFo.a}: two tries per frame-of-tick, each spawning with probability {@code spawnRate} at a random point of
   * the cape's bottom edge, through Badlion's own copy of the cape transform. {@code swing} and {@code lift} are
   * {@code aDX.cwB / cwC}.
   */
  public static void cape(Equipped e, boolean curved, float swing, float lift) {
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    CloakData data = catalog.get(e.type, e.id).cloakParticleData;
    if (data == null) return; // aFo needs aNN.bHL()
    PlayerPose pose = s.pose();
    float f9 = partialTicks();
    float f12 = pose.bodyYaw + (pose.bodyYaw - pose.lastBodyYaw) * f9;
    float f13 = curved ? 8.0f : 4.0f + swing;
    V3 a = new V3(-6.0f, f13, 18.0f + lift), b = new V3(6.0f, f13, 18.0f + lift);
    // The local player's sleeping offset (YI..YK) is 0 on 1.8.9.
    Mat4 m = emote != null ? emoteBase(pose, f12) : new Mat4().translate((float) pose.x, (float) pose.y, (float) pose.z)
        .rotate((float) Math.toRadians(180.0f - f12), 0.0f, 1.0f, 0.0f).scale(-1.0f, -1.0f, 1.0f)
        .scale(0.9375f, 0.9375f, 0.9375f).translate(0.0f, -1.5078125f, 0.0f);
    float sneakY = pose.sneaking ? -0.5f : 0.0f, sneakZ = pose.sneaking ? -0.5f : 0.0f, chest = pose.chest ? 0.05f : 0.0f;
    if (s.uuid().getLeastSignificantBits() == 0L) m.scale(0.9f, 0.9f, 0.9f);
    m.scale(0.055f, 0.055f, 0.055f);
    m.translate(0.0f, 0.4f, 3.0f);
    if (pose.sneaking) m.rotate((float) Math.toRadians(30.0), 1.0f, 0.0f, 0.0f);
    m.translate(0.0f, sneakY, 0.15f + chest + sneakZ).rotate((float) Math.toRadians(-180.0), 0.0f, 0.0f, 1.0f)
        .rotate((float) Math.toRadians(90.0), 1.0f, 0.0f, 0.0f);
    ThreadLocalRandom r = ThreadLocalRandom.current();
    for (int i = 0; i < 2; ++i) {
      if (!(r.nextFloat() < data.spawnRate)) continue;
      V3 p0 = new V3((float) between(a.x, b.x), (float) between(a.y, b.y), (float) between(a.z, b.z));
      m.transformPosition(p0);
      Particle p = sup.apply(s);
      p.place(p0);
      p.headYaw = pose.headYaw; // NH.H(bto, btp) keeps only the first
      add(p);
    }
  }

  /**
   * {@code aFl.a} (research/src/net/badlion/a/afl_0.java): the MD5 cape's particles. Two tries per frame-of-tick, each
   * spawning with probability {@code spawnRate} at a random point on the 12-unit segment through joint 9 of the cape's
   * current animation pose ({@code jx, jy, jz}), carried through Badlion's own copy of the MD5 cape transform (aDI's,
   * but 5 forward instead of 3 and without the sizing data). As in {@link #cape}, mid-emote it hangs from the
   * {@code low_body} bone and the sleeping offset is 0.
   */
  public static void md5Cape(Equipped e, float jx, float jy, float jz, java.util.UUID uuid) {
    Spawn s = gate(e);
    Function<Spawn, Particle> sup = s == null ? null : supplier(e);
    if (sup == null) return;
    CloakData data = catalog.get(e.type, e.id).cloakParticleData;
    if (data == null) return; // aDI calls aFl only when aNN.bHL() is set
    PlayerPose pose = s.pose();
    float f7 = partialTicks();
    float f10 = pose.bodyYaw + (pose.bodyYaw - pose.lastBodyYaw) * f7;
    V3 a = new V3(jx - 6.0f, jy, jz), b = new V3(jx + 6.0f, jy, jz);
    Mat4 m = emote != null ? emoteBase(pose, f10) : new Mat4().translate((float) pose.x, (float) pose.y, (float) pose.z)
        .rotate((float) Math.toRadians(180.0f - f10), 0.0f, 1.0f, 0.0f).scale(-1.0f, -1.0f, 1.0f)
        .scale(0.9375f, 0.9375f, 0.9375f).translate(0.0f, -1.5078125f, 0.0f);
    float f15 = pose.sneaking ? 1.5f : 0.0f, f3 = pose.sneaking ? -0.6f : 0.0f, f2 = pose.chest ? 0.05f : 0.0f;
    if (uuid == null || uuid.getLeastSignificantBits() == 0L) m.scale(0.9f, 0.9f, 0.9f);
    m.scale(0.055f, 0.055f, 0.055f);
    m.translate(0.0f, 0.4f, 5.0f);
    if (pose.sneaking) m.rotate((float) Math.toRadians(30.0), 1.0f, 0.0f, 0.0f);
    m.translate(0.0f, f15, 0.15f + f2 + f3).rotate((float) Math.toRadians(90.0), 1.0f, 0.0f, 0.0f);
    ThreadLocalRandom r = ThreadLocalRandom.current();
    for (int i = 0; i < 2; ++i) {
      if (!(r.nextFloat() < data.spawnRate)) continue;
      V3 p0 = new V3((float) between(a.x, b.x), (float) between(a.y, b.y), (float) between(a.z, b.z));
      m.transformPosition(p0);
      Particle p = sup.apply(s);
      p.place(p0);
      add(p);
    }
  }

  /**
   * {@code aFo.a} / {@code aFl.a} while emoting: at the player, turned by {@code 180 - (yaw - 180)}, then the emote
   * model's {@code low_body} bone, turned 180 about Z and 0.375 down.
   */
  private static Mat4 emoteBase(PlayerPose pose, float yaw) {
    Mat4 bone = new Mat4();
    System.arraycopy(emote.pose("low_body"), 0, bone.m, 0, 16);
    return new Mat4().translate((float) pose.x, (float) pose.y, (float) pose.z)
        .rotate((float) Math.toRadians(180.0f - (yaw - 180.0f)), 0.0f, 1.0f, 0.0f).mul(bone)
        .rotate((float) Math.toRadians(180.0), 0.0f, 0.0f, 1.0f).translate(0.0f, -0.375f, 0.0f);
  }

  /** {@code XS.c(a, b)}: {@code a} when equal, else uniform in between. */
  private static double between(double a, double b) {
    return a == b ? a : ThreadLocalRandom.current().nextDouble(Math.min(a, b), Math.max(a, b));
  }

  /** Whether this cosmetic has a particle supplier at all (skips the spawn work for most cosmetics). */
  public static boolean hasParticles(CosmeticType type, int id) {
    return catalog != null && catalog.supplierKey(type, id) != null;
  }
}
