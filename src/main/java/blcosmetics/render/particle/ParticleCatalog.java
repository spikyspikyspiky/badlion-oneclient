package blcosmetics.render.particle;

import blcosmetics.CosmeticType;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * The particle fields of cosmetics.json that {@code Catalog.Def} doesn't carry: {@code particleSupplier},
 * {@code particleSpawnRate} and {@code cloakParticleData} ({@code aNN.bHT}, {@code bHU}, {@code bHL};
 * research/src/net/badlion/a/aNN.java). Read once from the same file.
 */
final class ParticleCatalog {
  /** One entry's particle fields, with {@code aNN}'s defaults (spawn rate 1). */
  static final class Entry {
    String particleSupplier;
    int particleSpawnRate = 1;
    CloakData cloakParticleData;
  }

  private static final Gson GSON = new Gson();
  private final Map<CosmeticType, Map<Integer, Entry>> entries = new EnumMap<>(CosmeticType.class);

  ParticleCatalog(byte[] cosmeticsJson) {
    JsonObject registered = JsonParser.parseString(new String(cosmeticsJson, StandardCharsets.UTF_8)).getAsJsonObject()
        .getAsJsonObject("registeredCosmetics");
    for (Map.Entry<String, JsonElement> e : registered.entrySet()) {
      CosmeticType type = CosmeticType.parse(e.getKey());
      if (type == null) continue;
      Map<Integer, Entry> byId = new HashMap<>();
      for (JsonElement item : (JsonArray) e.getValue()) {
        JsonObject o = item.getAsJsonObject();
        if (!o.has("particleSupplier") && !o.has("cloakParticleData")) continue; // nothing to emit
        byId.put(o.get("cosmeticId").getAsInt(), GSON.fromJson(o, Entry.class));
      }
      entries.put(type, byId);
    }
  }

  Entry get(CosmeticType type, int id) {
    Map<Integer, Entry> byId = entries.get(type);
    return byId == null ? null : byId.get(id);
  }

  /**
   * {@code aEK.g(aCX)}: the supplier name, else {@code TYPE_id} for a cosmetic with cloakParticleData, else none.
   */
  String supplierKey(CosmeticType type, int id) {
    Entry e = get(type, id);
    if (e == null) return null;
    if (e.particleSupplier != null) return e.particleSupplier;
    return e.cloakParticleData != null ? type.name() + "_" + id : null;
  }

  /** {@code aNN.bHU()}. */
  int spawnRate(CosmeticType type, int id) {
    Entry e = get(type, id);
    return e == null ? 1 : e.particleSpawnRate;
  }
}
