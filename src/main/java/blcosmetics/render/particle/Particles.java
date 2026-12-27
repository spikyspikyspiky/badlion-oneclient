package blcosmetics.render.particle;

import blcosmetics.Catalog;
import blcosmetics.CosmeticType;
import blcosmetics.render.particle.Vec.Quat;
import blcosmetics.render.particle.Vec.V3;
import blcosmetics.render.particle.Vec.V4;
import java.awt.Color;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;

/**
 * Badlion's concrete cosmetic particles, one nested class each, named after what they draw. Sources are the classes of
 * decoded.jar {@code net/badlion/a/} named on each (research/src has most of them under case-collision names; CFR
 * them one at a time from decoded.jar). Randomness is {@code ThreadLocalRandom}, as in Badlion.
 */
final class Particles {
  private Particles() {}

  private static ThreadLocalRandom rnd() {
    return ThreadLocalRandom.current();
  }

  /** {@code (r * 2 - 1) * s}. */
  private static float spread(float s) {
    return (rnd().nextFloat() * 2.0f - 1.0f) * s;
  }


  /** {@code aCO} channels as Badlion's particles read them: {@code bra/brb/brc} and {@code getAlpha}, each /255. */
  static V4 rgba(int argb) {
    return new V4((argb >> 16 & 255) / 255.0f, (argb >> 8 & 255) / 255.0f, (argb & 255) / 255.0f, (argb >>> 24) / 255.0f);
  }

  /**
   * {@code NN}: a particle attached to a player's cosmetic. Placement per cosmetic type; hidden in your own first
   * person view unless "Cosmetic Particles in First Person" is on.
   */
  abstract static class Attached extends Particle {
    final Emitters.Spawn spawn;
    final ClientPlayerEntity owner;
    final CosmeticType type;

    Attached(Emitters.Spawn spawn) {
      super(false);
      this.spawn = spawn;
      this.owner = spawn.owner();
      this.type = spawn.cosmetic().type;
    }

    /** {@code NN.QK} (never in a menu preview, which has no owner); the frame's settings and player are on {@code camera}. */
    @Override
    boolean hidden(Particle.Camera camera) {
      return owner != null && owner == camera.firstPerson;
    }

    /** {@code NN.a(Vector3fc)}: AURA has no case (those particles place themselves). */
    @Override
    void place(V3 o) {
      switch (type) {
        case BOOTS -> boots(o);
        case SHIELD -> shield(o);
        case HAT -> hat(o);
        case BANDANA -> bandana(o);
        case WINGS -> wings(o);
        default -> {}
      }
    }

    void shield(V3 o) {
      moveTo(o.x, o.y + 0.1f, o.z);
      setVelocity((rnd().nextFloat() - 0.5f) * 0.03f, (rnd().nextFloat() - 0.5f) * 0.03f, (rnd().nextFloat() - 0.5f) * 0.03f);
      size = rnd().nextFloat() * 0.15f + 0.1f;
    }

    void hat(V3 o) {
      float dx = spread(0.3f), dy = spread(0.1f), dz = spread(0.3f);
      moveTo(o.x + dx, o.y + dy, o.z + dz);
      setVelocity(spread(0.01f), spread(0.01f), spread(0.01f));
      size = rnd().nextFloat() * 0.15f + 0.1f;
    }

    void boots(V3 o) {
      float dx = spread(0.15f), dy = (rnd().nextFloat() * 2.0f - 0.5f) * 0.15f, dz = spread(0.15f);
      moveTo(o.x + dx, o.y + dy, o.z + dz);
      setVelocity(spread(0.01f), 0.0f, spread(0.01f));
      size = rnd().nextFloat() * 0.15f + 0.1f;
    }

    /** {@code NN.f}: on the edge of the bandana's square around the head. */
    void bandana(V3 o) {
      float w = 0.6f, d = 0.6f;
      Catalog.Def def = spawn.def();
      if (def != null && !def.hasModel) w = d = 0.5f;
      if (owner != null && owner.getArmor(3) != null) w = d = 0.625f; // a preview's wearer (aFx.cyq, aBf) wears nothing
      float x0 = -w / 2.0f, z0 = -d / 2.0f;
      float dy = spread(0.01f);
      float px, pz;
      if (rnd().nextFloat() < w / (w + d)) {
        px = rnd().nextFloat() * w + x0;
        pz = rnd().nextFloat() < 0.5 ? z0 : d + z0;
      } else {
        pz = rnd().nextFloat() * d + z0;
        px = rnd().nextFloat() < 0.5 ? x0 : w + x0;
      }
      moveTo(o.x + px, o.y + (dy += pz * 0.25f - 0.075f), o.z + pz);
      setVelocity(spread(0.0025f), spread(0.0025f), spread(0.0025f));
      size = rnd().nextFloat() * 0.15f + 0.075f;
    }

    void wings(V3 o) {
      float dx = spread(0.2f), dy = spread(0.5f), dz = spread(0.2f);
      moveTo(o.x + dx, o.y + dy, o.z + dz);
      setVelocity(spread(0.01f), spread(0.01f), spread(0.01f));
      size = rnd().nextFloat() * 0.15f + 0.1f;
    }
  }

  // ---- AURA ----

  /** {@code NT}: Power Up (AURA 1). */
  static final class PowerUp extends Attached {
    private final V4 target;
    /** {@code lastFeet}: where the feet were last frame, once {@code placed}. */
    final V3 lastFeet = new V3();
    private boolean placed;
    /** Scratch for this frame's feet (render thread). */
    private static final V3 FEET = new V3();

    PowerUp(Emitters.Spawn s) {
      super(s);
      V4 c = rgba(s.modColor());
      color.set(c.x, c.y, c.z, 0.6f);
      target = new V4(color);
    }

    @Override
    void place(V3 o) {
      super.place(o);
      size = 0.35f;
      moveTo(o);
    }

    @Override
    void frame(float partial) {
      color.lerp(target, partial);
      sprite("blur");
      PlayerPose pose = spawn.pose();
      if (pose == null) return;
      // the feet's move since the last frame, added to both positions (no objects per frame: stage 17)
      V3 feet = pose.feet(FEET);
      if (!placed) {
        lastFeet.set(feet);
        placed = true;
      } else {
        float dx = feet.x - lastFeet.x, dy = feet.y - lastFeet.y, dz = feet.z - lastFeet.z;
        lastFeet.set(feet);
        position.add(dx, dy, dz);
        prevPosition.add(dx, dy, dz);
      }
    }

    /**
     * Stage 19 ({@link GpuParticles}): its frame's two changes have closed forms the GPU applies between ticks, so its
     * record is kept: the colour's lerp toward {@link #target} by each frame's partial tick (frames after the record
     * scale {@code colour - target} by the product of {@code 1 - partial}) and the feet's move (one offset per wearer).
     */
    @Override
    V4 lerpTarget() {
      return target;
    }

    /** The frames' changes the GPU drew, made on the particle ({@link GpuParticles#catchUp}): colour, then feet. */
    void catchUp(float keep, V3 feet) {
      if (keep != 1.0f) color.set(Math.fma(color.x - target.x, keep, target.x), Math.fma(color.y - target.y, keep, target.y),
          Math.fma(color.z - target.z, keep, target.z), Math.fma(color.w - target.w, keep, target.w));
      if (feet == null || !placed) return;
      float dx = feet.x - lastFeet.x, dy = feet.y - lastFeet.y, dz = feet.z - lastFeet.z;
      lastFeet.set(feet);
      position.add(dx, dy, dz);
      prevPosition.add(dx, dy, dz);
    }

    @Override
    void tick() {
      super.tick();
      // A preview's wearer (aFx.cyq, aBf) stands at the origin.
      V3 at = owner == null ? new V3() : new V3((float) owner.x, (float) owner.y, (float) owner.z);
      V3 toOwner = at.sub(position, new V3());
      velocity.x += toOwner.x * 0.05f;
      velocity.z += toOwner.z * 0.05f;
      target.w = Math.max(color.w - 0.02f, 0.0f);
    }
  }

  /** {@code aFi}: Money Rain (AURA 2). */
  static final class MoneyRain extends Attached {
    /** Its frame changes it (see {@link Particle#frameStatic}). */
    @Override
    boolean frameStatic() {
      return false;
    }

    private final V4 target;

    MoneyRain(Emitters.Spawn s) {
      super(s);
      rollAxis = new V3(0.0f, 1.0f, 0.0f);
      color.set(0.1f, 1.0f, 0.2f, 1.0f);
      target = new V4(color);
    }

    @Override
    void place(V3 o) {
      super.place(o);
      setVelocity(0.0f, -0.1f, 0.0f);
      size = 0.2f;
    }

    @Override
    void frame(float partial) {
      color.lerp(target, partial);
      sprite("money");
      roll += 0.001f;
    }

    @Override
    void tick() {
      super.tick();
      target.w = Math.max(color.w - 0.02f, 0.0f);
    }
  }

  // ---- boots (and the matching bandanas) ----

  /** {@code NV}: fire boots flame (90%); {@link FireSpark} the rest. */
  static class FireFlame extends Attached {
    private final V4 from = new V4(), to = new V4();

    FireFlame(Emitters.Spawn s) {
      super(s);
      V4 c = rgba(s.tint());
      color.set(c.x, c.y, c.z, c.w * 0.8f);
      maxAge = 50;
      light = 0xF000F0;
      prevRoll = roll = rnd().nextFloat() * 2.0f * (float) Math.PI;
      float[] hsb = new float[3];
      Color.RGBtoHSB((int) (color.x * 255.0f), (int) (color.y * 255.0f), (int) (color.z * 255.0f), hsb);
      int n = Color.HSBtoRGB(hsb[0] - 0.13333f, hsb[1], hsb[2]);
      from.set(color.x, color.y, color.z, c.w * 0.8f);
      to.set((n >> 16 & 255) / 255.0f, (n >> 8 & 255) / 255.0f, (n & 255) / 255.0f, 0.0f);
    }

    @Override
    void frame(float partial) {
      sprite("fire_boots");
    }

    @Override
    void tick() {
      super.tick();
      velocity.x *= 0.95f;
      velocity.z *= 0.95f;
      velocity.y += type == CosmeticType.BANDANA ? 5.0E-4f : 0.001f;
      float f = (float) age / (float) maxAge * 1.3f;
      from.lerp(to, Math.min(1.0f, f), color);
    }
  }

  /** {@code NW}: a smaller, shorter flame baked at its spawn point (not attached to the bone). */
  static final class FireSpark extends FireFlame {
    FireSpark(Emitters.Spawn s) {
      super(s);
      maxAge = 30;
    }

    @Override
    void place(V3 o) {
      super.place(o);
      size *= 0.5f;
    }

    @Override
    void setOffset(V3 v) {
      moveTo(new V3(position).add(v));
    }

    @Override
    void setRotation(Quat q) {}
  }

  /** {@code NY}: lightning boots cloud. */
  static final class LightningCloud extends Attached {
    LightningCloud(Emitters.Spawn s) {
      super(s);
      maxAge = 30;
      color.set(0.4f, 0.4f, 0.4f, 0.6f);
      prevRoll = roll = rnd().nextFloat() * (float) Math.PI;
      size = 2.0f;
    }

    @Override
    void frame(float partial) {
      sprite("lightning_boots_cloud");
    }

    @Override
    void tick() {
      super.tick();
      color.w = 0.6f - (float) age / (float) maxAge * 0.6f;
    }
  }

  /** {@code NZ}: lightning boots spark. */
  static class LightningSpark extends Attached {
    LightningSpark(Emitters.Spawn s) {
      super(s);
      light = 0xF000F0;
      maxAge = rnd().nextInt(1, 5);
      V4 c = rgba(s.tint());
      color.set(c);
      prevRoll = roll = rnd().nextFloat() * (float) Math.PI;
    }

    @Override
    void frame(float partial) {
      sprite("lightning_boots");
    }

    @Override
    void tick() {
      super.tick();
      color.w *= 0.75f;
    }

    @Override
    void boots(V3 o) {
      float dx = spread(0.2f), dy = (rnd().nextFloat() * 2.0f - 0.5f) * 0.25f, dz = spread(0.2f);
      moveTo(o.x + dx, o.y + dy, o.z + dz);
      size = rnd().nextFloat() * 0.4f;
    }
  }

  /** {@code NX}: lightning bolt. */
  static final class LightningBolt extends LightningSpark {
    LightningBolt(Emitters.Spawn s) {
      super(s);
      light = 0xF000F0;
      maxAge = rnd().nextInt(1, 6);
    }

    @Override
    void frame(float partial) {
      sprite("lightning_boots_bolt");
    }

    @Override
    void place(V3 o) {
      super.place(o);
      size = rnd().nextFloat() * 0.5f;
    }
  }

  /** {@code NU}: bubble boots bubble; 20% are baked at their spawn point. */
  static final class Bubble extends Attached {
    private final boolean follows;

    Bubble(Emitters.Spawn s) {
      super(s);
      maxAge = 30;
      V4 c = rgba(s.tint());
      color.set(c);
      float[] hsb = new float[3];
      Color.RGBtoHSB((int) (color.x * 255.0f), (int) (color.y * 255.0f), (int) (color.z * 255.0f), hsb);
      int n = Color.HSBtoRGB(clamp(hsb[0] + rnd().nextFloat() * 0.075f), clamp(hsb[1] - rnd().nextFloat() * 0.3f),
          clamp(hsb[2] - rnd().nextFloat() * 0.1f));
      color.set((n >> 16 & 255) / 255.0f, (n >> 8 & 255) / 255.0f, (n & 255) / 255.0f, color.w);
      follows = rnd().nextFloat() < 0.8f;
    }

    private static float clamp(float f) {
      return f < 0.0f ? 0.0f : Math.min(f, 1.0f);
    }

    @Override
    void frame(float partial) {
      sprite(age >= maxAge - 2 ? "bubble_boots_pop" : "bubble_boots");
    }

    @Override
    void tick() {
      super.tick();
      velocity.mul(0.9f);
      if (age >= maxAge - 2) prevRoll = roll = rnd().nextFloat() * (float) Math.PI * 2.0f;
    }

    @Override
    void boots(V3 o) {
      float a = rnd().nextFloat() * (float) Math.PI * 2.0f;
      float dx = (float) Math.cos(a) * 0.2f, dy = (rnd().nextFloat() * 2.0f - 0.5f) * 0.3f, dz = (float) Math.sin(a) * 0.2f;
      moveTo(o.x + dx, o.y + dy, o.z + dz);
      setVelocity(spread(0.01f), 0.0f, spread(0.01f));
      size = rnd().nextFloat() * 0.15f + 0.035f;
    }

    @Override
    void setOffset(V3 v) {
      if (follows) super.setOffset(v);
      else if (type != CosmeticType.BANDANA) {
        float a = rnd().nextFloat() * (float) Math.PI * 2.0f;
        float dx = (float) Math.cos(a) * 0.2f, dy = (rnd().nextFloat() * 2.0f - 0.5f) * 0.3f, dz = (float) Math.sin(a) * 0.2f;
        moveTo(v.x + dx, v.y + dy, v.z + dz);
      } else moveTo(new V3(position).add(v));
    }

    @Override
    void setRotation(Quat q) {
      if (follows) super.setRotation(q);
    }

    @Override
    void bandana(V3 o) {
      super.bandana(o);
      float dx = spread(0.05f), dy = (rnd().nextFloat() * 2.0f - 0.5f) * 0.05f, dz = spread(0.05f);
      moveTo(new V3(position).add(dx, dy, dz));
      size = rnd().nextFloat() * 0.1f + 0.05f;
    }
  }

  // ---- hats, shields, bandanas, wings ----

  /** {@code Oa} with {@code Ob/Oc/Od}: pixel flowers. */
  static final class PixelFlower extends Attached {
    private final String sprite;

    PixelFlower(Emitters.Spawn s, String sprite) {
      super(s);
      this.sprite = sprite;
      color.set(1.0f);
      maxAge = 20;
    }

    @Override
    void frame(float partial) {
      sprite(sprite);
    }

    @Override
    void tick() {
      super.tick();
      velocity.mul(0.995f);
      color.w = Math.max(0.0f, color.w - 1.0f / (float) maxAge);
    }
  }

  /** {@code Oe} (heart_dot), {@code Of} (heart_double_dot), {@code Og} (heart_pixel, full size). */
  static final class Heart extends Attached {
    private final String sprite;

    Heart(Emitters.Spawn s, String sprite, V4 rgba) {
      super(s);
      this.sprite = sprite;
      color.set(rgba);
      maxAge = 20;
    }

    @Override
    void frame(float partial) {
      sprite(sprite);
    }

    @Override
    void place(V3 o) {
      super.place(o);
      if (!sprite.equals("heart_pixel")) size *= 0.5f;
    }

    @Override
    void tick() {
      super.tick();
      velocity.mul(0.995f);
      color.w = Math.max(0.0f, color.w - 1.0f / (float) maxAge);
    }
  }

  /** {@code Oh}: money_particle (Money Dragon Wings). */
  static final class Money extends Attached {
    Money(Emitters.Spawn s) {
      super(s);
      color.set(0.0f, 1.0f, 0.0f, 1.0f);
      maxAge = 20;
    }

    @Override
    void frame(float partial) {
      sprite("money");
    }

    @Override
    void place(V3 o) {
      super.place(o);
      size *= 0.5f;
    }

    @Override
    void tick() {
      super.tick();
      velocity.mul(0.995f);
      color.w = Math.max(0.0f, color.w - 1.0f / (float) maxAge);
    }
  }

  /** {@code Op} (skull_fire, shrinks) and {@code Oq} (skull_smoke, fades). */
  static final class Skull extends Attached {
    private final boolean fire;

    Skull(Emitters.Spawn s, boolean fire) {
      super(s);
      this.fire = fire;
      color.set(1.0f, 1.0f, 1.0f, 1.0f);
      maxAge = 20;
    }

    @Override
    void frame(float partial) {
      sprite(fire ? "skull_fire" : "skull_smoke");
    }

    @Override
    void tick() {
      super.tick();
      velocity.mul(0.995f);
      velocity.add(0.0f, -0.001f, 0.0f);
      velocity.y = Math.max(velocity.y, -0.02f);
      if (fire) size *= 0.95f;
      else color.w *= 0.95f;
    }
  }

  /** {@code Ov}: sun_particle. */
  static final class Sun extends Attached {
    Sun(Emitters.Spawn s) {
      super(s);
      maxAge = type == CosmeticType.WINGS ? 10 : 20;
      color.set(1.0f, 1.0f, 0.3f + rnd().nextFloat() * 0.4f, 1.0f);
      light = 0xF000F0;
      attached = type != CosmeticType.HAT;
    }

    @Override
    void frame(float partial) {
      sprite("sun_square");
    }

    @Override
    void tick() {
      super.tick();
      velocity.x *= 0.95f;
      velocity.z *= 0.95f;
      velocity.y += 5.0E-4f;
      V4 clear = new V4(color);
      clear.w = 0.0f;
      float half = (float) maxAge / 2.0f;
      color.lerp(clear, Math.max(0.0f, ((float) age - half) / ((float) maxAge - half)));
    }

    @Override
    void hat(V3 o) {
      float dx = spread(0.2f), dy = rnd().nextFloat() * 0.1f + 0.1f, dz = spread(0.2f);
      moveTo(o.x + dx, o.y + dy, o.z + dz);
      setVelocity(spread(0.005f), rnd().nextFloat() * 0.01f, spread(0.005f));
      size = rnd().nextFloat() * 0.2f + 0.1f;
    }
  }

  /** {@code Oi}: moon smoke. */
  static final class MoonSmoke extends Attached {
    private static final V4 TINT = new V4(0.3f, 0.3f, 0.45f, 0.6f);
    private final String sprite = rnd().nextBoolean() ? "moon_smoke_1" : "moon_smoke_2";

    MoonSmoke(Emitters.Spawn s) {
      super(s);
      maxAge = type == CosmeticType.WINGS ? 10 : 60;
      color.set(TINT).w = 0.0f;
      roll = (float) Math.toRadians(rnd().nextFloat() * 40.0f - 20.0f);
      attached = type == CosmeticType.HAT && rnd().nextFloat() > 0.8f;
    }

    @Override
    void frame(float partial) {
      sprite(sprite);
    }

    @Override
    void tick() {
      super.tick();
      velocity.x *= 0.95f;
      velocity.z *= 0.95f;
      velocity.y += 5.0E-6f;
      float in = (float) age / ((float) maxAge / 10.0f);
      if (in > 1.0) {
        V4 clear = new V4(TINT);
        clear.w = 0.0f;
        float out = Math.max(0.0f, ((float) age - ((float) maxAge - (float) maxAge / 2.0f)) / ((float) maxAge / 2.0f));
        color.lerp(clear, out);
      } else color.lerp(TINT, in);
    }

    @Override
    void hat(V3 o) {
      float dx = spread(0.2f), dy = rnd().nextFloat() * 0.1f + 0.1f, dz = spread(0.2f);
      moveTo(o.x + dx, o.y + dy, o.z + dz);
      setVelocity(spread(0.005f), rnd().nextFloat() * 0.01f, spread(0.005f));
      size = rnd().nextFloat() * 0.15f + 0.1f;
    }
  }

  /** {@code Oj}: moon star. */
  static final class MoonStar extends Attached {
    private final String sprite = rnd().nextBoolean() ? "moon_star_1" : "moon_star_2";

    MoonStar(Emitters.Spawn s, V4 rgba) {
      super(s);
      maxAge = type == CosmeticType.WINGS ? 10 : 30;
      color.set(rgba);
      light = 0xF000F0;
      attached = type != CosmeticType.HAT;
    }

    @Override
    void frame(float partial) {
      sprite(sprite);
    }

    @Override
    void tick() {
      super.tick();
      velocity.x *= 0.95f;
      velocity.z *= 0.95f;
    }

    @Override
    void place(V3 o) {
      super.place(o);
      size *= 0.4f;
    }

    @Override
    void hat(V3 o) {
      float dx = spread(0.2f), dy = spread(0.1f) + 0.1f, dz = spread(0.2f);
      moveTo(o.x + dx, o.y + dy, o.z + dz);
      setVelocity(spread(0.01f), rnd().nextFloat() * 0.01f, spread(0.01f));
      size = rnd().nextFloat() * 0.15f + 0.1f;
    }
  }

  /** {@code Or} with {@code Ot} (snow) / {@code Ou} (snowflake): not player-attached ({@code extends NH}). */
  static final class Snow extends Particle {
    private final CosmeticType type;
    private final boolean flake;

    Snow(CosmeticType type, boolean flake) {
      super(false);
      this.type = type;
      this.flake = flake;
      if (flake) {
        float f = 0.7f + rnd().nextFloat() * 0.3f;
        color.set(f, 1.0f, 1.0f, 1.0f);
        maxAge = 30;
      } else {
        float f = 0.5f + rnd().nextFloat() * 0.5f;
        color.set(f, Math.min(f * 2.0f, 1.0f), 1.0f, 1.0f);
        maxAge = 40;
        prevRoll = roll = (float) (rnd().nextInt(0, 4) * Math.PI / 2.0);
      }
    }

    @Override
    void place(V3 o) {
      switch (type) {
        case SHIELD -> {
          float dx = spread(0.1f), dy = spread(0.15f), dz = spread(0.1f);
          moveTo(o.x + dx, o.y + dy + 0.1f, o.z + dz);
          setVelocity((rnd().nextFloat() - 0.5f) * 0.01f, 0.0f, (rnd().nextFloat() - 0.5f) * 0.01f);
          size = rnd().nextFloat() * 0.1f + 0.05f;
        }
        case BANDANA -> {
          float dx = spread(0.3f), dy = spread(0.1f), dz = spread(0.3f);
          moveTo(o.x + dx, o.y + dy, o.z + dz);
          setVelocity(spread(0.01f), spread(0.01f), spread(0.01f));
          size = rnd().nextFloat() * 0.15f + 0.1f;
        }
        default -> {}
      }
      if (flake) size *= 0.8f;
    }

    @Override
    void frame(float partial) {
      sprite(flake ? "snowflake" : "snow");
    }

    @Override
    void tick() {
      super.tick();
      velocity.mul(0.995f);
      velocity.add(0.0f, -0.001f, 0.0f);
      velocity.y = Math.max(velocity.y, flake ? -0.01f : -0.005f);
      if (flake ? age > 20 : age > 10) color.w *= flake ? 0.9f : 0.95f;
    }
  }

  /** {@code Oy} with {@code Ox} (water_drop) / {@code Oz} (water_splash). */
  static final class Water extends Particle {
    /** Its frame changes it (see {@link Particle#frameStatic}). */
    @Override
    boolean frameStatic() {
      return false;
    }

    private final float spin;
    private final V4 target;
    private final boolean splash;

    Water(boolean splash) {
      super(false);
      this.splash = splash;
      // Ox/Oz pick the blue in their super(...) call, before Oy's spin and roll.
      float blue = splash ? rnd().nextFloat() * 0.1f + 0.8f : rnd().nextFloat() * 0.3f + 0.7f;
      spin = rnd().nextFloat() * 0.1f;
      roll = rnd().nextFloat() * 2.0f * (float) Math.PI;
      color.set(splash ? 0.3f : 0.4f, splash ? 0.3f : 0.4f, blue, 0.8f);
      target = new V4(color);
      maxAge = splash ? 30 : 50;
    }

    @Override
    void frame(float partial) {
      color.lerp(target, partial);
      sprite(splash ? "water_splash" : "water_drop");
    }

    @Override
    void place(V3 o) {
      if (splash) {
        size = rnd().nextFloat() * 0.1f + 0.1f;
        velocity.set((rnd().nextFloat() - 0.5f) * 0.04f, rnd().nextFloat() * 0.03f + 0.02f, (rnd().nextFloat() - 0.5f) * 0.04f);
      } else {
        size = rnd().nextFloat() * 0.05f + 0.05f;
        velocity.set((rnd().nextFloat() - 0.5f) * 0.04f, rnd().nextFloat() * 0.05f + 0.03f, (rnd().nextFloat() - 0.5f) * 0.04f);
      }
      moveTo(o.x + rnd().nextFloat() * 0.02f, o.y + rnd().nextFloat() * 0.02f + 0.2f, o.z + rnd().nextFloat() * 0.02f);
    }

    @Override
    void tick() {
      if (splash) {
        target.x = Math.min(color.x + 0.04f, 1.0f);
        target.y = Math.min(color.y + 0.04f, 1.0f);
        target.z = Math.min(color.z + 0.04f, 1.0f);
        target.w = Math.max(color.w - 0.03f, 0.0f);
        velocity.mul(0.995f);
        velocity.add(0.0f, -0.003f, 0.0f);
        size = Math.max(0.0f, size - 0.005f);
      } else {
        target.w = Math.max(color.w - 0.02f, 0.0f);
        velocity.mul(0.995f);
        velocity.add(0.0f, -0.004f, 0.0f);
      }
      super.tick();
      roll += spin;
      float tau = (float) Math.PI * 2;
      if (roll >= tau) roll -= tau;
    }
  }

  /** {@code NS}: sun_fire_particle (Sun Shield), the {@code fire} sprite ({@code NP.aCP}). */
  static final class SunFire extends Particle {
    private final float spin = rnd().nextFloat() * 0.3f;

    SunFire() {
      super(false);
      roll = rnd().nextFloat() * 2.0f * (float) Math.PI;
      color.set(1.0f, rnd().nextFloat() * 0.3f + 0.7f, 0.0f, 0.8f);
      maxAge = 30;
    }

    /** {@code aCQ = aCo}: the target is the colour itself, so the per-frame lerp is a no-op. */
    @Override
    void frame(float partial) {
      sprite("fire");
    }

    @Override
    void place(V3 o) {
      moveTo(o);
      size = rnd().nextFloat() * 0.05f + 0.05f;
      setVelocity((rnd().nextFloat() - 0.5f) * 0.03f, (rnd().nextFloat() - 0.5f) * 0.03f, (rnd().nextFloat() - 0.5f) * 0.03f);
    }

    @Override
    void tick() {
      color.y = Math.max(color.y - 0.02f, 0.0f);
      color.w = Math.max(color.w - 0.035f, 0.0f);
      size += 0.006f;
      velocity.mul(0.95f);
      super.tick();
      roll += spin;
      float tau = (float) Math.PI * 2;
      if (roll >= tau) roll -= tau;
    }
  }

  /**
   * {@code NP} (decoded.jar): dragon_fire_particle, the {@code fire} sprite, a random spin, yellow-orange fading out.
   * {@code aCQ = aCo}: the "target" is the colour itself, so the per-frame lerp is a no-op and the tick fades the colour.
   */
  static final class DragonFire extends Particle {
    private final float spin;

    DragonFire() {
      super(false);
      ThreadLocalRandom r = rnd();
      spin = r.nextFloat() * 0.3f;
      roll = r.nextFloat() * 2.0f * (float) Math.PI;
      color.set(1.0f, r.nextFloat() * 0.3f + 0.7f, 0.0f, 0.8f);
    }

    @Override
    void frame(float partial) {
      sprite("fire");
    }

    /** {@code NP.a(v)}: there, drifting up a little ({@code l(...)} = velocity). */
    @Override
    void place(V3 o) {
      moveTo(o);
      ThreadLocalRandom r = rnd();
      setVelocity(r.nextFloat() * 0.02f - 0.01f, r.nextFloat() * 0.02f - 0.01f, r.nextFloat() * 0.02f + 0.05f);
    }

    @Override
    void tick() {
      color.y = Math.max(color.y - 0.04f, 0.0f);
      color.w = Math.max(color.w - 0.03f, 0.0f);
      size += 0.006f;
      velocity.mul(0.95f);
      super.tick();
      roll += spin;
      float tau = (float) Math.PI * 2;
      if (roll >= tau) roll -= tau;
    }
  }

  /**
   * {@code Ow} on {@code NK(1)} (decoded.jar): warden_particle, the 16 {@code sonic_boom_N} sprites one per tick, for 16
   * ticks, 1.5x the default size. The sprite is first set on the first tick ({@code NK.tick}).
   */
  static final class SonicBoom extends Particle {
    private int frame;

    SonicBoom() {
      super(false);
      maxAge = 16;
    }

    @Override
    void place(V3 o) {
      moveTo(o);
      size *= 1.5f;
    }

    @Override
    void tick() {
      if (age > 0 && age % 1 == 0 && ++frame >= 16) frame = 0;
      sprite("sonic_boom_" + frame);
      super.tick();
    }
  }

  // ---- cape particles (cloakParticleData) ----

  /** {@code NL}: a cape's own particle sprites. */
  static final class Cloak extends Particle {
    /** Its frame changes it (see {@link Particle#frameStatic}). */
    @Override
    boolean frameStatic() {
      return false;
    }

    private final String sprite;
    private final CloakData data;
    private final Emitters.Spawn spawn;
    private int leafClock, leafPhase;
    private V3 leafDir;

    Cloak(CloakData data, Emitters.Spawn spawn) {
      super(data.hasGlow);
      this.data = data;
      this.spawn = spawn;
      maxAge = data.maxAge;
      List<String> names = data.particles;
      String name = names.get(0);
      if (names.size() > 1) name = names.get(rnd().nextInt(0, names.size()));
      sprite = name;
      velocity.set(data.moveDown ? 0.0f : rnd().nextFloat() * 0.02f - 0.01f, data.moveDown ? -0.1f : -0.01f,
          data.moveDown ? 0.0f : rnd().nextFloat() * 0.02f - 0.01f);
      if (!data.colors.isEmpty()) {
        CloakData.Rgb c = data.colors.get(rnd().nextInt(0, data.colors.size()));
        color.set(c.red / 255.0f, c.green / 255.0f, c.blue / 255.0f, 1.0f);
      }
      if (data.moveType() == CloakData.Move.LEAF) {
        leafPhase = rnd().nextInt(0, 40);
        // XH.M(0, QV() + 90) with Badlion's sine table; QV() (aCv) is still 0 here, H() sets it after construction.
        double cos = blcosmetics.render.SineTable.cos(Math.toRadians(0.0f)), yaw = Math.toRadians(headYaw + 90.0f);
        leafDir = new V3((float) (-cos * blcosmetics.render.SineTable.sin(yaw)), (float) -blcosmetics.render.SineTable.sin(Math.toRadians(0.0f)), (float) (cos * blcosmetics.render.SineTable.cos(yaw)));
      }
    }

    @Override
    void frame(float partial) {
      size = (grow(age) + partial * (grow(age + 1) - grow(age))) * 0.2f;
      if (data.colorFromSetting && spawn != null) {
        int c = spawn.modColor();
        if (spawn.modColorChroma()) c = spawn.chromaAt(position);
        color.set((c >> 16 & 255) / 255.0f, (c >> 8 & 255) / 255.0f, (c & 255) / 255.0f, (c >>> 24) / 255.0f);
      }
      sprite(sprite);
    }

    /** {@code NL.a}: 0.1 lower in a menu preview. */
    @Override
    void place(V3 o) {
      moveTo(o.x, Emitters.previewing() ? o.y - 0.1f : o.y, o.z);
    }

    @Override
    void tick() {
      switch (data.moveType()) {
        case LEAF -> {
          if (leafClock++ > 40) leafClock = 0;
          float f = (float) (Math.sin((double) (leafClock + leafPhase) / 20.0 * Math.PI) * 0.01);
          leafDir.mul(f, velocity);
          velocity.y = -0.005f;
        }
        case NORMAL -> {
          if (data.moveDown) velocity.mul(0.8f, 0.7f, 0.8f);
          else velocity.mul(0.9f, 0.95f, 0.9f);
        }
      }
      super.tick();
    }

    /** {@code NL.co}. */
    private float grow(int n) {
      n = Math.min(n, maxAge);
      float f = 7.5f;
      if ((float) n <= f) return Math.min(0.8f, (float) n / f);
      return Math.min(0.8f, (float) maxAge - (float) n / f);
    }
  }

  /** {@code NQ}: a cape's vanilla-sheet particles ({@code minecraftParticles}, mc-particles.png). */
  static final class SheetParticle extends Particle {
    private final boolean cycles;
    private final CloakData.Sheet kind;

    SheetParticle(CloakData data) {
      super(false);
      maxAge = data.maxAge;
      velocity.set(0.0f, data.moveDown ? -0.01f : 0.01f, 0.0f);
      List<CloakData.Sheet> kinds = data.minecraftParticles;
      CloakData.Sheet k = kinds.get(0);
      if (kinds.size() > 1) k = kinds.get(rnd().nextInt(0, kinds.size()));
      cell(k.x, k.y);
      kind = k;
      cycles = k.cycles;
      if (k.colored) color.set(tint(k), 1.0f);
    }

    @Override
    void place(V3 o) {
      moveTo(o);
    }

    @Override
    void tick() {
      if (cycles) {
        int hi = kind == CloakData.Sheet.ENCHANT_GLYPHS ? 13 : 6, lo = kind == CloakData.Sheet.ENCHANT_GLYPHS ? 3 : 0;
        cell(rnd().nextInt(lo, hi), kind.y);
      }
      super.tick();
    }

    private void cell(int x, int y) {
      float u = (float) x / 16.0f, v = (float) y / 16.0f;
      uv.set(u, v, u + 0.0625f, v + 0.0625f);
      spriteShown = null;
    }

    /** {@code NQ.Rg}. */
    private static V3 tint(CloakData.Sheet k) {
      float r, g, b;
      switch (k) {
        case SMOKE -> r = g = b = (float) (Math.random() * 0.3f);
        case CLOUD -> r = g = b = 1.0f - (float) (Math.random() * 0.3f);
        case CRIT -> r = g = b = (float) (Math.random() * 0.3f + 0.6f);
        case CRIT_ENCHANT -> {
          b = (float) (Math.random() * 0.3f + 0.6f);
          r = b * 0.3f;
          g = b * 0.8f;
        }
        case NOTE -> {
          r = (float) blcosmetics.render.SineTable.sin(0.0) * 0.65f + 0.35f;
          g = (float) blcosmetics.render.SineTable.sin(2.094395160675049) * 0.65f + 0.35f;
          b = (float) blcosmetics.render.SineTable.sin(4.188790321350098) * 0.65f + 0.35f;
        }
        case ENCHANT_GLYPHS -> {
          b = rnd().nextFloat() * 0.6f + 0.4f;
          r = b * 0.9f;
          g = b * 0.9f;
        }
        default -> r = g = b = 1.0f;
      }
      return new V3(r, g, b);
    }

  }

  // ---- projectile trails (afr_0's suppliers aFg / aEM / aEN): world particles placed around the projectile ----

  /** {@code aFg}: lightning projectile, white ({@code aCO.afV}): below 0.2 a cloud, below 0.7 a spark, else a bolt. */
  static Particle lightningProjectile(Emitters.Spawn s) {
    float f = rnd().nextFloat();
    return (double) f < 0.7 ? (f < 0.2f ? new ProjectileCloud() : new ProjectileSpark(WHITE)) : new ProjectileBolt(WHITE);
  }

  private static final V4 WHITE = new V4(1.0f, 1.0f, 1.0f, 1.0f);

  /** {@code On}: lightning projectile cloud. */
  static final class ProjectileCloud extends Particle {
    ProjectileCloud() {
      super(false);
      maxAge = 30;
      color.set(0.4f, 0.4f, 0.4f, 0.6f);
      prevRoll = roll = rnd().nextFloat() * (float) Math.PI;
      size = 2.0f;
    }

    @Override
    void frame(float partial) {
      sprite("lightning_boots_cloud");
    }

    @Override
    void tick() {
      super.tick();
      color.w = 0.6f - (float) age / (float) maxAge * 0.6f;
    }

    @Override
    void place(V3 o) {
      float f = spread(0.15f), f2 = spread(0.15f), f3 = spread(0.15f);
      moveTo(o.x + f, o.y + f2, o.z + f3);
      setVelocity(spread(0.01f), 0.0f, spread(0.01f));
      size = rnd().nextFloat() * 0.15f + 0.1f;
    }
  }

  /** {@code Oo}: lightning projectile spark. */
  static class ProjectileSpark extends Particle {
    ProjectileSpark(V4 c) {
      super(false);
      light = 0xF000F0;
      maxAge = rnd().nextInt(1, 5);
      color.set(c);
      prevRoll = roll = rnd().nextFloat() * (float) Math.PI;
    }

    @Override
    void frame(float partial) {
      sprite("lightning_boots");
    }

    @Override
    void tick() {
      super.tick();
      color.w *= 0.75f;
    }

    @Override
    void place(V3 o) {
      float f = spread(0.2f), f2 = (rnd().nextFloat() * 2.0f - 0.5f) * 0.2f, f3 = spread(0.2f);
      moveTo(o.x + f, o.y + f2, o.z + f3);
      size = rnd().nextFloat() * 0.4f;
    }
  }

  /** {@code Om}: lightning projectile bolt. */
  static final class ProjectileBolt extends ProjectileSpark {
    ProjectileBolt(V4 c) {
      super(c);
      light = 0xF000F0;
      maxAge = rnd().nextInt(1, 6);
    }

    @Override
    void frame(float partial) {
      super.frame(partial);
      sprite("lightning_boots_bolt");
    }

    @Override
    void place(V3 o) {
      super.place(o);
      size = rnd().nextFloat() * 0.5f;
    }
  }

  /** {@code Ol} (fire projectile, from {@code aEM} with {@code aCY.X(aCV)}): a flame fading to a redder hue. */
  static final class ProjectileFlame extends Particle {
    private final V4 from = new V4(), to = new V4();

    ProjectileFlame(Emitters.Spawn s) {
      super(false);
      V4 c = rgba(s.tint());
      color.set(c.x, c.y, c.z, c.w * 0.8f);
      maxAge = 50;
      light = 0xF000F0;
      prevRoll = roll = rnd().nextFloat() * 2.0f * (float) Math.PI;
      float[] hsb = new float[3];
      Color.RGBtoHSB((int) (color.x * 255.0f), (int) (color.y * 255.0f), (int) (color.z * 255.0f), hsb);
      int n = Color.HSBtoRGB(hsb[0] - 0.13333f, hsb[1], hsb[2]);
      from.set(color.x, color.y, color.z, c.w * 0.8f);
      to.set((n >> 16 & 255) / 255.0f, (n >> 8 & 255) / 255.0f, (n & 255) / 255.0f, 0.0f);
    }

    @Override
    void place(V3 o) {
      float f = spread(0.15f), f2 = spread(0.15f), f3 = spread(0.15f);
      moveTo(o.x + f, o.y + f2, o.z + f3);
      setVelocity(spread(0.01f), 0.0f, spread(0.01f));
      size = rnd().nextFloat() * 0.2f + 0.05f;
    }

    @Override
    void frame(float partial) {
      sprite("fire_boots");
    }

    @Override
    void tick() {
      super.tick();
      velocity.x *= 0.95f;
      velocity.z *= 0.95f;
      velocity.y += 0.001f;
      float f = (float) age / (float) maxAge * 1.3f;
      from.lerp(to, Math.min(1.0f, f), color);
    }
  }

  /** {@code Ok} (bubble projectile, from {@code aEN} with {@code aCY.X(aCV)}): a bubble that pops in its last two ticks. */
  static final class ProjectileBubble extends Particle {
    ProjectileBubble(Emitters.Spawn s) {
      super(false);
      maxAge = 30;
      color.set(rgba(s.tint()));
      float[] hsb = new float[3];
      Color.RGBtoHSB((int) (color.x * 255.0f), (int) (color.y * 255.0f), (int) (color.z * 255.0f), hsb);
      float h = clamp01(hsb[0] + rnd().nextFloat() * 0.075f), sat = clamp01(hsb[1] - rnd().nextFloat() * 0.3f), b = clamp01(hsb[2] - rnd().nextFloat() * 0.1f);
      int n = Color.HSBtoRGB(h, sat, b);
      color.set((n >> 16 & 255) / 255.0f, (n >> 8 & 255) / 255.0f, (n & 255) / 255.0f, color.w);
    }

    @Override
    void frame(float partial) {
      sprite(age >= maxAge - 2 ? "bubble_boots_pop" : "bubble_boots");
    }

    @Override
    void tick() {
      super.tick();
      velocity.mul(0.9f);
      if (age >= maxAge - 2) prevRoll = roll = rnd().nextFloat() * (float) Math.PI * 2.0f;
    }

    @Override
    void place(V3 o) {
      float f = spread(0.2f), f2 = spread(0.2f), f3 = spread(0.2f);
      moveTo(o.x + f, o.y + f2, o.z + f3);
      setVelocity(spread(0.01f), 0.0f, spread(0.01f));
      size = rnd().nextFloat() * 0.15f + 0.035f;
    }
  }

  /** {@code XH.v(f, 0, 1)}. */
  private static float clamp01(float f) {
    return f < 0.0f ? 0.0f : Math.min(f, 1.0f);
  }
}
