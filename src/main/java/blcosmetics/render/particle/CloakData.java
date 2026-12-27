package blcosmetics.render.particle;

import java.util.List;

/**
 * A cape's {@code cloakParticleData} in cosmetics.json: Badlion's {@code aOi} (decoded.jar {@code net/badlion/a/aOi}),
 * with {@code aOj} colours, {@code aOk} move types and {@code aOl} vanilla-sheet particles. Gson-filled.
 */
final class CloakData {
  List<String> particles = List.of();
  boolean hasGlow;
  boolean moveDown;
  int maxAge;
  float spawnRate;
  Move moveType;
  boolean colorFromSetting;
  List<Rgb> colors = List.of();
  List<Sheet> minecraftParticles;

  /** {@code aOi.bIT()}: NORMAL when absent. */
  Move moveType() {
    return moveType == null ? Move.NORMAL : moveType;
  }

  /** {@code aOi.bIU()}: vanilla-sheet particles ({@code NQ}) instead of the cape's own sprites ({@code NL}). */
  boolean usesSheet() {
    return minecraftParticles != null && !minecraftParticles.isEmpty();
  }

  static final class Rgb {
    int red, green, blue;
  }

  enum Move { NORMAL, LEAF }

  /** {@code aOl}: cell in {@code mc-particles.png} (16 x 16 grid), whether it is tinted, and whether it cycles. */
  enum Sheet {
    WATER_DROP(0, 1, true), WATER_BUBBLE(0, 2, true), SPELL_MOB(4, 8, false), END_ROD(0, 11, false),
    EXPLODE(0, 0, false), SMOKE(0, 0, false), SNOW_PUFF(3, 11, true), FLAME(0, 3, true), CLOUD(0, 0, false),
    NOTE(0, 4, false), HEART(0, 5, true), VILLAGER_ANGRY(1, 5, true), VILLAGER_HAPPY(2, 5, true), CRIT(1, 4, false),
    CRIT_ENCHANT(2, 4, false), ENCHANT_GLYPHS(0, 14, false), POPCORN(0, 0, false), SALT(0, 0, false), CLOAK(0, 0, true);

    final int x, y;
    final boolean colored, cycles;

    Sheet(int x, int y, boolean colored) {
      this.x = x;
      this.y = y;
      this.colored = colored;
      // aOl.shouldCycle (a method in Badlion; the set can't reference the constants from their own constructor)
      String n = name();
      this.cycles = n.equals("SPELL_MOB") || n.equals("SMOKE") || n.equals("CLOUD") || n.equals("END_ROD")
          || n.equals("SNOW_PUFF") || n.equals("WATER_DROP") || n.equals("ENCHANT_GLYPHS");
    }
  }
}
