package blcosmetics.render;

import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * A companion's or Mini Me's name above it: placed by {@code aDP.a(xm, ...)} / {@code aDC.a(xm, ...)} (aDP.java:240-261,
 * aDC.java:180-205) and drawn by {@code hooks/m.a(owner, false, name, null, true, true, badlionFont, light)}
 * (research/src/net/badlion/clientcommon/hooks/m.java:176-287) with Badlion's Name Tags settings at their defaults
 * ({@code afb_2}: vanilla font, background {@code 0x40000000}, no shadow, square corners): the background, the name
 * see-through at alpha 32 and then depth-tested, and the owner's name tag border ({@link NameTagBorder}).
 */
public final class PetNameTag {
  private PetNameTag() {}

  /** {@code WZ.formattingCodeConversionPattern}: {@code &} codes as section signs. */
  private static final Pattern AMPERSAND = Pattern.compile("(?i)&([0-9a-fk-or])");

  /**
   * {@code afb_2.o(null) || ada.lL()}: no pet name with the GUI hidden (F1: {@code afb_2.o} returns {@code isHideGUI}
   * with Badlion's default Name Tags settings, afb_2.java:269-278) or while the owner sneaks. Audit 6 C2.
   */
  private static boolean hidden(RenderContext c) {
    return c.sneaking || net.minecraft.client.Minecraft.getInstance().options.hideGui;
  }

  /** {@code aDC.a(xm, ada, scale, x, y, z)}: 0.65 above the Mini Me's place, facing the camera. */
  static void miniMe(RenderContext c, String name, float scale, float x, float y, float z) {
    if (hidden(c)) return; // aDC.java:181: afb.o(null), ada.lL()
    GlStateManager.pushMatrix();
    GlStateManager.translatef(x, y - 0.65f, z);
    face(c);
    GlStateManager.rotatef(180.0f, 0.0f, 1.0f, 0.0f); // 1.8: not the 1.14/1.16 second-person case
    float s = 0.015f * scale;
    GlStateManager.scaled(s, s, s);
    draw(c.uuid, name);
    GlStateManager.popMatrix();
  }

  /** {@code aDP.a(xm, ada, adg, scale, x, y, z)}: over the companion's joint 1 (or 0), facing the camera. */
  static void companion(RenderContext c, String name, float scale, float x, float y, float z, float[] joint) {
    if (hidden(c)) return; // aDP.java:240-242
    GlStateManager.pushMatrix();
    GlStateManager.translatef(x + joint[0] * 0.1f, y - 0.5f - joint[2] * 0.1f, z + joint[1] * 0.1f);
    GlStateManager.rotatef(-c.bodyYaw, 0.0f, 1.0f, 0.0f);
    EntityRenderDispatcher d = Minecraft.getInstance().getEntityRenderDispatcher();
    GlStateManager.rotatef(d.cameraYaw - 180.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(-d.cameraPitch, 1.0f, 0.0f, 0.0f);
    float s = 0.015f * scale;
    GlStateManager.scaled(s, s, s);
    draw(c.uuid, name);
    GlStateManager.popMatrix();
  }

  private static void face(RenderContext c) {
    EntityRenderDispatcher d = Minecraft.getInstance().getEntityRenderDispatcher();
    GlStateManager.rotatef(-c.bodyYaw, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(d.cameraYaw, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(d.cameraPitch, 1.0f, 0.0f, 0.0f);
  }

  /** The state around {@code m.a} (aDP/aDC), then {@code m.a}'s vanilla-font branch. */
  private static void draw(UUID owner, String rawName) {
    GlStateManager.disableLighting();
    GlStateManager.depthMask(false);
    GlStateManager.enableBlend();
    GlStateManager.enableTexture();
    GlStateManager.disableDepthTest();
    String name = AMPERSAND.matcher(rawName).replaceAll("§$1");
    TextRenderer font = Minecraft.getInstance().textRenderer;
    float f2 = 10.0f;
    float f4 = (float) font.getWidth(name);
    float f5 = f4 + 2.0f, f6 = f4 / 2.0f, f7 = f5 / 2.0f;
    float f8 = (f5 - (float) (int) f5) / 2.0f;
    GlStateManager.pushMatrix();
    GlStateManager.translatef(f8 - f7 - 1.0f, -1.0f, 0.0f);
    GlStateManager.disableLighting();
    GlStateManager.depthMask(false);
    GlStateManager.disableDepthTest();
    GlStateManager.enableBlend();
    GlStateManager.blendFuncSeparate(770, 771, 1, 0);
    GlStateManager.alphaFunc(516, 0.0f);
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GuiElement.fill(0, 0, (int) f5, 9, 0x40000000); // aPN.a(.., aCO): Gui.drawRect in the background colour
    GlStateManager.pushMatrix();
    GlStateManager.translatef(f7 - f6 - f8, 0.0f, 0.0f);
    GlStateManager.scalef(1.0f / f2, 1.0f / f2, 1.0f);
    GlStateManager.translatef(f2 / 2.0f, f2 / 2.0f, 0.0f);
    GlStateManager.scalef(f2, f2, 1.0f);
    font.draw(name, 0, 0, 0x20FFFFFF, false); // apc (-1) with alpha 32
    GlStateManager.enableDepthTest();
    GlStateManager.depthMask(true);
    font.draw(name, 0, 0, -1, false);
    GlStateManager.popMatrix();
    if (NameTagBorder.has(owner)) {
      GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
      GlStateManager.translatef(0.0f, 0.0f, 0.02f);
      GlStateManager.disableDepthTest();
      GlStateManager.enableBlend();
      NameTagBorder.lineWidth(0.125f);
      NameTagBorder.draw(owner, 0, (int) f5, 0, 9);
      NameTagBorder.resetLineWidth();
      GlStateManager.enableDepthTest();
      NameTagBorder.draw(owner, 0, (int) f5, 0, 9);
      GlStateManager.enableTexture();
    }
    GlStateManager.alphaFunc(516, 0.1f);
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GlStateManager.enableLighting();
    GlStateManager.popMatrix();
    GlStateManager.enableLighting();
    GlStateManager.depthMask(true);
    GlStateManager.enableBlend();
    GlStateManager.enableDepthTest();
  }
}
