package blcosmetics.render;

/**
 * GL state the cosmetics read every frame, mirrored from GlStateManager's calls ({@code GlStateManagerMixin}) instead of
 * {@code glGet}/{@code glIsEnabled} per draw (A3-L2), as Badlion reads its own cached state ({@code aPE}, {@code VZ}).
 * Fog colour is the GameRenderer's (Badlion's {@code VR.adE..adH}). The mirror holds what GlStateManager's own cache
 * holds (the value last asked for, whether or not GlStateManager skipped the GL call).
 *
 * <p>Stage 20 (no per-player {@code glGet}): also the fragment and lighting state the GPU MD5 path records per draw
 * ({@code Md5Gpu.record}), the texture bound on each unit, the matrix mode and a count of modelview pushes (the dispatch's
 * stack recovery). Stage 21: the current colour (the modelview itself is {@link Modelview}).
 */
public final class GlMirror {
  private GlMirror() {}

  /** Plain fields: GlStateManager's setters and every reader run on the render thread (stage 14: no volatile store per call). */
  public static float fogStart, fogEnd = 1.0f;
  public static boolean fog, lighting;
  /** GL_TEXTURE_2D per texture unit (0..7), and the active unit. */
  public static final boolean[] TEXTURE = new boolean[8];
  public static int activeUnit;
  /** Texture bound per unit (GlStateManager.bindTexture). */
  public static final int[] BOUND = new int[8];
  public static boolean blend, alphaTest, depthTest, depthMask = true, cull, light0, light1, colorMaterial, rescaleNormal, normalize;
  /** GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ZERO as vanilla leaves them; GlStateManager's defaults otherwise. */
  public static int blendSrc = 1, blendDst, blendSrcAlpha = 1, blendDstAlpha, alphaFunc = 519, depthFunc = 513, shadeModel = 7425;
  public static float alphaRef = -1.0f;
  /** The matrix mode (GlStateManager.matrixMode) and modelview pushes minus pops since launch, through GlStateManager. */
  public static int matrixMode = 5888, modelviewDepth;
  /**
   * Stage 21: the current colour as GlStateManager's cache holds it (color4f/color3f), for the GPU MD5 path's chroma
   * records; not known after {@code clearColor()} (vanilla's call after a draw with per-vertex colours) or a raw glColor.
   */
  public static float red = 1.0f, green = 1.0f, blue = 1.0f, alpha = 1.0f;
  public static boolean colorKnown;

  /**
   * Switched on again ({@link blcosmetics.ModSwitch}): the mirror missed GlStateManager's calls while off, so it is
   * read back from GL once (render thread). The active unit is put back, so GlStateManager's own cache stays true.
   */
  public static void resync() {
    fog = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_FOG);
    lighting = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_LIGHTING);
    fogStart = org.lwjgl.opengl.GL11.glGetFloat(org.lwjgl.opengl.GL11.GL_FOG_START);
    fogEnd = org.lwjgl.opengl.GL11.glGetFloat(org.lwjgl.opengl.GL11.GL_FOG_END);
    int active = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
    int units = Math.min(TEXTURE.length, org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_MAX_TEXTURE_UNITS));
    for (int i = 0; i < units; i++) {
      org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0 + i);
      TEXTURE[i] = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_TEXTURE_2D);
    }
    for (int i = 0; i < units; i++) {
      org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0 + i);
      BOUND[i] = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
    }
    org.lwjgl.opengl.GL13.glActiveTexture(active);
    int unit = active - org.lwjgl.opengl.GL13.GL_TEXTURE0;
    if (unit >= 0 && unit < TEXTURE.length) activeUnit = unit;
    blend = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
    alphaTest = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_ALPHA_TEST);
    depthTest = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
    depthMask = org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK);
    cull = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_CULL_FACE);
    light0 = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_LIGHT0);
    light1 = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_LIGHT1);
    colorMaterial = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_COLOR_MATERIAL);
    rescaleNormal = org.lwjgl.opengl.GL11.glIsEnabled(0x803A);
    normalize = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_NORMALIZE);
    blendSrc = org.lwjgl.opengl.GL11.glGetInteger(0x80C9);
    blendDst = org.lwjgl.opengl.GL11.glGetInteger(0x80C8);
    blendSrcAlpha = org.lwjgl.opengl.GL11.glGetInteger(0x80CB);
    blendDstAlpha = org.lwjgl.opengl.GL11.glGetInteger(0x80CA);
    alphaFunc = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_ALPHA_TEST_FUNC);
    alphaRef = org.lwjgl.opengl.GL11.glGetFloat(org.lwjgl.opengl.GL11.GL_ALPHA_TEST_REF);
    depthFunc = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC);
    shadeModel = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_SHADE_MODEL);
    matrixMode = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_MATRIX_MODE);
    colorKnown = false;
  }

  /**
   * {@code VR.adE..adH}: the fog colour {@code EntityRenderer.setupFog} hands Badlion ({@code VR.y(fogRed, fogGreen,
   * fogBlue, 1)}, bfk.java:1549), each clamped to 0..1 ({@code XH.v}).
   */
  public static float[] fogColor() {
    var r = net.minecraft.client.Minecraft.getInstance().gameRenderer;
    blcosmetics.mixin.GameRendererAccessor a = (blcosmetics.mixin.GameRendererAccessor) r;
    return new float[] {clamp(a.blcosmetics$fogRed()), clamp(a.blcosmetics$fogGreen()), clamp(a.blcosmetics$fogBlue()), 1.0f};
  }

  private static float clamp(float v) {
    return v < 0.0f ? 0.0f : Math.min(v, 1.0f);
  }
}
