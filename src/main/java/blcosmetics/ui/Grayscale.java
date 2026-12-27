package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import blcosmetics.render.FxShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * Badlion's {@code JR} (research/src/net/badlion/a/JR.java), the effect {@code bx_0} puts over a locked cosmetic's
 * thumbnail (bx_0.java:173-175): the region already drawn is copied off the framebuffer and drawn back in luminance,
 * discarding pixels with alpha at or below 0.2. Badlion blits the region into its own FBO; this copies it into a
 * texture, which gives the same pixels. The fragment shader is JR's, in its {@code #version 120} form.
 */
final class Grayscale {
  private static final String VERTEX = "#version 120\nvarying vec2 fragmentUv;\nvoid main()\n{\n    gl_Position = ftransform();\n    fragmentUv = gl_MultiTexCoord0.st;\n}";
  private static final String FRAGMENT = "#version 120\n\nvarying vec2 fragmentUv;\nuniform sampler2D image;\nvoid main()\n{\n    vec4 col = texture2D(image, fragmentUv);\n    if (col.a <= 0.2) {\n        discard;\n    }\n    float lum = dot(col.rgb, vec3(0.2126, 0.7152, 0.0722));\n    gl_FragColor = vec4(vec3(lum), col.a);\n}\n";

  private static int program = -1, texture, texW, texH;

  private Grayscale() {}

  /** {@code JR.r(x, y, w, h)}: greys out a rectangle of what is on screen, in display pixels. */
  /** Frees the region texture (switched off); the next draw makes a new one. */
  static void release() {
    if (texture != 0) GL11.glDeleteTextures(texture);
    texture = texW = texH = 0;
  }

  static void region(float x, float y, float w, float h) {
    if (program == -1) {
      try {
        program = FxShaders.link("grayscale", VERTEX, FRAGMENT);
      } catch (IllegalStateException e) {
        BadlionCosmetics.LOG.warn("Badlion grayscale shader unavailable; locked thumbnails draw in colour");
        program = 0;
      }
    }
    int ix = (int) x, iy = (int) y, iw = (int) w, ih = (int) h;
    if (program == 0 || iw <= 0 || ih <= 0) return;
    if (texture == 0 || texW != iw || texH != ih) { // JR.am: resized to the region
      if (texture == 0) texture = GL11.glGenTextures();
      GlStateManager.bindTexture(texture);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
      GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, iw, ih, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
      texW = iw;
      texH = ih;
    }
    GlStateManager.bindTexture(texture);
    int screenH = Minecraft.getInstance().height;
    GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, ix, screenH - (iy + ih), iw, ih);
    int previous = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
    GL20.glUseProgram(program);
    GL20.glUniform1i(GL20.glGetUniformLocation(program, "image"), 0);
    GlStateManager.blendFunc(770, 771);
    Gui.color(Widgets.WHITE);
    Gui.quad(ix, iy, iw, ih, 0, 1, 1, 0); // the copy's first row is the region's bottom
    GL20.glUseProgram(previous);
  }
}
