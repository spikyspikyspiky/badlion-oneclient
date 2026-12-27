package blcosmetics.emote;

import net.minecraft.entity.particle.ParticleType;

/**
 * Badlion's particle kinds for emotes ({@code aol_0}) and the vanilla particle each spawns ({@code bec.getParticle},
 * bec.java:407-427); {@code END_ROD}, {@code POPCORN} and {@code SALT} are Badlion's own particles ({@code u}, {@code v},
 * {@code x}; {@link EmoteParticles}).
 */
public enum EmoteParticle {
  WATER_DROP(ParticleType.WATER_DROP), WATER_BUBBLE(ParticleType.WATER_BUBBLE), SPELL_MOB(ParticleType.SPELL_MOB),
  EXPLODE(ParticleType.EXPLOSION_NORMAL), SMOKE(ParticleType.SMOKE_NORMAL), SNOW_PUFF(ParticleType.SNOWBALL),
  FLAME(ParticleType.FLAME), CLOUD(ParticleType.CLOUD), NOTE(ParticleType.NOTE), HEART(ParticleType.HEART),
  VILLAGER_ANGRY(ParticleType.VILLAGER_ANGRY), VILLAGER_HAPPY(ParticleType.VILLAGER_HAPPY), CRIT(ParticleType.CRIT),
  CRIT_ENCHANT(ParticleType.CRIT_MAGIC), ENCHANT_GLYPHS(ParticleType.ENCHANTMENT_TABLE), END_ROD(null), POPCORN(null), SALT(null);

  /** The vanilla particle, or null for Badlion's own. */
  public final ParticleType vanilla;

  EmoteParticle(ParticleType vanilla) {
    this.vanilla = vanilla;
  }
}
