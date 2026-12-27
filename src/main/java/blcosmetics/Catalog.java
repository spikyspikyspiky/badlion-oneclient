package blcosmetics;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Badlion's cosmetic catalog: {@code blc/cosmetics/cosmetics.json} (per type, one {@link Def} per id; {@code aCY.brV},
 * research/src/net/badlion/a/aCY.java:254-282) and {@code blc/cosmetics/models.json} (per type, {@link ModelDef} by
 * model name; {@code adf_0.btR}, adf_0.java:39-80). The classes copy Badlion's Gson DTOs field for field with their
 * defaults ({@code aNN}, {@code aoa_0} and friends), so Gson fills them the same way.
 */
public final class Catalog {
  private static final Gson GSON = new Gson();

  private final Map<CosmeticType, Map<Integer, Def>> cosmetics;
  private final Map<CosmeticType, Map<String, ModelDef>> models;

  /**
   * {@link #def} by type ordinal and id, for the draws' many lookups per cosmetic per frame without boxing the id
   * (stage 14); null for a type without entries or with ids outside 0..65535, which then use the map.
   */
  private final Def[][] byId = new Def[CosmeticType.values().length][];

  private Catalog(Map<CosmeticType, Map<Integer, Def>> cosmetics, Map<CosmeticType, Map<String, ModelDef>> models) {
    this.cosmetics = cosmetics;
    this.models = models;
    for (Map.Entry<CosmeticType, Map<Integer, Def>> t : cosmetics.entrySet()) {
      int max = -1;
      boolean dense = true;
      for (int id : t.getValue().keySet()) {
        dense &= id >= 0 && id <= 0xFFFF;
        max = Math.max(max, id);
      }
      if (!dense) continue;
      Def[] ids = new Def[max + 1];
      for (Map.Entry<Integer, Def> d : t.getValue().entrySet()) ids[d.getKey()] = d.getValue();
      byId[t.getKey().ordinal()] = ids;
    }
  }

  public static final Catalog EMPTY = new Catalog(Map.of(), Map.of());

  /** Parses both files; types this build doesn't know are skipped, as Gson's enum map skips them in Badlion. */
  public static Catalog parse(byte[] cosmeticsJson, byte[] modelsJson) {
    Map<CosmeticType, Map<Integer, Def>> cosmetics = new EnumMap<>(CosmeticType.class);
    JsonObject registered = json(cosmeticsJson).getAsJsonObject("registeredCosmetics");
    for (Map.Entry<String, JsonElement> e : registered.entrySet()) {
      CosmeticType type = CosmeticType.parse(e.getKey());
      if (type == null) continue;
      Map<Integer, Def> byId = new HashMap<>();
      for (JsonElement item : (JsonArray) e.getValue()) {
        Def def = GSON.fromJson(item, Def.class);
        def.type = type;
        byId.put(def.cosmeticId, def);
      }
      cosmetics.put(type, byId);
    }
    Map<CosmeticType, Map<String, ModelDef>> models = new EnumMap<>(CosmeticType.class);
    JsonObject modelData = json(modelsJson).getAsJsonObject("modelData");
    for (Map.Entry<String, JsonElement> e : modelData.entrySet()) {
      CosmeticType type = CosmeticType.parse(e.getKey());
      if (type == null) continue;
      Map<String, ModelDef> byName = new HashMap<>();
      for (Map.Entry<String, JsonElement> m : e.getValue().getAsJsonObject().entrySet())
        byName.put(m.getKey(), GSON.fromJson(m.getValue(), ModelDef.class));
      models.put(type, byName);
    }
    return new Catalog(cosmetics, models);
  }

  private static JsonObject json(byte[] bytes) {
    return new JsonParser().parse(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
  }

  public Def def(CosmeticType type, int id) {
    Def[] ids = byId[type.ordinal()];
    if (ids != null) return id >= 0 && id < ids.length ? ids[id] : null;
    Map<Integer, Def> map = cosmetics.get(type);
    return map == null ? null : map.get(id);
  }

  /** The models.json entry for a cosmetic ({@code models.json[type][def.modelName]}), or null (flat capes, icons). */
  public ModelDef model(Def def) {
    if (def == null || def.modelName == null) return null;
    Map<String, ModelDef> byName = models.get(def.type);
    return byName == null ? null : byName.get(def.modelName);
  }

  /** Every cosmetics.json entry of a type. */
  public java.util.Collection<Def> defs(CosmeticType type) {
    Map<Integer, Def> byId = cosmetics.get(type);
    return byId == null ? List.of() : byId.values();
  }

  public int size() {
    return cosmetics.values().stream().mapToInt(Map::size).sum();
  }

  /** One cosmetics.json entry ({@code aNN}, research/src/net/badlion/a/aNN.java:19-43). */
  public static final class Def {
    public int cosmeticId;
    public String name;
    public Animation animationData;
    public String modelName;
    public boolean hasModel = true;
    public Sizing sizingData;
    public WingData wingData;
    public Color defaultColor;
    public boolean allowChroma = false;
    public boolean allowSaturation = false;
    public boolean multiLayer = false;
    public int multiLayerColoredIndex = 1;
    public boolean glow = false;
    public boolean transparent = false;
    public String filtering;
    public boolean renderPlayerHead = false;
    public PetData petData;
    /** {@code aNN.bHL()}: a cloak's particle settings; the cloak popup's "Show Particles" row exists only with them. */
    public com.google.gson.JsonElement cloakParticleData;
    /** {@code aNN.bHB()}: swords' and bows' item settings. */
    public ItemData itemData;
    public transient CosmeticType type;
    /** {@code Binder}'s texture paths for this entry, built on first use (they depend only on the fields above). */
    public transient String basePath, overlayPath, wingOverlayPath;
    public transient Map<String, String> subModelPaths;
    /** {@code Models}' key, {@code <type>/<modelName>}, built on first use. */
    public transient String modelKey;

    public Sizing sizing() { return sizingData == null ? Sizing.DEFAULT : sizingData; }
    public WingData wings() { return wingData == null ? WingData.DEFAULT : wingData; }
    /** {@code aNN.bHC()}. */
    public PetData pet() { return petData == null ? PetData.DEFAULT : petData; }
    /** {@code aNN.bHB()}: {@link ItemData#DEFAULT} when absent. */
    public ItemData item() { return itemData == null ? ItemData.DEFAULT : itemData; }
    /** {@code aNU.LINEAR}; everything else is NEAREST. */
    public boolean linear() { return "LINEAR".equals(filtering); }
  }

  /** {@code aNP}: a sword's or bow's item settings (smooth shading, the arrow's offsets, the beam and its colour). */
  public static final class ItemData {
    static final ItemData DEFAULT = new ItemData();
    public boolean smooth = false;
    public boolean animated = false;
    public float arrowFireOffset = 0.0f;
    public float arrowOffset = 0.0f;
    public float arrowScale = 1.0f;
    public boolean beam = false;
    public Color beamColor = new Color();
  }

  /** {@code aNL}: frame count and delay in ms; {@code customFrameDelay} switches to the per-id tables. */
  public static final class Animation {
    public int frames = 1;
    public int frameDelay = 150;
    public boolean customFrameDelay = false;
  }

  /** {@code aob_0}. */
  public static final class Sizing {
    static final Sizing DEFAULT = new Sizing();
    public float scale = 1.0f;
    public float offsetX = 0.0f;
    public float offsetY = 0.0f;
    public float offsetZ = 0.0f;
  }

  /**
   * {@code aNQ}: how a companion draws. Badlion's class has no no-arg constructor, so Gson leaves a missing field false
   * (as here, no initializers); only a missing {@code petData} object takes {@link #DEFAULT} (all true).
   */
  public static final class PetData {
    static final PetData DEFAULT = new PetData(true);
    public boolean lighting, smooth, culled, onHead;
    public PetAnimation petAnimationData;
    /** {@code aNQ.bIe()}: the companion's emotes (only pet 95 has any), each an animation file and a name. */
    public java.util.List<PetEmote> emotes;

    PetData() {}

    private PetData(boolean on) {
      lighting = smooth = culled = on;
    }

    /** {@code aNQ.bIb()}. */
    public PetAnimation animation() { return petAnimationData == null ? PetAnimation.DEFAULT : petAnimationData; }
  }

  /** {@code aNT}: one companion emote, {@code <modelName>.md5anim} named {@code displayName}. */
  public static final class PetEmote {
    public String modelName, displayName;
  }

  /**
   * {@code aNV}: {@code POSE_SWITCH} or {@code FRAME_CYCLE}, and the texture frames per animation for the latter. No
   * initializers, as Gson fills Badlion's (constructor-only) class; {@link #DEFAULT} is {@code aNQ.DEFAULT_ANIM}.
   */
  public static final class PetAnimation {
    static final PetAnimation DEFAULT = new PetAnimation();
    public String animationType;
    public int framesPerAnimation;

    static {
      DEFAULT.animationType = "POSE_SWITCH";
    }
  }

  /** {@code aod_0}: MD5 animation switching ({@code SINGLE} or {@code MOVE}) and the blend time between animations. */
  public static final class AnimationProperties {
    static final AnimationProperties DEFAULT = new AnimationProperties();
    public String animationType = "SINGLE";
    public float transitionTime = 0.2f;
  }

  /** {@code aNS}. */
  public static final class WingData {
    static final WingData DEFAULT = new WingData();
    public float sneakOffset = 1.5f;
    public float sneakZOffset = -1.0f;
    public float armorOffset = 0.5f;
    public float xOffset = 0.0f;
    public float yOffset = 0.0f;
    public float zOffset = 0.0f;
    public float flapBase = -40.0f;
    public boolean wingTranslate = true;
  }

  /** {@code aNM}: floats 0..1. */
  public static final class Color {
    public float red, green, blue, alpha;

    /**
     * ARGB from 0..1 floats, each channel truncated ({@code (int) (x * 255f)}), as both {@code W.E(alpha, r, g, b)} (the
     * default mod colour) and {@code BT.d} (the reset button, audit 17 A5-L1) pack it.
     */
    public int argb() {
      return (int) (alpha * 255f) << 24 | (int) (red * 255f) << 16 | (int) (green * 255f) << 8 | (int) (blue * 255f);
    }
  }

  /** One models.json entry ({@code aoa_0}, research/src/net/badlion/a/aoa_0.java:25-44). */
  public static final class ModelDef {
    public String modelName;
    public Vec4 rotation;
    public Vec3 translation;
    public float scale;
    public boolean flipUVs;
    public boolean applyChroma;
    public List<ModelDef> subModels;
    public Map<String, ModelDef> extraModels;
    public ModelAnimation animationData;
    public boolean md5format;
    public boolean subModelTexture;
    public boolean useSubFolder = true;
    public Sizing sizingData;
    public ShieldData shieldModelData;
    public AnimationProperties animationProperties;

    /** {@code aoa_0.bIw()}. */
    public AnimationProperties animation() { return animationProperties == null ? AnimationProperties.DEFAULT : animationProperties; }

    public ShieldData shield() { return shieldModelData == null ? ShieldData.DEFAULT : shieldModelData; }
  }

  /** {@code aoc_0}: animated OBJ meshes {@code <name>_<i>.obj}. */
  public static final class ModelAnimation {
    public int frames;
    public int frameDelay;
    public boolean customFrameDelay;
  }

  /** {@code aoh_0}. */
  public static final class ShieldData {
    static final ShieldData DEFAULT = new ShieldData();
    public double armScale = 0.125;
    public double backScale = 0.125;
    public float rotationDegreesOffset = 10.0f;
    public float translationDegreesOffset = -0.05f;
    public boolean inverted = false;
    public boolean flush = false;
  }

  public static final class Vec3 {
    public float x, y, z;
  }

  public static final class Vec4 {
    public float x, y, z, w;
  }
}
