package blcosmetics.mixin;

import blcosmetics.BadlionCosmetics;
import blcosmetics.render.CapeRenderer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
  @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final
  private java.util.List<net.minecraft.client.resource.pack.ResourcePack> requiredResourcePacks;

  /**
   * The spray sound's pack joins the required packs before every resource reload reads them ({@link blcosmetics.spray.SpraySound}).
   * Not behind the master switch ({@link blcosmetics.ModSwitch}): it runs only on a resource reload, never per frame or
   * tick, and a reload while switched off would otherwise leave the spray sound missing once switched on again.
   */
  @Inject(method = "reloadResources", at = @At("HEAD"))
  private void blcosmetics$sprayPack(CallbackInfo ci) {
    blcosmetics.spray.SpraySound.addPack(requiredResourcePacks);
  }

  @Inject(method = "tick", at = @At("TAIL"))
  private void blcosmetics$tick(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    BadlionCosmetics.tick();
  }

  /** {@code Minecraft.loadWorld(world, msg)} calls {@code hooks.f.cU(world == null)} every time (ave.java:2165-2180). */
  @Inject(method = "setWorld(Lnet/minecraft/client/world/ClientWorld;Ljava/lang/String;)V", at = @At("HEAD"))
  private void blcosmetics$loadWorld(net.minecraft.client.world.ClientWorld world, String message, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    BadlionCosmetics.loadWorld(world == null);
  }

  /**
   * {@code ave.a(axu)} starts with {@code yq_1.bc(false)} (ave.java:924): every screen change clears the text-field flag
   * that holds the per-item binds back ({@link blcosmetics.ui.ItemBinds#textFocused}); a field focused by the new
   * screen's init sets it again.
   */
  @Inject(method = "openScreen", at = @At("HEAD"))
  private void blcosmetics$screenChange(net.minecraft.client.gui.screen.Screen screen, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.ui.Widgets.Search.blur();
    blcosmetics.ui.ItemBinds.textFocused = false;
  }

  /** A use-item click with an item in the selected hotbar slot stops your emote (ave.java:1972-1978). */
  @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;doUse()V", ordinal = 0))
  private void blcosmetics$useItem(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.emote.Emotes.onUseItem();
  }

  /** Badlion's frame loop ({@code ave.av}) starts by counting the dynamic cape's 60 Hz clock ({@code aDZ.ay}). */
  @Inject(method = "runGame", at = @At("HEAD"))
  private void blcosmetics$frame(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    long nanos = System.nanoTime();
    CapeRenderer.frameTick(nanos);
    blcosmetics.ColorClock.frameTick(nanos); // Wrapper.frameTick: db.eW().tick()
    blcosmetics.Icons.nextFrame(); // L7: invalidate the per-label nametag icon cache each frame
    BadlionCosmetics.TRACKER.dispatch(); // aBF.bpU from Wrapper.frameTick: queued emote messages
    // Wrapper.frameTick -> db_2.fy() -> jl.bAb() (db_2.java:718): this frame's texture uploads, 4 with a Badlion menu open
    blcosmetics.render.CosmeticTextures.frameStart(net.minecraft.client.Minecraft.getInstance().screen instanceof blcosmetics.ui.Gui3Screen);
  }
}
