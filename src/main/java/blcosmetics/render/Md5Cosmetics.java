package blcosmetics.render;

import blcosmetics.BadlionConfig;
import blcosmetics.BadlionCosmetics;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.ModColor;
import blcosmetics.asset.AssetSource;
import blcosmetics.render.md5.Md5Anim;
import blcosmetics.render.md5.Md5Instance;
import blcosmetics.render.md5.Md5Mesh;
import blcosmetics.render.md5.Md5Playback;
import blcosmetics.render.md5.Md5Playback.Spec;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.util.math.MathHelper;

/**
 * MD5 cosmetics: Badlion's four MD5 drivers ({@code aDL}: cape {@code aDI}, pet {@code aDP}, wings {@code aDR}, and
 * {@code aDN} for hats, ears, tails and the other head/body slots), their shared base {@code aDH} and the model/animation
 * registry {@code aDM}, ported from research/src/net/badlion/a/. Each wearer gets their own playback and skinned copy
 * per cosmetic ({@code ada_0.ctY} of {@code adg_0}), kept until the player is gone. The texture is already bound by the
 * caller ({@code aCY.Q}).
 *
 * <p>Particles: the cape driver's ({@code afl_0}, {@link blcosmetics.render.particle.Emitters#md5Cape}), the hat
 * driver's ({@code afp_0} from {@code aDN}) and the pet driver's ({@code aFq} from {@code aDP}); the MD5 wings driver
 * {@code aDR} has none. Not ported: pet emote animations ({@code ada.btH}, set only by Badlion's emotes, see the pet
 * emote notes in DESIGN) and the Minecraft 1.7/1.15+/1.17+ branches.
 */
public final class Md5Cosmetics {
  private static final String ROOT = "assets/minecraft/blc/textures/cosmetics/";
  private static final Gson GSON = new Gson();

  // Each driver's animation specs (aDI.java:23-25, aDR.java:22, aDN.java:37-38, aDP.java:45-47). One instance each:
  // Badlion compares specs by identity.
  private static final Spec CAPE_RECT = new Spec("rect.md5anim", 30);
  private static final Spec CAPE_CURVED = new Spec("curved.md5anim", 30);
  private static final Spec CAPE_DYNAMIC = new Spec("dynamic.md5anim", 30, 45, 36);
  private static final Spec WINGS_FLAP = new Spec("flapping.md5anim", 80, false);
  private static final Spec HAT_IDLE = new Spec("animation.md5anim");
  private static final Spec HAT_MOVE = new Spec("animation_1.md5anim");
  private static final Spec PET_SHOULDER = new Spec("shoulder.md5anim");
  private static final Spec PET_AIR = new Spec("air.md5anim");
  private static final Spec PET_HEAD = new Spec("head.md5anim");

  private static final OptionalInt WHITE = OptionalInt.of(0xFFFFFFFF);

  /** {@code aCY.b(aNI)} (aCY.java:1482-1497) plus {@code aDN} serving every hat-group slot. */
  private enum Driver {
    CAPE, PET, WINGS, HAT;

    static Driver of(CosmeticType t) {
      return switch (t) {
        case CAPE -> CAPE;
        case PET -> PET;
        case WINGS -> WINGS;
        default -> HAT;
      };
    }

    /** {@code aDK.ak}: the models folder. {@code aDN.ak} sends EARS and TAIL to their own folders, every other slot to hat/. */
    String dir(CosmeticType t) {
      return ROOT + switch (this) {
        case CAPE -> "cloak";
        case PET -> "pet";
        case WINGS -> "wing";
        case HAT -> t == CosmeticType.EARS ? "ears" : t == CosmeticType.TAIL ? "tail" : "hat";
      } + "/models/";
    }
  }

  /** The models folder an MD5 cosmetic of type {@code t} loads from ({@code aDK.ak}). */
  public static String modelDir(CosmeticType t) {
    return Driver.of(t).dir(t);
  }

  record Key(CosmeticType type, int id) {}

  /** {@code aDM.c}: a cosmetic's meshes (its models.json entry, then its sub-models), loaded once. */
  private static final class Model {
    final String dir, dirName;
    volatile List<Md5Mesh> meshes = List.of();
    volatile boolean loaded;

    Model(String dir, String dirName) {
      this.dir = dir;
      this.dirName = dirName;
    }
  }

  /** {@code adg_0} with its timers ({@code aCQ}, {@code aCR}, {@code aCS}, {@code aCT}): one wearer's state for one cosmetic. */
  static final class State {
    final Model model;
    /** {@code adg_0.cuC}: which mesh file draws (pets pick one per pose). */
    int meshIndex;
    final Md5Instance[] instances;
    /** {@code aCQ.csx}/{@code csy} (cape), {@code csz} (the others' last frame time). */
    long last = -1L;
    double speed;
    /** {@code aCS.csA}/{@code csB}: the pet's last position and its pause-until time. */
    float petLastPos;
    long petPauseUntil = -1L;
    /** {@code adn_0.emoteNameToAnimation}: one spec per companion emote, kept (a new spec would restart the animation). */
    final java.util.Map<String, Spec> emoteSpecs = new java.util.HashMap<>();
    /** {@code aCV.brH()}, parsed once per equipped instance. */
    Equipped prefsFor;
    PetPrefs prefs;

    State(Model model) {
      this.model = model;
      this.instances = new Md5Instance[model.meshes.size()];
    }

    /** {@code adg_0.btV}. */
    Md5Instance instance() {
      Md5Instance i = instances[meshIndex];
      if (i == null) instances[meshIndex] = i = new Md5Instance(model.meshes.get(meshIndex));
      return i;
    }
  }

  /**
   * {@code adn_0}: the wearer's companion settings, Gson-read from the {@code petData} string in the cosmetic data
   * ({@code aCV.bro}, aCV.java:112-130). Defaults from {@code adn_0()}; enums kept as their names (an unknown side reads
   * as LEFT, as Badlion's null enum compares).
   */
  static final class PetPrefs {
    boolean animationEnabled = true;
    long animationDelay = 0L;
    String side = "RIGHT";
    String pose = "SHOULDER";
    String petName = "";
    float nameTagScale = 1.0f;
    float offsetX, offsetY, offsetZ;
    /** {@code ado_0}: a Mini Me's own skin (a player's, by the hash of its texture URL), or null for the wearer's. */
    PetSkin petSkin;

    static final class PetSkin {
      java.util.UUID uuid;
      String name;
      String variant;
      String imageUrlHash;
    }

    /** Parsed once per {@code petData} value and catalog entry (stage 14); callers only read the result. */
    private static final ParsedData<Catalog.Def, PetPrefs> PARSED = new ParsedData<>("petData", PetPrefs::parse);

    static PetPrefs of(Equipped e, Catalog.Def def) {
      return PARSED.get(e, def);
    }

    private static PetPrefs parse(JsonElement raw, Catalog.Def def) {
      if (raw != null) {
        try {
          PetPrefs p = GSON.fromJson(raw.getAsString(), PetPrefs.class);
          if (p != null) return p;
        } catch (RuntimeException bad) {
          // Badlion logs and falls back to the defaults.
        }
      }
      PetPrefs p = new PetPrefs();
      if (def.pet().onHead) p.pose = "HEAD";
      return p;
    }

    boolean right() {
      return "RIGHT".equals(side);
    }
  }

  private final AssetSource assets;
  private final Binder binder;
  /** {@code aDM.cwc}. */
  private final Map<Key, Model> models = new ConcurrentHashMap<>();
  /** {@code aDM.cwd}: animations by path. An empty slot is Badlion's {@code cvZ}: still loading, or failed for good. */
  private final Map<String, Optional<Md5Anim>> anims = new ConcurrentHashMap<>();
  private final ExecutorService loader = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "Badlion Cosmetics MD5");
    t.setDaemon(true);
    return t;
  });

  public Md5Cosmetics(AssetSource assets, Binder binder) {
    this.assets = assets;
    this.binder = binder;
  }

  /**
   * {@code aDH.a(ada, model, aCV)} (aDH.java:47-85): start loading the cosmetic's meshes on first sight; once loaded,
   * draw it through its driver between {@code aDH}'s state prologue and epilogue. True if it drew.
   */
  public boolean render(RenderContext c, Equipped e, Catalog.Def def) {
    Driver d = Driver.of(e.type);
    Key key = new Key(e.type, e.id);
    Model m = models.get(key);
    if (m == null) {
      Catalog.ModelDef md = binder.catalog().model(def);
      if (md != null && md.md5format) load(key, d.dir(e.type), md);
      return false;
    }
    if (!m.loaded) return false;
    State s = c.md5.get(key); // ada_0.ctY, on the wearer (A3-H1); no capturing lambda per draw
    if (s == null) c.md5.put(key, s = new State(m));
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableRescaleNormal();
    GlStateManager.disableLighting();
    boolean drew = switch (d) {
      case CAPE -> cape(c, e, def, s);
      case WINGS -> wings(c, e, def, s);
      case HAT -> hat(c, e, def, s);
      case PET -> pet(c, e, def, s);
    };
    GlStateManager.disableBlend();
    GlStateManager.enableLighting();
    GlStateManager.disableRescaleNormal();
    return drew;
  }

  /**
   * {@code aDM.a(aDK, aCV, aoa_0)} + {@code aDM.a(aDK, aCV, aoa_0, c)} (aDM.java:62-92,127-132): the entry's mesh and
   * each sub-model's, as {@code <dir><entry.modelName>/<modelName>.md5mesh}. Any failure leaves it unloaded for good.
   */
  private void load(Key key, String dir, Catalog.ModelDef md) {
    Model m = new Model(dir, md.modelName);
    if (models.putIfAbsent(key, m) != null) return;
    loader.execute(() -> {
      try {
        List<Catalog.ModelDef> parts = new ArrayList<>();
        parts.add(md);
        if (md.subModels != null) parts.addAll(md.subModels);
        List<Md5Mesh> meshes = new ArrayList<>();
        for (Catalog.ModelDef part : parts) {
          String path = dir + m.dirName + "/" + part.modelName + ".md5mesh";
          byte[] bytes = assets.read(path).orElseThrow(() -> new java.io.FileNotFoundException(path));
          meshes.add(Md5Mesh.parse(bytes));
        }
        m.meshes = List.copyOf(meshes);
        m.loaded = true;
      } catch (blcosmetics.asset.ChunkUnavailableException ex) {
        models.remove(key, m); // not a miss: loaded again on the next request once the chunk is back (R1)
      } catch (Exception ex) {
        BadlionCosmetics.LOG.warn("Couldn't load MD5 cosmetic {}/{}: {}", key.type(), key.id(), ex.toString());
      }
    });
  }

  /** The anim cache path for a spec ({@code aDM.a.makeString}). */
  private static String animPath(State s, Spec spec) {
    return s.model.dir + s.model.dirName + "/" + spec.location();
  }

  /**
   * {@code aDM.a(aDK, c, ada, aCV)} (aDM.java:94-125): ask the driver which animation plays now; if it differs from the
   * current one (by identity), start the new one, blending over models.json's {@code transitionTime}. The animation loads
   * in the background on first request.
   */
  private void configure(Driver d, RenderContext c, Equipped e, Catalog.Def def, State s) {
    Md5Playback current = s.instance().playback();
    Spec spec = spec(d, c, e, def, s);
    Md5Playback now = s.instance().playback();
    boolean changed = spec == null ? now != null : now == null || spec != now.spec();
    if (current != null && !changed) return;
    if (spec != null) {
      String path = animPath(s, spec);
      Optional<Md5Anim> slot = anims.get(path);
      if (slot == null) {
        anims.put(path, Optional.empty());
        loader.execute(() -> loadAnim(path));
        return;
      }
      if (slot.isEmpty()) return;
      current = Md5Playback.of(slot.get(), spec);
    }
    Catalog.ModelDef md = binder.catalog().model(def);
    if (current == null || md == null) return;
    s.instance().transitionTo(current, md.animation().transitionTime);
  }

  private void loadAnim(String path) {
    try {
      Optional<byte[]> bytes = assets.read(path);
      if (bytes.isPresent()) anims.put(path, Optional.of(Md5Anim.parse(bytes.get())));
    } catch (blcosmetics.asset.ChunkUnavailableException ex) {
      anims.remove(path); // not a miss: loaded again on the next request (R1)
    } catch (Exception ex) {
      BadlionCosmetics.LOG.warn("Couldn't load MD5 animation {}: {}", path, ex.toString());
    }
  }

  /** {@code aDK.b(ada, aCV)} per driver. */
  private Spec spec(Driver d, RenderContext c, Equipped e, Catalog.Def def, State s) {
    return switch (d) {
      // aDI.b (aDI.java:33-50)
      case CAPE -> switch (e.cloakStyle) {
        case RECTANGLE -> CAPE_RECT;
        case CURVED_RECTANGLE -> CAPE_CURVED;
        case DYNAMIC_CURVE -> CAPE_DYNAMIC;
      };
      // aDR.b (aDR.java:29-31)
      case WINGS -> WINGS_FLAP;
      // aDN.b (aDN.java:59-72): MOVE models switch to animation_1 above 0.05 horizontal speed.
      case HAT -> {
        Catalog.ModelDef md = binder.catalog().model(def);
        boolean move = md != null && "MOVE".equals(md.animation().animationType);
        yield move && (float) Math.sqrt((float) c.motionX * (float) c.motionX + (float) c.motionZ * (float) c.motionZ) > 0.05f ? HAT_MOVE : HAT_IDLE;
      }
      case PET -> petSpec(c, e, def, s);
    };
  }

  /**
   * {@code aDP.b} (aDP.java:57-108): POSE_SWITCH picks the pose's animation and mesh file (air 0, shoulder 1, head 2,
   * clamped to the files there are), falling back from head to shoulder when the model has no head animation;
   * FRAME_CYCLE plays {@code frame-<n>.md5anim} for the texture frame (a new spec each call, as in Badlion).
   */
  /** {@code aDP.cwt}: the pet emote the driver last drew (one field for every companion, as Badlion's). */
  private String petEmoteSeen;

  private Spec petSpec(RenderContext c, Equipped e, Catalog.Def def, State s) {
    // aDP.java:66-68: a companion emote started by its keybind plays instead (adn_0.lB: its name to <modelName>.md5anim)
    if (!c.emoting && c.petEmote != null && def.pet().emotes != null)
      for (Catalog.PetEmote em : def.pet().emotes)
        if (c.petEmote.equals(em.displayName)) return s.emoteSpecs.computeIfAbsent(em.displayName, k -> new Spec(em.modelName + ".md5anim"));
    String pose = prefs(e, def, s).pose;
    if (c.emoting) pose = "AIR";
    Catalog.PetAnimation anim = def.pet().animation();
    if ("POSE_SWITCH".equals(anim.animationType)) {
      Optional<Md5Anim> head = anims.get(animPath(s, PET_HEAD));
      if (head != null && head.isEmpty() && "HEAD".equals(pose)) pose = "SHOULDER";
      Spec spec;
      int index;
      switch (pose) {
        case "HEAD" -> { spec = PET_HEAD; index = 2; }
        case "SHOULDER" -> { spec = PET_SHOULDER; index = 1; }
        case "AIR" -> { spec = PET_AIR; index = 0; }
        default -> throw new IllegalStateException("Unexpected value: " + pose);
      }
      s.meshIndex = MathHelper.clamp(index, 0, s.model.meshes.size() - 1);
      return spec;
    }
    if ("FRAME_CYCLE".equals(anim.animationType)) {
      int frame = FrameClock.frame(def, e.type, e.id);
      return new Spec("frame-" + (int) Math.floor((double) frame / (double) anim.framesPerAnimation) + ".md5anim");
    }
    return null;
  }

  private static PetPrefs prefs(Equipped e, Catalog.Def def, State s) {
    if (s.prefsFor != e) {
      s.prefsFor = e;
      s.prefs = PetPrefs.of(e, def);
    }
    return s.prefs;
  }

  /**
   * {@code aDI.a} (aDI.java:55-115): the cape transform, then a time step from movement: forward 1.2x while moving
   * (squared chase-plus-vertical speed above 0.1, 0.03 sneaking, and at least half the last frame's), else rewinding
   * 1.6x toward rest; half speed sneaking; 0 while paused. The clock is the cosmetic tick counter plus the partial tick.
   */
  private boolean cape(RenderContext c, Equipped e, Catalog.Def def, State s) {
    float sneakY = c.sneaking ? 1.5f : 0.0f;
    float sneakZ = c.sneaking ? -0.6f : 0.0f;
    float armor = c.chest ? 0.9f : 0.0f;
    GlStateManager.pushMatrix();
    if (c.emoting) c.attach(RenderContext.Part.BODY);
    if (c.uuid == null || c.uuid.getLeastSignificantBits() == 0L) GlStateManager.scaled(0.9, 0.9, 0.9);
    GlStateManager.scaled(0.055, 0.055, 0.055);
    GlStateManager.translatef(0.0f, 0.4f, 3.0f);
    if (c.sneaking) GlStateManager.rotatef(30.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.translatef(0.0f, sneakY, 0.15f + armor + sneakZ);
    GlStateManager.rotatef(90.0f, 1.0f, 0.0f, 0.0f);
    Catalog.Sizing sz = def.sizing();
    GlStateManager.translatef(sz.offsetX, sz.offsetY, sz.offsetZ);
    GlStateManager.scalef(sz.scale, sz.scale, sz.scale);
    boolean shoulders = e.shoulders && !c.chest;
    configure(Driver.CAPE, c, e, def, s);
    double speed = c.capeDx * c.capeDx + c.capeDz * c.capeDz + c.motionY * c.motionY * 2.5;
    boolean moving = speed >= s.speed / 2.0 && speed > (c.sneaking ? 0.03 : 0.1);
    long l = (long) (((double) FrameClock.ticks() + (double) c.partial) * 50.0);
    s.speed = speed;
    s.last = s.last == -1L ? l : s.last;
    float step = Minecraft.getInstance().isPaused() ? 0.0f
        : (moving ? 1.2f : -1.6f) * (float) (l - s.last) / (c.sneaking ? 2000.0f : 1000.0f);
    s.instance().drawCloak(shoulders, c.sneaking, step, c.light, CosmeticGlint.color(e));
    s.last = l;
    // aDI.java:110-112: the cape's particles (aFl) when its catalog entry has cloakParticleData.
    float[] joint = s.instance().jointPosition(9);
    if (joint != null) blcosmetics.render.particle.Emitters.md5Cape(e, joint[0], joint[1], joint[2], c.uuid);
    GlStateManager.popMatrix();
    return true;
  }

  /**
   * {@code aDR.a} (aDR.java:33-85): the wing transform and the SINGLE layout (one wing, then the same skinned mesh mirrored
   * for the other), stepped by wall-clock time. Tinted with the mod colour when the wing allows chroma ({@code aCY.X}).
   */
  private boolean wings(RenderContext c, Equipped e, Catalog.Def def, State s) {
    long now = System.currentTimeMillis();
    if (s.last == -1L) configure(Driver.WINGS, c, e, def, s);
    Md5Instance inst = s.instance();
    if (inst.playback() == null) return false;
    GlStateManager.pushMatrix();
    if (c.emoting) c.attach(RenderContext.Part.BODY);
    GlStateManager.rotatef(90.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.translatef(0.0f, 0.165f, -0.15f);
    GlStateManager.scaled(0.1, 0.1, 0.1);
    if (c.sneaking) GlStateManager.rotatef(30.0f, 1.0f, 0.0f, 0.0f);
    float sneak = c.sneaking ? 1.4f : 0.0f;
    float armor = c.chest ? 0.5f : 0.0f;
    GlStateManager.translatef(0.0f, armor, -sneak);
    float scale = WingRenderer.actualWingsScale();
    GlStateManager.scalef(scale, scale, scale);
    s.last = s.last == -1L ? now : s.last;
    long elapsed = now - s.last;
    OptionalInt tint = def.allowChroma ? tint(e.color(binder.catalog())) : WHITE;
    GlStateManager.translatef(-1.25f, 0.0f, 0.0f);
    inst.draw((float) elapsed / 1000.0f, true, tint, c.light);
    GlStateManager.scalef(-1.0f, 1.0f, 1.0f);
    GlStateManager.translatef(-2.5f, 0.0f, 0.0f);
    inst.draw(0.0f, true, tint, c.light);
    s.last = now;
    GlStateManager.popMatrix();
    return true;
  }

  /**
   * {@code aDN.a} (aDN.java:74-135): head or body anchor ({@code aDN.an}: NECK, TAIL, BELT, BACK hang from the body),
   * hidden with a helmet unless "Head Cosmetics With Helmet", Badlion's head offsets ({@link HeadOffsets}), the 1.8
   * sneak offset (not ids 24 and 26), models.json translation (y negated), a 90 degree X turn and models.json scale.
   */
  private boolean hat(RenderContext c, Equipped e, Catalog.Def def, State s) {
    configure(Driver.HAT, c, e, def, s);
    Md5Instance inst = s.instance();
    if (inst.playback() == null) return false;
    boolean head = !(e.type == CosmeticType.NECK || e.type == CosmeticType.TAIL || e.type == CosmeticType.BELT || e.type == CosmeticType.BACK);
    if (!BadlionConfig.headCosmeticsWithHelmet && head && c.helmet) return false;
    Catalog.ModelDef md = binder.catalog().model(def);
    if (md == null) return false;
    double scale = md.scale;
    GlStateManager.pushMatrix();
    if (head) c.attach(RenderContext.Part.HEAD);
    else c.attach(RenderContext.Part.BODY);
    if (c.uuid != null) scale += HeadOffsets.apply(e, def.modelName, c);
    GlStateManager.clearColor();
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableRescaleNormal();
    GlStateManager.disableLighting();
    if (c.sneaking && e.id != 24 && e.id != 26) GlStateManager.translatef(0.0f, 0.2f, 0.0f);
    float tx = md.translation == null ? 0.0f : md.translation.x;
    float ty = md.translation == null ? 0.0f : md.translation.y;
    float tz = md.translation == null ? 0.0f : md.translation.z;
    GlStateManager.translatef(tx, -ty, tz);
    GlStateManager.rotatef(90.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.scaled(scale, scale, scale);
    // Badlion re-runs aDM.a here on the first frame (aDN.java:124-126); configure above already did this frame.
    long now = System.currentTimeMillis();
    s.last = s.last == -1L ? now : s.last;
    long elapsed = now - s.last;
    inst.draw((float) elapsed / 1000.0f, true, WHITE, c.light);
    s.last = now;
    blcosmetics.render.particle.Emitters.head(e); // aDN.java:155: afp_0 at the head, as the OBJ hats spawn
    GlStateManager.popMatrix();
    return true;
  }

  /**
   * {@code aDP.a} (aDP.java:110-213): shoulder, floating or head placement from the wearer's pet settings and the
   * cosmetic's sizing, the pet's lighting/culling/shading flags, joint 8 of pets 14 and 15 hidden outside frames
   * 73..156, the mod colour, and the optional pause of {@code animationDelay} ms after each loop.
   */
  private boolean pet(RenderContext c, Equipped e, Catalog.Def def, State s) {
    configure(Driver.PET, c, e, def, s);
    Md5Instance inst = s.instance();
    if (inst.playback() == null) return false;
    Catalog.PetData pet = def.pet();
    PetPrefs p = prefs(e, def, s);
    boolean right = p.right();
    boolean onHead = "HEAD".equals(p.pose);
    boolean animate = p.animationEnabled;
    float[] off = offset(c, p.pose, right, p.offsetX, p.offsetY, p.offsetZ);
    float x = off[0], y = off[1], z = off[2];
    GlStateManager.pushMatrix();
    if (c.emoting) {
      c.attach(RenderContext.Part.HEAD);
      if (!onHead) {
        y -= 0.25f;
        x += right ? -0.2f : 0.2f;
      }
    }
    GlStateManager.pushMatrix();
    Catalog.Sizing sz = def.sizing();
    float px = right || onHead ? sz.offsetX : -sz.offsetX;
    float py = -sz.offsetY;
    float pz = right || onHead ? sz.offsetZ : -sz.offsetZ;
    if (onHead) {
      GlStateManager.rotatef(c.headYaw - c.bodyYaw, 0.0f, 1.0f, 0.0f);
      GlStateManager.rotatef(c.pitch, 1.0f, 0.0f, 0.0f);
    }
    GlStateManager.translatef(px, py, pz);
    GlStateManager.translatef(x, y, z);
    GlStateManager.rotatef(180.0f, 0.0f, 0.0f, 1.0f);
    GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(-90.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.scaled(sz.scale, sz.scale, sz.scale);
    GlStateManager.scaled(0.1, 0.1, 0.1);
    long now = System.currentTimeMillis();
    s.last = s.last == -1L ? now : s.last;
    long elapsed = now - s.last;
    if (s.petPauseUntil != -1L) {
      if (now < s.petPauseUntil) animate = false;
      else s.petPauseUntil = -1L;
    }
    if (!java.util.Objects.equals(petEmoteSeen, c.petEmote)) { // aDP.java:184-187: a new emote starts still for a frame
      petEmoteSeen = c.petEmote;
      animate = false;
    }
    // aDP.a(aht, aCV, ada, aNQ) (aDP.java:215-238)
    if (e.id == 14 || e.id == 15) {
      Md5Playback pb = inst.playback();
      int frame = (int) (pb.position() * (float) pb.frameRate());
      inst.hideJoint(8, frame < 73 || frame > 156);
    }
    if (pet.lighting && c.inWorld) GlStateManager.enableLighting();
    else GlStateManager.disableLighting();
    if (pet.culled) GlStateManager.enableCull();
    else GlStateManager.disableCull();
    GlStateManager.shadeModel(pet.smooth ? 7425 : 7424);
    inst.draw((float) elapsed / 1000.0f, animate, tint(e.color(binder.catalog())), c.light);
    GlStateManager.enableCull();
    GlStateManager.shadeModel(7424);
    GlStateManager.disableLighting();
    float pos = inst.playback().position();
    if (animate && pos < s.petLastPos && s.petPauseUntil == -1L) {
      s.petPauseUntil = now + p.animationDelay;
      c.petEmote = null; // aDP.java:198-202: the emote played once (ada.lx(null))
    }
    s.last = now;
    s.petLastPos = pos;
    // aDP.java:206: the companion's particles (aFq) at its placement, by the animation's time and joint 0
    blcosmetics.render.particle.Emitters.pet(e, x, y, z, inst.playback().position(), inst.jointPosition(0));
    GlStateManager.popMatrix();
    // aDP.java:208-210: the companion's name over joint 1 (or 0) of its pose, in the world (ada.dH())
    if (p.petName != null && !p.petName.isEmpty() && c.inWorld && (!c.emoting || !blcosmetics.BadlionConfig.hideNameTagsInEmotes)) {
      float[] joint = inst.jointPosition(1);
      if (joint == null) joint = inst.jointPosition(0);
      if (joint != null) PetNameTag.companion(c, p.petName, p.nameTagScale, x, y, z, joint);
    }
    GlStateManager.popMatrix();
    return true;
  }

  /**
   * {@code aDP.a(Vector3f, ada, pose, side, x, y, z, preview)} (aDP.java:268-304), outside the skin preview: on the
   * head it sits 0.5 up (more with a helmet or the hat layer, less sneaking); otherwise on the chosen shoulder, floating
   * a bit further out and up for AIR; then 0.45 to the side for non-head poses and 0.18 down while sneaking.
   */
  static float[] offset(RenderContext c, String pose, boolean right, float ox, float oy, float oz) {
    float x = 0.0f, y = 0.0f, z = 0.0f;
    if (c.notSkinPreview) {
      // aDP.java:270, 295-302: in a card (ada.btG()) the user's pose and offsets don't apply: the right shoulder's 0.45
      // (the side forced to RIGHT is a local of this helper only; the caller keeps the user's side) (audit 18 N4).
      x = -0.45f;
      if (c.sneaking) y += 0.18f;
      return new float[] {x, y, z};
    }
    if ("HEAD".equals(pose)) {
      y -= 0.5f;
      if (c.helmet) y -= 0.066f;
      else if (c.hatLayer) y -= 0.03f; // ada.Rc().a(UV.HAT): the wearer's hat layer setting (N13a)
      if (c.sneaking) y += 0.08f;
      x += ox;
      y -= oy;
      z += oz;
    } else {
      x += right ? ox : -ox;
      y -= oy;
      z += right ? oz : -oz;
      if ("AIR".equals(pose)) {
        x += right ? -0.15f : 0.15f;
        y -= 0.1f;
      }
      x = right ? x - 0.45f : x + 0.45f;
    }
    if (c.sneaking) y += 0.18f;
    return new float[] {x, y, z};
  }

  /** The tint {@code aht_0} applies: the colour, or none for chroma ({@code aCO.brk}). */
  private static OptionalInt tint(ModColor color) {
    return color.chroma() ? OptionalInt.empty() : OptionalInt.of(color.argb());
  }
}
