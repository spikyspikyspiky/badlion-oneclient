package blcosmetics.diff;

import java.util.function.Consumer;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * The GL state a draw starts from, set through each side's own GlStateManager so its cache holds the truth (each value is
 * first set to something else, then to the target, so the cached call reaches GL whatever the cache held). Both sides
 * keep a GL state cache (Badlion's patched {@code bfl}, Feather's {@code GlStateManager}); a fresh recorder state alone
 * would leave them believing stale values and skipping calls.
 */
final class Pass {
  /** The GL operations a start state is made of, per side. */
  interface Gl {
    void cap(String cap, boolean on);
    void blend(int src, int dst, int srcA, int dstA);
    void alpha(int func, float ref);
    void depthMask(boolean on);
    void depthFunc(int func);
    void cullFace(int face);
    void shade(int model);
    void color(float r, float g, float b, float a);
    void activeTexture(int unit);
    void texture2d(boolean on);
    void bind(int id);
  }

  private final String name;
  private final Consumer<Gl> state;

  private Pass(String name, Consumer<Gl> state) {
    this.name = name;
    this.state = state;
  }

  @Override public String toString() { return name; }

  /**
   * Vanilla's entity layer pass, where Badlion draws cosmetics (the cape layer slot): lighting and rescale-normal on,
   * culling off (RendererLivingEntity), alpha test GREATER 0.1, depth test LEQUAL with writes, blending (770, 771, 1, 0)
   * from Badlion's {@code bln.doRender} (the mod's PlayerRendererMixin does the same), the lightmap on unit 1 at the
   * entity's coordinate ({@link DiffRender#LIGHT}), the skin bound on unit 0, white.
   */
  static final Pass ENTITY = new Pass("entity layer pass", g -> {
    g.cap("lighting", true);
    g.cap("rescaleNormal", true);
    g.cap("cull", false);
    g.cap("alpha", true);
    g.alpha(516, 0.1f);
    g.cap("depth", true);
    g.depthFunc(515);
    g.depthMask(true);
    g.cap("blend", true);
    g.blend(770, 771, 1, 0);
    g.cap("colorMaterial", true);
    g.cullFace(1029);
    g.shade(7424);
    g.activeTexture(33985);
    g.texture2d(true);
    g.bind(GlRecorder.named("lightmap"));
    g.activeTexture(33984);
    g.texture2d(true);
    g.bind(GlRecorder.named("skin"));
    g.color(1, 1, 1, 1);
  });

  /**
   * A menu over the game: what a screen draws with (lighting off, the lightmap unit off, depth test on with writes,
   * blending (770, 771), alpha GREATER 0.1, culling off, white).
   */
  static final Pass GUI = new Pass("menu", g -> {
    g.cap("lighting", false);
    g.cap("rescaleNormal", false);
    g.cap("cull", false);
    g.cap("alpha", true);
    g.alpha(516, 0.1f);
    g.cap("depth", true);
    g.depthFunc(515);
    g.depthMask(true);
    g.cap("blend", true);
    g.blend(770, 771, 1, 0);
    g.cap("colorMaterial", true);
    g.cullFace(1029);
    g.shade(7424);
    g.activeTexture(33985);
    g.texture2d(false);
    g.activeTexture(33984);
    g.texture2d(true);
    g.bind(GlRecorder.named("menu"));
    g.color(1, 1, 1, 1);
  });

  /**
   * Vanilla 1.8.9 just before the hand (EntityRenderer.renderWorldPass after the clouds, where Badlion's WORLD_RENDER
   * event draws sprays, world particles and the beam glow's composite): no lighting, culling on, no blending, alpha test
   * GREATER 0.1, depth test LEQUAL with writes, flat shading, the lightmap unit off, white. Stage 20's dirty-state fuzz.
   */
  static final Pass WORLD_LAST = new Pass("world-last pass", g -> {
    g.cap("lighting", false);
    g.cap("rescaleNormal", false);
    g.cap("cull", true);
    g.cap("alpha", true);
    g.alpha(516, 0.1f);
    g.cap("depth", true);
    g.depthFunc(515);
    g.depthMask(true);
    g.cap("blend", false);
    g.blend(770, 771, 1, 0);
    g.cap("colorMaterial", false);
    g.cullFace(1029);
    g.shade(7424);
    g.activeTexture(33985);
    g.texture2d(false);
    g.activeTexture(33984);
    g.texture2d(true);
    g.bind(GlRecorder.named("terrain"));
    g.color(1, 1, 1, 1);
  });

  /** Resets the recorder and puts both sides' caches and GL into this pass's state. */
  void enter(Gl... sides) {
    GlRecorder.reset();
    for (Gl side : sides) {
      Gl toggled = toggling(side);
      state.accept(toggled);
    }
    GlRecorder.multiTexCoord(33985, DiffRender.LIGHT & 0xFFFF, DiffRender.LIGHT >> 16);
    GlRecorder.draws.clear();
  }

  /** Each set preceded by a different value, so a cached setter always reaches GL. */
  private static Gl toggling(Gl g) {
    return new Gl() {
      public void cap(String cap, boolean on) { g.cap(cap, !on); g.cap(cap, on); }
      public void blend(int s, int d, int sa, int da) { g.blend(0, 0, 0, 0); g.blend(s, d, sa, da); }
      public void alpha(int func, float ref) { g.alpha(512, -1); g.alpha(func, ref); }
      public void depthMask(boolean on) { g.depthMask(!on); g.depthMask(on); }
      public void depthFunc(int func) { g.depthFunc(512); g.depthFunc(func); }
      public void cullFace(int face) { g.cullFace(face == 1029 ? 1028 : 1029); g.cullFace(face); }
      public void shade(int model) { g.shade(model == 7424 ? 7425 : 7424); g.shade(model); }
      public void color(float r, float gg, float b, float a) { g.color(-1, -1, -1, -1); g.color(r, gg, b, a); }
      public void activeTexture(int unit) { g.activeTexture(unit == 33984 ? 33985 : 33984); g.activeTexture(unit); }
      public void texture2d(boolean on) { g.texture2d(!on); g.texture2d(on); }
      public void bind(int id) { g.bind(-7); g.bind(id); }
    };
  }

  /** The mod's side: Feather's GlStateManager. */
  static final Gl MOD = new Gl() {
    public void cap(String cap, boolean on) {
      switch (cap) {
        case "lighting" -> { if (on) GlStateManager.enableLighting(); else GlStateManager.disableLighting(); }
        case "rescaleNormal" -> { if (on) GlStateManager.enableRescaleNormal(); else GlStateManager.disableRescaleNormal(); }
        case "cull" -> { if (on) GlStateManager.enableCull(); else GlStateManager.disableCull(); }
        case "alpha" -> { if (on) GlStateManager.enableAlphaTest(); else GlStateManager.disableAlphaTest(); }
        case "depth" -> { if (on) GlStateManager.enableDepthTest(); else GlStateManager.disableDepthTest(); }
        case "blend" -> { if (on) GlStateManager.enableBlend(); else GlStateManager.disableBlend(); }
        case "colorMaterial" -> { if (on) GlStateManager.enableColorMaterial(); else GlStateManager.disableColorMaterial(); }
        default -> throw new IllegalArgumentException(cap);
      }
    }
    public void blend(int s, int d, int sa, int da) { GlStateManager.blendFuncSeparate(s, d, sa, da); }
    public void alpha(int func, float ref) { GlStateManager.alphaFunc(func, ref); }
    public void depthMask(boolean on) { GlStateManager.depthMask(on); }
    public void depthFunc(int func) { GlStateManager.depthFunc(func); }
    public void cullFace(int face) { GlStateManager.cullFace(face); }
    public void shade(int model) { GlStateManager.shadeModel(model); }
    public void color(float r, float g, float b, float a) { GlStateManager.color4f(r, g, b, a); }
    public void activeTexture(int unit) { GlStateManager.activeTexture(unit); }
    public void texture2d(boolean on) { if (on) GlStateManager.enableTexture(); else GlStateManager.disableTexture(); }
    public void bind(int id) { GlStateManager.bindTexture(id); }
  };

  /** Badlion's side: its patched Minecraft's GlStateManager ({@code bfl}, notch names; MCP names in the comments). */
  static Gl badlion(Env env) {
    Class<?> bfl = env.mc("bfl");
    return new Gl() {
      void call(String m, Object... a) { R.callStatic(bfl, m, a); }
      public void cap(String cap, boolean on) {
        String m = switch (cap) {
          case "lighting" -> on ? "e" : "f"; // enableLighting / disableLighting
          case "rescaleNormal" -> on ? "B" : "C";
          case "cull" -> on ? "o" : "p";
          case "alpha" -> on ? "d" : "c";
          case "depth" -> on ? "j" : "i";
          case "blend" -> on ? "l" : "k";
          case "colorMaterial" -> on ? "g" : "h";
          default -> throw new IllegalArgumentException(cap);
        };
        call(m);
      }
      public void blend(int s, int d, int sa, int da) { call("a", s, d, sa, da); } // tryBlendFuncSeparate
      public void alpha(int func, float ref) { call("a", func, ref); } // alphaFunc
      public void depthMask(boolean on) { call("a", on); }
      public void depthFunc(int func) { call("c", func); }
      public void cullFace(int face) { call("e", face); }
      public void shade(int model) { call("j", model); }
      public void color(float r, float g, float b, float a) { call("c", r, g, b, a); }
      public void activeTexture(int unit) { call("g", unit); } // setActiveTexture
      public void texture2d(boolean on) { call(on ? "w" : "x"); }
      public void bind(int id) { call("i", id); }
    };
  }
}
