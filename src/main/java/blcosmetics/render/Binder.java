package blcosmetics.render;

import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.ModColor;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * Texture paths and binds for equipped cosmetics, ported from Badlion's AVIF path builder
 * ({@code clientcommon/type/cosmetics/load/a.java:60-180}) and {@code aCY.Q} / {@code aCY.a(aCV, int)}
 * (research/src/net/badlion/a/aCY.java:779-790).
 */
public final class Binder {
  private final Catalog catalog;
  private final CosmeticTextures textures;

  public Binder(Catalog catalog, CosmeticTextures textures) {
    this.catalog = catalog;
    this.textures = textures;
  }

  public Catalog catalog() {
    return catalog;
  }

  public CosmeticTextures textures() {
    return textures;
  }

  /**
   * The base texture's path ({@code load/a.a(aNN, aCV)}): animated cosmetics keep a frame sequence in
   * {@code <dir>/<id>/<dir>_<id>.avif}, still ones {@code <dir>/<dir>_<id>.avif}; dragon wings (id 1) use
   * {@code wing/dragon.avif}, bows {@code cupidbow/}, nametag icons {@code insider_nametag/}.
   */
  public static String basePath(Catalog.Def def) {
    String path = def.basePath; // stage 14: built once per entry, not per bind
    if (path == null) def.basePath = path = java.util.Objects.requireNonNullElse(buildBasePath(def), NONE);
    return path == NONE ? null : path;
  }

  /** Marks a cached path that doesn't exist (compared by identity). */
  @SuppressWarnings("StringOperationCanBeSimplified")
  private static final String NONE = new String("<none>");

  private static String buildBasePath(Catalog.Def def) {
    CosmeticType type = def.type;
    int id = def.cosmeticId;
    switch (type) {
      case BOW: return "cupidbow/cupidbow_" + id + ".avif";
      case INSIDER_NAMETAG_ICON: return "insider_nametag/" + (def.animationData != null ? id + "/" : "") + id + ".avif";
      case BLC_NAMETAG_ICON: return id == 1 ? "insider_nametag/badlion_logo.avif" : null;
      case WINGS: if (id == 1) return "wing/dragon.avif";
      default:
    }
    if (type.dir == null) return null;
    return def.animationData != null
        ? type.dir + "/" + id + "/" + type.dir + "_" + id + ".avif"
        : type.dir + "/" + type.dir + "_" + id + ".avif";
  }

  /** {@code <base>-1.avif}: the multi-layer / second-layer texture. */
  public static String overlayPath(Catalog.Def def) {
    String path = def.overlayPath;
    if (path == null) {
      String base = basePath(def);
      def.overlayPath = path = base == null ? NONE : base.substring(0, base.length() - 5) + "-1.avif";
    }
    return path == NONE ? null : path;
  }

  /** {@code ..._<id>_<sub>.avif}: a sub-model's own texture ({@code subModelTexture}). */
  public static String subModelPath(Catalog.Def def, String subModel) {
    java.util.Map<String, String> paths = def.subModelPaths;
    if (paths == null) def.subModelPaths = paths = new java.util.HashMap<>(4);
    String path = paths.get(subModel);
    if (path == null) {
      String base = basePath(def);
      paths.put(subModel, path = base == null ? NONE : base.substring(0, base.length() - 5) + "_" + subModel + ".avif");
    }
    return path == NONE ? null : path;
  }

  /** {@code <dir>/<dir>_<id>_2.avif}: still OBJ wings with sub-models tint this second texture. */
  public static String wingOverlayPath(Catalog.Def def) {
    String path = def.wingOverlayPath;
    if (path == null) def.wingOverlayPath = path = def.type.dir + "/" + def.type.dir + "_" + def.cosmeticId + "_2.avif";
    return path;
  }

  /** The texture paths a cosmetic can bind (base, overlay, wing overlay), for the keep-set on world unload (H1). */
  public void texturePaths(Equipped e, java.util.Set<String> into) {
    Catalog.Def def = catalog.def(e.type, e.id);
    if (def == null) return;
    for (String p : new String[] {basePath(def), overlayPath(def), wingOverlayPath(def)}) if (p != null) into.add(p);
  }

  /**
   * {@code aCY.Q(aCV)}: blend off, then the colour (the mod colour with blending on for tinted cosmetics, except hat 159;
   * else white) and the current frame. True when something was bound; cosmetics with {@code hasModel == false} count as
   * bound without a bind, as in Badlion.
   */
  public boolean bind(Equipped e) {
    Catalog.Def def = catalog.def(e.type, e.id);
    if (def != null && !def.hasModel) return true;
    GlStateManager.disableBlend();
    if (def == null) return false;
    String path = basePath(def);
    if (path == null) return false;
    CosmeticTextures.Frames frames = textures.get(path, def.linear(), mipmapped(def.type));
    if (frames == null) return false;
    if (e.tinted(catalog) && !(e.type == CosmeticType.HAT && e.id == 159)) tint(e);
    else GlStateManager.color4f(1, 1, 1, 1);
    return CosmeticTextures.bind(frames, def.animationData != null ? FrameClock.frame(def, e.type, e.id) : -1, def.animationData != null);
  }

  /** Binds another texture of the cosmetic (overlay, sub-model) at the cosmetic's current frame. */
  public boolean bindPath(Equipped e, String path) {
    Catalog.Def def = catalog.def(e.type, e.id);
    if (def == null || path == null) return false;
    CosmeticTextures.Frames frames = textures.get(path, def.linear(), false);
    if (frames == null) return false;
    int frame = def.animationData != null ? FrameClock.frame(def, e.type, e.id) : 0;
    return CosmeticTextures.bind(frames, frame, def.animationData != null);
  }

  /** Binds frame 0 of another texture of the cosmetic ({@code jl.lZ(key)}). */
  public boolean bindStill(Equipped e, String path) {
    Catalog.Def def = catalog.def(e.type, e.id);
    if (def == null || path == null) return false;
    return CosmeticTextures.bind(textures.get(path, def.linear(), false), 0, false);
  }

  /**
   * {@code aCY.V(aCV)} (aCY.java:1257-1271): the colour's tick update for a cosmetic that allows chroma, blending on
   * (770, 771), then {@code aCO.bind()}.
   */
  public void tint(Equipped e) {
    Catalog.Def def = catalog.def(e.type, e.id);
    ModColor c = e.color(catalog);
    if (def != null && def.allowChroma) c.update(FrameClock.clientTicks());
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    c.bind();
  }

  /**
   * {@code aCY.W(aCV)} = glColor of {@code aCY.X(aCV)} (aCY.java:1593-1610): white for cosmetics that don't allow
   * chroma, else the colour's tick update and the colour it holds (no chroma recompute, no blend change).
   */
  public void color(Equipped e) {
    Catalog.Def def = catalog.def(e.type, e.id);
    if (def == null || !def.allowChroma) {
      GlStateManager.color4f(1, 1, 1, 1);
      return;
    }
    ModColor c = e.color(catalog);
    c.update(FrameClock.clientTicks());
    c.glColor();
  }

  private static boolean mipmapped(CosmeticType type) {
    return type == CosmeticType.INSIDER_NAMETAG_ICON || type == CosmeticType.BLC_NAMETAG_ICON
        || type == CosmeticType.SUPPORTER_PASS_ICON;
  }
}
