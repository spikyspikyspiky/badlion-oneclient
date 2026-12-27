package blcosmetics.render;

import blcosmetics.BadlionConfig;
import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.DynamicTexture;
import net.minecraft.resource.Identifier;

/**
 * Mini Me ({@code PLAYER_PET}): a small copy of the wearer, Badlion's {@code aDC} (research/src/net/badlion/a/aDC.java).
 * It sits where a companion sits ({@code aDP.a}, {@link Md5Cosmetics#offset}), on the other shoulder when the wearer
 * also has a companion, turned upright and scaled by the cosmetic's sizing, and copies the wearer's walk and arm swing
 * through {@code afx_0.a(...)}'s pose (afx_0.java:345-479). Its skin is the wearer's, or the one the wearer picked
 * ({@code petData.petSkin}, fetched from textures.minecraft.net as {@code ado_0.blw} does). Its name, when set, is a
 * name tag above it ({@link PetNameTag}).
 */
public final class MiniMeRenderer {
  private static final PlayerModel WIDE = new PlayerModel(0.0f, false), SLIM = new PlayerModel(0.0f, true);
  private static final Identifier STEVE = new Identifier("textures/entity/steve.png"), ALEX = new Identifier("textures/entity/alex.png");
  private final Binder binder;

  MiniMeRenderer(Binder binder) {
    this.binder = binder;
  }

  /** {@code aDC.a(ada, wb, aCV, list)}. */
  public void render(RenderContext c, Equipped e, List<Equipped> list) {
    Catalog.Def def = binder.catalog().def(CosmeticType.PLAYER_PET, e.id);
    if (def == null) return;
    Md5Cosmetics.PetPrefs prefs = Md5Cosmetics.PetPrefs.of(e, def);
    boolean right = prefs.right();
    String pose = prefs.pose;
    boolean preview = c.notSkinPreview; // ada.btG()
    for (Equipped other : list)
      if (other.type == CosmeticType.PET) {
        Catalog.Def pd = binder.catalog().def(CosmeticType.PET, other.id);
        right = pd != null && !Md5Cosmetics.PetPrefs.of(other, pd).right(); // the other side from the companion
        break;
      }
    float[] o = Md5Cosmetics.offset(c, pose, right, prefs.offsetX, prefs.offsetY, prefs.offsetZ);
    float f7 = o[0], f8 = o[1], f9 = o[2];
    if (c.chest) f8 -= 0.03f;
    if (c.sneaking) f8 += 0.05f;
    GlStateManager.pushMatrix();
    if (c.emoting) {
      c.attach(RenderContext.Part.HEAD);
      if (!"HEAD".equals(pose)) {
        f8 -= 0.25f;
        f7 += right ? -0.2f : 0.2f;
      }
    }
    GlStateManager.pushMatrix();
    Catalog.Sizing s = def.sizing();
    boolean near = right || "HEAD".equals(pose);
    float f10 = near ? s.offsetX : -s.offsetX, f11 = -s.offsetY, f2 = near ? s.offsetZ : -s.offsetZ;
    if (!preview && "HEAD".equals(pose)) {
      GlStateManager.rotatef(c.headYaw - c.bodyYaw, 0.0f, 1.0f, 0.0f);
      GlStateManager.rotatef(c.pitch, 1.0f, 0.0f, 0.0f);
    }
    GlStateManager.translatef(f10, f11, f2);
    GlStateManager.translatef(f7, f8, f9);
    GlStateManager.rotatef(180.0f, 0.0f, 0.0f, 1.0f);
    GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(-90.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.scaled(s.scale, s.scale, s.scale);
    if (preview) GlStateManager.scaled(1.5, 1.5, 1.5);
    GlStateManager.scaled(0.1, 0.1, 0.1);
    // The wearer's walk (1.8: no elytra, no swim): limb swing and amount, age, arm swing, sneaking.
    float limb = 0, amount = 0, age = 0, swing = 0;
    boolean sneak = false;
    if (c.wearerFound && prefs.animationEnabled) {
      limb = c.limbSwing;
      amount = c.limbAmount;
      age = c.age;
      swing = c.swing;
      sneak = c.sneaking;
    }
    float headYaw = !c.inWorld ? 0.0f : c.headYaw - c.bodyYaw; // aDD.cvy: none in previews
    float pitch = c.pitch;
    boolean custom = prefs.petSkin != null;
    boolean slim = c.slim;
    Identifier skin = !c.inWorld || custom ? (custom ? petSkin(prefs.petSkin) : ownSkin()) : (c.skinPath == null ? null : new Identifier(c.skinPath));
    if (skin == null) skin = slim ? ALEX : STEVE;
    else if (custom) slim = "slim".equals(prefs.petSkin.variant);
    CosmeticTextures.bind(skin);
    GlStateManager.pushMatrix();
    GlStateManager.rotatef(-90.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.translatef(0.0f, -3.0f, 0.0f);
    GlStateManager.scalef(2.0f, 2.0f, 2.0f);
    GlStateManager.enableRescaleNormal();
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GlStateManager.enableBlend();
    GlStateManager.blendFuncSeparate(770, 771, 1, 0);
    PlayerModel m = slim ? SLIM : WIDE;
    pose(m, limb, amount, age, headYaw, pitch, sneak, swing);
    for (ModelPart p : new ModelPart[] {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) ImmediateParts.render(p, 0.0625f);
    // UV order (CAPE has no part here), every layer: Badlion's Skins mod is off by default.
    for (ModelPart p : new ModelPart[] {m.jacket, m.leftSleeve, m.rightSleeve, m.leftPants, m.rightPants, m.hat}) ImmediateParts.render(p, 0.0625f);
    GlStateManager.popMatrix();
    GlStateManager.popMatrix();
    String name = prefs.petName;
    if (name != null && !name.isEmpty() && c.inWorld && (!c.emoting || !BadlionConfig.hideNameTagsInEmotes))
      PetNameTag.miniMe(c, name, prefs.nameTagScale, f7, f8, f9);
    GlStateManager.popMatrix();
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
  }

  /** The local player's skin ({@code db.fo().Q(session uuid)}), else none. */
  private static Identifier ownSkin() {
    Minecraft mc = Minecraft.getInstance();
    return mc.player == null ? null : mc.player.getSkinTextureLocation();
  }

  /** {@code ado_0.blw}: the picked skin, downloaded once from textures.minecraft.net; null while it loads or after it failed. */
  private static final Map<String, Object> SKINS = new ConcurrentHashMap<>();
  private static final Object LOADING = new Object(), FAILED = new Object();

  /** Switched off ({@link blcosmetics.ModSwitch}): the picked skins' textures go (render thread); they load again on use. */
  public static void release() {
    for (Object v : SKINS.values()) if (v instanceof Identifier id) Minecraft.getInstance().getTextureManager().close(id);
    SKINS.clear();
  }

  private static Identifier petSkin(Md5Cosmetics.PetPrefs.PetSkin s) {
    if (s.imageUrlHash == null) return null;
    Object v = SKINS.get(s.imageUrlHash);
    if (v instanceof Identifier id) return id;
    if (v instanceof java.awt.image.BufferedImage img) {
      Identifier id = Minecraft.getInstance().getTextureManager().register("blcosmetics_minime", new DynamicTexture(img));
      SKINS.put(s.imageUrlHash, id);
      return id;
    }
    if (v == null && SKINS.putIfAbsent(s.imageUrlHash, LOADING) == null) {
      String url = "https://textures.minecraft.net/texture/" + s.imageUrlHash;
      Thread t = new Thread(() -> {
        try (java.io.InputStream in = java.net.URI.create(url).toURL().openStream()) {
          java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(in);
          SKINS.put(s.imageUrlHash, img == null ? FAILED : img);
        } catch (Exception ex) {
          SKINS.put(s.imageUrlHash, FAILED);
          blcosmetics.BadlionCosmetics.LOG.warn("Couldn't fetch a Mini Me skin: {}", ex.toString());
        }
      }, "Badlion Cosmetics Mini Me skin");
      t.setDaemon(true);
      t.start();
    }
    return null;
  }

  /**
   * {@code afx_0.a(wb, limb, amount, age, headYaw, pitch, false, sneak, 0, 0, 0, false, swing)} (afx_0.java:365-479), the
   * 1.8 inputs: the vanilla biped walk with Badlion's double sine table ({@code XH}), the arm swing, sneaking, then the
   * wear layers following their parts.
   */
  static void pose(PlayerModel m, float f2, float f3, float f4, float f5, float f6, boolean sneak, float f9) {
    ModelPart head = m.head, rightArm = m.rightArm, leftArm = m.leftArm, rightLeg = m.rightLeg, leftLeg = m.leftLeg, body = m.body;
    head.rotationY = f5 * ((float) Math.PI / 180);
    head.rotationX = f6 * ((float) Math.PI / 180);
    float f12 = 1.0f;
    rightArm.rotationX = (float) (SineTable.cos(f2 * 0.6662f + (float) Math.PI) * 2.0 * (double) f3 * 0.5) / f12;
    leftArm.rotationX = (float) (SineTable.cos(f2 * 0.6662f) * 2.0 * (double) f3 * 0.5) / f12;
    rightArm.rotationZ = 0.0f;
    leftArm.rotationZ = 0.0f;
    rightLeg.rotationX = (float) (SineTable.cos(f2 * 0.6662f) * (double) 1.4f * (double) f3) / f12;
    leftLeg.rotationX = (float) (SineTable.cos(f2 * 0.6662f + (float) Math.PI) * (double) 1.4f * (double) f3) / f12;
    rightLeg.rotationY = 0.0f;
    leftLeg.rotationY = 0.0f;
    rightArm.rotationY = 0.0f;
    leftArm.rotationY = 0.0f;
    if (!(f9 <= 0.0f)) {
      float f11 = f9;
      body.rotationY = (float) (SineTable.sin(Math.sqrt(f11) * 6.2831854820251465) * (double) 0.2f);
      rightArm.x = (float) (-SineTable.cos(body.rotationY) * 5.0);
      rightArm.z = (float) (SineTable.sin(body.rotationY) * 5.0);
      leftArm.x = (float) (SineTable.cos(body.rotationY) * 5.0);
      leftArm.z = (float) (-SineTable.sin(body.rotationY) * 5.0);
      rightArm.rotationY = rightArm.rotationY + body.rotationY;
      leftArm.rotationY = leftArm.rotationY + body.rotationY;
      leftArm.rotationX = leftArm.rotationX + body.rotationY;
      f11 = 1.0f - f9;
      f11 *= f11;
      f11 *= f11;
      f11 = 1.0f - f11;
      float f10 = (float) SineTable.sin(f11 * (float) Math.PI);
      float f13 = (float) (SineTable.sin(f9 * (float) Math.PI) * (double) (-(head.rotationX - 0.7f)) * 0.75);
      rightArm.rotationX = rightArm.rotationX - (f10 * 1.2f + f13);
      rightArm.rotationY = rightArm.rotationY + body.rotationY * 2.0f;
      rightArm.rotationZ = rightArm.rotationZ + (float) (SineTable.sin(f9 * (float) Math.PI) * (double) -0.4f);
    }
    if (sneak) {
      body.rotationX = 0.5f;
      rightArm.rotationX = rightArm.rotationX + 0.4f;
      leftArm.rotationX = leftArm.rotationX + 0.4f;
      rightLeg.y = 9.0f;
      rightLeg.z = 4.0f;
      leftLeg.y = 9.0f;
      leftLeg.z = 4.0f;
    } else {
      body.rotationX = 0.0f;
      rightLeg.y = 12.0f;
      rightLeg.z = 0.1f;
      leftLeg.y = 12.0f;
      leftLeg.z = 0.1f;
    }
    copy(head, m.hat);
    copy(rightArm, m.rightSleeve);
    copy(leftArm, m.leftSleeve);
    copy(rightLeg, m.rightPants);
    copy(leftLeg, m.leftPants);
    copy(body, m.jacket);
  }

  /** {@code afx_0.a(wc, wc)}: angles and pivot. */
  private static void copy(ModelPart from, ModelPart to) {
    to.rotationX = from.rotationX;
    to.rotationY = from.rotationY;
    to.rotationZ = from.rotationZ;
    to.x = from.x;
    to.y = from.y;
    to.z = from.z;
  }
}
