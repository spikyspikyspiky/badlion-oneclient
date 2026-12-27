package blcosmetics.render;

import blcosmetics.BadlionConfig;
import blcosmetics.BadlionCosmetics;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SwordItem;
import net.minecraft.resource.Identifier;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

/**
 * Badlion's item cosmetics: sword and bow skins drawn in place of the held item in first and third person, in the
 * inventory and in menu cards, and the bows worn on the back. A port of {@code aer_0} (research/src/net/badlion/a/aer_0.java)
 * with its renderers ({@code aes_0}, {@code aeo_0}, {@code aEA}, {@code aex_0}, {@code aey_0}, {@code aeu_0}, {@code aev_0},
 * {@code aet_0}). Badlion's {@code RenderItem.renderItem} asks {@link #render} first and skips the vanilla draw when it
 * returns true ({@code hooks/m.ItemRendererRenderItem}, bjh.java:86); the transform and the holder come from
 * {@code renderItemModelForEntity} / {@code renderItemModelIntoGUI} (bjh.java:224, 274; G.java:49).
 */
public final class ItemCosmetics {
  /** {@code aV}: where an item is drawn. */
  public enum Transform {
    NONE, THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, HEAD, GUI, GROUND, FIXED, PREVIEW;

    boolean firstPerson() { return this == FIRST_PERSON_RIGHT_HAND || this == FIRST_PERSON_LEFT_HAND; }

    boolean thirdPerson() { return this == THIRD_PERSON_RIGHT_HAND || this == THIRD_PERSON_LEFT_HAND; }
  }

  /** {@code aer_0.cxG}: the next item draw's transform (null: none applies until the next one is set). */
  public static Transform transform = Transform.NONE;
  /** {@code aer_0.uuid}: the player holding the next item drawn in third person. */
  public static UUID holder;
  /** {@code Minecraft.getSystemTime} ({@code db.minecraft.Ve()}), the glint's clock; the badlionDiff harness shares its own. */
  public static LongSupplier systemTime = Minecraft::getTime;
  /**
   * {@code aF.cGe}: the lightmap coordinate last set for an entity or the hand ({@code bfn.java:72}, {@code biu.java:215};
   * here every {@code GLX.multiTexCoord2f} on unit 1). The beam sword's glow pass draws at (240, 240) and restores it.
   */
  public static int lightX, lightY;

  private static final Identifier GLINT = new Identifier("textures/misc/enchanted_item_glint.png"); // WO.aMA
  /** {@code aV.GUI}'s and the colour's default: Enchant Glint's colour (aal_2.java:47), the vanilla glint tint. */
  private static final int GLINT_COLOR = -8372020;

  /** {@code aer_0.cxH}: one renderer per item cosmetic, built with the catalog ({@code aer_0.a(aCY)}, aCY.java:220). */
  private final Map<Long, Item> renderers = new HashMap<>();
  private final Binder binder;

  public ItemCosmetics(Binder binder, Models models) {
    this.binder = binder;
    for (CosmeticType type : new CosmeticType[] {CosmeticType.SWORD, CosmeticType.BOW})
      for (Catalog.Def def : binder.catalog().defs(type)) {
        // aer_0.a: a cosmetic without a models.json entry gets no renderer (Badlion logs it).
        ObjModel model = models.get(def);
        if (model == null) continue;
        Item r;
        if (type == CosmeticType.SWORD) {
          if (def.animationData != null) r = new AnimatedSword(def, model);
          else if (!def.item().beam) r = new Sword(def, model, def.item().smooth);
          else r = new BeamSword(def, model);
        } else r = def.animationData != null ? new AnimatedBow(def, model) : new Bow(def, model);
        renderers.put(key(type, def.cosmeticId), r);
      }
  }

  private static long key(CosmeticType type, int id) {
    return (long) type.ordinal() << 32 | (id & 0xFFFFFFFFL);
  }

  /** The renderer of an item cosmetic ({@code aer_0.cxH.get(aCV.brL())}), or null. */
  public Item renderer(Equipped e) {
    return renderers.get(key(e.type, e.id));
  }

  /**
   * {@code hooks/m.ItemRendererRenderItem} → {@code aer_0.as(vh)} (aer_0.java:109-157): draws the holder's item cosmetic
   * for this stack under the current {@link #transform}; true when the vanilla item mustn't draw. Resets the transform
   * and holder ({@code hn}) except when no transform applies.
   */
  public boolean render(ItemStack stack) {
    if (!BadlionConfig.showItemCosmetics || stack == null || stack.getItem() == null || stack.size <= 0) return false;
    Transform t = transform;
    if (t == null) return false;
    if (t == Transform.GUI && !BadlionConfig.guiItemCosmetics) {
      transform = null;
      return false;
    }
    boolean own = t.firstPerson() || t == Transform.GUI;
    if (holder == null && !own) return false;
    Minecraft mc = Minecraft.getInstance();
    World world = mc.world;
    if (world == null || mc.player == null) return false;
    own = own || mc.player.getUuid().equals(holder);
    PlayerEntity wearer = own ? mc.player : world.getPlayer(holder);
    if (wearer == null) return false;
    if (blcosmetics.emote.Emotes.emoting(wearer) && BadlionConfig.hideCosmeticsInEmotes && t.thirdPerson()) return false;
    CosmeticType type = type(stack);
    if (type == null) return reset(false);
    Equipped item = first(own ? BadlionCosmetics.cosmetics(BadlionCosmetics.self()) : holder.version() == 4 ? BadlionCosmetics.cosmetics(holder) : null, type);
    Item r = item == null ? null : renderer(item);
    if (r == null) return reset(false);
    return reset(draw(r, wearer.getItemUseTimer(), stack, t, item));
  }

  /** {@code aer_0.hn}. */
  private static boolean reset(boolean drew) {
    transform = Transform.NONE;
    holder = null;
    return drew;
  }

  /** {@code aCY.a(aNI)} / {@code aCY.a(uuid, aNI)} then {@code list.get(0)}: the first of the list's items of that type. */
  private static Equipped first(List<Equipped> list, CosmeticType type) {
    if (list == null) return null;
    for (int ix = 0, nx = list.size(); ix < nx; ix++) { Equipped e = list.get(ix); if (e.type == type) return e; }
    return null;
  }

  /** {@code aer_0.av}: swords and bows (shields are items only on 1.12+). */
  private static CosmeticType type(ItemStack stack) {
    if (stack.getItem() instanceof SwordItem) return CosmeticType.SWORD;
    if (stack.getItem() instanceof BowItem) return CosmeticType.BOW;
    return null;
  }

  /**
   * {@code aer_0.a(aes, UQ, vh, aV, aCV)} (aer_0.java:250-310), 1.8 branches: the item renderer under Badlion's state,
   * scaled 0.4 for {@code NONE} and 0.25 otherwise, the first-person "Item Cosmetics First-Person Scale", then the glint
   * when the stack is enchanted (Enchant Glint is on by default). Also the menu cards' and previews' entry ({@code afx_0}).
   */
  public static boolean draw(Item r, int useTimer, ItemStack stack, Transform t, Equipped item) {
    if (stack.getItem() instanceof BowItem && ShieldRenderer.onBack(item.global) && (t.thirdPerson() || t.firstPerson() || t == Transform.NONE))
      return false;
    GlGuard.enter(); // stage 20: held items, inventory icons, cards and previews in the GL state guard
    try {
      return drawGuarded(r, useTimer, stack, t, item);
    } finally {
      GlGuard.exit();
    }
  }

  private static boolean drawGuarded(Item r, int useTimer, ItemStack stack, Transform t, Equipped item) {
    r.restartClock();
    GlStateManager.enableBlend();
    GlStateManager.enableDepthTest();
    GlStateManager.depthMask(true);
    GlStateManager.disableCull();
    GlStateManager.shadeModel(GL11.GL_SMOOTH);
    GlStateManager.pushMatrix();
    if (t == Transform.NONE) GlStateManager.scalef(0.4f, 0.4f, 0.4f);
    else GlStateManager.scalef(0.25f, 0.25f, 0.25f);
    if (t.firstPerson()) {
      double d = BadlionConfig.itemCosmeticsScale();
      GlStateManager.scaled(d, d, d);
      if (d < 1.0) GlStateManager.translated(0.0, -Math.pow(1.0 - d, 3.0) * 2.0, 0.0);
    }
    boolean drew = false;
    if (r.render(useTimer, stack, t, false)) {
      drew = true;
      if (stack.hasEnchantments()) {
        if (t != Transform.GUI) glint(r, useTimer, stack, t);
        else guiGlint();
      }
    }
    GlStateManager.popMatrix();
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GlStateManager.enableBlend();
    GlStateManager.enableCull();
    GlStateManager.shadeModel(GL11.GL_FLAT);
    return drew;
  }

  /** {@code aer_0.c} (aer_0.java:317-363): the model again twice, the glint texture scrolled on the texture matrix. */
  private static void glint(Item r, int useTimer, ItemStack stack, Transform t) {
    float f2 = 0.5f;
    long now = systemTime.getAsLong();
    float f3 = (float) (now % 3000L) / 3000.0f / f2;
    float f4 = (float) (now % 4873L) / 4873.0f / f2;
    int n2 = GLINT_COLOR;
    GlStateManager.color4f((float) (n2 >> 16 & 0xFF) / 255.0f, (float) (n2 >> 8 & 0xFF) / 255.0f, (float) (n2 & 0xFF) / 255.0f, 1.0f);
    CosmeticTextures.bind(GLINT);
    GlStateManager.depthMask(false);
    GlStateManager.depthFunc(514);
    GlStateManager.disableLighting();
    GlStateManager.blendFunc(768, 1);
    GlStateManager.matrixMode(5890);
    GlStateManager.pushMatrix();
    GlStateManager.rotatef(-45.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.scalef(f2, f2, f2);
    GlStateManager.translatef(f3, 0.0f, 0.0f);
    GlStateManager.rotatef(-50.0f, 0.0f, 0.0f, 1.0f);
    r.render(useTimer, stack, t, true);
    GlStateManager.popMatrix();
    GlStateManager.pushMatrix();
    GlStateManager.scalef(f2, f2, f2);
    GlStateManager.translatef(-f4, 0.0f, 0.0f);
    GlStateManager.rotatef(10.0f, 0.0f, 0.0f, 1.0f);
    r.render(useTimer, stack, t, true);
    GlStateManager.popMatrix();
    GlStateManager.matrixMode(5888);
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableLighting();
    GlStateManager.depthFunc(515);
    GlStateManager.depthMask(true);
  }

  /** {@code aer_0.aw} (aer_0.java:365-405): the inventory icon's glint, two scrolled quads, 1.8 branches. */
  private static void guiGlint() {
    int n2 = GLINT_COLOR;
    GlStateManager.enableAlphaTest();
    GlStateManager.enableDepthTest();
    GlStateManager.depthMask(false);
    GlStateManager.depthFunc(514);
    GlStateManager.disableLighting();
    GlStateManager.blendFunc(768, 1);
    CosmeticTextures.bind(GLINT);
    GlStateManager.matrixMode(5890);
    GlStateManager.pushMatrix();
    GlStateManager.scalef(0.25f, 0.25f, 0.25f);
    float f2 = (float) (systemTime.getAsLong() % 3000L) / 3000.0f * 4.0f;
    GlStateManager.translatef(f2, 0.0f, 0.0f);
    GlStateManager.rotatef(-50.0f, 0.0f, 0.0f, 1.0f);
    hexColor(n2);
    quad(-1.0f, -1.0f, 0.0f, 0.0f, 2.0f, 2.0f);
    GlStateManager.popMatrix();
    GlStateManager.pushMatrix();
    GlStateManager.scalef(0.25f, 0.25f, 0.25f);
    float f3 = (float) (systemTime.getAsLong() % 4873L) / 4873.0f * 4.0f;
    GlStateManager.translatef(-f3, 0.0f, 0.0f);
    GlStateManager.rotatef(10.0f, 0.0f, 0.0f, 1.0f);
    hexColor(n2);
    quad(-1.0f, -1.0f, 0.0f, 0.0f, 2.0f, 2.0f);
    GlStateManager.popMatrix();
    GlStateManager.matrixMode(5888);
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableLighting();
    GlStateManager.depthFunc(515);
    GlStateManager.depthMask(true);
    GlStateManager.clearColor(); // W.aer: reset, then white
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
  }

  /** {@code W.bindHexColorRGBA} = {@code W.v(n, false)}: the colour with its alpha times 0.9. */
  private static void hexColor(int n2) {
    float a = (float) (n2 >> 24 & 0xFF) / 255.0f;
    a = (float) ((double) a * 0.9);
    GlStateManager.clearColor();
    GlStateManager.color4f((float) (n2 >> 16 & 0xFF) / 255.0f, (float) (n2 >> 8 & 0xFF) / 255.0f, (float) (n2 & 0xFF) / 255.0f, a);
  }

  /** {@code gi_1.b(x, y, u, v, w, h)} → {@code gi_1.a(x, y, u, v, w, h, w, h)}: a textured quad, Badlion's corner order. */
  static void quad(float x, float y, float u, float v, float w, float h) {
    float fu = 1.0f / w, fv = 1.0f / h;
    BufferBuilder b = Tesselator.getInstance().getBuffer();
    b.begin(7, DefaultVertexFormat.POSITION_TEX);
    b.vertex(x, y + h, 0.0).texture(u * fu, (v + h) * fv).nextVertex();
    b.vertex(x + w, y + h, 0.0).texture((u + w) * fu, (v + h) * fv).nextVertex();
    b.vertex(x + w, y, 0.0).texture((u + w) * fu, v * fv).nextVertex();
    b.vertex(x, y, 0.0).texture(u * fu, v * fv).nextVertex();
    Tesselator.getInstance().end();
  }

  /** The sword's material ({@code vh.m(aeq_0.*)}): stone, iron, gold, diamond, else wood. */
  private static String material(ItemStack stack) {
    if (stack == null || stack.getItem() == null) return "wood";
    net.minecraft.item.Item i = stack.getItem();
    if (i == Items.STONE_SWORD) return "stone";
    if (i == Items.IRON_SWORD) return "iron";
    if (i == Items.GOLDEN_SWORD) return "gold";
    if (i == Items.DIAMOND_SWORD) return "diamond";
    return "wood";
  }

  // ---- the renderers ----

  /**
   * {@code aes_0} + {@code aeo_0}: one item cosmetic's model and textures. {@code clock} is {@code aes_0.ckr}, set at
   * construction and restarted on every held/GUI draw ({@code bvM}); animated renderers count their frames from it.
   */
  public abstract class Item {
    final Catalog.Def def;
    final ObjModel model;
    final boolean smooth;
    long clock = System.currentTimeMillis();

    Item(Catalog.Def def, ObjModel model, boolean smooth) {
      this.def = def;
      this.model = model;
      this.smooth = smooth;
    }

    /** {@code aes_0.bvM}. */
    void restartClock() {
      clock = System.currentTimeMillis();
    }

    /** {@code aes_0.a(UQ, vh, aV, bl, aCV)}: the transform's rotations, then the draw. */
    final boolean render(int useTimer, ItemStack stack, Transform t, boolean glint) {
      applyTransform(t);
      return renderModel(useTimer, stack, t, glint);
    }

    /** {@code aes_0.a(aV)} (aes_0.java:30-42); {@code aeu_0} adds its 1.7-only extra, not on 1.8. */
    void applyTransform(Transform t) {
      if (t.thirdPerson()) thirdPerson();
      else if (t.firstPerson()) firstPerson();
      else if (t == Transform.NONE) none();
      else if (t == Transform.GUI) gui();
      else if (t == Transform.PREVIEW) preview();
    }

    abstract void thirdPerson();

    abstract void firstPerson();

    abstract void none();

    abstract void preview();

    /** {@code aeo_0.bvD} (1.8: no 2x scale). */
    void gui() {
      GlStateManager.rotatef(180.0f, 1.0f, 0.0f, 0.0f);
    }

    /** {@code aeo_0.a(UQ, vh, aV, bl)} (aeo_0.java:51-77). */
    boolean renderModel(int useTimer, ItemStack stack, Transform t, boolean glint) {
      if (smooth) GlStateManager.shadeModel(GL11.GL_SMOOTH);
      if (t != Transform.GUI) {
        if (!glint) bindTexture(stack);
        if (!textureLoaded(stack)) return false;
        draw(useTimer, stack, t, glint);
      } else if (bindGui(stack)) {
        GlStateManager.blendFuncSeparate(770, 771, 1, 771);
        quad(-1.0f, -1.0f, 0.0f, 0.0f, 2.0f, 2.0f);
      }
      if (smooth) GlStateManager.shadeModel(GL11.GL_FLAT);
      return true;
    }

    /** {@code aeo_0.c(UQ, vh, aV, bl)}: {@code cxy.buo()}. */
    void draw(int useTimer, ItemStack stack, Transform t, boolean glint) {
      drawTree(model, 0);
    }

    /** {@code aeo_0.ar} → {@code aCY.a(c(vh, true))}: registers the texture and binds its frame once loaded. */
    abstract void bindTexture(ItemStack stack);

    /** {@code aq(vh)}: the texture has loaded. */
    abstract boolean textureLoaded(ItemStack stack);

    /** {@code aCY.a(ap(vh))}: binds the inventory icon (linear, mipmapped as {@code j.ad} registers it). */
    abstract boolean bindGui(ItemStack stack);

    CosmeticTextures.Frames texture(String path) {
      return binder.textures().get(path, def.linear(), true); // j.a(key, path, linear, linear): mipmapped
    }

    /** {@code aCY.a(aEB)} (csC): the frame {@code aEB.cuX} (or 0) of a loaded texture; false while it loads. */
    boolean bindFrame(String path, int frame) {
      CosmeticTextures.Frames f = texture(path);
      if (f == null) return false;
      GlStateManager.bindTexture(f.id(Math.max(frame, 0)));
      return true;
    }

    /** {@code j.lZ(key)}: texturing on and frame 0 bound, when loaded. */
    boolean bindStill(String path) {
      CosmeticTextures.Frames f = binder.textures().get(path, def.linear(), true);
      if (f == null) return false;
      GlStateManager.enableTexture();
      GlStateManager.bindTexture(f.id(0));
      return true;
    }

    boolean guiFrame(String path, int frame) {
      CosmeticTextures.Frames f = binder.textures().get(path, true, true);
      if (f == null) return false;
      GlStateManager.bindTexture(f.id(Math.max(frame, 0)));
      return true;
    }
  }

  /** {@code aEA}: a sword skin per material, {@code sword/<id>/<material>}. */
  class Sword extends Item {
    Sword(Catalog.Def def, ObjModel model, boolean smooth) {
      super(def, model, smooth);
    }

    String path(ItemStack stack) {
      return "sword/" + def.cosmeticId + "/" + material(stack) + ".avif";
    }

    @Override void bindTexture(ItemStack stack) { bindFrame(path(stack), -1); }

    @Override boolean textureLoaded(ItemStack stack) { return texture(path(stack)) != null; }

    @Override boolean bindGui(ItemStack stack) { return guiFrame("sword/" + def.cosmeticId + "/gui/" + material(stack) + ".avif", -1); }

    @Override void thirdPerson() {
      GlStateManager.rotatef(-60.0f, 0.0f, 0.0f, 1.0f);
      GlStateManager.rotatef(-90.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.translatef(0.0f, 0.25f, -0.25f);
    }

    @Override void firstPerson() {
      GlStateManager.rotatef(-90.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.rotatef(-45.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.translatef(0.0f, 0.25f, 0.0f);
    }

    @Override void none() {
      GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.translatef(0.0f, 1.0f, 0.0f);
    }

    @Override void preview() {
      GlStateManager.translatef(0.0f, 2.35f, 0.0f);
      GlStateManager.rotatef(225.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.scaled(2.5, 2.5, 2.5);
    }
  }

  /**
   * {@code aex_0}: an animated sword. Its frame is {@code clock / frameDelay % frames} (wall clock at the last draw), the
   * material texture's frame and, for an animated model, the mesh's; drawn unlit.
   */
  final class AnimatedSword extends Sword {
    AnimatedSword(Catalog.Def def, ObjModel model) {
      super(def, model, false);
    }

    int frame(int frames, int delay) {
      return (int) (clock / (long) delay % (long) frames);
    }

    int frame() {
      return frame(def.animationData.frames, def.animationData.frameDelay);
    }

    @Override void bindTexture(ItemStack stack) { bindFrame(path(stack), frame()); }

    @Override boolean bindGui(ItemStack stack) { return guiFrame("sword/" + def.cosmeticId + "/gui/" + material(stack) + ".avif", frame()); }

    @Override void draw(int useTimer, ItemStack stack, Transform t, boolean glint) {
      if (!glint) GlStateManager.disableLighting();
      Catalog.ModelAnimation a = model.def.animationData;
      drawTree(model, a != null ? frame(a.frames, a.frameDelay) : 0);
      if (!glint) GlStateManager.enableLighting();
    }

    @Override void firstPerson() {
      GlStateManager.rotatef(-90.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.rotatef(-45.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.translatef(0.0f, 0.25f, 0.0f);
    }

    @Override void none() {
      GlStateManager.translatef(0.0f, 1.0f, 0.0f);
    }
  }

  /**
   * {@code aey_0}: a beam sword. After the sword, the {@code glow} texture's mesh again in the beam colour (the
   * item's {@code beamColor}, or per material when it's all zero) at full light ({@code aF.cGe} = 240, 240), inside the
   * "Cosmetic Effects" glow framebuffer ({@link BeamGlow}, {@code lk_0}) when supported.
   */
  final class BeamSword extends Sword {
    private static final float[][] COLORS = {{1.0f, 0.6f, 0.3f, 1.0f}, {0.8f, 0.8f, 0.8f, 1.0f}, {1.0f, 1.0f, 1.0f, 1.0f},
        {1.0f, 1.0f, 0.5f, 1.0f}, {0.0f, 1.0f, 1.0f, 1.0f}, {0.7f, 0.2f, 1.0f, 1.0f}};
    private boolean glowPass;

    BeamSword(Catalog.Def def, ObjModel model) {
      super(def, model, false);
    }

    @Override String path(ItemStack stack) {
      return glowPass ? "sword/" + def.cosmeticId + "/glow.avif" : super.path(stack);
    }

    @Override void draw(int useTimer, ItemStack stack, Transform t, boolean glint) {
      super.draw(useTimer, stack, t, glint);
      glowPass = true;
      bindTexture(stack); // aey_0.ar: the glow texture; drawn whether or not it has loaded
      boolean effects = BeamGlow.supported() && BadlionConfig.cosmeticEffects;
      BeamGlow glow = t.firstPerson() ? BeamGlow.FIRST_PERSON : BeamGlow.WORLD;
      if (effects) glow.begin(); // lk.LK(); lk.LL()
      float[] c = beamColor(stack);
      GlStateManager.color4f(c[0], c[1], c[2], c[3]);
      int x = lightX, y = lightY;
      GLX.multiTexCoord2f(GLX.GL_TEXTURE1, 240.0f, 240.0f);
      super.draw(useTimer, stack, t, false);
      GLX.multiTexCoord2f(GLX.GL_TEXTURE1, x, y);
      GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
      if (effects) glow.end(); // lk.LM(); lk.LN()
      glowPass = false;
    }

    /** {@code aey_0.a(vh, aNM)}: {@code bi_0.G(r, g, b, a)} unless all four are 0, then the material's. */
    private float[] beamColor(ItemStack stack) {
      Catalog.Color c = def.item().beamColor;
      if (c == null || c.red == 0.0f && c.green == 0.0f && c.blue == 0.0f && c.alpha == 0.0f) {
        String m = material(stack);
        return COLORS[switch (m) { case "stone" -> 1; case "iron" -> 2; case "gold" -> 3; case "diamond" -> 4; default -> 0; }];
      }
      return new float[] {c.red, c.green, c.blue, c.alpha};
    }
  }

  /** {@code aeu_0} + {@code aev_0}: a bow with its string at the pull stage and the arrow while pulled. */
  class Bow extends Item {
    Bow(Catalog.Def def, ObjModel model) {
      super(def, model, false);
    }

    String path() {
      return "bow/" + def.cosmeticId + "/bow.avif";
    }

    @Override void bindTexture(ItemStack stack) { bindFrame(path(), -1); }

    @Override boolean textureLoaded(ItemStack stack) { return texture(path()) != null; }

    @Override boolean bindGui(ItemStack stack) { return guiFrame("bow/" + def.cosmeticId + "/bow-gui.avif", -1); }

    @Override void thirdPerson() {
      GlStateManager.rotatef(-40.0f, 0.0f, 0.0f, 1.0f);
      GlStateManager.rotatef(90.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.translatef(0.25f, 0.4f, 0.4f);
      GlStateManager.scalef(1.5f, 1.5f, 1.5f);
    }

    @Override void firstPerson() {
      GlStateManager.rotatef(90.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.rotatef(40.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.translatef(0.0f, 0.25f, 0.5f);
      GlStateManager.scalef(1.5f, 1.5f, 1.5f);
      GlStateManager.translatef(0.0f, 0.0f, -0.25f);
    }

    @Override void none() {
      GlStateManager.translatef(0.0f, 0.35f, 0.5f);
      GlStateManager.scalef(1.5f, 1.5f, 1.5f);
    }

    @Override void preview() {
      GlStateManager.translatef(0.0f, 2.25f, 0.0f);
      GlStateManager.rotatef(225.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.scalef(2.25f, 2.25f, 2.25f);
    }

    /** {@code aeu_0.c(UQ, vh, aV, bl)}: string and arrow, then the bow ({@code aeo_0.c}). */
    @Override void draw(int useTimer, ItemStack stack, Transform t, boolean glint) {
      stringAndArrow(useTimer, stack, glint);
      super.draw(useTimer, stack, t, glint);
    }

    /**
     * {@code aeu_0.a(UQ, vh, bl)} (aeu_0.java:105-121): rebinds the bow texture (also in the glint passes, as Badlion
     * does), the string at the pull stage, and while pulled the arrow, drawn on the modelview matrix.
     */
    void stringAndArrow(int useTimer, ItemStack stack, boolean glint) {
      int n2 = pullStage(useTimer, stack);
      float f2 = pullOffset(n2) + def.item().arrowFireOffset;
      ObjModel string = extra("string");
      if (bindStill(path())) {
        drawTree(string, n2);
        if (n2 != 0) {
          if (glint) GlStateManager.matrixMode(5888);
          GlStateManager.pushMatrix();
          GlStateManager.translatef(0.0f, 0.0f, -f2);
          arrow();
          GlStateManager.popMatrix();
          if (glint) GlStateManager.matrixMode(5890);
        }
      }
    }

    /** {@code aev_0.bvO}: {@code ly("arrow").buo()}. */
    void arrow() {
      drawTree(extra("arrow"), 0);
    }

    ObjModel extra(String name) {
      return model.extraModels == null ? null : model.extraModels.get(name);
    }
  }

  /**
   * {@code aet_0}: an animated bow ({@code bow-anim} frames; the frame ping-pongs on the renderer's clock). The bow's
   * sub-models draw at the frame with {@code bow-anim}'s frame bound, its main mesh at frame 0 with {@code bow} bound;
   * the arrow's tail animates the same way. Drawn unlit.
   */
  final class AnimatedBow extends Bow {
    AnimatedBow(Catalog.Def def, ObjModel model) {
      super(def, model);
    }

    String animPath() {
      return "bow/" + def.cosmeticId + "/bow-anim.avif";
    }

    /** {@code aet_0.ap}: 0, 1, .., n-1, n-2, .., 1 over {@code 2n - 2} steps of {@code delay} ms. */
    int frame(int n2, int n3) {
      int n4 = n2 * 2 - 1;
      int n5 = (int) (clock / (long) n3 % (long) (n4 - 1));
      if (n5 >= n2) n5 = n2 - 1 - (n5 - (n2 - 1));
      return n5;
    }

    @Override void bindTexture(ItemStack stack) {
      // aet_0.c(vh, true): registers bow and bow-anim, then aeu_0.c binds the bow.
      texture(animPath());
      bindFrame(path(), -1);
    }

    @Override boolean textureLoaded(ItemStack stack) {
      return texture(animPath()) != null;
    }

    @Override boolean bindGui(ItemStack stack) { return guiFrame("bow/" + def.cosmeticId + "/bow-gui.avif", -1); }

    @Override void draw(int useTimer, ItemStack stack, Transform t, boolean glint) {
      if (!glint) GlStateManager.disableLighting();
      stringAndArrow(useTimer, stack, glint);
      int n2 = frame(def.animationData.frames, def.animationData.frameDelay);
      if (bindFrame(animPath(), n2)) {
        drawSubModels(model, n2);
        if (bindStill(path())) model.draw(0);
      }
      if (!glint) GlStateManager.enableLighting();
    }

    /** {@code aet_0.bvO}: the arrow's tail at its frame with {@code bow-anim} bound, then the arrow with {@code bow}. */
    @Override void arrow() {
      ObjModel tail = extra("arrow_tail");
      if (tail == null) return;
      Catalog.ModelAnimation a = tail.def.animationData;
      int n2 = frame(a.frames, a.frameDelay);
      if (bindStill(animPath())) {
        drawTree(tail, n2);
        if (bindStill(path())) drawTree(extra("arrow"), 0);
      }
    }
  }

  /**
   * {@code aeu_0.a(UQ, vh)} (aeu_0.java:135-152): {@code getMaxItemUseDuration(stack) - getItemInUseCount} while the
   * player uses an item: 3 from 18 ticks, 2 above 13, 1 above 0. {@code inUse} is the wearer's item-use count (0 also
   * for no wearer, as {@code aeu_0.a(UQ, vh, bl)} passes 0 without one).
   */
  static int pullStage(int inUse, ItemStack stack) {
    if (inUse <= 0) return 0;
    int used = stack.getUseDuration() - inUse;
    if (used >= 18) return 3;
    if (used > 13) return 2;
    return used > 0 ? 1 : 0;
  }

  /** {@code aeu_0.hW}. */
  static float pullOffset(int stage) {
    return switch (stage) {
      case 1 -> 0.5f;
      case 2 -> 0.3125f;
      case 3 -> 0.125f;
      default -> 0.625f;
    };
  }

  /** {@code adm_0.hT(n)}: the model at frame {@code n}, then its sub-models'. Null draws nothing ({@code ly} misses NPE in Badlion). */
  static void drawTree(ObjModel model, int frame) {
    if (model == null) return;
    model.draw(frame);
    drawSubModels(model, frame);
  }

  /** {@code adm_0.hU(n)}. */
  static void drawSubModels(ObjModel model, int frame) {
    if (model.subModels != null) for (ObjModel sub : model.subModels) drawTree(sub, frame);
  }
}
