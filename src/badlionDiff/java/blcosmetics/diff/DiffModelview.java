package blcosmetics.diff;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.render.Modelview;
import blcosmetics.render.RenderContext;
import blcosmetics.render.RenderFlags;
import blcosmetics.render.md5.Md5Gpu;
import java.lang.reflect.Method;
import java.nio.FloatBuffer;
import java.util.*;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.model.PlayerModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Stage 21: the modelview the GPU MD5 path now takes from the CPU ({@link Modelview}: read once as the entity pass starts,
 * then every GlStateManager modelview call applied in software) against GL's own (the recorder's double-precision
 * stacks), wherever it is taken. With {@link RenderFlags#checkModelview} on, every MD5 record, the emote skin shader's
 * capture and the emote layers' bone matrices read GL back and compare (column-relative tolerance
 * {@link Modelview#TOLERANCE}).
 * <ul>
 *   <li><b>Poses:</b> a camera (pitch, yaw, view bob, eye height) set before the pass; then per player vanilla's own
 *       transform chain, as {@code LivingEntityRenderer.render} makes it: {@code PlayerRenderer.applyTranslation} at the
 *       partial-tick position (sneaking 0.125 lower, {@code PlayerRenderer.render}), {@code applyRotation} with the
 *       interpolated body yaw ({@code getRotatedAngle}; riding: the head's yaw clamped against the vehicle's, as
 *       {@code render} does), dying ({@code deathTicks}) and upside down ("Dinnerbone"), the rescale, flip,
 *       {@code applyScale} (0.9375) and the model's offset; then the mod's dispatch on the posed model (riding legs,
 *       sneaking, head turned), whose cosmetics attach to the model parts. Emoting players: the emote controller's root
 *       transform, the emote's meshes (skin shader) and the cosmetics on the emote's bones. Every scenario at six partial
 *       ticks, three MD5 loadouts (one chroma), two players a pass.</li>
 *   <li><b>Call fuzz:</b> random sequences of every GlStateManager matrix call (push, pop, loadIdentity, translate and
 *       scale in float and double, rotate about any axis, multMatrix), with projection- and texture-mode calls between,
 *       compared after each call.</li>
 *   <li><b>Another mod's raw GL:</b> a raw {@code glTranslatef} inside the pass is caught by the check (the mirror off
 *       for the session, the record takes GL's matrix), and the later records read GL.</li>
 * </ul>
 */
final class DiffModelview implements BadlionDiff.Comparison {
  @Override public String name() { return "Modelview mirror"; }

  private static final float[] PARTIALS = {0.0f, 0.13f, 0.37f, 0.5f, 0.81f, 0.99f};
  /** MD5 capes, wings, a halo, pets (one lit), boots, and a chroma set. */
  private static final String[] LOADOUTS = {"CAPE:313,WINGS:56,HAT:288,PET:19", "CAPE:464,PET:74,BOOTS:1", "CAPE:313,WINGS:56,PET:2"};
  private static final boolean[] CHROMA = {false, false, true};

  enum Variant { PLAIN, RIDING, DYING, UPSIDE_DOWN }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("(none: GL's own modelview, the recorder's)", "`Modelview` (`GlStateManagerMixin`'s matrix hooks), read by `Md5Gpu.record`, "
        + "`SkinShader.captureMatrices`, `EmoteLayers.matrix`");
    DiffRender d = DiffRender.ready(env);
    boolean gpu = RenderFlags.gpuMd5;
    RenderFlags.gpuMd5 = true;
    RenderFlags.checkModelview = true;
    Modelview.resetForTest();
    try {
      poses(env, d, r);
      fuzz(r);
      foreign(d, r);
    } finally {
      RenderFlags.checkModelview = false;
      RenderFlags.gpuMd5 = gpu;
      Modelview.resetForTest();
    }
  }

  // ---- poses ----

  /** A remote player answering what vanilla's transform methods ask (allocated: no world, no data tracker). */
  static final class PosePlayer extends RemoteClientPlayerEntity {
    boolean sneaking;
    String name = "<player>";
    private PosePlayer() { super(null, null); } // never run: allocated (R.allocate)
    @Override public boolean isSneaking() { return sneaking; }
    @Override public boolean isSleeping() { return false; }
    @Override public boolean isAlive() { return true; }
    @Override public String getName() { return name; }
    @Override public boolean isModelPartVisible(PlayerModelPart part) { return true; }
  }

  private void poses(Env env, DiffRender d, Report r) throws Exception {
    PlayerRenderer renderer = R.allocate(PlayerRenderer.class);
    PosePlayer player = R.allocate(PosePlayer.class);
    R.set(player, "height", 1.8f);
    Method translation = R.method(PlayerRenderer.class, "applyTranslation", ClientPlayerEntity.class, double.class, double.class, double.class);
    Method rotation = R.method(PlayerRenderer.class, "applyRotation", ClientPlayerEntity.class, float.class, float.class, float.class);
    Method scale = R.method(PlayerRenderer.class, "applyScale", ClientPlayerEntity.class, float.class);
    Method angle = R.method(net.minecraft.client.render.entity.LivingEntityRenderer.class, "getRotatedAngle", float.class, float.class, float.class);
    List<DiffRender.Scenario> scenarios = new ArrayList<>(DiffRender.SCENARIOS.subList(0, 5)); // standing, walking, sneaking, armour, sneaking slim
    for (DiffRender.Scenario s : DiffRender.SCENARIOS) if (s.emote() != null && !s.slim() && s.types() == null) scenarios.add(s);
    List<List<Equipped>> loadouts = new ArrayList<>();
    for (int i = 0; i < LOADOUTS.length; i++) loadouts.add(loadout(LOADOUTS[i], CHROMA[i]));
    blcosmetics.emote.EmoteBridge emotes = DiffEmotes.modEmotes(env);
    Random rnd = new Random(21);
    // first draws register textures and load meshes and animations
    for (List<Equipped> items : loadouts) {
      RenderContext c = d.mod.context(DiffRender.STANDING);
      for (int w = 0; w < 3; w++) {
        Pass.ENTITY.enter(Pass.MOD);
        d.mod.renderer.renderPreview(c, items);
        Direct.flush();
      }
    }
    Modelview.take();
    for (DiffRender.Scenario s : scenarios)
      for (Variant v : Variant.values()) {
        if (s.emote() != null && v != Variant.PLAIN) continue; // an emote's root transform replaces vanilla's chain
        for (float partial : PARTIALS)
          for (int l = 0; l < loadouts.size(); l++) {
            List<Equipped> items = loadouts.get(l);
            Pass.ENTITY.enter(Pass.MOD);
            blcosmetics.render.GlGuard.pass();
            camera(rnd, partial);
            Modelview.begin(); // WorldRendererMixin: the entity pass starts
            Md5Gpu.open(true);
            int before = Md5Gpu.recordedForTest();
            for (int n = 0; n < 2; n++) { // two players a pass
              RenderContext c = d.mod.context(s);
              PlayerModel model = c.model;
              if (s.emote() != null) {
                c.emoting = true;
                c.bones = emotes.posed(s.slim(), s.emote(), s.emoteTime());
                emoteRoot(rnd, partial, () -> {
                  blcosmetics.render.GlGuard.enter(); // EmoteController.render's guard around the meshes
                  try {
                    emotes.drawMeshes(s.slim(), DiffRender.LIGHT);
                  } finally {
                    blcosmetics.render.GlGuard.exit();
                  }
                  d.mod.renderer.renderPreview(c, items);
                });
                continue;
              }
              if (v == Variant.RIDING) {
                model.riding = true; // the legs as LivingEntityRenderer.render poses a riding model
                DiffRender.pose(model, s);
              }
              player.sneaking = s.sneaking();
              player.name = v == Variant.UPSIDE_DOWN ? "Dinnerbone" : "<player>";
              R.set(player, "deathTicks", v == Variant.DYING ? 4 + n * 7 : 0);
              GlStateManager.pushMatrix();
              GlStateManager.disableCull();
              // LivingEntityRenderer.render's chain (PlayerRenderer.render lowers a sneaking remote player by 0.125)
              float bodyYaw = (float) R.invoke(angle, renderer, rnd.nextFloat() * 360 - 180, rnd.nextFloat() * 360 - 180, partial);
              float yaw = bodyYaw;
              if (v == Variant.RIDING) {
                float head = (float) R.invoke(angle, renderer, rnd.nextFloat() * 360 - 180, rnd.nextFloat() * 360 - 180, partial);
                float rel = (head - bodyYaw) % 360.0f; // MathHelper.wrapDegrees
                if (rel >= 180.0f) rel -= 360.0f;
                if (rel < -180.0f) rel += 360.0f;
                rel = Math.max(-85.0f, Math.min(85.0f, rel));
                yaw = head - rel;
                if (rel * rel > 2500.0f) yaw += rel * 0.2f;
              }
              double x = (rnd.nextDouble() - 0.5) * 60, y = (rnd.nextDouble() - 0.5) * 20 - (s.sneaking() ? 0.125 : 0), z = (rnd.nextDouble() - 0.5) * 60;
              R.invoke(translation, renderer, player, x, y, z);
              float bob = rnd.nextInt(2000) + partial;
              R.invoke(rotation, renderer, player, bob, yaw, partial);
              GlStateManager.enableRescaleNormal();
              GlStateManager.scalef(-1.0f, -1.0f, 1.0f);
              R.invoke(scale, renderer, player, partial);
              GlStateManager.translatef(0.0f, -1.5078125f, 0.0f);
              d.mod.renderer.renderPreview(c, items); // the cape layer's dispatch, attached to the posed model's parts
              GlStateManager.disableRescaleNormal();
              GlStateManager.popMatrix();
              if (v == Variant.RIDING) {
                model.riding = false;
                DiffRender.pose(model, s);
              }
            }
            int recorded = Md5Gpu.recordedForTest() - before;
            Modelview.end();
            Md5Gpu.flush();
            Direct.flush();
            tally(r, "poses", s.name() + " " + v + " partial " + partial + " loadout " + LOADOUTS[l] + (CHROMA[l] ? " (chroma)" : ""), recorded);
          }
      }
  }

  /** A camera transform as GameRenderer.setupCamera leaves it (raw GL: it is set before the pass and read at its start). */
  private static void camera(Random rnd, float partial) {
    GL11.glMatrixMode(GL11.GL_MODELVIEW);
    GL11.glLoadIdentity();
    float bob = (rnd.nextFloat() - 0.5f) * 0.1f;
    GL11.glTranslatef(bob, -Math.abs(bob) * 2, 0.0f);
    GL11.glRotatef(bob * 30, 0.0f, 0.0f, 1.0f);
    GL11.glTranslatef(0.0f, 0.0f, -0.1f);
    GL11.glRotatef(rnd.nextFloat() * 180 - 90, 1.0f, 0.0f, 0.0f);
    GL11.glRotatef(rnd.nextFloat() * 360 + 180.0f, 0.0f, 1.0f, 0.0f);
    GL11.glTranslatef(0.0f, -1.62f + partial * 0.01f, 0.0f);
  }

  /** EmoteController.draw's root transform around {@code body} (translated, scaled, turned to the body yaw). */
  private static void emoteRoot(Random rnd, float partial, Runnable body) {
    GlStateManager.pushMatrix();
    GlStateManager.translated((rnd.nextDouble() - 0.5) * 40, rnd.nextDouble() * 4 - 2, (rnd.nextDouble() - 0.5) * 40);
    float scale = 0.9375f;
    GlStateManager.scalef(scale, scale, scale);
    float yaw = rnd.nextFloat() * 360 - 180 + partial;
    GlStateManager.rotatef(180.0f - (yaw - 180.0f), 0.0f, 1.0f, 0.0f);
    body.run();
    GlStateManager.popMatrix();
  }

  private static List<Equipped> loadout(String spec, boolean chroma) {
    List<Equipped> out = new ArrayList<>();
    for (Equipped e : DiffGlState.loadout(spec)) {
      com.google.gson.JsonObject data = new com.google.gson.JsonObject();
      if (chroma) data.addProperty("color", "CHROMA");
      out.add(chroma ? new Equipped(e.id, e.type, data, e.global) : e);
    }
    return out;
  }

  private static void tally(Report r, String part, String where, int recorded) {
    Modelview.Stats st = Modelview.take();
    r.count(part + ": MD5 records", recorded);
    r.count(part + ": matrices checked against GL", st.checks());
    r.count(part + ": chroma colours checked against GL", st.colorChecks());
    if (recorded == 0 && part.equals("poses")) r.diff("nothing recorded", where);
    if (st.mismatches() > 0) r.diff("modelview differs from GL", where + ": " + st.mismatches() + " of " + st.checks() + ", worst " + st.worst());
    if (st.colorMismatches() > 0) r.diff("chroma colour differs from GL", where + ": " + st.colorMismatches() + " of " + st.colorChecks());
    if (!st.trusted()) {
      r.diff("mirror switched off", where);
      Modelview.resetForTest();
    }
    WORST[0] = Math.max(WORST[0], st.worst());
  }

  private static final double[] WORST = {0};

  // ---- call fuzz ----

  private void fuzz(Report r) {
    Random rnd = new Random(2121);
    FloatBuffer m = BufferUtils.createFloatBuffer(16);
    float[] mirror = new float[16];
    double worst = 0;
    for (int seq = 0; seq < 400; seq++) {
      Pass.ENTITY.enter(Pass.MOD);
      camera(rnd, rnd.nextFloat());
      Modelview.begin();
      int depth = 0, calls = 0;
      for (int i = 0; i < 60; i++) {
        int op = rnd.nextInt(12);
        switch (op) {
          case 0 -> { if (depth < 20) { GlStateManager.pushMatrix(); depth++; } }
          case 1 -> { if (depth > 0) { GlStateManager.popMatrix(); depth--; } }
          case 2 -> { if (rnd.nextInt(8) == 0) GlStateManager.loadIdentity(); }
          case 3 -> GlStateManager.translatef(f(rnd, 30), f(rnd, 30), f(rnd, 30));
          case 4 -> GlStateManager.translated(rnd.nextGaussian() * 30, rnd.nextGaussian() * 30, rnd.nextGaussian() * 30);
          case 5 -> GlStateManager.scalef(s(rnd), s(rnd), s(rnd));
          case 6 -> GlStateManager.scaled(s(rnd), s(rnd), s(rnd));
          case 7 -> GlStateManager.rotatef(f(rnd, 360), f(rnd, 1), f(rnd, 1), f(rnd, 1));
          case 8 -> GlStateManager.rotatef(f(rnd, 360), rnd.nextInt(2), rnd.nextInt(2), rnd.nextInt(2)); // axis-aligned (and the zero axis)
          case 9 -> {
            m.clear();
            for (int k = 0; k < 16; k++) m.put(k % 5 == 0 ? 1 + f(rnd, 0.5f) : f(rnd, 2));
            m.put(3, 0).put(7, 0).put(11, 0).put(15, 1);
            m.flip();
            GlStateManager.multMatrix(m);
          }
          case 10 -> { // projection and texture matrices between (not the modelview's)
            GlStateManager.matrixMode(rnd.nextBoolean() ? GL11.GL_PROJECTION : 0x1702 /* GL_TEXTURE */);
            GlStateManager.pushMatrix();
            GlStateManager.translatef(f(rnd, 5), f(rnd, 5), f(rnd, 5));
            GlStateManager.rotatef(f(rnd, 360), 0, 1, 0);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
          }
          default -> GlStateManager.translatef(f(rnd, 0.1f), f(rnd, 0.1f), f(rnd, 0.1f));
        }
        calls++;
        if (!Modelview.copy(mirror)) { r.diff("mirror stopped following", "sequence " + seq + " call " + i); break; }
        Modelview.check(mirror);
      }
      while (depth-- > 0) GlStateManager.popMatrix();
      Modelview.end();
      Modelview.Stats st = Modelview.take();
      r.count("fuzz: calls compared", calls);
      worst = Math.max(worst, st.worst());
      if (st.mismatches() > 0) r.diff("modelview differs from GL", "fuzz sequence " + seq + ": " + st.mismatches() + " calls, worst " + st.worst());
      if (!st.trusted()) Modelview.resetForTest();
    }
    WORST[0] = Math.max(WORST[0], worst);
    r.note(String.format("Largest column-relative difference from GL's modelview (poses and fuzz): %.3g (tolerance %.0e).", WORST[0], Modelview.TOLERANCE));
  }

  private static float f(Random rnd, float range) { return (rnd.nextFloat() * 2 - 1) * range; }

  private static float s(Random rnd) { return (rnd.nextBoolean() ? 1 : -1) * (0.05f + rnd.nextFloat() * 3); }

  // ---- another mod's raw GL ----

  private void foreign(DiffRender d, Report r) {
    List<Equipped> items = DiffGlState.loadout(LOADOUTS[0]);
    RenderContext c = d.mod.context(DiffRender.STANDING);
    Modelview.resetForTest();
    Pass.ENTITY.enter(Pass.MOD);
    blcosmetics.render.GlGuard.pass();
    camera(new Random(5), 0.5f);
    Modelview.begin();
    Md5Gpu.open(true);
    GlStateManager.pushMatrix();
    GL11.glTranslatef(0.0f, 2.0f, 0.0f); // another mod's raw call: GL moves, the mirror can't see it
    float[] gl = new float[16];
    d.mod.renderer.renderPreview(c, items);
    boolean followed = Modelview.copy(gl);
    GlStateManager.popMatrix();
    int recorded = Md5Gpu.recordedForTest();
    Modelview.end();
    Md5Gpu.flush();
    Modelview.Stats st = Modelview.take();
    r.count("raw GL: MD5 records", recorded);
    // the first record is checked (every record is, with checkModelview), fails, takes GL's matrix; the rest read GL
    if (st.mismatches() != 1 || st.trusted() || followed || recorded < 2)
      r.diff("raw GL not caught", "mismatches " + st.mismatches() + ", trusted " + st.trusted() + ", still following " + followed + ", records " + recorded);
    else r.count("raw GL: caught, the mirror off and the records read from GL");
    // the session after: begin reads nothing, records read GL
    Modelview.begin();
    if (Modelview.copy(gl)) r.diff("raw GL not caught", "the mirror followed again in the next pass");
    Modelview.end();
    Modelview.resetForTest();
  }
}
