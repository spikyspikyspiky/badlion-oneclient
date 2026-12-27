package blcosmetics.render;

import blcosmetics.Equipped;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * Bow cosmetics worn on the back (global data {@code location: BACK}): Badlion's {@code aep_0}
 * (research/src/net/badlion/a/aep_0.java:20-44), the body transform and scale 0.4, then the bow's item renderer
 * ({@link ItemCosmetics.Item}, {@code aes_0.a(UQ, vh, aV.NONE, false, aCV)}) with the local player and a diamond sword
 * stack. Like Badlion, nothing here sets lighting, blend or colour, and the renderer's clock isn't restarted: an
 * animated bow's frame ({@code aet_0}) counts from the last time that bow was drawn as an item (held, in the inventory
 * or in a card), or from the catalog load.
 */
public final class BackBowRenderer {
  /** {@code aeq_0.cxE}: the diamond sword stack aep_0 hands the item renderer (the pull uses its use duration). */
  private static final ItemStack SWORD = new ItemStack(Items.DIAMOND_SWORD);
  private final ItemCosmetics items;

  BackBowRenderer(ItemCosmetics items) {
    this.items = items;
  }

  /** {@code aep_0.a(ada, wb, aCV)}. */
  public void render(RenderContext c, Equipped e) {
    ItemCosmetics.Item r = items.renderer(e);
    if (r == null) return;
    GlStateManager.pushMatrix();
    c.attach(RenderContext.Part.BODY);
    // aep_0.s(sneaking, chest)
    GlStateManager.translated(0.0, 0.16, 0.16);
    if (c.chest) GlStateManager.translatef(0.0f, 0.0f, 0.02f);
    GlStateManager.rotatef(90.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotatef(45.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.rotatef(c.sneaking ? -3.0f : 0.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.scaled(0.4, 0.4, 0.4);
    net.minecraft.client.entity.living.player.LocalClientPlayerEntity me = Minecraft.getInstance().player;
    r.render(me == null ? 0 : me.getItemUseTimer(), SWORD, ItemCosmetics.Transform.NONE, false);
    GlStateManager.popMatrix();
  }
}
