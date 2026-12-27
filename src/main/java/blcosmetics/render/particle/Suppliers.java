package blcosmetics.render.particle;

import blcosmetics.render.particle.Particles.Bubble;
import blcosmetics.render.particle.Particles.Cloak;
import blcosmetics.render.particle.Particles.FireFlame;
import blcosmetics.render.particle.Particles.FireSpark;
import blcosmetics.render.particle.Particles.Heart;
import blcosmetics.render.particle.Particles.LightningBolt;
import blcosmetics.render.particle.Particles.LightningCloud;
import blcosmetics.render.particle.Particles.LightningSpark;
import blcosmetics.render.particle.Particles.Money;
import blcosmetics.render.particle.Particles.MoneyRain;
import blcosmetics.render.particle.Particles.ProjectileBubble;
import blcosmetics.render.particle.Particles.ProjectileFlame;
import blcosmetics.render.particle.Particles.MoonSmoke;
import blcosmetics.render.particle.Particles.MoonStar;
import blcosmetics.render.particle.Particles.PixelFlower;
import blcosmetics.render.particle.Particles.PowerUp;
import blcosmetics.render.particle.Particles.SheetParticle;
import blcosmetics.render.particle.Particles.Skull;
import blcosmetics.render.particle.Particles.Snow;
import blcosmetics.render.particle.Particles.Sun;
import blcosmetics.render.particle.Particles.SunFire;
import blcosmetics.render.particle.Particles.Water;
import blcosmetics.render.particle.Vec.V4;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * Badlion's supplier registry {@code aEK} (decoded.jar {@code net/badlion/a/aEK} with its factories {@code aEL..aEZ},
 * {@code aFa..aFg}): {@code particleSupplier} name to particle factory, plus {@code TYPE_id} for capes with
 * cloakParticleData.
 */
final class Suppliers {
  private Suppliers() {}

  private static float r() {
    return ThreadLocalRandom.current().nextFloat();
  }

  private static final Map<String, Function<Emitters.Spawn, Particle>> NAMED = Map.ofEntries(
      Map.entry("money_particle", Money::new), // aEL -> Oh
      Map.entry("sun_particle", Sun::new), // aFa -> Ov
      Map.entry("moon_particle", s -> r() < 0.9 ? new MoonSmoke(s) : new MoonStar(s, new V4(1, 1, 1, 1))), // aFb
      Map.entry("fire_boots_particle", s -> r() < 0.9 ? new FireFlame(s) : new FireSpark(s)), // aFd: NV / NW
      Map.entry("lightning_boots_particle", s -> { // aFe: NY / NZ / NX
        float f = r();
        return f < 0.7 ? (f < 0.4f ? new LightningCloud(s) : new LightningSpark(s)) : new LightningBolt(s);
      }),
      Map.entry("bubble_boots_particle", Bubble::new), // aFf -> NU
      Map.entry("flower_particle", s -> { // aEO: Ob / Od / Oc
        float f = r();
        return f > 0.3f ? (f > 0.6f ? new PixelFlower(s, "flower_pixel_3") : new PixelFlower(s, "flower_pixel_2"))
            : new PixelFlower(s, "flower_pixel_1");
      }),
      Map.entry("heart_particle", s -> hearts(s, new V4(0.007843138f, 0.9843137f, 0.98039216f, 1.0f),
          new V4(0.003921569f, 0.32941177f, 0.9843137f, 1.0f), new V4(0.9843137f, 0.023529412f, 0.45882353f, 1.0f))), // aEP
      Map.entry("heart_particle_alt", s -> hearts(s, new V4(0.10980392f, 0.69803923f, 1.0f, 1.0f),
          new V4(1.0f, 0.84313726f, 0.011764706f, 1.0f), new V4(1.0f, 0.13725491f, 0.5529412f, 1.0f))), // aEQ
      Map.entry("skull_particle", s -> new Skull(s, r() > 0.5f)), // aER: Op / Oq
      Map.entry("snow_particle", s -> new Snow(s.cosmetic().type, r() > 0.5f)), // aES: Ou / Ot
      Map.entry("water_particle", s -> new Water(!(r() > 0.6f))), // aET: Ox / Oz
      Map.entry("sun_fire_particle", s -> new SunFire()), // aEU -> NS
      Map.entry("power_up", PowerUp::new), // aEY -> NT
      Map.entry("money", MoneyRain::new), // aEZ -> aFi
      Map.entry("lightning_projectile_particle", Particles::lightningProjectile), // aFg: On / Oo / Om
      Map.entry("fire_projectile_particle", ProjectileFlame::new), // aEM -> Ol
      Map.entry("bubble_projectile_particle", ProjectileBubble::new), // aEN -> Ok
      Map.entry("dragon_fire_particle", s -> new Particles.DragonFire()), // aFc -> NP (pet 19)
      Map.entry("warden_particle", s -> new Particles.SonicBoom())); // aEW -> Ow (pet 70)

  /** {@code aEP} / {@code aEQ}: > 0.6 double dot, > 0.3 dot, else pixel heart. */
  private static Particle hearts(Emitters.Spawn s, V4 doubleDot, V4 dot, V4 pixel) {
    float f = r();
    return f > 0.3f ? (f > 0.6f ? new Heart(s, "heart_double_dot", doubleDot) : new Heart(s, "heart_dot", dot))
        : new Heart(s, "heart_pixel", pixel);
  }

  /** The factory for a supplier key, or null; {@code cloak} is the cosmetic's cloakParticleData ({@code aEV}/{@code aEX}). */
  static Function<Emitters.Spawn, Particle> get(String key, CloakData cloak) {
    Function<Emitters.Spawn, Particle> named = NAMED.get(key);
    if (named != null) return named;
    if (cloak == null) return null;
    return cloak.usesSheet() ? s -> new SheetParticle(cloak) : s -> new Cloak(cloak, s);
  }
}
