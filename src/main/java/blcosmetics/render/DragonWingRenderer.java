package blcosmetics.render;

import blcosmetics.Equipped;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.util.math.MathHelper;

/**
 * Model-part wings: dragon wings (ids 1, 49, 50; Badlion's {@code aFP}, research/src/net/badlion/a/aFP.java:39-172), lit,
 * with the ender dragon's wing and tip on a 256 x 256 texture and a flap driven by movement and jumps; and flame wings
 * (ids 4, 5, 28, 47, 48; {@code aFQ}, aFQ.java:26-120), four flat layers on a 254 x 256 texture, unlit, on a wall clock.
 */
public final class DragonWingRenderer {
  private final Binder binder;
  private final ModelPart wing, tip;
  private final ModelPart[] flames = new ModelPart[4];
  /** {@code aFQ.czm}, {@code aFQ.czn}: one flame clock for every flame wing. */
  private double flameLast = 0, flameTime = 0;
  /** {@code ade_0} per player and wing: {@code ckr} (last draw, ns), {@code cuy} (phase), {@code cux} (last jump, ms). */
  private final Map<String, double[]> dragon = new HashMap<>();

  /** A model whose named boxes take their texture offsets from {@code aFP.b(wb_0)}'s table. */
  private static final class WingModel extends Model {
    WingModel() {
      textureWidth = 256;
      textureHeight = 256;
      setTexturePos("wing.skin", -56, 88);
      setTexturePos("wingtip.skin", -56, 144);
      setTexturePos("wing.bone", 112, 88);
      setTexturePos("wingtip.bone", 112, 136);
    }
  }

  public DragonWingRenderer(Binder binder) {
    this.binder = binder;
    WingModel model = new WingModel();
    wing = new ModelPart(model, "wing");
    wing.setTextureSize(256, 256);
    wing.setPos(-12.0f, 5.0f, 2.0f);
    wing.addBox("bone", -56.0f, -4.0f, -4.0f, 56, 8, 8);
    wing.addBox("skin", -56.0f, 0.0f, 2.0f, 56, 0, 56);
    tip = new ModelPart(model, "wingtip");
    tip.setTextureSize(256, 256);
    tip.setPos(-56.0f, 0.0f, 0.0f);
    tip.addBox("bone", -56.0f, -2.0f, -2.0f, 56, 4, 4);
    tip.addBox("skin", -56.0f, 0.0f, 2.0f, 56, 0, 56);
    wing.addChild(tip);
    Model flameModel = new Model() {};
    for (int i = 0; i < 4; i++) {
      flames[i] = new ModelPart(flameModel, -56, 56 * i);
      flames[i].setPos(-12.0f, 5.0f, 2.0f);
      flames[i].setTextureSize(254, 256);
      flames[i].addBox(-112.0f, 0.0f, 2.0f, 112, 0, 56);
    }
  }

  public static boolean isDragon(int id) {
    return id == 1 || id == 49 || id == 50;
  }

  public static boolean isFlame(int id) {
    return id == 4 || id == 5 || id == 28 || id == 47 || id == 48;
  }

  /** {@code aFP.a(ada, model, aCV)}. */
  public void renderDragon(RenderContext c, Equipped e) {
    GlStateManager.pushMatrix();
    GlStateManager.enableRescaleNormal();
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableAlphaTest();
    if (c.emoting) c.attach(RenderContext.Part.BODY);
    double d4 = MathHelper.sin(c.bodyYaw * (float) Math.PI / 180.0f);
    double d5 = -MathHelper.cos(c.bodyYaw * (float) Math.PI / 180.0f);
    float f4 = (float) (c.capeDx * d4 + c.capeDz * d5);
    float f5 = (float) (c.capeDx * d5 - c.capeDz * d4);
    float f6 = 1.0f - (f4 * 0.5f + f5 * 0.5f);
    double[] s = dragon.computeIfAbsent(key(c.uuid, e), k -> new double[] {0, 0, 0});
    long now = System.currentTimeMillis();
    if (!Minecraft.getInstance().isPaused()) {
      double d6 = (System.nanoTime() - (long) s[0]) / 1.0E7;
      d6 = d6 >= 20.0 ? 0.0 : d6 * 2.0;
      s[1] += 0.001 * d6;
      long sinceJump = now - (long) s[2];
      if (sinceJump <= 600L) {
        double d7 = 1.0 - sinceJump / 600.0;
        d7 *= d7;
        s[1] += 0.003 * d6 + s[1] * 0.016 * d6 * d7;
      }
      if (c.motionY > 0.1) s[2] = now;
    }
    s[1] %= 1.0;
    f6 = (float) (f6 + s[1]);
    float f7 = (float) (MathHelper.sin(f6 * (float) Math.PI * 2.0f - 1.0f) + 1.0);
    f7 = (f7 * f7 + f7 * 2.0f) * 0.05f;
    GlStateManager.translatef(0.0f, -2.05f, -2.98f);
    GlStateManager.rotatef(f7 * 2.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.pushMatrix();
    binder.color(e);
    GlStateManager.translatef(-0.04f, 1.1f + (c.sneaking ? 0.2f : 0.0f), -0.04f);
    GlStateManager.translatef(0.0f, -0.9f, 0.0f);
    GlStateManager.rotatef(-50.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.translatef(0.043f, -1.25f, 3.43f);
    double d8 = 0.01;
    GlStateManager.scaled(d8, d8, d8);
    float f11 = WingRenderer.actualWingsScale();
    GlStateManager.scalef(f11, f11, f11);
    // aFP.java:122-140 (A3-M5): a CHROMA mod colour draws white through the #version 120 hue program on pre-1.17
    // clients; if the program doesn't link, the wings stay white.
    blcosmetics.ModColor mod = e.color(binder.catalog());
    boolean chroma = mod.chroma();
    if (chroma) {
      float period = (0.99f - mod.speed()) * 2000.0f;
      float time = (float) ObjMesh.chromaTicks() % period / period;
      GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
      chroma = ChromaWings.bind(time, mod.saturation());
    }
    for (int i = 0; i < 2; ++i) {
      GlStateManager.enableCull();
      float f2 = f6 * (float) Math.PI * 2.0f;
      wing.rotationX = 0.025f - MathHelper.cos(f2) * 0.2f;
      wing.rotationY = 0.25f;
      wing.rotationZ = (float) (MathHelper.sin(f2) + 0.125) * 0.8f;
      if (wing.rotationZ < -0.1) wing.rotationZ = -0.1f;
      tip.rotationZ = -((float) (MathHelper.sin(f2 + 2.0f) + 0.5)) * 0.75f;
      ImmediateParts.render(wing, 1.0f);
      GlStateManager.translatef(-2.7f, 0.0f, 0.0f);
      GlStateManager.scalef(-1.0f, 1.0f, 1.0f);
      if (i == 0) cullFace(1028);
      // aFP.java:159
      blcosmetics.render.particle.Emitters.wing(e, (float) -Math.toDegrees(Math.min(f2 * 0.9f, 9.5f)), -0.2f, i == 0);
    }
    if (chroma) org.lwjgl.opengl.GL20.glUseProgram(0);
    GlStateManager.scaled(1.0 / d8, 1.0 / d8, 1.0 / d8);
    GlStateManager.popMatrix();
    cullFace(1029);
    GlStateManager.disableRescaleNormal();
    GlStateManager.popMatrix();
    s[0] = System.nanoTime();
  }

  /** {@code aFQ.a(ada, model, aCV)}. */
  public void renderFlame(RenderContext c, Equipped e) {
    GlStateManager.pushMatrix();
    GlStateManager.clearColor();
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GlStateManager.enableBlend();
    GlStateManager.blendFunc(770, 771);
    GlStateManager.enableRescaleNormal();
    GlStateManager.disableLighting();
    if (c.emoting) c.attach(RenderContext.Part.BODY);
    double d4 = MathHelper.sin(c.bodyYaw * (float) Math.PI / 180.0f);
    double d5 = -MathHelper.cos(c.bodyYaw * (float) Math.PI / 180.0f);
    float f3 = (float) (c.capeDx * d4 + c.capeDz * d5);
    long now = System.currentTimeMillis();
    if (!Minecraft.getInstance().isPaused()) flameTime = ((double) now - flameLast + flameTime) % 10000.0;
    flameLast = now;
    float f4 = (float) (1.0 + flameTime / 2000.0 % 1.0);
    GlStateManager.translatef(0.0f, -2.05f, -2.98f);
    GlStateManager.pushMatrix();
    GlStateManager.translatef(-0.04f, 1.1f + (c.sneaking ? 0.2f : 0.0f), !c.chest ? -0.04f : 0.0f);
    GlStateManager.translatef(0.0f, -0.9f, 0.0f);
    GlStateManager.rotatef(-50.0f, 1.0f, 0.0f, 0.0f);
    GlStateManager.translatef(0.043f, -1.25f, 3.43f);
    double d6 = 0.01;
    GlStateManager.scaled(d6, d6, d6);
    float f8 = WingRenderer.actualWingsScale();
    GlStateManager.scalef(f8, f8, f8);
    GlStateManager.enableCull();
    for (int i = 0; i < 2; ++i) {
      float f9 = f4 * (float) Math.PI * 4.0f;
      for (int layer = 3; layer >= 0; layer--) {
        ModelPart part = flames[layer];
        part.rotationX = 0.025f - MathHelper.cos(f9) * 0.2f + 0.05f * (3 - layer);
        part.rotationY = Math.min(f3, 0.2f) % 1.0f;
        part.rotationZ = (float) (MathHelper.sin(f9) / 2.0 + 0.65) * 0.8f;
        ImmediateParts.render(part, 1.0f);
      }
      GlStateManager.translatef(-2.7f, 0.0f, 0.0f);
      GlStateManager.scalef(-1.0f, 1.0f, 1.0f);
      if (i == 0) cullFace(1028);
    }
    GlStateManager.enableLighting();
    GlStateManager.scaled(1.0 / d6, 1.0 / d6, 1.0 / d6);
    GlStateManager.popMatrix();
    cullFace(1029);
    GlStateManager.disableRescaleNormal();
    GlStateManager.popMatrix();
  }

  private static String key(UUID uuid, Equipped e) {
    return uuid + "/" + e.type + "#" + e.id;
  }

  /**
   * Sets the cull mode in GL and in GlStateManager's cache: another mod can leave GL's mode out of step with the cache,
   * which then skips the call (one wing went missing that way).
   */
  static void cullFace(int mode) {
    org.lwjgl.opengl.GL11.glCullFace(mode);
    GlStateManager.cullFace(mode);
  }

  /** {@code aFP.awR} (aFP.java:181-197), Badlion's source verbatim; built once, null when it didn't link. */
  private static final class ChromaWings {
    private static int program = -1, time, saturation;
    private static boolean tried;

    static boolean bind(float t, float sat) {
      if (!tried) {
        tried = true;
        try {
          program = FxShaders.link("chroma wing", "#version 120\nvarying vec2 texCoord;\nvarying vec4 color;\nuniform float time;\nuniform float saturation;\n\nvec3 hsv2rgb(vec3 c)\n{\n    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);\n    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);\n    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);\n}\n\nvoid main() {\n   gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;\n   float hue = mod(gl_Position.x + gl_Position.y + time, 1.0);\n   vec4 rgb = vec4(hsv2rgb(vec3(hue, saturation, 1.0)), 1.0);\n   color = gl_Color * rgb;\n   texCoord = gl_MultiTexCoord0.xy;}\n",
              "#version 120\nvarying vec2 texCoord;\nvarying vec4 color;\nuniform sampler2D texture;\nvoid main() {\n   gl_FragColor = texture2D(texture, texCoord) * color;\n}\n");
          time = org.lwjgl.opengl.GL20.glGetUniformLocation(program, "time");
          saturation = org.lwjgl.opengl.GL20.glGetUniformLocation(program, "saturation");
          org.lwjgl.opengl.GL20.glUseProgram(program);
          org.lwjgl.opengl.GL20.glUniform1i(org.lwjgl.opengl.GL20.glGetUniformLocation(program, "texture"), 0);
          org.lwjgl.opengl.GL20.glUseProgram(0);
        } catch (RuntimeException failed) {
          program = -1;
          blcosmetics.BadlionCosmetics.LOG.warn("Chroma wing shader failed: {}", failed.getMessage());
        }
      }
      if (program == -1) return false;
      org.lwjgl.opengl.GL20.glUseProgram(program);
      org.lwjgl.opengl.GL20.glUniform1f(time, t);
      org.lwjgl.opengl.GL20.glUniform1f(saturation, sat);
      return true;
    }
  }
}
