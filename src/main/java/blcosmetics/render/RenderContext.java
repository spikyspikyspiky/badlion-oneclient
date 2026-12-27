package blcosmetics.render;

import java.util.Map;
import java.util.UUID;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.model.entity.PlayerModel;

/**
 * What a cosmetic renderer knows about the wearer this frame: Badlion's {@code ada_0} as {@code ap_2.a(bet, bl)} and
 * {@code ap_2.a(ada, bet, f)} fill it (research/src/net/badlion/a/ap_2.java:75-105). One per player, on the entity like
 * Badlion's {@code bet.cosmeticRenderData} ({@link blcosmetics.PlayerData}, A3-H1), kept between frames: Badlion skips the motion update on the first frame of every new tick ({@code ada.hQ(ticksExisted)}), so that
 * frame reuses the previous frame's values, and so does this.
 */
public final class RenderContext {
  /** {@code ada_0.ctY}: the MD5 cosmetics' per-wearer state ({@link Md5Cosmetics}). */
  final Map<Md5Cosmetics.Key, Md5Cosmetics.State> md5 = new java.util.HashMap<>();
  public UUID uuid;
  public PlayerModel model;
  public boolean sneaking, boots, legs, chest, helmet, slim;
  /** {@code ada.cB()}: the wearer's emote is showing; cosmetics then attach to its bones through {@link #attach}. */
  public boolean emoting;
  /** {@code ada.btH}: the companion emote a Pet Emote keybind started on this player, until it has played once. */
  public String petEmote;
  /** The emote's attachment ({@code p_0}) while {@link #emoting}. */
  public Attach bones;

  /** A biped part, Badlion's {@code wb_0.a}. */
  public enum Part { BODY, HEAD, LEFT_ARM, RIGHT_ARM, LEFT_LEG, RIGHT_LEG }

  /** Applies a part's transform ({@code wb_0.a(part, scale)}). */
  public interface Attach {
    void apply(Part part);

    /** {@code VT.b(bone, scale)} (p_0.java:68-70): multiplies a named emote bone's pose, nothing else. */
    void bone(String name);

    /** {@code Wb.p(name)}: a named emote bone's pose matrix (column-major), for the cape particle spawners. */
    float[] pose(String name);
  }

  /**
   * {@code wb_0.a(part, 0.0625)}: the model part's {@code postRender} normally ({@code aPF}), the emote bone while an
   * emote shows ({@code p_0.a}, research/src/net/badlion/a/p_0.java:23-62).
   */
  public void attach(Part part) {
    if (emoting && bones != null) {
      bones.apply(part);
      return;
    }
    (switch (part) {
      case BODY -> model.body;
      case HEAD -> model.head;
      case LEFT_ARM -> model.leftArm;
      case RIGHT_ARM -> model.rightArm;
      case LEFT_LEG -> model.leftLeg;
      case RIGHT_LEG -> model.rightLeg;
    }).transform(0.0625f);
  }
  /** {@code ada.dH()}: drawn in the world (false in GUI previews). */
  public boolean inWorld = true;
  /** Skin texture path, for the hat-layer analysis ({@code ada.bsX()}). */
  public String skinPath;
  public float partial;
  /** The entity's packed lightmap coordinate ({@code getBrightnessForRender}, fullbright when burning). */
  public int light;

  /** Chasing (cape) position minus position, interpolated: {@code ct, cu, cv}. */
  public double capeDx, capeDy, capeDz;
  /** Interpolated renderYawOffset ({@code ctN}), cameraYaw / bob ({@code ctO}), distanceWalkedModified ({@code ctP}). */
  public float bodyYaw, bob;
  public double walk;
  /** Motion ({@code ctQ..ctS}). */
  public double motionX, motionY, motionZ;
  /** Interpolated head yaw and pitch ({@code ctW}, {@code ctX}). */
  public float headYaw, pitch;
  private int lastTick = Integer.MIN_VALUE;

  /** {@code ada.Rc().a(UV.HAT)}: the wearer shows the hat layer (in menus, the player's own setting). */
  public boolean hatLayer;
  /**
   * The wearer as {@code aDC} finds it in the world by UUID ({@code yd.q(ada.bsW())}), for Mini Me's walk: whether it was
   * found, its limb swing ({@code cb}), limb amount ({@code cc}), age ({@code Xd} + partial) and arm swing ({@code cd}).
   */
  public boolean wearerFound;
  public float limbSwing, limbAmount, age, swing;

  /** Fills the wearer fields from {@code p} at the partial tick {@code t} ({@code aou_0.cb/cc/cd}, {@code Xd}). */
  void wearer(net.minecraft.entity.living.player.PlayerEntity p, float t) {
    wearerFound = p != null;
    if (p == null) {
      limbSwing = limbAmount = age = swing = 0;
      return;
    }
    swing = p.getAttackAnimationProgress(t);
    limbSwing = p.walkAnimationProgress - p.walkAnimationSpeed * (1.0f - t);
    limbAmount = p.lastWalkAnimationSpeed + (p.walkAnimationSpeed - p.lastWalkAnimationSpeed) * t;
    age = (float) p.ticks + t;
  }
  /** {@code ada.btG()}: a menu preview not in SKIN mode (cards, the Store), set by {@code ada.hi(mode != SKIN)}. */
  public boolean notSkinPreview;

  /** {@code afx_0.cyp}: the one render data every menu preview shares (static in Badlion), so MD5 states persist. */
  private static final RenderContext PREVIEW = new RenderContext();

  /**
   * The menu previews' context, set up as {@code afx_0.a(list, uuid, skin, slim, mode, sneak, angle)} sets up
   * {@code cyp} (afx_0.java:262-270): not in the world, fullbright, at rest but turned by {@code angle} (body and head
   * yaw), for the given model and wearer (Badlion passes UUID(0,0) without a skin); {@code notSkinPreview} as
   * {@code hi(mode != SKIN)}.
   */
  public static RenderContext preview(PlayerModel model, java.util.UUID uuid, String skinPath, boolean slim, boolean sneaking,
                                      float angle, boolean notSkinPreview) {
    RenderContext c = PREVIEW;
    c.uuid = uuid;
    c.model = model;
    c.skinPath = skinPath;
    c.slim = slim;
    c.sneaking = sneaking;
    c.boots = c.legs = c.chest = false;
    // aem_0/aDN look the helmet up in the world by the render data's UUID (db.minecraft.kA().q(uuid).cI(4)): the
    // player's own when the preview shows the player's skin (audit 18 N13b), none for UUID(0, 0).
    net.minecraft.client.entity.living.player.LocalClientPlayerEntity self = net.minecraft.client.Minecraft.getInstance().player;
    c.helmet = self != null && uuid != null && uuid.equals(self.getUuid()) && self.getArmor(3) != null;
    c.emoting = false;
    c.bones = null;
    c.inWorld = false;
    c.light = 0xF000F0;
    c.partial = 0;
    c.capeDx = c.capeDy = c.capeDz = 0;
    c.bodyYaw = c.headYaw = angle;
    c.bob = 0;
    c.walk = 0;
    c.motionX = c.motionY = c.motionZ = 0;
    c.pitch = 0;
    c.notSkinPreview = notSkinPreview;
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    // aDC looks the preview's UUID up in the world: your own player while a world is loaded (SKIN previews), at the
    // game's partial tick.
    c.wearer(self != null && mc.world != null && uuid != null && uuid.equals(self.getUuid()) ? self : null,
        ((blcosmetics.mixin.TimerAccessor) mc).blcosmetics$timer().partialTick);
    c.hatLayer = mc.options == null || mc.options.getPlayerModelParts().contains(net.minecraft.client.render.model.PlayerModelPart.HAT);
    return c;
  }

  /** {@link #preview(PlayerModel, java.util.UUID, String, boolean, boolean, float, boolean)} at angle 0 in SKIN mode. */
  public static RenderContext preview(PlayerModel model, java.util.UUID uuid, String skinPath, boolean slim, boolean sneaking) {
    return preview(model, uuid, skinPath, slim, sneaking, 0, false);
  }

  public static RenderContext of(ClientPlayerEntity p, PlayerModel model, float partial) {
    blcosmetics.PlayerData data = blcosmetics.PlayerData.of(p);
    RenderContext c = data.render;
    if (c == null) data.render = c = new RenderContext();
    c.uuid = p.getUuid();
    c.model = model;
    c.partial = partial;
    c.emoting = false;
    c.bones = null;
    c.notSkinPreview = false;
    c.hatLayer = p.isModelPartVisible(net.minecraft.client.render.model.PlayerModelPart.HAT);
    c.sneaking = p.isSneaking();
    c.boots = p.getArmor(0) != null;
    c.legs = p.getArmor(1) != null;
    c.chest = p.getArmor(2) != null;
    c.helmet = p.getArmor(3) != null;
    c.slim = "slim".equals(p.getModelType());
    c.light = p.isOnFire() ? 15728880 : p.getLightLevel(partial);
    c.wearer(p, partial);
    c.skinPath = p.getSkinTextureLocation() == null ? null : p.getSkinTextureLocation().getPath();
    // ap_2.a(ada, bet, f): returns early on the first frame of a new tick.
    if (c.lastTick != p.ticks) {
      c.lastTick = p.ticks;
      return c;
    }
    c.capeDx = p.lastCapeX + (p.capeX - p.lastCapeX) * partial - (p.lastX + (p.x - p.lastX) * partial);
    c.capeDy = p.lastCapeY + (p.capeY - p.lastCapeY) * partial - (p.lastY + (p.y - p.lastY) * partial);
    c.capeDz = p.lastCapeZ + (p.capeZ - p.lastCapeZ) * partial - (p.lastZ + (p.z - p.lastZ) * partial);
    c.bodyYaw = p.lastBodyYaw + (p.bodyYaw - p.lastBodyYaw) * partial;
    c.bob = p.lastBob + (p.bob - p.lastBob) * partial;
    c.walk = p.lastWalkDistance + (p.walkDistance - p.lastWalkDistance) * partial;
    c.motionX = p.velocityX;
    c.motionY = p.velocityY;
    c.motionZ = p.velocityZ;
    c.headYaw = p.lastHeadYaw + (p.headYaw - p.lastHeadYaw) * partial;
    c.pitch = p.lastPitch + (p.pitch - p.lastPitch) * partial;
    return c;
  }
}
