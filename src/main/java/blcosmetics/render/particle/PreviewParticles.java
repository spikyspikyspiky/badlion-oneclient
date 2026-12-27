package blcosmetics.render.particle;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;

/**
 * A menu preview's own particles, {@code aFB} (decoded.jar {@code net/badlion/a/aFB}): while a preview draws its
 * cosmetics ({@code afx_0.cyo}), the spawners add here instead of to the world ({@code aFh.a(NH)}); the preview ticks
 * them with itself ({@code aFx.tick} from {@code bx.tick}, the card's tick) and draws them after its model
 * ({@code aFB.dV}): flat quads ({@code NH.e(partial, false)}), turned as the model is. One per card and one per big
 * preview (audit 17 A5-M3, audit 18 N9).
 */
public final class PreviewParticles {
  private final List<Particle> particles = new ArrayList<>();

  void add(Particle p) {
    particles.add(p);
  }

  /** {@code aFB.tick}. */
  public void tick() {
    for (Particle p : particles) p.tick();
  }

  public void clear() {
    particles.clear();
  }

  /**
   * {@code aFB.dV(angle)}: alpha test and blending on, {@code Rz(180) T(0, -1.4, 0) Ry(180 + angle)}, culling off, one
   * POSITION_TEX_COLOR quad batch; each live particle updates ({@code bL(1)}), binds its texture (the sheet for sheet
   * particles, else the atlas) and adds its flat quad. Dead particles drop out here.
   */
  public void render(float angle) {
    float partial = Emitters.partialTicks();
    if (particles.isEmpty()) return;
    GlStateManager.enableAlphaTest();
    GlStateManager.enableBlend();
    GlStateManager.rotatef(180.0f, 0.0f, 0.0f, 1.0f);
    GlStateManager.translatef(0.0f, -1.4f, 0.0f);
    GlStateManager.rotatef(180.0f + angle, 0.0f, 1.0f, 0.0f);
    GlStateManager.disableCull();
    Tesselator t = Tesselator.getInstance();
    BufferBuilder b = t.getBuffer();
    b.begin(7, DefaultVertexFormat.POSITION_TEX_COLOR);
    Iterator<Particle> it = particles.iterator();
    while (it.hasNext()) {
      Particle p = it.next();
      if (p.isDead()) {
        it.remove();
        continue;
      }
      p.frame(1.0f);
      if (p instanceof Particles.SheetParticle) ParticleAtlas.bindSheet();
      else ParticleAtlas.bindAtlas();
      if (p.uvReady) p.drawFlat(b, partial);
    }
    t.end();
  }
}
