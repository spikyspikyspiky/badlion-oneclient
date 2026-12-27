package blcosmetics.mixin;

import blcosmetics.render.md5.Md5Gpu;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stage 19: the world's entity pass brackets {@link Md5Gpu}'s recording; the MD5 draws made in it are drawn together when
 * it returns. Stage 21: it also brackets {@link blcosmetics.render.Modelview}, the modelview followed on the CPU. Not on frames where entity outlines render (they re-draw entities into their own framebuffer inside this
 * pass). Optional: if another mod replaces the pass, nothing is recorded and every MD5 draw takes the CPU path.
 */
@Mixin(WorldRenderer.class)
abstract class WorldRendererMixin {
  @Shadow
  protected abstract boolean shouldRenderEntityOutlines();

  @Inject(method = "renderEntities", at = @At("HEAD"), require = 0)
  private void blcosmetics$md5Open(Entity camera, Culler culler, float partial, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.render.GlGuard.pass(); // stage 20: the entity pass reads the inherited GL state once (GlGuard)
    blcosmetics.render.Modelview.begin(); // stage 21: the modelview read once, then followed on the CPU
    Md5Gpu.open(!shouldRenderEntityOutlines());
  }

  @Inject(method = "renderEntities", at = @At("RETURN"), require = 0)
  private void blcosmetics$md5Flush(Entity camera, Culler culler, float partial, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    blcosmetics.render.Modelview.end();
    Md5Gpu.flush();
  }
}
