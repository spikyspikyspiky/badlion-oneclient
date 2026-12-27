package blcosmetics.emote;

import blcosmetics.ui.CosmeticMenuScreen;
import blcosmetics.ui.CosmeticWheelScreen;
import blcosmetics.ui.MenuKind;
import net.minecraft.client.Minecraft;

/**
 * Entry points for Badlion's menus: the emote and spray wheels (B / Y toggle them, {@code yq_1.java:402-422} and
 * {@code ef}, only with no other screen open), the Emotes and Spray menus (H / U, {@code ee}) and the cosmetics menu.
 */
public final class EmoteMenus {
  private EmoteMenus() {}

  /**
   * The cosmetics menu, landing on the Store or Your Cosmetics by Badlion's remote flag
   * {@code cosmetics_landing_page_store} ({@code yc_2.java:220-223}). The flag comes from Badlion's feature-flag stream,
   * which the mod doesn't open; it was on for the test account (live, stage 3), so the Store is the landing tab.
   */
  public static void openCosmetics() {
    Minecraft mc = Minecraft.getInstance();
    mc.openScreen(new blcosmetics.ui.CosmeticsScreen(true));
  }

  public static void openMenu(MenuKind kind) {
    Minecraft mc = Minecraft.getInstance();
    if (mc.player != null) mc.openScreen(new CosmeticMenuScreen(kind));
  }

  /** H / U: only in a world with no screen open ({@code ee}: {@code UT() == null}). */
  public static void openMenuFromKey(MenuKind kind) {
    Minecraft mc = Minecraft.getInstance();
    if (mc.screen == null && mc.player != null) openMenu(kind);
  }

  /** Emote 1-6 / Spray 1-6 binds: that kind's wheel runs that slot of its current page while open (kr_2.java:80-93). */
  public static void slotKey(MenuKind kind, int n) {
    if (Minecraft.getInstance().screen instanceof CosmeticWheelScreen wheel && wheel.kind() == kind) wheel.slotKey(n);
  }

  /** B / Y: opens that wheel with no screen open, closes it when it is the open screen. */
  public static void toggleWheel(MenuKind kind) {
    Minecraft mc = Minecraft.getInstance();
    if (mc.screen instanceof CosmeticWheelScreen wheel && wheel.kind() == kind) mc.openScreen(null);
    else if (mc.screen == null && mc.player != null) mc.openScreen(new CosmeticWheelScreen(kind));
  }
}
