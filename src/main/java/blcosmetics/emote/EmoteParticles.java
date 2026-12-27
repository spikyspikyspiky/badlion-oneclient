package blcosmetics.emote;

import blcosmetics.render.ImmediateParts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Identifier;
import net.minecraft.world.World;

/**
 * Badlion's own emote particles, spawned through {@code r_0.a(aol, ...)} (r_0.java:78-92) into vanilla's particle
 * manager: {@code u} (end rod, a sheet sprite), {@code v} (popcorn) and {@code x} (salt), the last two little model
 * boxes drawn in the lit-particle pass. Decompiled from decoded.jar ({@code net/badlion/a/u}, {@code v}, {@code x};
 * case-collided in research/src).
 */
final class EmoteParticles {
  private EmoteParticles() {}

  /** {@code r_0.a(aol, x, y, z, vx, vy, vz)}: Badlion's own particles, else the vanilla one ({@code bec.getParticle}). */
  static void spawn(World world, EmoteParticle type, double x, double y, double z, double vx, double vy, double vz) {
    Minecraft mc = Minecraft.getInstance();
    switch (type) {
      case POPCORN -> mc.particleManager.add(new Popcorn(world, x, y, z, vy));
      case SALT -> mc.particleManager.add(new Salt(world, x, y, z, vx, vy, vz));
      case END_ROD -> mc.particleManager.add(new EndRod(world, x, y, z, vx, vy, vz));
      default -> {
        if (type.vanilla != null) world.addParticle(type.vanilla, x, y, z, vx, vy, vz);
      }
    }
  }

  /** {@code u}: a sprite of mc-particles.png (row 11), counting down 8 frames over a 60-71 tick life. */
  static final class EndRod extends Particle {
    static final Identifier SHEET = new Identifier("blc/textures/slideout/emotes/mc-particles.png");
    private final int frames = 8;

    EndRod(World world, double x, double y, double z, double vx, double vy, double vz) {
      super(world, x, y, z, vx, vy, vz);
      velocityX = vx;
      velocityY = vy;
      velocityZ = vz;
      size *= 0.75f;
      lifetime = 60 + random.nextInt(12);
      spriteRow = 0;
      spriteColumn = 11;
    }

    @Override
    public void render(BufferBuilder b, Entity camera, float partial, float a, float c, float d, float e, float f) {
      blcosmetics.render.CosmeticTextures.bind(SHEET);
      if (b != null) super.render(b, camera, partial, a, c, d, e, f);
    }

    @Override
    public void tick() {
      super.tick();
      spriteRow = frames - 1 - age * frames / lifetime;
    }

    @Override
    public int getAtlasType() {
      return 2;
    }
  }

  /** The 64x64 model the popcorn and salt boxes are cut from ({@code w}, {@code y}). */
  private static final class BoxModel extends Model {
    BoxModel() {
      textureWidth = 64;
      textureHeight = 64;
    }
  }

  static final Identifier BOXES = new Identifier("blc/textures/slideout/emotes/particles.png"); // x.cZ
  private static ModelPart popcorn0, popcorn1, popcorn2, salt;

  private static ModelPart box(int u, int v) {
    ModelPart p = new ModelPart(new BoxModel(), u, v);
    p.addBox(-0.5f, -0.5f, 0.5f, 1, 1, 1);
    return p;
  }

  /**
   * The lit-particle draw shared by {@code v} and {@code x}: the box at the particle, shrinking over its last 5 ticks,
   * lit by the camera entity's light (Badlion passes the view entity, {@code pk2.b(f2)}), item lighting on.
   */
  private static void drawBox(Particle p, ModelPart box, Entity camera, float partial, float scale) {
    float x = (float) (p.prevX + (p.x - p.prevX) * (double) partial - Particle.cameraX);
    float y = (float) (p.prevY + (p.y - p.prevY) * (double) partial - Particle.cameraY);
    float z = (float) (p.prevZ + (p.z - p.prevZ) * (double) partial - Particle.cameraZ);
    int left = ((ParticleAccess) p).lifetime() - ((ParticleAccess) p).age();
    float s = scale * (left < 5 ? (float) left / 5.0f : 1.0f);
    blcosmetics.render.CosmeticTextures.bind(BOXES);
    int light = camera.getLightLevel(partial);
    if (camera.isOnFire()) light = 0xF000F0;
    GlStateManager.activeTexture(GLX.GL_TEXTURE1);
    GLX.multiTexCoord2f(GLX.GL_TEXTURE1, light % 65536, (float) (light / 65536));
    GlStateManager.activeTexture(GLX.GL_TEXTURE0);
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GlStateManager.pushMatrix();
    GlStateManager.translatef(x, y, z);
    GlStateManager.scalef(s, s, s);
    Lighting.turnOn();
    ImmediateParts.render(box, 0.0625f);
    Lighting.turnOff();
    GlStateManager.popMatrix();
  }

  /** Read access to a particle's age and lifetime for {@link #drawBox} (both particles implement it). */
  private interface ParticleAccess {
    int age();

    int lifetime();
  }

  /** {@code v}: a popcorn kernel, white or yellow, hopping up from the bucket. */
  static final class Popcorn extends Particle implements ParticleAccess {
    private final int color;

    Popcorn(World world, double x, double y, double z, double vy) {
      super(world, x, y, z);
      gravity = 0.5f;
      lifetime = 20 + random.nextInt(10);
      velocityX = random.nextFloat() * 0.05f;
      velocityZ = random.nextFloat() * 0.05f;
      velocityY = vy == 0.0 ? vy : random.nextDouble() * (double) 0.1f + vy;
      if (popcorn0 == null) {
        popcorn0 = box(0, 2);
        popcorn1 = box(0, 4);
        popcorn2 = box(0, 6);
      }
      color = random.nextInt(2);
    }

    @Override
    public void render(BufferBuilder b, Entity camera, float partial, float a, float c, float d, float e, float f) {
      drawBox(this, color == 1 ? popcorn1 : color == 2 ? popcorn2 : popcorn0, camera, partial, 0.75f);
    }

    @Override
    public int getAtlasType() {
      return 3;
    }

    @Override public int age() { return age; }

    @Override public int lifetime() { return lifetime; }
  }

  /** {@code x}: a salt grain (its velocity arguments land as x, z, y: Badlion's order). */
  static final class Salt extends Particle implements ParticleAccess {
    Salt(World world, double x, double y, double z, double d4, double d5, double d6) {
      super(world, x, y, z);
      gravity = 0.5f;
      lifetime = 20 + random.nextInt(10);
      velocityX = d4;
      velocityZ = d5;
      velocityY = d6;
      if (salt == null) salt = box(0, 0);
    }

    @Override
    public void render(BufferBuilder b, Entity camera, float partial, float a, float c, float d, float e, float f) {
      drawBox(this, salt, camera, partial, 0.5f);
    }

    @Override
    public int getAtlasType() {
      return 3;
    }

    @Override public int age() { return age; }

    @Override public int lifetime() { return lifetime; }
  }
}
