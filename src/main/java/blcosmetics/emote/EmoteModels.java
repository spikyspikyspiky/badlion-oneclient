package blcosmetics.emote;

import blcosmetics.BadlionCosmetics;
import blcosmetics.asset.AssetSource;
import blcosmetics.asset.ChunkUnavailableException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * The emote models and registry, {@code ek_2} (research/src/net/badlion/a/ek_2.java:69-368): emotes.json, the
 * default/slim BOBJ models with armor merged in, every action file merged into both, default.json/slim.json, the
 * playable set {@code oT} and the id maps, and props loaded on first use. Mesh order follows Badlion's: the HashMap order
 * of the object names, props after the rest, then every {@code *wear} mesh moved to the end (ek_2.java:195-211).
 */
public final class EmoteModels {
  private static final String MODELS = "assets/minecraft/common/models/";

  /** {@code el_2}: shared meshes and the parsed data (its armatures and actions). */
  static final class Model {
    final Bobj.Data data;
    final List<SkinnedMesh> meshes = new ArrayList<>();

    Model(Bobj.Data data) {
      this.data = data;
    }

    /** {@code el_2.b(a)} (el_2.java:36-49). */
    void add(Bobj.Data d) {
      List<SkinnedMesh> props = new ArrayList<>();
      for (Map.Entry<String, Bobj.Arrays4> e : Bobj.meshes(d).entrySet()) {
        SkinnedMesh m = new SkinnedMesh(e.getKey(), e.getValue());
        if (m.name.startsWith("prop_")) props.add(m);
        else meshes.add(m);
      }
      meshes.addAll(props);
    }

    Bobj.Armature armature() {
      return data.armatures.get("Armature");
    }
  }

  private final AssetSource assets;
  final EmoteTextures textures;
  Model steve, slim;
  ModelConfig steveConfig, slimConfig;
  /** {@code oT}: emote ids with an action. */
  final Set<String> playable = new HashSet<>();
  private final Map<String, List<Integer>> idsByName = new HashMap<>();
  private final Map<Integer, EmoteDef> byCosmeticId = new LinkedHashMap<>();
  private final Set<String> loadedProps = new HashSet<>(), failedProps = new HashSet<>();
  private final Random random = new Random();
  private volatile boolean ready;

  public EmoteModels(AssetSource assets) {
    this.assets = assets;
    this.textures = new EmoteTextures(assets);
  }

  /**
   * Switched off ({@link blcosmetics.ModSwitch}): deletes every mesh's buffers and the textures loaded for the props
   * (render thread). This registry isn't used again; switching on loads a new one ({@link Emotes#reload}).
   */
  void release() {
    ready = false;
    for (Model m : new Model[] {steve, slim})
      if (m != null) for (SkinnedMesh mesh : m.meshes) mesh.release();
    textures.release();
  }

  public boolean ready() {
    return ready;
  }

  private byte[] read(String path) throws java.io.IOException {
    return assets.read(path).orElseThrow(() -> new java.io.IOException("missing " + path));
  }

  private Bobj.Data bobj(String path) throws java.io.IOException {
    return Bobj.parse(new ByteArrayInputStream(read(path)));
  }

  private Bobj.Data bobjIfPresent(String path) throws ChunkUnavailableException {
    try {
      Optional<byte[]> b = assets.read(path);
      return b.isEmpty() ? null : Bobj.parse(new ByteArrayInputStream(b.get()));
    } catch (ChunkUnavailableException e) {
      throw e; // not a missing file: the whole load is tried again (Emotes.init)
    } catch (Exception e) {
      BadlionCosmetics.LOG.error("Failed to load new emote from path: {}", path);
      return null;
    }
  }

  /**
   * {@code ek_2.load()}; run off the render thread. Throws when a CDN chunk can't be had right now, so the caller can try
   * again with a fresh registry; other failures are logged and leave it not ready, as Badlion's.
   */
  public void load() throws ChunkUnavailableException {
    try {
      JsonObject root = new JsonParser().parse(new String(read("blc/cosmetics/emotes.json"), StandardCharsets.UTF_8)).getAsJsonObject();
      List<int[]> order = new ArrayList<>();
      List<EmoteDef> defs = new ArrayList<>();
      for (JsonElement el : root.getAsJsonArray("emoteData")) {
        JsonObject entry = el.getAsJsonObject(), e = entry.getAsJsonObject("emote");
        List<String> props = new ArrayList<>();
        if (e.get("props") instanceof JsonArray a) for (JsonElement p : a) props.add(p.getAsString());
        defs.add(new EmoteDef(str(e, "classImpl"), str(e, "id"), str(e, "title"), e.has("looping") ? e.get("looping").getAsInt() : 1,
            e.has("supportsRunning") && e.get("supportsRunning").getAsBoolean(), str(e, "nextId"), List.copyOf(props)));
        order.add(new int[] {entry.get("cosmeticId").getAsInt()});
      }
      Bobj.Data actions = bobj(MODELS + "actions.bobj");
      Bobj.Data armor = bobj(MODELS + "armor.bobj");
      Bobj.Data steveData = bobj(MODELS + "default.bobj");
      Bobj.Data slimData = bobj(MODELS + "slim.bobj");
      List<Bobj.Data> extra = new ArrayList<>(); // ek_2.a(ads_0): emotes/0.bobj, 1.bobj... then emotes/emote_<id>.bobj
      for (int n = 0; ; n++) {
        Bobj.Data d = bobjIfPresent(MODELS + "emotes/" + n + ".bobj");
        if (d == null) break;
        extra.add(d);
      }
      for (EmoteDef d : defs) {
        Bobj.Data e = bobjIfPresent(MODELS + "emotes/emote_" + d.id + ".bobj");
        if (e != null) extra.add(e);
      }
      ModelConfig steveCfg = ModelConfig.parse(json(MODELS + "default.json"));
      ModelConfig slimCfg = ModelConfig.parse(json(MODELS + "slim.json"));
      Bobj.merge(steveData, Collections.singletonList(armor));
      Bobj.merge(slimData, Collections.singletonList(armor));
      for (Bobj.Data d : extra) actions.actions.putAll(d.actions);
      steveData.actions.putAll(actions.actions);
      slimData.actions.putAll(actions.actions);
      Model s = new Model(steveData), sl = new Model(slimData);
      s.add(steveData);
      sl.add(slimData);
      for (Model m : new Model[] {s, sl}) { // ek_2.java:195-211: *wear meshes to the end
        List<Integer> wear = new ArrayList<>();
        for (int i = 0; i < m.meshes.size(); ++i) if (m.meshes.get(i).name.endsWith("wear")) wear.add(i);
        for (int i : wear) m.meshes.add(m.meshes.get(i));
        for (int i = wear.size() - 1; i > -1; --i) m.meshes.remove((int) wear.get(i));
      }
      s.armature().enabled = true;
      sl.armature().enabled = true;
      for (String name : actions.actions.keySet()) {
        if (!name.startsWith("emote_") || name.endsWith("_IK")) continue;
        String id = name.substring(6);
        int colon = id.indexOf(':');
        if (colon != -1) id = id.substring(0, colon);
        playable.add(id);
      }
      for (int i = 0; i < defs.size(); i++) {
        EmoteDef d = defs.get(i);
        int cosmeticId = order.get(i)[0];
        if (!playable.contains(d.id)) {
          BadlionCosmetics.LOG.debug("No emote registered for '{}' !", d.id);
          continue;
        }
        idsByName.computeIfAbsent(d.id, k -> new ArrayList<>()).add(cosmeticId);
        byCosmeticId.put(cosmeticId, d);
      }
      steveData.release();
      slimData.release();
      steve = s;
      slim = sl;
      steveConfig = steveCfg;
      slimConfig = slimCfg;
      ready = true;
      BadlionCosmetics.LOG.info("Loaded {} emotes", byCosmeticId.size());
    } catch (ChunkUnavailableException e) {
      throw e;
    } catch (Exception e) {
      BadlionCosmetics.LOG.error("Error registering emotes", e);
    }
  }

  private JsonObject json(String path) throws java.io.IOException {
    return new JsonParser().parse(new String(read(path), StandardCharsets.UTF_8)).getAsJsonObject();
  }

  private static String str(JsonObject o, String key) {
    return o.get(key) instanceof com.google.gson.JsonPrimitive p ? p.getAsString() : null;
  }

  /** {@code ac(id)}: the cosmetic id for an emote id, random when several share it; -1 if none. */
  public int cosmeticId(String id) {
    List<Integer> list = idsByName.get(id);
    if (list == null || list.isEmpty()) return -1;
    return list.size() > 1 ? list.get(random.nextInt(list.size())) : list.get(0);
  }

  /** {@code Z(n)}. */
  public EmoteDef byCosmeticId(int id) {
    return byCosmeticId.get(id);
  }

  /** {@code ad(id)}. */
  public EmoteDef byId(String id) {
    return byCosmeticId(cosmeticId(id));
  }

  /** {@code ek_2.ab(id)}: the title, or the id itself. */
  public String title(String id) {
    EmoteDef e = byId(id);
    return e == null ? id : e.title;
  }

  /** {@code oT} in its iteration order (Badlion's emote list order in the Emotes menu, {@code kj_2.qy}). */
  public Set<String> playableIds() {
    return Collections.unmodifiableSet(playable);
  }

  /** Every registered emote, keyed by cosmetic id in emotes.json order (the menu's catalog order). */
  public Map<Integer, EmoteDef> all() {
    return Collections.unmodifiableMap(byCosmeticId);
  }

  /** {@code ah(prop)} (ek_2.java:346-368): loads a prop once and appends its meshes to both models. Render thread. */
  void loadProp(String prop) {
    if (loadedProps.contains(prop) || failedProps.contains(prop)) return;
    BadlionCosmetics.LOG.info("Loading prop {}", prop);
    try {
      Bobj.Data d = bobj(MODELS + "props_separated/" + prop + ".bobj");
      for (Bobj.Obj o : d.objects) o.armature = steve.data.armatures.get(o.armatureName);
      steve.add(d);
      for (Bobj.Obj o : d.objects) o.armature = slim.data.armatures.get(o.armatureName);
      slim.add(d);
      loadedProps.add(prop);
    } catch (Exception e) {
      BadlionCosmetics.LOG.error("Error loading prop {}", prop, e);
      failedProps.add(prop); // A4-L9: logged once, not retried at every start and stop
    }
  }
}
