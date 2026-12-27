package blcosmetics.render.particle;

import blcosmetics.mixin.BufferBuilderAccessor;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import org.lwjgl.opengl.GL11;

/**
 * Badlion's cosmetic particle manager {@code aFj} ({@code db.jt}; decoded.jar {@code net/badlion/a/aFj}): ticks every
 * particle at 20 Hz and draws them once per frame after the world. The glow pass ({@code NI}, a blur framebuffer for
 * {@code hasGlow} particles) runs only with Badlion's Particles mod and its "glow cloak particles" on, both off by
 * default, and isn't ported; without it Badlion draws exactly these two batches.
 */
final class ParticleManager {
  private static final List<Particle> PARTICLES = new ArrayList<>(); // atlas sprites
  private static final List<Particle> SHEET = new ArrayList<>(); // NQ: mc-particles.png

  private ParticleManager() {}

  /**
   * Bumped whenever the particles change other than by a frame: a tick, a spawn, a clear (stage 19: the GPU path rebuilds
   * its records then, {@link GpuParticles}). Render thread.
   */
  static int version;

  /** {@code aFj.b(NH)} (the shadow-pass guards are Badlion shader features with no counterpart). */
  static void add(Particle p) {
    version++;
    if (p instanceof Particles.Attached a && a.owner != null && a.spawn.pose() != null) a.spawn.pose().refs++;
    if (p instanceof Particles.SheetParticle) SHEET.add(p);
    else PARTICLES.add(p);
  }

  /** A particle leaves the manager (dead, or cleared): its pose loses a reader ({@link PlayerPose#refs}). */
  static void removed(Particle p) {
    if (p instanceof Particles.Attached a && a.owner != null && a.spawn.pose() != null) a.spawn.pose().refs--;
  }

  static void clear() {
    version++;
    for (Particle p : PARTICLES) removed(p);
    for (Particle p : SHEET) removed(p);
    PARTICLES.clear();
    SHEET.clear();
  }

  /** {@code aFj.tick}. */
  static void tick() {
    GpuParticles.catchUp(); // the frames the GPU drew happen to the particles before they tick
    version++;
    for (int i = 0; i < PARTICLES.size(); ++i) PARTICLES.get(i).tick();
    for (int i = 0; i < SHEET.size(); ++i) SHEET.get(i).tick();
  }

  /**
   * {@code aFj.bwc}: depth on, blend on (the blend function is whatever the world left), alpha test GREATER 0, no depth
   * writes, no culling, lightmap on; the atlas batch, then the sheet batch; lightmap back as it was, depth writes on,
   * alpha GREATER 0.1. Blend and cull are left as set, like Badlion.
   */
  static void render(float partial) {
    if (PARTICLES.isEmpty() && SHEET.isEmpty()) return;
    blcosmetics.render.GlGuard.enter(); // stage 20: the particle pass starts from the state the guard makes (and puts back)
    try {
      draw(partial);
    } finally {
      blcosmetics.render.GlGuard.exit();
    }
  }

  private static void draw(float partial) {
    GlStateManager.enableDepthTest();
    GlStateManager.enableBlend();
    GlStateManager.enableAlphaTest();
    GlStateManager.alphaFunc(516, 0.0f);
    GlStateManager.depthMask(false);
    GlStateManager.disableCull();
    GameRenderer renderer = Minecraft.getInstance().gameRenderer;
    boolean lightmap = lightmapOn();
    renderer.enableLightMap();
    if (!PARTICLES.isEmpty()) {
      ParticleAtlas.bindAtlas();
      draw(PARTICLES, partial);
    }
    if (!SHEET.isEmpty()) {
      GlStateManager.enableTexture();
      if (ParticleAtlas.bindSheet()) draw(SHEET, partial);
      else SHEET.clear();
    }
    if (!lightmap) renderer.disableLightMap();
    GlStateManager.depthMask(true);
    GlStateManager.alphaFunc(516, 0.1f);
  }

  private static final Particle.Camera CAMERA = new Particle.Camera();
  private static final QuadWriter QUADS = new QuadWriter(128);

  /**
   * Particle quads ({@link Particle#quad}) sent to a buffer {@code size} at a time with {@code vertices(int[])}, which
   * takes a whole array; the last, partial batch goes in an array of exactly its size (made once per size).
   */
  static final class QuadWriter {
    private final int[] batch;
    private final int[][] tails;
    private int quads;

    QuadWriter(int size) {
      batch = new int[size * Particle.QUAD_INTS];
      tails = new int[size][];
    }

    void add(Particle p, BufferBuilder b, double ox, double oy, double oz) {
      p.quad(batch, quads * Particle.QUAD_INTS, ox, oy, oz);
      if (++quads == tails.length) {
        b.vertices(batch);
        quads = 0;
      }
    }

    void flush(BufferBuilder b) {
      if (quads == 0) return;
      int[] tail = tails[quads];
      if (tail == null) tails[quads] = tail = new int[quads * Particle.QUAD_INTS];
      System.arraycopy(batch, 0, tail, 0, tail.length);
      b.vertices(tail);
      quads = 0;
    }
  }

  /**
   * {@code aFj.a(list, f, true)}: one POSITION_TEX_COLOR_LIGHTMAP quad batch; dead particles drop out here (the rest keep
   * their order). The camera turn is computed once for the batch, and the quads go in 128 at a time ({@link QuadWriter})
   * through {@code vertices(int[])}, as the bytes the per-element calls would write, in the same order; the per-element
   * calls remain for a buffer this can't write that way (big-endian, or without the offset accessor).
   */
  private static void draw(List<Particle> list, float partial) {
    Tesselator t = Tesselator.getInstance();
    BufferBuilder b = t.getBuffer();
    Particle.Camera camera = CAMERA.update();
    boolean bulk = b instanceof BufferBuilderAccessor && b.getBuffer().order() == ByteOrder.LITTLE_ENDIAN;
    double ox = 0, oy = 0, oz = 0;
    if (bulk) {
      BufferBuilderAccessor o = (BufferBuilderAccessor) b;
      ox = o.blcosmetics$offsetX();
      oy = o.blcosmetics$offsetY();
      oz = o.blcosmetics$offsetZ();
      // stage 19: the same pass with the quads built by a vertex shader (GpuParticles), the buffer's translation kept
      if (GpuParticles.usable()) {
        GpuParticles.draw(list == SHEET ? GpuParticles.SHEET : GpuParticles.ATLAS, list, partial, camera, ox, oy, oz);
        return;
      }
    }
    GpuParticles.catchUp(); // the CPU draws from here: the frames the GPU drew happen to the particles first
    b.begin(7, DefaultVertexFormat.PARTICLE);
    int kept = 0;
    for (int i = 0, n = list.size(); i < n; i++) {
      Particle p = list.get(i);
      if (p.isDead()) {
        removed(p);
        continue;
      }
      list.set(kept++, p);
      if (p.hidden(camera)) continue;
      p.frame(partial);
      if (!p.uvReady) continue;
      p.corners(camera, partial);
      if (bulk) QUADS.add(p, b, ox, oy, oz);
      else p.emit(b, true);
    }
    if (bulk) QUADS.flush(b);
    list.subList(kept, list.size()).clear();
    t.end();
  }

  /** Badlion tracks the lightmap state in a field it adds ({@code aPA.adN}); vanilla's is GL_TEXTURE_2D on unit 1. */
  private static boolean lightmapOn() {
    return blcosmetics.render.GlMirror.TEXTURE[1]; // mirrored instead of a unit switch and glIsEnabled (A3-L2)
  }
}
