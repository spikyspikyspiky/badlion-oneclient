package blcosmetics.mixin;

import blcosmetics.render.HdSkins;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Badlion's {@code AbstractClientPlayer.getLocationSkin} asks {@code R.a(uuid, ...)} first, which answers the HD skin (R.java:215).
 * Here the HD skin replaces the returned one: the same texture, and a value hook allocates nothing per call (a cancellable
 * HEAD inject made a callback object for every skin read, several per player per frame; stage 16). Vanilla's getter now
 * runs for HD wearers too; it only reads the player's tab entry and its skin.
 */
@Mixin(ClientPlayerEntity.class)
abstract class HdSkinMixin {
  @ModifyReturnValue(method = "getSkinTextureLocation", at = @At("RETURN"))
  private Identifier blcosmetics$hdSkin(Identifier skin) {
    if (!blcosmetics.ModSwitch.on) return skin;
    Identifier hd = HdSkins.skin(((ClientPlayerEntity) (Object) this).getUuid());
    return hd != null ? hd : skin;
  }
}
