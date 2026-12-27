package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.render.ImmediateParts;
import blcosmetics.render.RenderContext;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.PlayerModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;

/**
 * Badlion's cosmetic preview: the renderer {@code afx_0.a(list, mode, ...)} (research/src/net/badlion/a/afx_0.java:114-257)
 * for the player model and cosmetics in a box, and the controller {@code aFA} (aFA.java) with drag physics
 * {@code aDG} for the Your Cosmetics panel: auto-rotation at 36 deg/s with a pitch of {@code sin(t/100 ms) x 20} until the
 * first press, then 0.5 deg/px drag (pitch only past 25 px, clamped to 45), both eased by {@code aNE(15/s)}; no zoom.
 */
public final class Preview {
  /** {@code afx_0.a}: SKIN draws the player, HEAD only the head, NONE only the cosmetics (card thumbnails). */
  public enum Mode { SKIN, HEAD, NONE }

  private static final PlayerModel WIDE = new PlayerModel(0.0f, false), SLIM = new PlayerModel(0.0f, true);
  /** The cards' models: each card's {@code aFx} has its own {@code Xf}, never posed (only SKIN previews pose theirs). */
  private static final PlayerModel CARD_WIDE = new PlayerModel(0.0f, false), CARD_SLIM = new PlayerModel(0.0f, true);

  /** {@code aFA.cyA}: the drag and wobble physics ({@code aDG}); the Store's viewer has none ({@code new BW()}, N5). */
  private final boolean physics;
  /** {@code aFx.cys}: this preview's own particles. */
  final blcosmetics.render.particle.PreviewParticles particles = new blcosmetics.render.particle.PreviewParticles();

  /** {@code new BW(f, true)} (Your Cosmetics, physics) or {@code new BW()} (the Store, none). */
  public Preview(boolean physics) {
    this.physics = physics;
  }

  /** {@code BW.tick} → {@code aFA.tick} → {@code aFx.tick}: the preview's particles. */
  public void tick() {
    particles.tick();
  }

  // aFA state
  private boolean paused;
  private long last = System.currentTimeMillis();
  private float yaw;
  private final Tween yawT = new Tween(0, 15), pitchT = new Tween(0, 15);
  private boolean dragging;
  private int lastDragX, lastDragY, pressX, pressY;

  /** {@code aFA.a(x, y, factor, SKIN, skin, list, ...)} with aFA's 75 px insets; {@code w, h} is the element. */
  public void drawPanel(float x, float y, float w, float h, float factor, List<Equipped> list) {
    advance();
    // aFA.a: the physics' yaw and pitch (aDG.WK/WL), or without them the auto/drag yaw (afx) and pitch 0
    float yawNow = physics ? mod(yawT.value()) : yaw, pitchNow = physics ? mod(pitchT.value()) : 0.0f;
    boolean weapon = list.stream().anyMatch(e -> e.type == blcosmetics.CosmeticType.SWORD || e.type == blcosmetics.CosmeticType.BOW);
    Gui.pushClip(x, y, w, h); // aFA ZU: the element clips (cc_0.V)
    Lighting.turnOnGui(); // aew
    render(list, Mode.SKIN, x + 75, y + 75, w - 150, h - 150, factor, yawNow, pitchNow, false, weapon, particles, false);
    Lighting.turnOff(); // aex
    Gui.popClip();
  }

  /** {@code aFA.Ev()}: auto-rotation while not paused, then the physics step. */
  private void advance() {
    long now = System.currentTimeMillis();
    if (!paused) {
      yaw += (now - last) / 10000.0f * 360.0f;
      if (physics) {
        yawT.target(yaw);
        // XH.dU = sin of degrees: (ms / 100) % 360 degrees, times 20
        pitchT.target((float) Math.sin(Math.toRadians((int) (now / 100L % 360L))) * 20.0f);
      }
    }
    last = now;
    if (physics) {
      yawT.update();
      pitchT.update();
    }
  }

  private static float mod(float f) {
    f %= 360.0f;
    return f < 0 ? f + 360.0f : f;
  }

  /** {@code aFA.bR}: a press inside starts a drag and pauses auto-rotation for good. */
  public boolean press(float x, float y, float w, float h, int mx, int my) {
    if (!Gui.inside(mx, my, x, y, w, h)) return false;
    dragging = true;
    paused = true;
    pressX = mx;
    pressY = my;
    lastDragX = mx;
    lastDragY = my;
    return true;
  }

  public void release() {
    dragging = false;
  }

  /** {@code aFA.bS} -> {@code aDG.i(x, y, held)} (aDG.java:31-53); without physics, 1 degree per pixel, wrapped. */
  public void mouseMoved(int mx, int my, boolean held) {
    if (!physics) {
      if (dragging && held) {
        yaw += lastDragX - mx;
        yaw %= 360.0f;
        if (yaw < 0.0f) yaw = 360.0f + yaw;
      } else if (dragging) dragging = false;
      lastDragX = mx;
      return;
    }
    if (!(dragging && held)) {
      lastDragX = mx;
      lastDragY = my;
      if (dragging && !held) dragging = false;
      return;
    }
    float f = 0.5f;
    if (Math.abs(mx - pressX) >= 0) { // cvJ = 0
      yawT.target(yawT.targetValue() + (lastDragX - mx) * f);
      lastDragX = mx;
    }
    if (Math.abs(my - pressY) >= 25) { // cvK = 25
      float t = pitchT.targetValue() + -(lastDragY - my) * f;
      pitchT.target(Math.max(-45.0f, Math.min(45.0f, t)));
      lastDragY = my;
    } else pitchT.target(0.0f);
  }

  /**
   * {@code afx_0.a(list, mode, skin, false, false, single, false, x, y, w, h, factor, yaw, pitch, true, false, sneak)}:
   * the box is shrunk/grown by {@code factor x h} and centred; one model unit is {@code h/2} pixels; depth is
   * GEQUAL against a cleared 0 so the model faces the viewer without a Z flip; cull on.
   */
  public static void render(List<Equipped> list, Mode mode, float x, float y, float w, float h, float factor, float yaw,
                            float pitch, boolean single, boolean weapon, blcosmetics.render.particle.PreviewParticles particles,
                            boolean card) {
    Minecraft mc = Minecraft.getInstance();
    GlStateManager.color4f(1, 1, 1, 1);
    float f9 = h * factor;
    y -= f9 / 2.0f;
    h += f9;
    GlStateManager.pushMatrix();
    GlStateManager.translatef(x, y, 0);
    GL11.glClearDepth(0.0);
    GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
    GL11.glClearDepth(1.0);
    GlStateManager.enableDepthTest();
    GlStateManager.depthMask(true);
    GlStateManager.depthFunc(518);
    GlStateManager.enableCull();
    float f15 = h / 32.0f, s = 16.0f * f15;
    GlStateManager.scalef(s, s, 1.0f);
    GlStateManager.translatef(w / 2.0f * (1.0f / f15) * 0.0625f, 8.0f * 0.0625f, -10.0f);
    GlStateManager.rotatef(pitch % 360.0f, 1, 0, 0);
    GlStateManager.rotatef(yaw % 360.0f, 0, 1, 0);
    float f20 = 0;
    single |= list.size() == 1;
    if (single) {
      f20 = typeAngle(list.get(0).type);
      GlStateManager.rotatef(f20, 0, 1, 0);
    }
    // afx_0.java:187-191: the model type and skin come from Badlion's skin manager for the session's UUID (b_0.R/Q), which
    // knows the session player's skin with or without a world: here the player's while the player is the session's
    // account, else the session profile's (SessionSkin; also in a world after an in-game account switch, when the player
    // keeps the UUID it joined with).
    UUID self = blcosmetics.BadlionCosmetics.self(); // null only without a session (the badlionDiff harness)
    boolean player = mc.player != null && (self == null || mc.player.getUuid().equals(self));
    UUID you = player ? mc.player.getUuid() : self;
    boolean slim = player ? "slim".equals(mc.player.getModelType()) : SessionSkin.slim();
    PlayerModel model = card ? (slim ? CARD_SLIM : CARD_WIDE) : slim ? SLIM : WIDE;
    UUID uuid = new UUID(0L, 0L);
    // afx_0.java:224-266: the player's skin, else (no world: the main menu) the default skin with every layer shown. The
    // render data's skin path (aDa.bsX: head offsets, the bandana's head redraw) is the player's, else empty.
    Identifier sessionSkin = player ? mc.player.getSkinTextureLocation() : SessionSkin.skin();
    if (!player && mc.getSession() != null) { // BW.java:52: your HD skin first (the player's skin hook covers it in a world)
      Identifier hd = blcosmetics.render.HdSkins.skin(you);
      if (hd != null) sessionSkin = hd;
    }
    boolean own = sessionSkin != null;
    Identifier skin = own ? sessionSkin : DEFAULT_SKIN;
    String skinPath = own && mode != Mode.NONE ? skin.getPath() : "";
    if (mode == Mode.SKIN) {
      if (own) uuid = you;
      blcosmetics.render.CosmeticTextures.bind(skin);
      GlStateManager.enableBlend();
      GlStateManager.blendFuncSeparate(770, 771, 1, 0);
      GlStateManager.disableLighting();
      pose(model, weapon, false);
      for (ModelPart p : new ModelPart[] {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg})
        ImmediateParts.render(p, 0.0625f);
      layers(model, mc, own);
      GlStateManager.enableLighting();
      GlStateManager.disableBlend();
    } else if (mode == Mode.HEAD) {
      blcosmetics.render.CosmeticTextures.bind(skin);
      if (own) uuid = you;
      ImmediateParts.render(model.head, 0.0625f);
      if (!own || mc.options.getPlayerModelParts().contains(PlayerModelPart.HAT)) ImmediateParts.render(model.hat, 0.0625f);
    } else {
      model.hat.transform(0.0625f); // afx_0.java:226: the headwear's postRender only
    }
    // afx_0.java:229-233, 262-270: the shared preview render data (cyp), turned by (yaw + type angle), its particles
    // going to this preview's own list (cyo) while the cosmetics draw.
    float angle = (yaw + f20) % 360.0f;
    blcosmetics.render.particle.Emitters.beginPreview(particles, model, angle, false);
    try {
      BadlionCosmetics.renderPreview(RenderContext.preview(model, uuid, skinPath, slim, false, angle, mode != Mode.SKIN), list);
      weapons(list, mode, model, slim, card);
    } finally {
      blcosmetics.render.particle.Emitters.endPreview();
    }
    GlStateManager.disableLighting();
    // afx_0.java:236-241: the particles, turned by the type angle for a single cosmetic, else by the yaw
    GlStateManager.depthFunc(518);
    if (particles != null) particles.render(single ? typeAngle(list.get(0).type) : yaw);
    GlStateManager.depthFunc(515);
    GlStateManager.disableCull();
    GlStateManager.disableDepthTest();
    GlStateManager.popMatrix();
    GlStateManager.color4f(1, 1, 1, 1);
  }

  /**
   * {@code afx_0.java:272-331}: after the cosmetics, the weapons. A sword or bow draws as an item: in the right hand in
   * the SKIN preview ({@code aV.NONE}; a bow worn on the back isn't drawn there, its back draw is the cosmetic's), else on
   * its own ({@code aV.PREVIEW}, item lighting off), a sword of the material its data names ({@code swordType}). Projectile
   * cards spawn the projectile's particles.
   */
  private static void weapons(List<Equipped> list, Mode mode, PlayerModel model, boolean slim, boolean card) {
    blcosmetics.render.ItemCosmetics items = BadlionCosmetics.items();
    if (items == null) return;
    for (Equipped e : list) {
      if (e.type != CosmeticType.SWORD && e.type != CosmeticType.BOW && e.type != CosmeticType.PROJECTILE) continue; // aNH.WEAPONS
      if (e.type == CosmeticType.PROJECTILE) {
        if (card) blcosmetics.render.particle.Emitters.previewProjectile(e); // aFx.cyt: cards only (bx_0.java:43)
        continue;
      }
      GlStateManager.pushMatrix();
      if (mode == Mode.SKIN) {
        model.rightArm.transform(0.0625f);
        GlStateManager.translatef(slim ? -0.046875f : -0.0625f, 0.5f, 0.0f);
        GlStateManager.rotatef(-90.0f, 1.0f, 0.0f, 0.0f);
        GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
      } else {
        GlStateManager.rotatef(e.type == CosmeticType.BOW ? -90.0f : 90.0f, 0.0f, 1.0f, 0.0f);
        Lighting.turnOff();
      }
      blcosmetics.render.ItemCosmetics.Item r = items.renderer(e);
      if (r != null)
        blcosmetics.render.ItemCosmetics.draw(r, 0, weaponStack(e), mode == Mode.SKIN ? blcosmetics.render.ItemCosmetics.Transform.NONE
            : blcosmetics.render.ItemCosmetics.Transform.PREVIEW, e);
      GlStateManager.popMatrix();
    }
  }

  /** {@code afx_0.java:296-322}: a bow, or the sword of {@code swordType} ("wood" when absent; an unknown name is diamond). */
  static net.minecraft.item.ItemStack weaponStack(Equipped e) {
    if (e.type != CosmeticType.SWORD) return new net.minecraft.item.ItemStack(net.minecraft.item.Items.BOW);
    String t = e.data != null && e.data.has("swordType") ? e.data.get("swordType").getAsString() : "wood";
    return new net.minecraft.item.ItemStack(switch (t) {
      case "gold" -> net.minecraft.item.Items.GOLDEN_SWORD;
      case "iron" -> net.minecraft.item.Items.IRON_SWORD;
      case "stone" -> net.minecraft.item.Items.STONE_SWORD;
      case "wood" -> net.minecraft.item.Items.WOODEN_SWORD;
      default -> net.minecraft.item.Items.DIAMOND_SWORD; // and "netherite" (aeq_0.cxF), which 1.8 doesn't have
    });
  }

  /**
   * {@code afx_0.a(wb, 0, 0, 0, 0, 0, ...)} with bl true (afx_0.java:345-440, the SKIN preview's pose): every limb at
   * rest; sneaking bends the body 0.5 and the arms 0.4 and moves the legs' pivots to (9, 4), else to (12, 0.1) (N13f);
   * with a sword or bow equipped the right arm turns 0.1 about Z (N12; the left's terms cancel at time 0). The skin
   * layers take their limb's pivot and angles, as vanilla's {@code copyModelAngles} in
   * {@code ModelPlayer.setRotationAngles} does.
   */
  private static void pose(PlayerModel m, boolean weapon, boolean sneak) {
    for (ModelPart p : new ModelPart[] {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) {
      p.rotationX = 0;
      p.rotationY = 0;
      p.rotationZ = 0;
    }
    if (sneak) {
      m.body.rotationX = 0.5f;
      m.rightArm.rotationX += 0.4f;
      m.leftArm.rotationX += 0.4f;
      m.rightLeg.y = m.leftLeg.y = 9.0f;
      m.rightLeg.z = m.leftLeg.z = 4.0f;
    } else {
      m.rightLeg.y = m.leftLeg.y = 12.0f;
      m.rightLeg.z = m.leftLeg.z = 0.1f;
    }
    if (weapon) {
      m.rightArm.rotationZ = (float) ((double) m.rightArm.rotationZ + Math.cos(0.0) * 0.05 + 0.05);
      m.leftArm.rotationZ = (float) ((double) m.leftArm.rotationZ - Math.cos(0.0) * 0.05 + 0.05);
    }
    copy(m.head, m.hat);
    copy(m.body, m.jacket);
    copy(m.leftArm, m.leftSleeve);
    copy(m.rightArm, m.rightSleeve);
    copy(m.leftLeg, m.leftPants);
    copy(m.rightLeg, m.rightPants);
  }

  private static void copy(ModelPart from, ModelPart to) {
    to.x = from.x;
    to.y = from.y;
    to.z = from.z;
    to.rotationX = from.rotationX;
    to.rotationY = from.rotationY;
    to.rotationZ = from.rotationZ;
  }

  /**
   * The session player's skin without a world, as Badlion's skin manager has it ({@code b_0.Q}/{@code R}): vanilla's
   * {@code SkinManager} for the session profile, which fills the profile's textures from Mojang's session server for
   * the session's own UUID (as vanilla does for your own skin). Requested once per session account; null until it has
   * loaded.
   */
  private static final class SessionSkin {
    private static volatile Identifier skin;
    private static volatile boolean slim;
    /** The session account the skin is for: asked again after an in-game account switch. */
    private static volatile UUID requested;

    static Identifier skin() {
      request();
      return skin;
    }

    static boolean slim() {
      request();
      return slim;
    }

    private static void request() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.getSession() == null) return; // the badlionDiff harness has no session
      com.mojang.authlib.GameProfile profile = mc.getSession().getProfile();
      UUID id = profile.getId();
      if (id == null || id.equals(requested)) return;
      requested = id;
      skin = null;
      slim = false;
      try {
        mc.getSkinManager().register(profile, (type, location, texture) -> {
          if (type != com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN || !id.equals(requested)) return;
          slim = "slim".equals(texture.getMetadata("model"));
          skin = location;
        }, false);
      } catch (RuntimeException e) {
        blcosmetics.BadlionCosmetics.LOG.warn("No session skin for the menu preview: {}", e.toString());
      }
    }
  }

  private static final Identifier DEFAULT_SKIN = new Identifier("textures/entity/steve.png");

  /** The enabled skin layers ({@code afx_0.java:351-359}); all of them on the default skin. */
  private static void layers(PlayerModel m, Minecraft mc, boolean own) {
    var parts = own ? mc.options.getPlayerModelParts() : java.util.EnumSet.allOf(PlayerModelPart.class);
    if (parts.contains(PlayerModelPart.HAT)) ImmediateParts.render(m.hat, 0.0625f);
    if (parts.contains(PlayerModelPart.JACKET)) ImmediateParts.render(m.jacket, 0.0625f);
    if (parts.contains(PlayerModelPart.LEFT_SLEEVE)) ImmediateParts.render(m.leftSleeve, 0.0625f);
    if (parts.contains(PlayerModelPart.RIGHT_SLEEVE)) ImmediateParts.render(m.rightSleeve, 0.0625f);
    if (parts.contains(PlayerModelPart.LEFT_PANTS_LEG)) ImmediateParts.render(m.leftPants, 0.0625f);
    if (parts.contains(PlayerModelPart.RIGHT_PANTS_LEG)) ImmediateParts.render(m.rightPants, 0.0625f);
  }

  /** {@code afx_0.h(aNI)} (afx_0.java:488-510). */
  static float typeAngle(CosmeticType t) {
    return switch (t) {
      case CAPE, WINGS, BOW, SHIELD, SWORD -> 210.0f;
      case HAT, BANDANA, EYES, EARS, NECK, NOSE, MOUTH, MASK, BELT -> 15.0f;
      default -> 0.0f;
    };
  }
}
