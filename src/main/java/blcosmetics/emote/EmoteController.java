package blcosmetics.emote;

import blcosmetics.BadlionConfig;
import blcosmetics.BadlionCosmetics;
import blcosmetics.render.RenderContext;
import java.nio.FloatBuffer;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.model.PlayerModelPart;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.resource.model.ModelTransformations;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SkullItem;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * One player's emote state and draw, {@code o_0} (research/src/net/badlion/a/o_0.java), every player's
 * {@code EntityPlayer.controller} in Badlion. Ported as written: the 5-tick start delay, ticking at the end of the
 * player's update, the cancel rules, keepalives, the 11 s remote timeout, the perspective switch and its first-person
 * restore, and the draw (the skinned body, armor, glint, held and head items, then cosmetics on the bones).
 */
public final class EmoteController {
  private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
  private static final String GLINT = "minecraft:blc/textures/enchanted_item_glint_colored.png";

  private final EmoteModels models;
  /** {@code cm}: the shared model (steve until a slim skin is first drawn). */
  EmoteModels.Model model;
  ActionPlayer player;
  EmoteDef emote;
  int cosmeticId = -1;
  /** {@code cr}: this player's copy of the model config. */
  final ModelConfig config = new ModelConfig();
  boolean restorePerspective;
  private double lastX, lastY, lastZ;
  private int counter;
  private boolean slimChecked;
  private boolean hiddenRunning;
  private long stillSince = -1L;
  private long keepAlive = -1L;
  private float glintU, glintV, glintLast;
  /** {@code cC} ({@code r_0}): what the emote's own code may do; its {@code cL} is the player last started. */
  final Context context = new Context();
  /** {@code cE}, {@code cF}, {@code cG}: an emote's held item, its scale, and whether it's the right hand. */
  ItemStack overrideItem;
  float overrideScale;
  boolean overrideRight = true;
  /** {@code cq}: work the emote queued for the next tick (thrown snowballs). */
  private final java.util.List<Runnable> queued = new java.util.ArrayList<>();

  EmoteController(EmoteModels models) {
    this.models = models;
    this.model = models.steve;
    this.config.copyFrom(models.steveConfig);
  }

  /** {@code cB()} (o_0.java:606-608): visible, so the emote draw replaces the player's. */
  public boolean active() {
    return player != null && counter <= 0 && !hiddenRunning;
  }

  /** The bone pose for cosmetics during the emote ({@code p_0}). */
  public Bobj.Bone bone(String name) {
    return model.meshes.get(0).armature.bones.get(name);
  }

  /**
   * {@code a(eb_1)} (o_0.java:510-516): multiplies the bone's pose onto the GL matrix (through GlStateManager, so the
   * entity pass's CPU modelview follows it: {@link blcosmetics.render.Modelview}).
   */
  public static void multiply(Bobj.Bone bone) {
    Mat4 m = bone.pose;
    MATRIX.clear();
    MATRIX.put(m.m00).put(m.m01).put(m.m02).put(m.m03).put(m.m10).put(m.m11).put(m.m12).put(m.m13)
        .put(m.m20).put(m.m21).put(m.m22).put(m.m23).put(m.m30).put(m.m31).put(m.m32).put(m.m33).flip();
    GlStateManager.multMatrix(MATRIX);
  }

  /**
   * {@code a(bet, bln, x, y, z, partial, canRenderName)} (o_0.java:119-201): true when the emote drew the player, so the
   * vanilla draw is skipped.
   */
  private static final String[] MESH_NAMES = {"body", "headwear", "bodywear", "left_armwear", "left_legwear", "right_armwear", "right_legwear"};
  /** The skin and body texture of the last check in {@link #render}, and its mesh list (reused, render thread only). */
  private net.minecraft.resource.Identifier checkedSkin;
  private String checkedTexture;
  private final ModelConfig.Mesh[] meshes = new ModelConfig.Mesh[7];

  public boolean render(ClientPlayerEntity p, PlayerRenderer renderer, double x, double y, double z, float partial, Runnable nameTag) {
    if (p == Emotes.inventoryPreview) return false; // GuiInventory.drawEntityOnScreen sets o_0.cl (azc.java:74,111)
    if (!BadlionConfig.emotes) return false;
    if (!active()) return false;
    // stage 20: the emote's meshes, effects, cosmetics and the other mods' layers on it in the GL state guard
    blcosmetics.render.GlGuard.enter();
    try {
      renderActive(p, renderer, x, y, z, partial, nameTag);
    } finally {
      blcosmetics.render.GlGuard.exit();
    }
    return active();
  }

  private void renderActive(ClientPlayerEntity p, PlayerRenderer renderer, double x, double y, double z, float partial, Runnable nameTag) {
    {
      ModelConfig.Mesh body = config.meshes.get("body");
      if (body != null) {
        // The skin's name, compared with the meshes' texture; skipped (no string per frame) while both the skin's
        // Identifier and the body's texture string are the very objects of the last check.
        net.minecraft.resource.Identifier skinId = p.getSkinTextureLocation();
        if (skinId != checkedSkin || body.texture != checkedTexture) {
          String skin = skinId.toString();
          if (!skin.equals(body.texture)) {
            for (String n : MESH_NAMES) {
              ModelConfig.Mesh m = config.meshes.get(n);
              if (m != null) m.texture = skin;
            }
          }
          checkedSkin = skinId;
          checkedTexture = body.texture;
        }
        ModelConfig.Mesh head = config.meshes.get("headwear"), torso = config.meshes.get("bodywear"),
            la = config.meshes.get("left_armwear"), ll = config.meshes.get("left_legwear"),
            ra = config.meshes.get("right_armwear"), rl = config.meshes.get("right_legwear");
        head.visible = p.isModelPartVisible(PlayerModelPart.HAT);
        torso.visible = p.isModelPartVisible(PlayerModelPart.JACKET);
        la.visible = p.isModelPartVisible(PlayerModelPart.LEFT_SLEEVE);
        ll.visible = p.isModelPartVisible(PlayerModelPart.LEFT_PANTS_LEG);
        ra.visible = p.isModelPartVisible(PlayerModelPart.RIGHT_SLEEVE);
        rl.visible = p.isModelPartVisible(PlayerModelPart.RIGHT_PANTS_LEG);
        ModelConfig.Mesh[] all = meshes;
        all[0] = rl; all[1] = ra; all[2] = ll; all[3] = la; all[4] = torso; all[5] = head; all[6] = body;
        if (!p.isInvisible()) {
          for (ModelConfig.Mesh m : all) m.alpha = 1.0f;
          body.visible = true;
        } else if (!p.isInvisibleTo(Minecraft.getInstance().player)) {
          for (ModelConfig.Mesh m : all) m.alpha = 0.15f;
          body.visible = true;
        } else for (ModelConfig.Mesh m : all) m.visible = false;
        if (!slimChecked && !"default".equals(p.getModelType())) { // o_0.java:182-189: one-way switch to slim
          model = models.slim;
          config.copyFrom(models.slimConfig);
          if (emote != null) emote.effect().start(context);
          slimChecked = true;
        }
      }
      draw(p, renderer, x, y, z, partial);
      if (model != null && !model.meshes.isEmpty()) EmoteLayers.render(p, renderer, x, y, z, partial, config.scale, this);
      nameTag.run();
      // ap_2.d (insider nametag message) is not part of this port.
    }
  }

  /** {@code a(bet, bln, ea_1, x, y, z, partial)} (o_0.java:203-222). */
  private void draw(ClientPlayerEntity p, PlayerRenderer renderer, double x, double y, double z, float partial) {
    if (model == null || model.meshes.isEmpty()) return;
    float yaw = p.lastBodyYaw + (p.bodyYaw - p.lastBodyYaw) * partial;
    float scale = config.scale;
    // stage 21: GlStateManager's calls (the same GL calls), so the CPU modelview follows the emote's root transform
    GlStateManager.pushMatrix();
    GlStateManager.translated(x, y, z);
    GlStateManager.scalef(scale, scale, scale);
    GlStateManager.rotatef(180.0f - (yaw - 180.0f), 0.0f, 1.0f, 0.0f);
    drawModel(renderer, p, yaw, partial);
    // o_0.java:216-219: the emote's own code, in the emote's root transform, at the action's frame (u(0), which also
    // counts down a looping action's repeats as Badlion's does), not while paused.
    if (emote != null && player != null && !Minecraft.getInstance().isPaused())
      emote.effect().progress(context, model.armature(), (int) player.time(0.0f), partial);
    GlStateManager.popMatrix();
  }

  /** {@code a(bln, bet, ea_1, yaw, partial)} (o_0.java:224-263). */
  private void drawModel(PlayerRenderer renderer, ClientPlayerEntity p, float yaw, float partial) {
    GlStateManager.enableAlphaTest();
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    for (Bobj.Armature arm : model.data.armatures.values()) {
      if (!arm.enabled) continue;
      for (Bobj.Bone b : arm.ordered) b.reset();
      Bobj.Bone head = arm.bones.get(config.head);
      if (head != null) {
        float headYaw = p.lastHeadYaw + (p.headYaw - p.lastHeadYaw) * partial;
        float pitch = p.lastPitch + (p.pitch - p.lastPitch) * partial;
        head.rx = pitch / 180.0f * (float) Math.PI;
        head.ry = (yaw - headYaw) / 180.0f * (float) Math.PI;
      }
      if (player != null) player.apply(arm, partial);
      for (Bobj.Bone b : arm.ordered) arm.skin[b.index] = b.skin();
    }
    int light = p.isOnFire() ? 15728880 : p.getLightLevel(partial);
    GL11.glEnable(32826); // GL_RESCALE_NORMAL
    drawMeshes(p, partial, light);
    GL11.glDisable(32826);
    if (!BadlionConfig.hideHeldItemsInEmotes) heldItems(p, model.armature());
    headItem(p, model.armature().bones.get(config.head));
    GlStateManager.disableBlend();
    GlStateManager.disableAlphaTest();
    // ap_2.renderCosmetic(..., 0.0625, p_0): cosmetics on the bones, unless hidden in emotes (ap_2.java:46-48)
    if (!BadlionConfig.hideCosmeticsInEmotes) BadlionCosmetics.renderEmoting(p, renderer, partial, this);
  }

  /** {@code e(pr, partial)} (o_0.java:265-309): armor materials, every enabled mesh, then the armor glint pass. */
  private void drawMeshes(PlayerEntity p, float partial, int light) {
    // A4-L7: the matrices are read once per player, not per mesh
    SkinShader.captureMatrices();
    try {
      meshes(p, partial, light);
    } finally {
      // back to no buffer bound, as the guarded path started (GlGuard puts back another mod's binding after the path)
      org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER, 0);
      org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
    }
  }

  private void meshes(PlayerEntity p, float partial, int light) {
    armor(config.meshes.get("armor_helmet"), p, 4);
    armor(config.meshes.get("armor_chest"), p, 3);
    armor(config.meshes.get("armor_leggings"), p, 2);
    armor(config.meshes.get("armor_feet"), p, 1);
    for (SkinnedMesh m : model.meshes) {
      if (!m.armature.enabled) continue;
      m.draw(config.meshes.get(m.name), models.textures, light);
    }
    for (SkinnedMesh m : model.meshes) {
      if (!m.name.startsWith("armor_")) continue;
      ItemStack stack = switch (m.name) {
        case "armor_helmet" -> equipment(p, 4);
        case "armor_chest" -> equipment(p, 3);
        case "armor_leggings" -> equipment(p, 2);
        case "armor_feet" -> equipment(p, 1);
        default -> null;
      };
      if (stack == null || !(stack.getItem() instanceof ArmorItem) || !stack.hasEnchantmentGlint()) continue;
      glint(m, (float) p.ticks + partial, light);
    }
  }

  /** {@code pr.p(n)}: 0 held, 1 feet .. 4 helmet. */
  private static ItemStack equipment(LivingEntity e, int slot) {
    return e.getEquipment(slot);
  }

  /** {@code a(em_2, f)} (o_0.java:311-339): the glint draw over an enchanted armor mesh. */
  private void glint(SkinnedMesh m, float time, int light) {
    ModelConfig.Mesh g = new ModelConfig.Mesh();
    float d = time - glintLast;
    glintU += 0.05f * d / 5.0f;
    glintV += 0.05f * d;
    if (glintU > 5.0f) glintU = 0.0f;
    if (glintV > 5.0f) glintV = 0.0f;
    glintLast = time;
    g.glint = true;
    g.texture = GLINT;
    g.glintU = glintU;
    g.glintV = glintV;
    GlStateManager.depthFunc(514);
    GlStateManager.depthMask(false);
    GlStateManager.disableLighting();
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(768, 769);
    m.draw(g, models.textures, light);
    GlStateManager.blendFunc(1, 0);
    GlStateManager.disableBlend();
    GlStateManager.enableLighting();
    GlStateManager.depthMask(true);
    GlStateManager.depthFunc(515);
  }

  /** {@code a(eq_2, pr, n)} (o_0.java:341-357): armor texture, leather overlay and colour, or hidden. */
  private static void armor(ModelConfig.Mesh mesh, PlayerEntity p, int slot) {
    if (mesh == null) return;
    ItemStack stack = BadlionConfig.hideArmorInEmotes ? null : equipment(p, slot);
    if (stack != null && stack.getItem() instanceof ArmorItem armor) {
      boolean legs = slot == 2;
      String material = armor.getTier().getKey();
      mesh.visible = true;
      mesh.texture = "minecraft:textures/models/armor/" + material + "_layer_" + (legs ? 2 : 1) + ".png";
      mesh.overlay = "leather".equals(material) ? "minecraft:textures/models/armor/leather_layer_" + (legs ? 2 : 1) + "_overlay.png" : null;
      mesh.color = armor.getColor(stack);
    } else {
      mesh.visible = false;
      mesh.color = -1;
    }
  }

  /**
   * {@code a(pr, eb_1)} (o_0.java:384-401): the helmet-slot item on the head bone. Its "is armor" check compares the
   * armor slot with 4, which never matches, so worn helmets also draw as a flat item, as in Badlion.
   */
  private void headItem(PlayerEntity p, Bobj.Bone head) {
    ItemStack stack = equipment(p, 4);
    if (stack == null || head == null) return;
    Item item = stack.getItem();
    if (item instanceof ArmorItem a && a.slot == 4) return;
    GlStateManager.pushMatrix();
    multiply(head);
    GlStateManager.translatef(0.0f, 0.25f, 0.0f);
    if (!(item instanceof SkullItem)) GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
    else GlStateManager.translatef(0.0f, 0.05f, 0.0f);
    GlStateManager.scalef(0.625f, 0.625f, 0.625f);
    Minecraft.getInstance().getItemInHandRenderer().render(p, stack, ModelTransformations.Type.HEAD);
    GlStateManager.popMatrix();
  }

  /**
   * {@code a(pr, ea_1)} (o_0.java:403-426): an emote's own item ({@code cE}) in its hand's attachments while its scale
   * is above 0, else the held item in each right-hand attachment.
   */
  private void heldItems(PlayerEntity p, Bobj.Armature arm) {
    if (!config.renderHeldItems) return;
    float scale = config.scaleItems;
    ItemStack stack = p.getDisplayItemInHand();
    if (overrideItem != null) {
      if (overrideScale > 0.0f)
        for (ModelConfig.Hand h : (overrideRight ? config.rightHands : config.leftHands).values())
          item(p, overrideItem, arm, h, scale * overrideScale, overrideRight);
      return;
    }
    if (stack != null) for (ModelConfig.Hand h : config.rightHands.values()) item(p, stack, arm, h, scale, true);
  }

  /** {@code a(pr, zx, ea_1, ey_2, bone, scale, right)} (o_0.java:428-451). */
  private void item(PlayerEntity p, ItemStack stack, Bobj.Armature arm, ModelConfig.Hand hand, float scale, boolean right) {
    Bobj.Bone bone = arm.bones.get(hand.bone);
    if (bone == null) return;
    Item item = stack.getItem();
    GlStateManager.pushMatrix();
    multiply(bone);
    if (!right) {
      GlStateManager.translatef(0.0625f * (2.0f - 3.0f * (1.0f - overrideScale)), -0.125f, 0.1875f);
      GlStateManager.rotatef(90.0f, 0.0f, 0.0f, 1.0f);
      GlStateManager.rotatef(-45.0f, 0.0f, 1.0f, 0.0f);
    } else GlStateManager.translatef(0.0f, -0.0625f, 0.0625f);
    GlStateManager.scalef(scale * hand.sx, scale * hand.sy, scale * hand.sz);
    if (item instanceof BlockItem && Block.byItem(item).getRenderType() == 2) {
      GlStateManager.translatef(0.0f, 0.1875f, -0.3125f);
      GlStateManager.rotatef(20.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.rotatef(45.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.scalef(-0.375f, -0.375f, 0.375f);
    }
    Minecraft.getInstance().getItemInHandRenderer().render(p, stack, ModelTransformations.Type.THIRD_PERSON);
    GlStateManager.popMatrix();
  }

  /** {@code d(pr)} (o_0.java:453-508): once per tick at the end of the player's update. */
  public void tick(PlayerEntity p) {
    Minecraft mc = Minecraft.getInstance();
    for (Runnable r : queued) r.run(); // o_0.java:454-457
    queued.clear();
    if (player != null && counter <= 0) {
      player.update();
      double dx = p.x - lastX, dy = p.y - lastY, dz = p.z - lastZ;
      boolean moved = dx * dx + dy * dy + dz * dz > 0.0025000000000000005;
      boolean swingStart = p.armSwinging && p.attackAnimationProgress == 0.0f && !p.isSleeping();
      boolean cancel = p.isSneaking() || swingStart;
      boolean local = p.equals(mc.player);
      long now = System.currentTimeMillis();
      if (moved) {
        if (!(cancel |= !player.supportsRunning) && !local && !BadlionConfig.seeOthersRunningEmotes) hiddenRunning = true;
      } else if (!cancel && hiddenRunning) {
        if (stillSince == -1L) stillSince = now;
        else if (stillSince + 1000L < now) {
          hiddenRunning = false;
          stillSince = -1L;
        }
      }
      if (local) {
        if (keepAlive + 5000L <= now) {
          int id = cosmeticId;
          Emotes.send(id, false, 2);
          keepAlive = now;
        }
      } else if (keepAlive + 11000L < System.currentTimeMillis()) stop(0);
      if (player != null && player.finished() || local && cancel) {
        if (cancel) stop(0);
        else stop(5);
      }
    }
    if (counter >= 0) {
      if (restorePerspective && player == null && counter == 0) {
        restorePerspective = false;
        mc.options.perspective = 0;
        mc.worldRenderer.onViewChanged();
      }
      --counter;
    }
    lastX = p.x;
    lastY = p.y;
    lastZ = p.z;
  }

  /** {@code v(n)} (o_0.java:522-554): stops; the local player sends the stop and chains {@code nextId}. */
  public void stop(int delay) {
    if (emote != null) {
      emote.effect().stop(context);
      ClientPlayerEntity self = Minecraft.getInstance().player;
      if (self != null && Emotes.controller(self) == this) {
        int id = cosmeticId;
        Emotes.send(id, false, 1);
        String next = emote.nextId;
        if (next != null) {
          start(self, models.byId(next), null);
          counter = 0;
          hiddenRunning = false;
          stillSince = -1L;
          keepAlive = -1L;
          return;
        }
      }
    }
    emote = null;
    cosmeticId = -1;
    player = null;
    counter = delay;
    hiddenRunning = false;
    stillSince = -1L;
    keepAlive = -1L;
  }

  /** {@code a(pr, Emote, Float)} (o_0.java:556-604). */
  public void start(PlayerEntity p, EmoteDef e, Float tickOffset) {
    if (!BadlionConfig.emotes || e == null) return;
    Bobj.Action action = model.data.actions.get(e.actionName());
    if (action == null) return;
    ActionPlayer ap = new ActionPlayer(action);
    ap.repeats = e.repetitions();
    if (tickOffset != null) ap.time = tickOffset;
    Minecraft mc = Minecraft.getInstance();
    boolean local = p.equals(mc.player);
    if (local) {
      if (BadlionConfig.allowRunningInEmotes) ap.supportsRunning = true;
    } else ap.supportsRunning = e.supportsRunning;
    if (ap.repeats > 1) ap.looping = true;
    if (!active()) counter = 5;
    context.entity = p;
    if (emote != null) emote.effect().stop(context);
    player = ap;
    emote = e;
    cosmeticId = models.cosmeticId(e.id);
    e.effect().start(context);
    keepAlive = System.currentTimeMillis();
    // df_1.d: the dropdown's Second Person is index 2, Third Person index 1 (FIRST_PERSON is coerced to third).
    int perspective = BadlionConfig.emotePerspective == 0 ? 2 : 1;
    if (local && mc.options.perspective != perspective) {
      mc.options.perspective = perspective;
      mc.worldRenderer.onViewChanged();
      restorePerspective = true;
    }
  }

  /**
   * {@code o_0.a(pr, eb, x, y, z, partial)} (o_0.java:102-117): a point in a bone's space, in the world: through the
   * bone's pose, turned by the body yaw ({@code aI}, not interpolated), scaled by the model's scale, plus the entity's
   * interpolated position; into {@code dest} ({@code o_0.cA}) using {@code rot} ({@code o_0.cB}).
   */
  public static Vec4 position(Mat4 pose, float x, float y, float z, float bodyYaw, double lastX, double lastY, double lastZ,
                              double posX, double posY, double posZ, float partial, float scale, Vec4 dest, Mat4 rot) {
    dest.set(x, y, z, 1.0f);
    pose.transform(dest);
    rot.identity();
    rot.rotateY((180.0f - bodyYaw + 180.0f) / 180.0f * (float) Math.PI);
    rot.transform(dest);
    dest.mul(scale);
    float f7 = (float) (lastX + (posX - lastX) * (double) partial);
    float f8 = (float) (lastY + (posY - lastY) * (double) partial);
    float f9 = (float) (lastZ + (posZ - lastZ) * (double) partial);
    dest.x += f7;
    dest.y += f8;
    dest.z += f9;
    return dest;
  }

  /** {@code r_0}: {@link EmoteContext} for this controller's player. */
  final class Context implements EmoteContext {
    PlayerEntity entity;
    private final Vec4 point = new Vec4();
    private final Mat4 rot = new Mat4();

    @Override public Vec4 position(Bobj.Bone bone, float x, float y, float z, float partial) {
      PlayerEntity e = entity;
      return EmoteController.position(bone.pose, x, y, z, e.bodyYaw, e.lastX, e.lastY, e.lastZ, e.x, e.y, e.z, partial, config.scale, point, rot);
    }

    @Override public ModelConfig.Mesh mesh(String name) {
      return config.meshes.get(name);
    }

    @Override public void loadProp(String prop) {
      models.loadProp(prop);
    }

    @Override public void multiply(Bobj.Bone bone) {
      EmoteController.multiply(bone);
    }

    @Override public double[] entity() {
      net.minecraft.util.math.Vec3d look = entity.getRotationVector(1.0f);
      return new double[] {entity.x, entity.y, entity.z, look.x, look.y, look.z};
    }

    @Override public void heldItem(ItemStack stack) {
      overrideItem = stack;
    }

    @Override public void heldScale(float scale) {
      overrideScale = scale;
    }

    @Override public void rightHand(boolean right) {
      overrideRight = right;
    }

    @Override public void particle(EmoteParticle type, double x, double y, double z, double vx, double vy, double vz) {
      EmoteParticles.spawn(entity.world, type, x, y, z, vx, vy, vz);
    }

    /** {@code r_0.a(vh, ...)} (r_0.java:94-108): a block's crack particle for block items, else the item's. */
    @Override public void itemParticle(ItemStack stack, double x, double y, double z, double vx, double vy, double vz) {
      if (stack == null) return;
      Item item = stack.getItem();
      if (item instanceof BlockItem b)
        entity.world.addParticle(net.minecraft.entity.particle.ParticleType.BLOCK_CRACK, x, y, z, vx, vy, vz, Block.getId(b.getBlock()), stack.getMetadata());
      else entity.world.addParticle(net.minecraft.entity.particle.ParticleType.ITEM_CRACK, x, y, z, vx, vy, vz, Item.getId(item), stack.getMetadata());
    }

    /** {@code r_0.b(vh)}: a block item's default state, drawn as an item block at full brightness. */
    @Override public void block(ItemStack stack) {
      if (stack != null && stack.getItem() instanceof BlockItem b) {
        Minecraft mc = Minecraft.getInstance();
        blcosmetics.render.CosmeticTextures.bind(net.minecraft.client.render.texture.TextureAtlas.BLOCKS_LOCATION);
        mc.getBlockRenderDispatcher().renderAsItem(b.getBlock().defaultState(), 1.0f);
      }
    }

    /** {@code r_0.b(x, y, z, vx, vy, vz)} → {@code s}: a snowball in the client world at the next tick. */
    @Override public void snowball(double x, double y, double z, double vx, double vy, double vz) {
      net.minecraft.world.World w = entity.world;
      queued.add(() -> {
        net.minecraft.entity.projectile.SnowballEntity s = new net.minecraft.entity.projectile.SnowballEntity(w, x, y, z);
        s.dispense(vx, vy, vz, 1.0f, 0.0f);
        w.addEntity(s);
      });
    }

    @Override public void firework(double x, double y, double z, double vx, double vy, double vz, net.minecraft.nbt.NbtCompound tag) {
      if (tag == null) return;
      entity.world.addFireworksParticle(x, y, z, vx, vy, vz, tag);
    }

    /** {@code aQH.z}: a pig without AI in the client world. */
    @Override public Object spawnPig(float x, float y, float z) {
      net.minecraft.entity.living.mob.passive.animal.PigEntity pig = new net.minecraft.entity.living.mob.passive.animal.PigEntity(entity.world);
      pig.setPosition(x, y, z);
      pig.setNoAi(true);
      entity.world.addEntity(pig);
      return pig;
    }

    @Override public void removePig(Object pig) {
      entity.world.removeEntity((net.minecraft.entity.Entity) pig);
    }

    @Override public double[] pigPosition(Object pig) {
      net.minecraft.entity.Entity e = (net.minecraft.entity.Entity) pig;
      return new double[] {e.x, e.y, e.z};
    }
  }

  /** {@code cC()}: a remote keepalive. */
  public void keepAlive() {
    keepAlive = System.currentTimeMillis();
  }

  /** For {@link RenderContext}: the attachment Badlion's {@code p_0} gives a biped part, and its named bones. */
  public RenderContext.Attach attach() {
    return new RenderContext.Attach() {
      @Override
      public void apply(RenderContext.Part part) {
        switch (part) {
          case BODY -> {
            multiply(EmoteController.this.bone("low_body"));
            GlStateManager.rotatef(180.0f, 0.0f, 0.0f, 1.0f);
            GlStateManager.translatef(0.0f, -0.375f, 0.0f);
          }
          case HEAD -> {
            multiply(EmoteController.this.bone("head"));
            GlStateManager.rotatef(180.0f, 0.0f, 0.0f, 1.0f);
            GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
          }
          case LEFT_ARM -> {
            multiply(EmoteController.this.bone("low_left_arm.end"));
            GlStateManager.translatef(-0.0625f, -0.5f, 0.0f);
          }
          case RIGHT_ARM -> {
            multiply(EmoteController.this.bone("low_right_arm.end"));
            GlStateManager.translatef(0.0625f, -0.5f, 0.0f);
          }
          case LEFT_LEG -> {
            multiply(EmoteController.this.bone("low_left_leg"));
            GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
            GlStateManager.translatef(0.0f, -0.375f, 0.0f);
          }
          case RIGHT_LEG -> {
            multiply(EmoteController.this.bone("low_leg_right"));
            GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f);
            GlStateManager.translatef(0.0f, -0.375f, 0.0f);
          }
        }
      }

      @Override
      public void bone(String name) {
        multiply(EmoteController.this.bone(name));
      }

      @Override
      public float[] pose(String name) {
        Mat4 m = EmoteController.this.bone(name).pose;
        return new float[] {m.m00, m.m01, m.m02, m.m03, m.m10, m.m11, m.m12, m.m13, m.m20, m.m21, m.m22, m.m23, m.m30, m.m31, m.m32, m.m33};
      }
    };
  }
}
