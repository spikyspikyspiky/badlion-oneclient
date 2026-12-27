package blcosmetics.render;

import blcosmetics.BadlionCosmetics;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * "Cosmetic Effects": the glow framebuffer Badlion's beam swords draw their glow into, {@code lk_0}
 * (research/src/net/badlion/a/lk_0.java) with its blur {@code pz_0} and composite {@code PB}. While the beam draws
 * ({@link #begin}/{@link #end}, aey_0.java:54-70) the screen is copied into the buffer and drawn into two colour
 * attachments at once; at the end of the world pass ({@link #WORLD}, {@code hooks/m.KX}) or after the hand
 * ({@link #FIRST_PERSON}, {@code m.KY}) the second attachment is halved, blurred across then down (radius 8) and added
 * three times over the screen ({@code G(8, 3)}). Badlion's {@code isSupported}: framebuffers (GL 3.0 or
 * ARB_framebuffer_object) and no shader pack. A buffer that fails to build turns the effect off for the session.
 */
public enum BeamGlow {
  WORLD, FIRST_PERSON;

  private static final float SCALE = 2.0f; // new lk_0(2.0f)
  private static Boolean supported;
  private static int blurProgram = -1, combineProgram = -1;

  private int glow = -1, glow0, glow1, glowDepth; // arg: two colour attachments and depth
  private int half = -1, halfTex; // arh: the second attachment halved
  private int blurX = -1, blurXTex, blurY = -1, blurYTex; // pz_0's own targets (arj, ark)
  private int copy = -1, copyTex; // ari: the screen, before the glow is added
  private int width, height;
  private boolean capturing, drawn, multiple; // arm, arn, aro
  /**
   * The framebuffer the world draws into ({@code db.minecraft.Vw()}, Minecraft's main target in Badlion): the one bound
   * when the capture starts, since OneClient draws through a target of its own.
   */
  private int screen;

  /** {@code hooks/m.KX}: the world buffer's glow ({@code aCY.bsi().G(8, 3)}). */
  public static void compositeWorld() {
    if (!WORLD.capturing && !WORLD.drawn) return;
    GlGuard.enter(); // stage 20: its programs and quad draw from the guard's state (no other program, buffer, arrays)
    try {
      WORLD.end();
      WORLD.composite();
    } finally {
      GlGuard.exit();
    }
  }

  /** {@code hooks/m.KY}: the first-person buffer's glow ({@code db.jv.G(8, 3)}). */
  public static void compositeFirstPerson() {
    if (!FIRST_PERSON.drawn) return;
    GlGuard.enter();
    try {
      FIRST_PERSON.composite();
    } finally {
      GlGuard.exit();
    }
  }

  /** {@code lk_0.isSupported}; {@code -Dblcosmetics.beamGlow=false} turns the pass off. */
  static boolean supported() {
    if (supported == null) {
      if ("false".equalsIgnoreCase(System.getProperty("blcosmetics.beamGlow"))) return supported = false;
      try {
        org.lwjgl.opengl.ContextCapabilities caps = org.lwjgl.opengl.GLContext.getCapabilities();
        supported = caps.OpenGL30 || caps.GL_ARB_framebuffer_object;
      } catch (Throwable t) {
        supported = false;
      }
    }
    return supported;
  }

  /** {@code LK} + {@code LL}: copy the screen (colour and depth) into the buffer and draw into both attachments. */
  void begin() {
    if (!supported() || capturing) return;
    // the world's framebuffer, read before resize() binds its own (OneClient's world target isn't always the main one)
    screen = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    try {
      resize(Minecraft.getInstance().width, Minecraft.getInstance().height);
    } catch (RuntimeException e) {
      BadlionCosmetics.LOG.warn("Cosmetic Effects off: {}", e.toString());
      supported = false;
      return;
    }
    int w = width, h = height;
    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, screen);
    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, glow);
    GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
    GL11.glClear(16640);
    GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, 16640, GL11.GL_NEAREST);
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, glow);
    GL11.glViewport(0, 0, w, h); // Vb().adL(): the main target's viewport
    capturing = true;
    GL20.glDrawBuffers(BOTH);
    multiple = true;
    drawn = true;
  }

  /** {@code LM} + {@code LN}: back to one attachment, the buffer copied back over the screen. */
  void end() {
    if (!capturing) return;
    GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
    multiple = false;
    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, glow);
    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, screen);
    GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, 16640, GL11.GL_NEAREST);
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, screen);
    capturing = false;
  }

  /** {@code G(8, 3)} → {@code a(main, 8, 3, aCO(0))}: the blurred glow added over the screen, then the buffer cleared. */
  void composite() {
    if (!drawn || !supported()) return;
    int w = width, h = height, main = screen;
    GlStateManager.alphaFunc(516, 0.0f);
    GlStateManager.disableDepthTest();
    GlStateManager.enableBlend();
    GlStateManager.depthMask(false);
    clearColorZero();
    int hw = (int) ((float) w / SCALE), hh = (int) ((float) h / SCALE);
    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, glow);
    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, half);
    GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT1);
    GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, hw, hh, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
    GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
    blur(blurX, halfTex, hw, hh, 1.0f, 0.0f, 8.0f);
    blur(blurY, blurXTex, hw, hh, 0.0f, 1.0f, 8.0f);
    GL11.glViewport(0, 0, w, h);
    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main);
    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy);
    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
    GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, main);
    combine(copyTex, blurYTex, w, h, 3.0f);
    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, glow);
    GL20.glDrawBuffers(BOTH);
    clearColorZero();
    GL11.glClear(16640);
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, main);
    GlStateManager.enableDepthTest();
    GlStateManager.depthMask(true);
    GL11.glViewport(0, 0, w, h); // Vb().adL()
    GlStateManager.alphaFunc(516, 0.1f);
    drawn = false;
  }

  /**
   * {@code lk_0.java:144,163} set the clear colour with a raw {@code glClearColor(0, 0, 0, 0)}, which leaves
   * GlStateManager's clear-colour cache ({@code bfl.java:339-345}) holding the fog colour. In Badlion that's harmless:
   * its HUD cache framebuffer clears through the cache every frame ({@code mt_0.bind}, mt_0.java:51-55), which puts the
   * cache back at (0, 0, 0, 0). OneClient has no such call, so the next frame's fog {@code clearColor} matched the stale
   * cache and was skipped, and the world cleared to black where the sky leaves a gap at the horizon (the stage 6 band).
   * Going through the cache gives GL the same (0, 0, 0, 0) and keeps the cache in step.
   */
  private static void clearColorZero() {
    GlStateManager.clearColor(0.0f, 0.0f, 0.0f, 0.0f);
  }

  /** {@code pz_0.d(texture, radius)}: one Gaussian pass into its own target. */
  private static void blur(int target, int texture, int w, int h, float dx, float dy, float radius) {
    int p = blurProgram();
    if (p <= 0) return;
    GL20.glUseProgram(p);
    int[] u = blurUniforms.of(p);
    GL20.glUniform2f(u[0], (float) w, (float) h);
    GL20.glUniform1i(u[1], 0);
    GL20.glUniform2f(u[2], dx, dy);
    GlStateManager.disableCull();
    GlStateManager.enableBlend();
    GlStateManager.blendFuncSeparate(770, 771, 770, 771);
    GlStateManager.enableAlphaTest();
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
    GL11.glViewport(0, 0, w, h);
    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
    GlStateManager.bindTexture(texture);
    GL20.glUniform1f(u[3], radius);
    quad(p);
    GL20.glUseProgram(0);
  }

  /** {@code PB.a(screen, glow, combine, aCO(0))}: the screen plus the glow times {@code combine} (the colour's alpha is 0). */
  private static void combine(int screen, int glow, int w, int h, float combine) {
    int p = combineProgram();
    if (p <= 0) return;
    GL20.glUseProgram(p);
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, screen);
    GL13.glActiveTexture(GL13.GL_TEXTURE5);
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, glow);
    GL13.glActiveTexture(GL13.GL_TEXTURE0);
    int[] u = combineUniforms.of(p);
    GL20.glUniform2f(u[0], (float) w, (float) h);
    GL20.glUniform1i(u[1], 0);
    GL20.glUniform1i(u[2], 5);
    GL20.glUniform1f(u[3], combine);
    GL20.glUniform4f(u[4], 0.0f, 0.0f, 0.0f, 0.0f);
    GlStateManager.disableCull();
    GlStateManager.enableBlend();
    GlStateManager.blendFuncSeparate(770, 771, 770, 771);
    GlStateManager.enableAlphaTest();
    quad(p);
    GL20.glUseProgram(0);
    GlStateManager.bindTexture(0); // the raw binds above bypassed GlStateManager's cache
  }

  /** Both colour attachments, for {@code glDrawBuffers} (one buffer, not one per frame). */
  private static final IntBuffer BOTH = BufferUtils.createIntBuffer(2).put(GL30.GL_COLOR_ATTACHMENT0).put(GL30.GL_COLOR_ATTACHMENT1).flip();
  /**
   * A program's uniform locations (and its {@code position} attribute), looked up once per linked program instead of
   * every frame: they are fixed once a program links.
   */
  private static final class Locations {
    private final String[] names;
    private int program = -1, position;
    private int[] uniforms;

    Locations(String... names) {
      this.names = names;
    }

    int[] of(int p) {
      if (p != program) {
        uniforms = new int[names.length];
        for (int i = 0; i < names.length; i++) uniforms[i] = GL20.glGetUniformLocation(p, names[i]);
        position = GL20.glGetAttribLocation(p, "position");
        program = p;
      }
      return uniforms;
    }
  }

  private static final Locations blurUniforms = new Locations("resolution", "image", "direction", "radius"),
      combineUniforms = new Locations("resolution", "texture0", "texture1", "combine", "glowColor");

  /**
   * {@code OQ.RI}: a quad over the whole target through the {@code position} attribute, from a vertex buffer made on first
   * use (stage 20: Badlion's client-memory pointer reads as an offset into whatever array buffer another mod left bound,
   * and LWJGL 2 refuses it outright then; under {@link GlGuard} none is bound, and a buffer is right either way).
   */
  private static int quadBuffer;

  private static void quad(int program) {
    int loc = (program == blurUniforms.program ? blurUniforms : combineUniforms).position;
    if (loc < 0) return;
    if (quadBuffer == 0) {
      quadBuffer = org.lwjgl.opengl.GL15.glGenBuffers();
      org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER, quadBuffer);
      java.nio.FloatBuffer q = BufferUtils.createFloatBuffer(12).put(new float[] {-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, 1, 0});
      q.flip();
      org.lwjgl.opengl.GL15.glBufferData(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER, q, org.lwjgl.opengl.GL15.GL_STATIC_DRAW);
    } else org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER, quadBuffer);
    GL20.glEnableVertexAttribArray(loc);
    GL20.glVertexAttribPointer(loc, 3, GL11.GL_FLOAT, false, 0, 0L);
    GL11.glDrawArrays(GL11.GL_QUADS, 0, 4);
    GL20.glDisableVertexAttribArray(loc);
    org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER, 0); // the guard's binding: none
  }

  private static int blurProgram() {
    if (blurProgram == -1) blurProgram = program("glow blur", BLUR);
    return blurProgram;
  }

  private static int combineProgram() {
    if (combineProgram == -1) combineProgram = program("glow combine", COMBINE);
    return combineProgram;
  }

  private static int program(String name, String fragment) {
    try {
      return FxShaders.link(name, VERTEX, fragment);
    } catch (RuntimeException e) {
      BadlionCosmetics.LOG.warn("Badlion {} shader: {}", name, e.toString());
      return 0;
    }
  }

  /** {@code lk_0.resize}: the targets follow the window ({@code ll/lm/ln}: RGBA textures, depth on the glow buffer). */
  private void resize(int w, int h) {
    if (glow != -1 && w == width && h == height) return;
    int bound = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    delete();
    width = w;
    height = h;
    int hw = (int) ((float) w / SCALE), hh = (int) ((float) h / SCALE);
    glow = GL30.glGenFramebuffers();
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, glow);
    glow0 = texture(w, h, GL30.GL_COLOR_ATTACHMENT0);
    glow1 = texture(w, h, GL30.GL_COLOR_ATTACHMENT1);
    glowDepth = GL30.glGenRenderbuffers();
    GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, glowDepth);
    GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH24_STENCIL8, w, h);
    GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_RENDERBUFFER, glowDepth);
    check();
    half = target(hw, hh);
    halfTex = lastTexture;
    blurX = target(hw, hh);
    blurXTex = lastTexture;
    blurY = target(hw, hh);
    blurYTex = lastTexture;
    copy = target(w, h);
    copyTex = lastTexture;
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound); // back to the framebuffer the frame was drawing into (A8-L6)
  }

  private int lastTexture;

  private int target(int w, int h) {
    int fb = GL30.glGenFramebuffers();
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fb);
    lastTexture = texture(w, h, GL30.GL_COLOR_ATTACHMENT0);
    check();
    return fb;
  }

  private static int texture(int w, int h, int attachment) {
    int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    int t = GL11.glGenTextures();
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, t);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
    GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D, t, 0);
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
    return t;
  }

  private static void check() {
    int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
    if (status != GL30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("glow framebuffer incomplete: " + status);
  }

  private void delete() {
    for (int fb : new int[] {glow, half, blurX, blurY, copy}) if (fb > 0) GL30.glDeleteFramebuffers(fb);
    for (int t : new int[] {glow0, glow1, halfTex, blurXTex, blurYTex, copyTex}) if (t > 0) GL11.glDeleteTextures(t);
    if (glowDepth > 0) GL30.glDeleteRenderbuffers(glowDepth);
    glow = half = blurX = blurY = copy = -1;
    glow0 = glow1 = halfTex = blurXTex = blurYTex = copyTex = glowDepth = 0; // never deleted twice (release, then a resize)
  }

  /** Switched off ({@link blcosmetics.ModSwitch}): both glow targets' framebuffers and textures go (render thread). */
  public static void release() {
    for (BeamGlow g : values()) if (g.glow != -1) g.delete();
    if (quadBuffer != 0) org.lwjgl.opengl.GL15.glDeleteBuffers(quadBuffer);
    quadBuffer = 0;
  }

  private static final String VERTEX = "#version 120\n\nattribute vec3 position;\n\nvoid main()\n{\n    gl_Position = vec4(position, 1.0);\n}";
  /** {@code pz_0.SI} (#version 120), verbatim. */
  private static final String BLUR = "#version 120\n\nuniform vec2 resolution;\nuniform vec2 direction;\nuniform float radius;\nuniform sampler2D image;\n\nfloat gaussian(float x, float sigma) {\n    return 0.39894 * exp(-0.5 * x * x / (sigma * sigma)) / sigma;\n}\n\nvoid main() {\n    vec2 uv = gl_FragCoord.xy / resolution;\n    vec2 pixelSize = direction / resolution;\n    float sigma = radius * 0.5;\n    vec3 sum = vec3(0.0);\n    vec3 accumulation = vec3(0.0);\n    for (float i = -radius; i <= radius; i++){\n        float weight = gaussian(i, sigma);\n        accumulation += texture2D(image, uv + pixelSize * i).xyz * weight;\n        sum += weight;\n    }\n    vec3 color = accumulation / sum;\n    gl_FragColor = vec4(color, 1.0);\n}";
  /** {@code PB.SI} (#version 120), verbatim. */
  private static final String COMBINE = "#version 120\n\nuniform vec2 resolution;\nuniform sampler2D texture0;\nuniform sampler2D texture1;\nuniform float combine;\nuniform vec4 glowColor;\n\nvoid main() {\n    vec2 uv = vec2(gl_FragCoord.xy / resolution);\n    vec4 texture0Color = texture2D(texture0, uv);\n    vec4 texture1Color = texture2D(texture1, uv);\n    if (glowColor.a == 1.0)\n    {\n        gl_FragColor = texture0Color + texture1Color * combine * glowColor;\n    }\n    else\n    {\n        gl_FragColor = texture0Color + texture1Color * combine;\n    }\n}";
}
