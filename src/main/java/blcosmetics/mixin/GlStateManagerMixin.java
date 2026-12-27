package blcosmetics.mixin;

import blcosmetics.render.GlMirror;
import blcosmetics.render.Modelview;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mirrors the fog, lighting and texture-unit state the cosmetics read ({@link GlMirror}, A3-L2), and (stage 20) the
 * fragment state, bindings, matrix mode and modelview pushes the GPU MD5 path and the dispatch read without a glGet,
 * and (stage 21) the modelview itself during the entity pass ({@link Modelview}) and the current colour.
 *
 * <p>Priority 900 (stage 23): HEAD callbacks run lowest priority first (Mixin finds every mixin's HEAD before it applies
 * any, then inserts each callback just before the original first instruction), and Argentum 1.3+'s cancellable HEAD hooks
 * on the matrix calls are at the default 1000. They cancel the GL call while an entity capture defers the modelview
 * ({@link blcosmetics.render.DeferredModelview}); at equal priority the order is undefined, and a callback after theirs
 * would miss each deferred call, so the mirror would lose the player's own transform.
 */
@Mixin(value = GlStateManager.class, priority = 900)
abstract class GlStateManagerMixin {
  @Inject(method = "fogStart", at = @At("HEAD")) private static void blcosmetics$fogStart(float v, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.fogStart = v; }
  @Inject(method = "fogEnd", at = @At("HEAD")) private static void blcosmetics$fogEnd(float v, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.fogEnd = v; }
  @Inject(method = "enableFog", at = @At("HEAD")) private static void blcosmetics$fogOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.fog = true; }
  @Inject(method = "disableFog", at = @At("HEAD")) private static void blcosmetics$fogOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.fog = false; }
  @Inject(method = "enableLighting", at = @At("HEAD")) private static void blcosmetics$lightOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.lighting = true; }
  @Inject(method = "disableLighting", at = @At("HEAD")) private static void blcosmetics$lightOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.lighting = false; }

  @Inject(method = "activeTexture", at = @At("HEAD"))
  private static void blcosmetics$unit(int unit, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    int i = unit - 33984; // GL_TEXTURE0
    if (i >= 0 && i < 8) GlMirror.activeUnit = i;
  }

  @Inject(method = "enableTexture", at = @At("HEAD")) private static void blcosmetics$texOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.TEXTURE[GlMirror.activeUnit] = true; }
  @Inject(method = "bindTexture", at = @At("HEAD")) private static void blcosmetics$bind(int id, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.BOUND[GlMirror.activeUnit] = id; }
  @Inject(method = "enableBlend", at = @At("HEAD")) private static void blcosmetics$blendOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.blend = true; }
  @Inject(method = "disableBlend", at = @At("HEAD")) private static void blcosmetics$blendOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.blend = false; }
  @Inject(method = "blendFunc", at = @At("HEAD")) private static void blcosmetics$blendFunc(int s, int d, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    GlMirror.blendSrc = GlMirror.blendSrcAlpha = s;
    GlMirror.blendDst = GlMirror.blendDstAlpha = d;
  }
  @Inject(method = "blendFuncSeparate", at = @At("HEAD")) private static void blcosmetics$blendFuncs(int s, int d, int sa, int da, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    GlMirror.blendSrc = s;
    GlMirror.blendDst = d;
    GlMirror.blendSrcAlpha = sa;
    GlMirror.blendDstAlpha = da;
  }
  @Inject(method = "enableAlphaTest", at = @At("HEAD")) private static void blcosmetics$alphaOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.alphaTest = true; }
  @Inject(method = "disableAlphaTest", at = @At("HEAD")) private static void blcosmetics$alphaOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.alphaTest = false; }
  @Inject(method = "alphaFunc", at = @At("HEAD")) private static void blcosmetics$alphaFunc(int f, float ref, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    GlMirror.alphaFunc = f;
    GlMirror.alphaRef = ref;
  }
  @Inject(method = "enableDepthTest", at = @At("HEAD")) private static void blcosmetics$depthOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.depthTest = true; }
  @Inject(method = "disableDepthTest", at = @At("HEAD")) private static void blcosmetics$depthOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.depthTest = false; }
  @Inject(method = "depthMask", at = @At("HEAD")) private static void blcosmetics$depthMask(boolean on, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.depthMask = on; }
  @Inject(method = "depthFunc", at = @At("HEAD")) private static void blcosmetics$depthFunc(int f, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.depthFunc = f; }
  @Inject(method = "enableCull", at = @At("HEAD")) private static void blcosmetics$cullOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.cull = true; }
  @Inject(method = "disableCull", at = @At("HEAD")) private static void blcosmetics$cullOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.cull = false; }
  @Inject(method = "shadeModel", at = @At("HEAD")) private static void blcosmetics$shade(int m, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.shadeModel = m; }
  @Inject(method = "enableLight", at = @At("HEAD")) private static void blcosmetics$lightNOn(int i, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (i == 0) GlMirror.light0 = true;
    else if (i == 1) GlMirror.light1 = true;
  }
  @Inject(method = "disableLight", at = @At("HEAD")) private static void blcosmetics$lightNOff(int i, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (i == 0) GlMirror.light0 = false;
    else if (i == 1) GlMirror.light1 = false;
  }
  @Inject(method = "enableColorMaterial", at = @At("HEAD")) private static void blcosmetics$cmOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.colorMaterial = true; }
  @Inject(method = "disableColorMaterial", at = @At("HEAD")) private static void blcosmetics$cmOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.colorMaterial = false; }
  @Inject(method = "enableRescaleNormal", at = @At("HEAD")) private static void blcosmetics$rescaleOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.rescaleNormal = true; }
  @Inject(method = "disableRescaleNormal", at = @At("HEAD")) private static void blcosmetics$rescaleOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.rescaleNormal = false; }
  @Inject(method = "enableNormalize", at = @At("HEAD")) private static void blcosmetics$normalizeOn(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.normalize = true; }
  @Inject(method = "disableNormalize", at = @At("HEAD")) private static void blcosmetics$normalizeOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.normalize = false; }
  @Inject(method = "matrixMode", at = @At("HEAD")) private static void blcosmetics$matrixMode(int m, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.matrixMode = m; }
  @Inject(method = "pushMatrix", at = @At("HEAD")) private static void blcosmetics$push(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (GlMirror.matrixMode == 5888) GlMirror.modelviewDepth++;
    Modelview.push();
  }
  @Inject(method = "popMatrix", at = @At("HEAD")) private static void blcosmetics$pop(CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    if (GlMirror.matrixMode == 5888) GlMirror.modelviewDepth--;
    Modelview.pop();
  }
  // stage 21: the modelview followed on the CPU during the entity pass (Modelview; each returns at once outside it)
  @Inject(method = "loadIdentity", at = @At("HEAD")) private static void blcosmetics$identity(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; Modelview.loadIdentity(); }
  @Inject(method = "translatef", at = @At("HEAD")) private static void blcosmetics$translatef(float x, float y, float z, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; Modelview.translate(x, y, z); }
  @Inject(method = "translated", at = @At("HEAD")) private static void blcosmetics$translated(double x, double y, double z, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; Modelview.translate((float) x, (float) y, (float) z); }
  @Inject(method = "rotatef", at = @At("HEAD")) private static void blcosmetics$rotate(float a, float x, float y, float z, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; Modelview.rotate(a, x, y, z); }
  @Inject(method = "scalef", at = @At("HEAD")) private static void blcosmetics$scalef(float x, float y, float z, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; Modelview.scale(x, y, z); }
  @Inject(method = "scaled", at = @At("HEAD")) private static void blcosmetics$scaled(double x, double y, double z, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; Modelview.scale((float) x, (float) y, (float) z); }
  @Inject(method = "multMatrix", at = @At("HEAD")) private static void blcosmetics$mult(java.nio.FloatBuffer m, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; Modelview.multiply(m); }
  @Inject(method = "ortho", at = @At("HEAD")) private static void blcosmetics$ortho(double l, double r, double b, double t, double n, double f, CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; Modelview.ortho(); }
  // stage 21: the current colour as GlStateManager's cache holds it (chroma MD5 records), unknown after clearColor()
  @Inject(method = "color4f", at = @At("HEAD")) private static void blcosmetics$color(float r, float g, float b, float a, CallbackInfo ci) {
    if (!blcosmetics.ModSwitch.on) return;
    GlMirror.red = r;
    GlMirror.green = g;
    GlMirror.blue = b;
    GlMirror.alpha = a;
    GlMirror.colorKnown = true;
  }
  @Inject(method = "clearColor()V", at = @At("HEAD")) private static void blcosmetics$colorReset(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.colorKnown = false; }
  @Inject(method = "disableTexture", at = @At("HEAD")) private static void blcosmetics$texOff(CallbackInfo ci) { if (!blcosmetics.ModSwitch.on) return; GlMirror.TEXTURE[GlMirror.activeUnit] = false; }
}
