package blcosmetics.render;

import blcosmetics.Catalog;
import blcosmetics.asset.AssetSource;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The OBJ models of models.json, built the first time a cosmetic needs one ({@code adf_0.btS} builds them all at
 * startup; loading on demand is the same models, cheaper).
 */
public final class Models {
  private final Catalog catalog;
  private final AssetSource assets;
  private final Map<String, ObjModel> models = new HashMap<>();
  private final ExecutorService loader = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "Badlion Cosmetics Models");
    t.setDaemon(true);
    return t;
  });

  public Models(Catalog catalog, AssetSource assets) {
    this.catalog = catalog;
    this.assets = assets;
  }

  /** The OBJ model of a cosmetic, or null when it has none (or it's an MD5 model). */
  public ObjModel get(Catalog.Def def) {
    Catalog.ModelDef m = catalog.model(def);
    if (m == null || m.md5format) return null;
    String key = def.modelKey; // built once per entry (stage 14), not per draw
    if (key == null) def.modelKey = key = def.type + "/" + def.modelName;
    ObjModel model = models.get(key);
    if (model == null) models.put(key, model = new ObjModel(m, def.type, null, assets, loader));
    return model;
  }

  /**
   * Switched off ({@link blcosmetics.ModSwitch}): deletes every model's display lists and drops the models (render
   * thread). The loader thread stops; this instance isn't used again (a switch-on builds new {@code Models}).
   */
  public void release() {
    for (ObjModel m : models.values()) m.release();
    models.clear();
    loader.shutdownNow();
  }

  /** Whether the cosmetic's models.json entry is MD5 ({@code aCY.S}). */
  public boolean isMd5(Catalog.Def def) {
    Catalog.ModelDef m = catalog.model(def);
    return m != null && m.md5format;
  }
}
