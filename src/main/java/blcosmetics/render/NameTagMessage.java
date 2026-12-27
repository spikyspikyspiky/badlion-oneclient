package blcosmetics.render;

import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.lwjgl.opengl.GL11;

/**
 * The name tag message ({@code INSIDER_NAMETAG_MESSAGE}): a line of text above a player's name tag, Badlion's
 * {@code ap_2.d} (ap_2.java:181-200) → {@code aEJ.a} (aEJ.java:16-90), with Badlion's Name Tags settings at their
 * defaults (vanilla font, background {@code 0x40000000}, no shadow, own message hidden: "Show Name Tag in F5" off). Its
 * height ({@code aEJ.a(y, version, player)}) clears a below-name score line, the hat with id 45 and a stacked rider.
 */
public final class NameTagMessage {
  private NameTagMessage() {}

  private static final Pattern AMPERSAND = Pattern.compile("(?i)&([0-9a-fk-or])");

  /** {@code ap_2.d(player, partial)}: from the player's render, after the emote check. */
  public static void render(PlayerEntity p, float partial) {
    Minecraft mc = Minecraft.getInstance();
    if (mc.player == null) return;
    List<Equipped> list = BadlionCosmetics.cosmetics(p.getUuid());
    Entity camera = mc.getCamera();
    if (camera == null) camera = mc.player;
    if (p.isInvisible() || p.squaredDistanceTo(camera) > 4096.0) return;
    if (list == null) return;
    for (int ix = 0, nx = list.size(); ix < nx; ix++) {
      Equipped e = list.get(ix);
      if (e.type != CosmeticType.INSIDER_NAMETAG_MESSAGE) continue;
      if (e.data != null && e.data.has("disabled") && e.data.get("disabled").getAsBoolean()) continue; // aCV.Tx()
      draw(p, partial, e, mc);
      break;
    }
  }

  /**
   * {@code aCY.t(uQ)} (aCY.java:893-898), which {@code aEJ} checks first: not with the GUI hidden ({@code afb_2.o},
   * true in F1 with Badlion's default Name Tags settings), the player's renderer would draw its name
   * ({@code bln.canRenderName(p, false)} → vanilla's {@code canRenderName}: team visibility, invisible to you, ridden)
   * and the player shows its name tag ({@code aO()}). Audit 6 C1.
   */
  static boolean nameShows(PlayerEntity p, Minecraft mc) {
    if (mc.options.hideGui) return false;
    net.minecraft.client.render.entity.EntityRenderer<PlayerEntity> r = mc.getEntityRenderDispatcher().getRenderer(p);
    if (!(r instanceof blcosmetics.mixin.EntityRendererInvoker invoker) || !invoker.blcosmetics$shouldRenderNameTag(p)) return false;
    return p.shouldShowNameTag();
  }

  /** {@code aEJ.a(UQ, partial, aCV, light)}. */
  private static void draw(PlayerEntity p, float partial, Equipped e, Minecraft mc) {
    if (!nameShows(p, mc)) return;
    // aCY.t: the name tag shows for this player (vanilla's canRenderName, its not-sneaking test) and Badlion shows messages
    if (p.isSneaking()) return;
    if (p.getUuid().equals(mc.player.getUuid())) return; // "Show Name Tag in F5" is off by default
    if (e.data == null || !e.data.has("message") || !e.data.get("message").isJsonPrimitive()) return;
    String message = AMPERSAND.matcher(e.data.get("message").getAsString()).replaceAll("§$1");
    if (message.isEmpty()) return;
    EntityRenderDispatcher d = mc.getEntityRenderDispatcher();
    double x = p.lastX + (p.x - p.lastX) * (double) partial - d.cameraX;
    double y = p.lastY + (p.y - p.lastY) * (double) partial - d.cameraY;
    double z = p.lastZ + (p.z - p.lastZ) * (double) partial - d.cameraZ;
    double y5 = height(y, p, mc);
    TextRenderer font = mc.textRenderer;
    int n4 = font.getWidth(message), n5 = n4 / 2;
    GlStateManager.pushMatrix();
    float f2 = 0.02666667f;
    GlStateManager.translated(x, y5, z);
    GL11.glNormal3f(0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(-d.cameraYaw, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(d.cameraPitch, 1.0f, 0.0f, 0.0f);
    GlStateManager.scalef(-f2, -f2, f2);
    GlStateManager.enableBlend();
    GlStateManager.blendFuncSeparate(770, 771, 1, 0);
    GlStateManager.disableLighting();
    GlStateManager.depthMask(false);
    GlStateManager.disableDepthTest();
    GlStateManager.disableTexture();
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    int n6 = n5 + 1;
    GuiElement.fill(-n6 - 1, -1, n6 + 1, 8, 0x40000000); // iY.a(.., aCO): Gui.drawRect
    GlStateManager.enableBlend();
    NameTagBorder.lineWidth(0.125f);
    NameTagBorder.draw(p.getUuid(), -n5 - 1, n5 + 1, -1, 8);
    NameTagBorder.resetLineWidth();
    GlStateManager.enableTexture();
    GlStateManager.enableDepthTest();
    GlStateManager.depthMask(true);
    NameTagBorder.draw(p.getUuid(), -n5 - 1, n5 + 1, -1, 8);
    GlStateManager.enableTexture();
    font.draw(message, -n5, 0, -1, false);
    GlStateManager.disableBlend();
    GlStateManager.enableLighting();
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GlStateManager.popMatrix();
  }

  /**
   * {@code aEJ.a(y, version, player)}: 0.3, plus 0.27 under 10 blocks with a below-name score line, plus 0.2 for hat 45,
   * plus 0.27 with a player standing on this one's head ({@code aEJ.a(UJ, d)}), plus the player's height and 0.5.
   */
  private static double height(double y, PlayerEntity p, Minecraft mc) {
    double d3 = 0.3;
    net.minecraft.scoreboard.ScoreboardObjective below = p.getScoreboard().getDisplayObjective(2);
    if (below != null && p.squaredDistanceTo(mc.getCamera() != null ? mc.getCamera() : mc.player) < 100.0) d3 += 0.27;
    List<Equipped> list = BadlionCosmetics.cosmetics(p.getUuid());
    if (list != null) for (Equipped e : list) if (e.type == CosmeticType.HAT && e.id == 45) {
      d3 += 0.2;
      break;
    }
    d3 = stacked(p, d3, mc);
    d3 += y + (double) p.height + 0.5;
    return d3;
  }

  /** {@code aEJ.a(UJ, d)}: the entity two ids on (seven for the local player), a player 1.5-2.5 above. */
  private static double stacked(PlayerEntity p, double d2, Minecraft mc) {
    int n2 = p == mc.player ? 7 : 2;
    Entity other = p.world.getEntity(p.getNetworkId() + n2);
    if (other instanceof PlayerEntity && other.isAlive()) {
      double dx = other.x - p.x, dy = other.y - p.y, dz = other.z - p.z;
      if (dy > 1.5 && dy < 2.5 && dx * dx + dz * dz < 0.01) d2 += 0.27;
    }
    return d2;
  }
}
