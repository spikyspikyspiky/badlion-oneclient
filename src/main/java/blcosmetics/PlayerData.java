package blcosmetics;

import blcosmetics.emote.EmoteController;
import blcosmetics.render.RenderContext;
import net.minecraft.entity.living.player.PlayerEntity;

/**
 * Per-player state that lives on the entity itself, as Badlion keeps it ({@code bet.cosmeticRenderData},
 * research/src/net/badlion/a/ap_2.java:76-79, and {@code EntityPlayer.controller}, wn.java:67), so it goes away with the
 * entity. Nothing global holds players (audit A3-H1).
 */
public final class PlayerData {
  /** The renderer's per-wearer data ({@code ada_0}), with the MD5 states and the particle pose hanging off it. */
  public RenderContext render;
  /** The particle side of {@code ada_0} ({@code aDa}): limb positions particles follow. */
  public blcosmetics.render.particle.PlayerPose pose;
  /** The emote controller ({@code o_0}), created when the emote registry is ready. */
  public EmoteController emote;

  /** Implemented on {@link PlayerEntity} by {@code PlayerEntityMixin}. */
  public interface Holder {
    PlayerData blcosmetics$data();
  }

  public static PlayerData of(PlayerEntity p) {
    return ((Holder) p).blcosmetics$data();
  }
}
