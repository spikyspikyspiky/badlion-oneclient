package blcosmetics.render;

import blcosmetics.BadlionConfig;
import blcosmetics.Catalog;
import blcosmetics.Equipped;
import java.util.List;
import java.util.Set;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;

/**
 * Draws a player's Badlion cosmetics from the cape layer, as Badlion's {@code bkp} layer calls
 * {@code ap_2.renderCosmetic} (research/src/net/badlion/a/ap_2.java:41-73), which runs the dispatcher
 * {@code aCY.a(list, ada, model)} (aCY.java:926-1069): per cosmetic its settings gate, one cape, one pair of wings, one
 * shield per location, the texture bind ({@code aCY.Q}) and the type's renderer; white again after each cosmetic that
 * allows chroma. Held items draw from the item renderer ({@link ItemCosmetics}).
 */
public final class CosmeticRenderer {
  private final Binder binder;
  private final Models models;
  private final CapeRenderer capes;
  private final AccessoryRenderer accessories;
  private final WingRenderer wings;
  private final DragonWingRenderer dragonWings;
  private final ShieldRenderer shields;
  private final ArmBandRenderer armBands;
  private final BackBowRenderer backBows;
  private final ItemCosmetics items;
  private final MiniMeRenderer miniMe;
  private final BootsRenderer boots;
  private final Md5Cosmetics md5;

  public CosmeticRenderer(Binder binder, Models models, blcosmetics.asset.AssetSource assets) {
    this.binder = binder;
    this.models = models;
    capes = new CapeRenderer(binder);
    accessories = new AccessoryRenderer(binder, models);
    wings = new WingRenderer(binder, models);
    dragonWings = new DragonWingRenderer(binder);
    shields = new ShieldRenderer(binder, models);
    armBands = new ArmBandRenderer(binder, models);
    items = new ItemCosmetics(binder, models);
    miniMe = new MiniMeRenderer(binder);
    backBows = new BackBowRenderer(items);
    boots = new BootsRenderer(binder, models);
    blcosmetics.render.particle.Emitters.init(assets, binder.catalog()); // aEK.a(aCY): the particle suppliers
    md5 = new Md5Cosmetics(assets, binder);
  }

  /**
   * {@code ap_2.renderCosmetic}: returns true when a Badlion cape was drawn (the caller then skips the vanilla cape).
   * {@code cosmetics} is the player's list (null or empty: nothing to draw).
   */
  public boolean render(ClientPlayerEntity player, PlayerModel model, float partial, List<Equipped> cosmetics) {
    if (player.isInvisible() || cosmetics == null || cosmetics.isEmpty()) return false;
    RenderContext c = RenderContext.of(player, model, partial);
    // The inventory doll draws with a temporary yaw and pose: it mustn't move the particles' limb positions (A3-L5).
    boolean doll = player == blcosmetics.emote.Emotes.inventoryPreview;
    if (!doll) blcosmetics.render.particle.Emitters.beginPlayer(player, model, partial, c.light, cosmetics); // ap_2.java:58, aDa.a(Wb, ...)
    try {
      return dispatch(cosmetics, c);
    } finally {
      blcosmetics.render.particle.Emitters.endPlayer();
    }
  }

  /** {@code aCY.a(list, ada, model)} from a menu preview ({@code afx_0.java:270}): no particles, the given context. */
  public void renderPreview(RenderContext c, List<Equipped> cosmetics) {
    if (cosmetics == null || cosmetics.isEmpty()) return;
    dispatch(cosmetics, c);
  }

  /**
   * {@code ap_2.renderCosmetic(..., p_0)} from the emote draw (o_0.java:262): the same cosmetics, attached to the emote's
   * bones ({@code ada.cB()} true for the renderers' emote branches).
   */
  public void renderEmoting(ClientPlayerEntity player, PlayerModel model, float partial, List<Equipped> cosmetics,
                            RenderContext.Attach bones) {
    if (player.isInvisible() || cosmetics == null || cosmetics.isEmpty()) return;
    RenderContext c = RenderContext.of(player, model, partial);
    c.emoting = true;
    c.bones = bones;
    blcosmetics.render.particle.Emitters.beginPlayer(player, model, partial, c.light, cosmetics);
    blcosmetics.render.particle.Emitters.emoting(bones);
    try {
      dispatch(cosmetics, c);
    } finally {
      blcosmetics.render.particle.Emitters.endPlayer();
      c.emoting = false;
      c.bones = null;
    }
  }

  /** The item cosmetics (held swords and bows, inventory icons, cards). */
  public ItemCosmetics items() {
    return items;
  }

  /** The first-person arm band ({@link ArmBandRenderer#firstPerson}); true when it drew (the skin needs rebinding). */
  public boolean firstPersonArmBand(PlayerModel model, boolean slim, Equipped band, boolean left) {
    GlGuard.enter();
    try {
      return armBands.firstPerson(model, slim, band, left);
    } finally {
      GlGuard.exit();
    }
  }

  /** {@link #draw} inside the GL state guard ({@link GlGuard}): every world, emote and preview dispatch goes through here. */
  private boolean dispatch(List<Equipped> list, RenderContext c) {
    GlGuard.enter();
    try {
      return draw(list, c);
    } finally {
      GlGuard.exit();
    }
  }

  private boolean draw(List<Equipped> list, RenderContext c) {
    GlStateManager.enableAlphaTest();
    GlStateManager.enableBlend();
    GlStateManager.blendFuncSeparate(770, 771, 1, 0);
    Catalog catalog = binder.catalog();
    boolean cape = false, wing = false, drew = false;
    boolean shieldOnBack = false, shieldInHand = false; // one shield per place (was a Set<Boolean> per wearer)
    // M3: Badlion's bln.preventStackPositionCrash pops any extra modelview pushes a cosmetic left behind. Vanilla's
    // LivingEntityRenderer only catches and pops once, so an exception mid-cosmetic would leak the stack every frame.
    // Note the depth once per player (every cosmetic starts at it: each balances its pushes, and a throwing one is
    // restored below; A2-L12) and restore it if one throws. Stage 20: from GlMirror's count of GlStateManager's pushes,
    // not a glGet per player (the guard makes the mode modelview).
    int depth = GlMirror.modelviewDepth;
    list = beamsLast(list, catalog);
    for (int ix = 0, nx = list.size(); ix < nx; ix++) {
      Equipped e = list.get(ix);
      Catalog.Def def = catalog.def(e.type, e.id);
      try {
      drew = true;
      switch (e.type) {
        case CAPE -> {
          if (!BadlionConfig.showCloaks || cape) break;
          if (e.id <= 1) continue;
          if (def != null && binder.bind(e)) {
            if (models.isMd5(def)) md5.render(c, e, def); // MD5 cape (aDI); still hides the vanilla cape
            else capes.render(c, e);
          }
          cape = true;
        }
        case WINGS -> {
          if (!BadlionConfig.showWings || wing) break;
          if (def != null && binder.bind(e)) {
            if (models.isMd5(def)) md5.render(c, e, def);
            else if (models.get(def) != null) wings.render(c, e);
            else if (DragonWingRenderer.isDragon(e.id)) dragonWings.renderDragon(c, e);
            else if (DragonWingRenderer.isFlame(e.id)) dragonWings.renderFlame(c, e);
            GlStateManager.color4f(1, 1, 1, 1);
          }
          wing = true;
        }
        case SHIELD -> {
          if (!(BadlionConfig.showShield && BadlionConfig.showItemCosmetics)) break;
          boolean back = ShieldRenderer.onBack(e.global);
          if ((back ? shieldOnBack : shieldInHand) || !shields.drawable(e) || !binder.bind(e)) break;
          shields.render(c, e);
          if (back) shieldOnBack = true;
          else shieldInHand = true;
        }
        case BOW -> {
          // aCY.java:1013-1018: Item Cosmetics on, worn on the back (adh_0 BACK), not in a card (ada.btG(), audit 18 N3:
          // cards draw the bow as an item instead, ItemCosmetics); no texture bind through aCY.Q.
          if (BadlionConfig.showItemCosmetics && ShieldRenderer.onBack(e.global) && !c.notSkinPreview) backBows.render(c, e);
        }
        case BOOTS -> {
          if (BadlionConfig.showBoots) boots.render(c, e); // aCY.java:1053-1057
        }
        case AURA -> boots.render(c, e); // aCY.java:1058-1060: ungated
        case ARM_BAND -> {
          if (binder.bind(e)) armBands.render(c, e);
        }
        case BACK, HAT, EARS, NOSE, MOUTH, EYES, NECK, BANDANA, TAIL, MASK, BELT -> {
          if (!BadlionConfig.showHats || !binder.bind(e)) break;
          if (def == null) break;
          if (models.isMd5(def)) md5.render(c, e, def);
          else accessories.render(c, e);
        }
        case PLAYER_PET -> {
          if (BadlionConfig.showPets) miniMe.render(c, e, list); // aCY.java:1048-1051: Companions only, no bind
        }
        case PET -> {
          // Companions (aCY.java:1043-1046): gated by "Companions" (showPets), drawn by the MD5 pet driver aDP.
          if (!BadlionConfig.showPets || def == null || !binder.bind(e)) break;
          md5.render(c, e, def);
        }
        default -> {}
      }
      if (def != null && def.allowChroma) GlStateManager.color4f(1, 1, 1, 1);
      } catch (RuntimeException broken) {
        // Undo what a cosmetic can leave set mid-draw, so one bad cosmetic doesn't corrupt the rest (A8-L5): an FX or a
        // raw-bound program (the chroma wing's), a glint's texture matrix and its mode, front-face culling, depth and blend.
        FxShaders.end();
        org.lwjgl.opengl.GL20.glUseProgram(0);
        // a glint that threw mid-pass leaves its texture-matrix push (scale and scroll) behind (R3)
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        for (int i = GL11.glGetInteger(GL11.GL_TEXTURE_STACK_DEPTH); i > 1; i--) GlStateManager.popMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.cullFace(GL11.GL_BACK);
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GlStateManager.depthMask(true);
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.color4f(1, 1, 1, 1);
        // the modelview stack back to where this cosmetic started
        while (GlMirror.modelviewDepth > depth) GlStateManager.popMatrix();
        if (!logged.contains(e.type.name() + e.id)) {
          logged.add(e.type.name() + e.id);
          blcosmetics.BadlionCosmetics.LOG.warn("Badlion cosmetic {} failed to render: {}", e, broken.toString());
        }
      }
    }
    // L1: layers after the cape slot (Lunar/Poly+ capes) inherit GL_CULL_FACE; vanilla draws the player with culling
    // off, so turn it back off once anything was drawn. Invisible to Badlion's own draws.
    if (drew) GlStateManager.disableCull();
    return cape;
  }

  /**
   * {@code aCY.aK(list)} (aCY.java:942, 1726-1739): beam items (the catalog's item data {@code beam}) draw after the
   * rest, a stable sort. Badlion sorts the wearer's list in place; a sorted copy gives the same order without writing to
   * a list other threads read.
   */
  static List<Equipped> beamsLast(List<Equipped> list, Catalog catalog) {
    boolean any = false;
    for (int ix = 0, nx = list.size(); ix < nx; ix++) { Equipped e = list.get(ix); any |= beam(e, catalog); }
    if (!any) return list;
    List<Equipped> sorted = new java.util.ArrayList<>(list);
    sorted.sort((a, b) -> Boolean.compare(beam(a, catalog), beam(b, catalog)));
    return sorted;
  }

  /** {@code aCY.Y(aCV)}: the cosmetic's {@code aNP} (item data) says beam. */
  private static boolean beam(Equipped e, Catalog catalog) {
    Catalog.Def def = catalog.def(e.type, e.id);
    return def != null && def.itemData != null && def.itemData.beam;
  }

  /**
   * Switched off ({@link blcosmetics.ModSwitch}): frees the GL side (the cosmetic textures, the OBJ display
   * lists, the MD5 buffers) and the per-player state; this renderer isn't used again. Render thread.
   */
  public void release() {
    worldUnloaded();
    binder.textures().purge(java.util.Set.of());
    binder.textures().shutdown();
    models.release();
    GlBuffers.releaseAll(); // the MD5 buffers
    blcosmetics.render.md5.Md5Gpu.release();
  }

  /** World unload: the particles (they hold their owners) and the per-player dynamic capes (A3-M7). */
  public void worldUnloaded() {
    blcosmetics.render.particle.Emitters.clear();
    capes.clear();
  }

  /** Cosmetics already logged as failing, so M3's per-frame failures log once each, not every frame. */
  private final Set<String> logged = java.util.concurrent.ConcurrentHashMap.newKeySet();
}
