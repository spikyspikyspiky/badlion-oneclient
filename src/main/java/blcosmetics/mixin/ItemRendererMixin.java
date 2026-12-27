package blcosmetics.mixin;

import blcosmetics.BadlionCosmetics;
import blcosmetics.render.ItemCosmetics;
import net.minecraft.client.render.entity.ItemRenderer;
import net.minecraft.client.render.model.block.BakedModel;
import net.minecraft.client.resource.model.ModelTransformations;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Badlion's item cosmetic hooks in {@code RenderItem} (bjh): the holder ({@code G.renderItemModelForEntity}, G.java:48-50),
 * the transform ({@code co_1.from}, bjh.java:224; GUI, bjh.java:274) and the draw ({@code hooks/m.ItemRendererRenderItem}
 * at the head of {@code renderItem}, bjh.java:86).
 */
@Mixin(ItemRenderer.class)
abstract class ItemRendererMixin {
  @Inject(method = "renderItemInHand(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V", at = @At("HEAD"))
  private void blcosmetics$holder(ItemStack stack, LivingEntity entity, ModelTransformations.Type type, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (entity instanceof PlayerEntity) ItemCosmetics.holder = entity.getUuid();
  }

  /** {@code co_1.from}: third and first person are the right hand; any other transform is none (null). */
  @Inject(method = "renderItemInHand(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/block/BakedModel;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V", at = @At("HEAD"))
  private void blcosmetics$transform(ItemStack stack, BakedModel model, ModelTransformations.Type type, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    ItemCosmetics.transform = switch (type) {
      case THIRD_PERSON -> ItemCosmetics.Transform.THIRD_PERSON_RIGHT_HAND;
      case FIRST_PERSON -> ItemCosmetics.Transform.FIRST_PERSON_RIGHT_HAND;
      default -> null;
    };
  }

  @Inject(method = "renderGuiItemModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/ItemRenderer;renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/block/BakedModel;)V"))
  private void blcosmetics$gui(ItemStack stack, int x, int y, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    ItemCosmetics.transform = ItemCosmetics.Transform.GUI;
  }

  @Inject(method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/block/BakedModel;)V", at = @At("HEAD"), cancellable = true)
  private void blcosmetics$render(ItemStack stack, BakedModel model, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    ItemCosmetics items = BadlionCosmetics.items();
    if (items != null && items.render(stack)) ci.cancel();
  }
}
