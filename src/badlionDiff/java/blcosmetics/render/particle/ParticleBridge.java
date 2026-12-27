package blcosmetics.render.particle;

/** badlionDiff: package access to the mod's particle atlas. */
public final class ParticleBridge {
  private ParticleBridge() {}

  /** Packs each sprite into the atlas now, in this order (as {@code NJ.dk} does on Badlion's side); the atlas's texture id. */
  public static int preload(blcosmetics.asset.AssetSource assets, Iterable<String> sprites) {
    ParticleAtlas.init(assets);
    for (String name : sprites)
      if (ParticleAtlas.uv(name, new Vec.V4()) != ParticleAtlas.State.READY) throw new IllegalStateException("particle sprite " + name);
    ParticleAtlas.bindAtlas();
    return org.lwjgl.opengl.GL11.glGetInteger(0x8069); // GL_TEXTURE_BINDING_2D
  }

  /** Loads the vanilla-layout particle sheet ({@code NJ.aCC}); its texture id, or 0 when it can't be read. */
  public static int sheet() {
    return ParticleAtlas.bindSheet() ? org.lwjgl.opengl.GL11.glGetInteger(0x8069) : 0;
  }

  /**
   * The dirty-state fuzz (DiffGlState): {@code n} snow and snow flake particles (the shield's: atlas sprites, the same
   * every frame) placed around (0, 65, 0), so the world-particle pass has something to draw on either path.
   */
  public static void spawn(int n) {
    ParticleManager.clear();
    java.util.Random r = new java.util.Random(7);
    for (int i = 0; i < n; i++) {
      Particle p = new Particles.Snow(blcosmetics.CosmeticType.SHIELD, i % 2 == 0);
      p.place(new Vec.V3((float) r.nextGaussian(), 65 + (float) r.nextGaussian(), (float) r.nextGaussian()));
      ParticleManager.add(p);
    }
  }

  /** The world particle pass ({@code Emitters.renderWorld}'s draw). */
  public static void render(float partial) {
    ParticleManager.render(partial);
  }

  public static void clear() {
    ParticleManager.clear();
  }
}
