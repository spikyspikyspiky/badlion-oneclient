package blcosmetics.render;

import blcosmetics.BadlionCosmetics;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.ModColor;
import blcosmetics.asset.AssetSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * A models.json OBJ model with its sub-models and extra models: Badlion's {@code adm_0}
 * (research/src/net/badlion/a/adm_0.java). Meshes load in the background; {@link #ready()} is {@code adm_0.bun()}.
 */
public final class ObjModel {
  public final Catalog.ModelDef def;
  public final CosmeticType type;
  private final String parent;
  /** One per file of {@link #files()}; a load that failed on an unavailable CDN chunk is replaced by {@link #ready()}. */
  private final List<CompletableFuture<ObjMesh>> meshes = new ArrayList<>();
  private final List<String> paths;
  private final AssetSource assets;
  private final Executor loader;
  public final List<ObjModel> subModels;
  public final Map<String, ObjModel> extraModels;

  /** Deletes the display lists of its meshes, its sub-models' and its extra models' (render thread). */
  void release() {
    for (CompletableFuture<ObjMesh> m : meshes) {
      ObjMesh mesh = m.getNow(null);
      if (mesh != null) mesh.release();
    }
    if (subModels != null) for (ObjModel sub : subModels) sub.release();
    if (extraModels != null) for (ObjModel extra : extraModels.values()) extra.release();
  }

  ObjModel(Catalog.ModelDef def, CosmeticType type, String parent, AssetSource assets, Executor loader) {
    this.def = def;
    this.type = type;
    this.parent = parent;
    this.assets = assets;
    this.loader = loader;
    this.paths = files();
    for (String path : paths) meshes.add(CompletableFuture.supplyAsync(() -> load(assets, path), loader));
    String name = def.modelName;
    if (def.subModels != null) {
      subModels = new ArrayList<>();
      for (Catalog.ModelDef sub : def.subModels) subModels.add(new ObjModel(sub, type, parent != null ? parent : name, assets, loader));
    } else subModels = null;
    if (def.extraModels != null) {
      extraModels = new LinkedHashMap<>();
      for (Map.Entry<String, Catalog.ModelDef> e : def.extraModels.entrySet())
        extraModels.put(e.getKey(), new ObjModel(e.getValue(), type, parent != null ? parent : name, assets, loader));
    } else extraModels = null;
  }

  /** The mesh, or null when it's missing or broken; fails (not cached as a miss) when its CDN chunk can't be had now. */
  private ObjMesh load(AssetSource assets, String path) {
    try {
      Optional<byte[]> bytes = assets.read(path);
      if (bytes.isEmpty()) {
        BadlionCosmetics.LOG.warn("Badlion model missing: {}", path);
        return null;
      }
      return ObjMesh.parse(bytes.get(), def.flipUVs);
    } catch (blcosmetics.asset.ChunkUnavailableException e) {
      throw new java.util.concurrent.CompletionException(e);
    } catch (Exception e) {
      BadlionCosmetics.LOG.warn("Couldn't load Badlion model {}: {}", path, e.toString());
      return null;
    }
  }

  /**
   * {@code adm_0.bul()}: {@code blc/textures/cosmetics/<dir>/models/[<folder>/]<model>.obj}, the folder being the
   * model's own name (or its parent's) when it uses sub-folders and has sub or extra models; animated models are
   * {@code <folder>/<model>_<i>.obj}.
   */
  List<String> files() {
    String root = "assets/minecraft/blc/textures/cosmetics/" + type.modelDir() + "/models/";
    String name = def.modelName;
    boolean sub = def.useSubFolder;
    if (def.animationData == null) {
      String folder = sub && (def.subModels != null || def.extraModels != null) ? name + "/" : "";
      if (parent != null && sub) folder = parent + "/";
      return List.of(root + folder + name + ".obj");
    }
    List<String> out = new ArrayList<>();
    for (int i = 0; i < def.animationData.frames; i++)
      out.add(root + (parent != null && sub ? parent : name) + "/" + name + "_" + i + ".obj");
    return out;
  }

  /**
   * {@code adm_0.bun()}: every mesh of this model, its sub-models and extras has loaded. Render thread: a mesh whose CDN
   * chunk couldn't be had is loaded again once the chunk is ready (R1).
   */
  public boolean ready() {
    boolean done = true;
    for (int i = 0; i < meshes.size(); i++) {
      CompletableFuture<ObjMesh> m = meshes.get(i);
      if (m.isCompletedExceptionally()) {
        String path = paths.get(i);
        if (assets.ready(path)) meshes.set(i, CompletableFuture.supplyAsync(() -> load(assets, path), loader));
        else assets.prefetch(path);
        done = false;
      } else if (!m.isDone()) done = false;
    }
    if (!done) return false;
    if (subModels != null) for (ObjModel s : subModels) if (!s.ready()) return false;
    if (extraModels != null) for (ObjModel s : extraModels.values()) if (!s.ready()) return false;
    return true;
  }

  /** The mesh for animation frame {@code frame} (clamped as {@code adm_0.a(int, boolean, aCV)} does), or null. */
  public ObjMesh mesh(int frame) {
    if (meshes.isEmpty()) return null;
    int n = def.animationData != null ? Math.min(frame, def.animationData.frames - 1) : 0;
    n = Math.max(0, Math.min(n, meshes.size() - 1));
    return meshes.get(n).getNow(null);
  }

  /** Draws frame {@code frame} of this model only (not its sub-models), never per-vertex chroma. */
  public void draw(int frame) {
    draw(frame, null);
  }

  /**
   * {@code adm_0.a(frame, false, aCV)}: frame {@code frame} of this model only. {@code chroma} is the cosmetic's mod
   * colour where Badlion sets {@code aDD.cvz = true} around the call, else null; see {@link ObjMesh#draw(ModColor)}.
   */
  public void draw(int frame, ModColor chroma) {
    ObjMesh m = mesh(frame);
    if (m != null) m.draw(chroma);
  }

  /**
   * {@code adm_0.bum()}: models.json rotation ({@code rotation.x} is the angle, y/z/w the axis) and translation, the
   * tail/belt offset; returns the scale.
   */
  public float transform() {
    if (def.rotation != null) GlStateManager.rotatef(def.rotation.x, def.rotation.y, def.rotation.z, def.rotation.w);
    if (def.translation != null) GlStateManager.translatef(def.translation.x, def.translation.y, def.translation.z);
    if (type == CosmeticType.TAIL || type == CosmeticType.BELT) GlStateManager.translatef(0.0f, -0.6f, -0.13f);
    return def.scale;
  }
}
