package blcosmetics.render;

import blcosmetics.Catalog;
import blcosmetics.CosmeticType;

/**
 * Which animation frame a cosmetic texture shows ({@code aCY.a(aNN, aNI, int)}, research/src/net/badlion/a/aCY.java:1278-1410)
 * and the cosmetic tick counters it uses ({@code aCY.brZ}, aCY.java:703-727). Frames come from cosmetics.json, not the
 * AVIF's own timing: {@code millis / frameDelay % frames}, or for {@code customFrameDelay} cosmetics a hard-coded table
 * per id on wall-clock time or on the counters {@code csM} (skips every 3rd tick) and {@code csL} (skips every 5th).
 * Badlion's replay overrides (a recording's frame clock, and 1000 ms while a replay plays back paused, aCY.java:1284-1294)
 * aren't ported: there is no Badlion replay in OneClient, so like Badlion's normal play the frames keep running behind
 * the pause menu (audit N11; it used to pin 1000 ms whenever the game paused).
 */
public final class FrameClock {
  private FrameClock() {}

  /** The wall clock (ms), {@code System.currentTimeMillis} as in Badlion; the badlionDiff harness shares its own. */
  public static java.util.function.LongSupplier clock = System::currentTimeMillis;

  /** {@code adj}, {@code csM}, {@code csL}. */
  private static int ticks, csM, csL;
  /** {@code hooks/f.Xk}: every client tick, paused or not ({@code f.KO()} from {@code db.tick}); the chroma clock. */
  private static int clientTicks;

  /** One client tick, paused or not ({@code hooks/f.KO}, research/src/net/badlion/clientcommon/hooks/f.java:55-56). */
  public static void clientTick() {
    ++clientTicks;
  }

  /** {@code hooks/f.KQ()}: the client tick count the per-vertex chroma sweeps on. */
  public static int clientTicks() {
    return clientTicks;
  }

  /** One client tick (Badlion calls brZ from its tick unless the game is paused, {@code aCY.brY}). */
  public static void tick() {
    ++ticks;
    if (ticks % 3 != 0) ++csM;
    if (ticks % 5 != 0) ++csL;
  }

  /** The cosmetic tick counter ({@code aCY.adj}), used as the MD5 cape clock. */
  public static int ticks() {
    return ticks;
  }

  /** The frame for this cosmetic now, or -1 when its table has no entry (Badlion then binds frame 0). */
  public static int frame(Catalog.Def def, CosmeticType type, int id) {
    return frame(def, type, id, clock.getAsLong());
  }

  static int frame(Catalog.Def def, CosmeticType type, int id, long l2) {
    Catalog.Animation a = def.animationData;
    if (a == null) return -1;
    if (!a.customFrameDelay) return (int) (l2 / a.frameDelay % a.frames);
    int n4 = -1;
    switch (type) {
      case CAPE -> {
        if (id == 4 || id == 3 || id == 11) {
          int n6 = 11;
          n4 = csM % (n6 * 2);
          return n4 < n6 ? n4 : n6 * 2 - 1 - n4;
        }
        if (id == 7 || id == 12) return csM % 12;
        if (id == 13) return csM % 21;
        if (id == 15 || id == 96 || id == 97) {
          n4 = csL % 29 - 10;
          if (n4 < 0) return 0;
          return n4 <= 8 ? n4 : 8;
        }
        if (id == 16 || id == 95 || id == 98) {
          n4 = csM % 30 - 10;
          if (n4 < 0) return 0;
          if (n4 > 12 && n4 < 17) return 12;
          return n4 < 17 ? n4 : 13;
        }
        if (id == 17) return csM % 20 / 2;
        if (id == 30) {
          n4 = (int) (l2 / 150L % 10);
          return n4 <= 6 ? n4 : 6;
        }
        if (id != 118 && id != 119) return n4;
        n4 = (int) (l2 / 150L % 12);
        if (n4 < 5) return 0;
        if (n4 == 5 || n4 == 11) return 1;
        if (n4 == 6 || n4 == 10) return 2;
        if (n4 == 7) return 3;
        return n4 != 9 ? 4 : 3;
      }
      case SHIELD -> {
        if (id == 1) {
          n4 = (int) (l2 / 100L % 16);
          return n4 < 8 ? n4 : 15 - n4;
        }
        if (id == 2) {
          n4 = (int) (l2 / 200L % 6);
          return n4 < 3 ? n4 : 5 - n4;
        }
        if (id == 6) {
          n4 = (int) (l2 / 100L % 10);
          return n4 < 5 ? n4 : 9 - n4;
        }
        if (id != 31 && id != 32) return n4;
        n4 = (int) (l2 / 166L) % 7;
        return n4 < 4 ? n4 : 3 - (n4 - 3);
      }
      case NOSE -> {
        if (id != 6) return n4;
        n4 = (int) (l2 / 100L % 10);
        return n4 < 5 ? n4 : 9 - n4;
      }
      case EYES -> {
        if (id != 7 && id != 8) return n4;
        return (int) (l2 / 150L % 3);
      }
      case PET -> {
        if (id != 16) return n4;
        int row = (int) (l2 / a.frameDelay % 4L);
        return row * 8 + (int) (l2 / 100L % 8L);
      }
      default -> {
        return n4;
      }
    }
  }
}
