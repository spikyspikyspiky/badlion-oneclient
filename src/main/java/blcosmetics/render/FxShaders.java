package blcosmetics.render;

import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * Badlion's shader-effect cosmetics on its GL 2.1 fallback path (audit M1). Even without its {@code #version 150}
 * pipeline Badlion binds a {@code #version 120} program around three cosmetics' fixed-function draws:
 * <ul>
 *   <li>cape 891, {@code cloakFX}: {@code aed_0.java:402-411} (RECTANGLE / CURVED strips) and {@code aDZ.java:393-402}
 *       (DYNAMIC strip), program {@code aDZ.buS} (aDZ.java:472-492);</li>
 *   <li>shield 250 ({@code shieldFX}) and bandana 345 ({@code bandanaFX}): {@code aDD.java:264-272}, program
 *       {@code aDD.buS} (aDD.java:465-486).</li>
 * </ul>
 * Callers wrap exactly the draws Badlion wraps in {@link #begin} / {@link #end}; for any other cosmetic both are
 * no-ops. The fragment shaders sample texture unit 0 and the lightmap on unit 1 at {@code gl_MultiTexCoord1}, i.e. the
 * same lightmap coordinate vanilla has already set for the entity.
 */
public final class FxShaders {
  /**
   * iTime is seconds since a class loaded: {@code aed_0.startTime} for the RECTANGLE/CURVED cape strips,
   * {@code aDZ.startTime} for the dynamic one, {@code aDD.startTime} for shieldFX/bandanaFX. Badlion loads all three at
   * start-up; here all start when this class loads (badlionDiff sets each to its Badlion class's).
   */
  static long stripStart = System.currentTimeMillis(), dynamicStart = stripStart, itemStart = stripStart;

  /** A linked program and its uniform locations; {@code fxA}/{@code fxB} are cloakFX, or shieldFX and bandanaFX. */
  private record Program(int id, int iTime, int fogStart, int fogEnd, int fogColor, int fxA, int fxB) {}

  private static Program cloak, item;
  private static boolean cloakTried, itemTried;
  private static boolean active;

  private FxShaders() {}

  /**
   * Binds the cosmetic's FX program and sets its uniforms, as {@code aed_0.java:402-411} / {@code aDD.java:264-272}
   * do just before the draw; nothing for cosmetics without an effect.
   */
  public static void begin(Equipped e) {
    begin(e, false);
  }

  /** As {@link #begin(Equipped)}; {@code dynamicCape}: a DYNAMIC_CURVE cape strip ({@code aDZ}'s clock). */
  public static void begin(Equipped e, boolean dynamicCape) {
    boolean cape = e.type == CosmeticType.CAPE && e.id == 891;
    boolean shield = e.type == CosmeticType.SHIELD && e.id == 250;
    boolean bandana = e.type == CosmeticType.BANDANA && e.id == 345;
    if (!cape && !shield && !bandana) return;
    Program p = cape ? cloak() : item();
    if (p == null) return;
    GL20.glUseProgram(p.id);
    active = true;
    GL20.glUniform1f(p.iTime, (float) (System.currentTimeMillis() - (cape ? (dynamicCape ? dynamicStart : stripStart) : itemStart)) / 1000.0f);
    if (cape) GL20.glUniform1i(p.fxA, 1);
    else {
      GL20.glUniform1i(p.fxA, shield ? 1 : 0);
      GL20.glUniform1i(p.fxB, bandana ? 1 : 0);
    }
    // OP.aEl is true while a container screen is open (fd_2 / fb_2 from GuiContainer.initGui / onGuiClosed,
    // ayl.java:91,710), which pushes fog out of the inventory preview.
    boolean container = Minecraft.getInstance().screen instanceof InventoryMenuScreen;
    // FogStart/FogEnd: GlStateManager's fog state (aPE.aef/aeg = bfl.g.d/e); FogColor: VR.adE..adH, the colour
    // EntityRenderer.setupFog stores and passes to glFog(GL_FOG_COLOR) (bfk.java:1549-1550). Read back from GL here.
    // Mirrored state instead of glGet per draw (A3-L2).
    GL20.glUniform1f(p.fogStart, container ? 20000.0f : GlMirror.fogStart);
    GL20.glUniform1f(p.fogEnd, GlMirror.fogEnd);
    float[] fc = GlMirror.fogColor();
    GL20.glUniform4f(p.fogColor, fc[0], fc[1], fc[2], fc[3]);
  }

  /** {@code OP.disable}: back to program 0 ({@code aPE.aeM}), if {@link #begin} bound one. */
  public static void end() {
    if (!active) return;
    active = false;
    GL20.glUseProgram(0);
  }

  /** {@code aDZ.buS}: built once; null when it failed to compile or link. */
  private static Program cloak() {
    if (!cloakTried) {
      cloakTried = true;
      cloak = link("cloakFX", cloakVertex(), cloakFragment(), "cloakFX", null);
    }
    return cloak;
  }

  /** {@code aDD.buS}. */
  private static Program item() {
    if (!itemTried) {
      itemTried = true;
      item = link("shieldFX/bandanaFX", itemVertex(), itemFragment(), "shieldFX", "bandanaFX");
    }
    return item;
  }

  /**
   * {@code new OP(vertex, fragment, false)} (OP.java:49-108): compile both stages, link (no validation on macOS), then
   * set {@code texture} = 0 and {@code lightMap} = 1. Badlion keeps a failed program as id -1 and would still bind it;
   * here a failure is logged once and the cosmetic draws without its effect.
   */
  private static Program link(String name, String vertex, String fragment, String fxA, String fxB) {
    int program = GL20.glCreateProgram();
    int vs = compile(name, GL20.GL_VERTEX_SHADER, vertex), fs = compile(name, GL20.GL_FRAGMENT_SHADER, fragment);
    if (vs != 0) GL20.glAttachShader(program, vs);
    if (fs != 0) GL20.glAttachShader(program, fs);
    GL20.glLinkProgram(program);
    if (vs == 0 || fs == 0 || GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
      BadlionCosmetics.LOG.warn("Badlion {} shader didn't link: {}", name, GL20.glGetProgramInfoLog(program, 1024));
      GL20.glDeleteProgram(program);
      return null;
    }
    GL20.glUseProgram(program);
    GL20.glUniform1i(GL20.glGetUniformLocation(program, "texture"), 0);
    GL20.glUniform1i(GL20.glGetUniformLocation(program, "lightMap"), 1);
    GL20.glUseProgram(0);
    return new Program(program, GL20.glGetUniformLocation(program, "iTime"),
        GL20.glGetUniformLocation(program, "FogStart"), GL20.glGetUniformLocation(program, "FogEnd"),
        GL20.glGetUniformLocation(program, "FogColor"), GL20.glGetUniformLocation(program, fxA),
        fxB == null ? -1 : GL20.glGetUniformLocation(program, fxB));
  }

  /** Compiles and links a plain program (other {@code OP}s, e.g. the chroma wings); throws when it doesn't link. */
  public static int link(String name, String vertex, String fragment) {
    int program = GL20.glCreateProgram();
    int vs = compile(name, GL20.GL_VERTEX_SHADER, vertex), fs = compile(name, GL20.GL_FRAGMENT_SHADER, fragment);
    if (vs != 0) GL20.glAttachShader(program, vs);
    if (fs != 0) GL20.glAttachShader(program, fs);
    GL20.glLinkProgram(program);
    if (vs == 0 || fs == 0 || GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
      GL20.glDeleteProgram(program);
      throw new IllegalStateException("didn't link");
    }
    return program;
  }

  /** {@code OP.a(type, source, false)}: 0 when the stage doesn't compile. */
  private static int compile(String name, int type, String source) {
    int shader = GL20.glCreateShader(type);
    if (shader == 0) return 0;
    GL20.glShaderSource(shader, source);
    GL20.glCompileShader(shader);
    if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
      BadlionCosmetics.LOG.warn("Badlion {} shader didn't compile: {}", name, GL20.glGetShaderInfoLog(shader, 1024));
      GL20.glDeleteShader(shader);
      return 0;
    }
    return shader;
  }

  // ---- GLSL sources, copied from Badlion's string builders ----

  /** {@code aDZ.bvj} (research/src/net/badlion/a/aDZ.java:463-465), verbatim. */
  private static String cloakUniforms() {
    return "\nuniform float iTime;\nuniform bool cloakFX;\n\n#define PI 3.1415926538\n#define cloakRounding 0.05\n#define cloakBlur 0.95\n#define cloakTimeMul 2.0\n#define cloakHeight 1.0\n#define cloakBoxCount 5.0\n#define cloakVerticalStretch 20.0\n\nfloat sdfRoundedBox(vec2 uv, vec2 mid, vec2 dimensions, float rounding) {\n    vec2 offset = abs(mid - uv);\n    dimensions -= rounding * 2.0;\n    vec2 dif = offset - (dimensions * 0.5);\n    return length(max(dif, 0.0));\n}\n";
  }

  /** {@code aDZ.hm} (research/src/net/badlion/a/aDZ.java:467-492), verbatim. */
  private static String cloakEffect() {
    String string = "gl_FragColor"; // bl = true: the #version 120 variant
    return "\nif (cloakFX) {\n    vec2 uv = outTexCoord;\n    \n    vec2 mid = vec2((160.0 + 32.0) / 704.0, (256.0 + 32.0) / 736.0);\n    vec2 dimensions = vec2(320.0 / 704.0, 512.0 / 736.0);\n    float halfHeight = dimensions.y / 2.0;\n    float bot = mid.y - halfHeight;\n    float right = mid.x + dimensions.x / 2.0;\n    \n    float sdf = sdfRoundedBox(uv, mid, dimensions, 0.0);\n    \n    if (sdf <= 0.0) {\n        float yDif = (halfHeight - abs(mid.y - uv.y)) / halfHeight;\n        float xDif = (right - uv.x) / dimensions.x;\n        \n        vec2 uv2 = vec2(xDif, yDif);\n        \n        uv2 *= vec2(cloakBoxCount, cloakVerticalStretch);\n        uv2.x = fract(uv2.x);\n        if (uv2.y < cloakHeight) {\n            uv2.y = fract(uv2.y);\n        }\n        \n        float time = fract(iTime * cloakTimeMul);\n        \n        float y = min(time * 2.0, 1.0) / 2.0;\n        float x = max(time * 2.0 - 1.0, 0.0) / 2.0;\n        \n        float sdf1 = sdfRoundedBox(uv2, vec2(0.25 + x, 0.25 + y), vec2(0.5), cloakRounding);\n        float sdf2 = sdfRoundedBox(uv2, vec2(0.75 - x, 0.75 - y), vec2(0.5), cloakRounding);\n        \n        if (sdf1 <= cloakRounding) {\n            " + string + " = vec4(vec3(1.0, 0.0, 0.0), 1.0) * (1.0 - smoothstep(cloakRounding * cloakBlur, cloakRounding, sdf1));\n            " + string + " = linear_fog(" + string + ", vertexDistance, FogStart, FogEnd, FogColor);\n            return;\n        }\n        if (sdf2 <= cloakRounding) {\n            " + string + " = vec4(vec3(1.0, 0.0, 0.0), 1.0) * (1.0 - smoothstep(cloakRounding * cloakBlur, cloakRounding, sdf2));\n            " + string + " = linear_fog(" + string + ", vertexDistance, FogStart, FogEnd, FogColor);\n            return;\n        }\n    }\n}\n";
  }

  /** {@code aDZ.buT} (research/src/net/badlion/a/aDZ.java:494-496), verbatim. */
  private static String cloakVertex() {
    return "#version 120\n\nvarying vec2 outTexCoord;\nvarying vec4 colorModulator;\nvarying vec2 lightCoord;\nvarying float vertexDistance;\n\nvoid main() {\n    gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;\n    outTexCoord = gl_MultiTexCoord0.xy;\n    colorModulator = gl_Color;\n    lightCoord = gl_MultiTexCoord1.xy;\n    vertexDistance = length((gl_ModelViewMatrix * gl_Vertex).xyz);\n}\n";
  }

  /** {@code aDZ.buU} (research/src/net/badlion/a/aDZ.java:498-500), verbatim. */
  private static String cloakFragment() {
    return "#version 120\n\nvarying vec2 outTexCoord;\nvarying vec4 colorModulator;\nvarying vec2 lightCoord;\nvarying float vertexDistance;\n\nuniform sampler2D texture;\nuniform sampler2D lightMap;\nuniform float FogStart;\nuniform float FogEnd;\nuniform vec4 FogColor;\n\n" + cloakUniforms() + "\nvec4 linear_fog(vec4 inColor, float vertexDistance, float fogStart, float fogEnd, vec4 fogColor) {\n    if (vertexDistance <= fogStart) {\n        return inColor;\n    }\n    \n    float fogValue = vertexDistance < fogEnd ? smoothstep(fogStart, fogEnd, vertexDistance) : 1.0;\n    return vec4(mix(inColor.rgb, fogColor.rgb, fogValue * fogColor.a), inColor.a);\n}\n\nvoid main() {\n" + cloakEffect() + "    vec4 color = texture2D(texture, outTexCoord) * colorModulator * texture2D(lightMap, (lightCoord + vec2(8.0)) / 256.0);\n    gl_FragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);\n}\n";
  }

  /** {@code aDD.buR} (research/src/net/badlion/a/aDD.java:448-450), verbatim. */
  private static String itemUniforms() {
    return "\nuniform float iTime;\nuniform bool shieldFX;\n\n#define PI 3.1415926538\n#define blur 0.99\n#define timeMul 2.0\n#define boxCount 10.0\n#define height 1.0\n#define verticalStretch 20.0\n\nuniform bool bandanaFX;\n\n#define bandanaRounding 0.05\n#define bandanaBlur 0.95\n#define bandanaTimeMul 2.0\n#define bandanaHeight 1.0\n#define bandanaBoxCount 5.0\n#define bandanaVerticalStretch 5.0\n\nfloat atan2(vec2 vector) {\n    float theta = atan(vector.y / vector.x);\n    if (vector.x > 0.0) {\n        return theta;\n    }\n    if (vector.y >= 0.0) {\n        return theta + PI;\n    }\n     return theta - PI;\n    \n    return atan(vector.y / vector.x);\n}\n\nfloat sdfRoundedBox(vec2 uv, vec2 mid, vec2 dimensions, float rounding) {\n    vec2 offset = abs(mid - uv);\n    dimensions -= rounding * 2.0;\n    vec2 dif = offset - (dimensions * 0.5);\n    return length(max(dif, 0.0));\n}\n";
  }

  /** {@code aDD.hl} (research/src/net/badlion/a/aDD.java:452-455), verbatim. */
  private static String itemEffect() {
    String string = "gl_FragColor"; // bl = true: the #version 120 variant
    return "    if (shieldFX) {\n        vec2 uv = outTexCoord;\n        uv.y *= 0.5;\n        vec2 mid = vec2(0.25, 0.25);\n        vec2 vec = mid - uv;\n        float theta = atan2(vec);\n        float x = ((theta + PI) * 0.5) / PI;\n        float y = (0.25 - length(vec)) * 4.0;\n        float inverseX = abs(vec.x);\n        \n        if (y > 0.0) {\n            float rounding = 0.1;\n            vec2 uv2 = vec2(x,y);\n            uv2 *= vec2(boxCount, verticalStretch);\n            uv2.x = fract(uv2.x);\n            if (uv2.y < height) {\n                uv2.y = fract(uv2.y);\n            }\n            \n            float time = fract(iTime * timeMul);\n            \n            float y = min(time * 2.0, 1.0) / 2.0;\n            float x = max(time * 2.0 - 1.0, 0.0) / 2.0;\n            \n            float sdf1 = sdfRoundedBox(uv2, vec2(0.25 + x, 0.25 + y), vec2(0.5), rounding);\n            float sdf2 = sdfRoundedBox(uv2, vec2(0.75 - x, 0.75 - y), vec2(0.5), rounding);\n            \n            if (sdf1 <= rounding) {\n                " + string + " = vec4(vec3(1.0, 0.0, 0.0), 1.0) * (1.0 - smoothstep(rounding * blur, rounding, sdf1));\n                " + string + " = linear_fog(" + string + ", vertexDistance, FogStart, FogEnd, FogColor);\n                return;\n            }\n            if (sdf2 <= rounding) {\n                " + string + " = vec4(vec3(1.0, 0.0, 0.0), 1.0) * (1.0 - smoothstep(rounding * blur, rounding, sdf2));\n                " + string + " = linear_fog(" + string + ", vertexDistance, FogStart, FogEnd, FogColor);\n                return;\n            }\n        }\n    }\n    if (bandanaFX) {\n        vec2 uv = outTexCoord;\n        \n        float dif = min(0.6, uv.y);\n        float units = min(floor(dif / 0.15), 3.0);\n        \n        vec2 mid = vec2(0.5, 0.075 + units * 0.15);\n        vec2 dimensions = vec2(1.0 / 3.0, 0.15);\n        float halfHeight = dimensions.y / 2.0;\n        float bot = mid.y - halfHeight;\n        float right = mid.x + dimensions.x / 2.0;\n        \n        float sdf = sdfRoundedBox(uv, mid, dimensions, 0.0);\n        \n        if (sdf <= 0.0) {\n            float yDif = (halfHeight - abs(mid.y - uv.y)) / halfHeight;\n            float xDif = (right - uv.x) / dimensions.x;\n            \n            vec2 uv2 = vec2(xDif, yDif);\n            \n            uv2 *= vec2(bandanaBoxCount, bandanaVerticalStretch);\n            uv2.x = fract(uv2.x);\n            if (uv2.y < bandanaHeight) {\n                uv2.y = fract(uv2.y);\n            }\n            \n            float time = fract(iTime * bandanaTimeMul);\n            \n            float y = min(time * 2.0, 1.0) / 2.0;\n            float x = max(time * 2.0 - 1.0, 0.0) / 2.0;\n            \n            float sdf1 = sdfRoundedBox(uv2, vec2(0.25 + x, 0.25 + y), vec2(0.5), bandanaRounding);\n            float sdf2 = sdfRoundedBox(uv2, vec2(0.75 - x, 0.75 - y), vec2(0.5), bandanaRounding);\n            \n            if (sdf1 <= bandanaRounding) {\n                " + string + " = vec4(vec3(1.0, 0.0, 0.0), 1.0) * (1.0 - smoothstep(bandanaRounding * bandanaBlur, bandanaRounding, sdf1));\n                " + string + " = linear_fog(" + string + ", vertexDistance, FogStart, FogEnd, FogColor);\n                return;\n            }\n            if (sdf2 <= bandanaRounding) {\n                " + string + " = vec4(vec3(1.0, 0.0, 0.0), 1.0) * (1.0 - smoothstep(bandanaRounding * bandanaBlur, bandanaRounding, sdf2));\n                " + string + " = linear_fog(" + string + ", vertexDistance, FogStart, FogEnd, FogColor);\n                return;\n            }\n        }\n    }\n";
  }

  /** {@code aDD.buT} (research/src/net/badlion/a/aDD.java:488-490), verbatim. */
  private static String itemVertex() {
    return "#version 120\n\nvarying vec2 outTexCoord;\nvarying vec4 colorModulator;\nvarying vec2 lightCoord;\nvarying float vertexDistance;\n\nvoid main() {\n    gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;\n    outTexCoord = gl_MultiTexCoord0.xy;\n    colorModulator = gl_Color;\n    lightCoord = gl_MultiTexCoord1.xy;\n    vertexDistance = length((gl_ModelViewMatrix * gl_Vertex).xyz);\n}\n";
  }

  /** {@code aDD.buU} (research/src/net/badlion/a/aDD.java:492-494), verbatim. */
  private static String itemFragment() {
    return "#version 120\n\nvarying vec2 outTexCoord;\nvarying vec4 colorModulator;\nvarying vec2 lightCoord;\nvarying float vertexDistance;\n\nuniform sampler2D texture;\nuniform sampler2D lightMap;\nuniform float FogStart;\nuniform float FogEnd;\nuniform vec4 FogColor;\n\n" + itemUniforms() + "\nvec4 linear_fog(vec4 inColor, float vertexDistance, float fogStart, float fogEnd, vec4 fogColor) {\n    if (vertexDistance <= fogStart) {\n        return inColor;\n    }\n    \n    float fogValue = vertexDistance < fogEnd ? smoothstep(fogStart, fogEnd, vertexDistance) : 1.0;\n    return vec4(mix(inColor.rgb, fogColor.rgb, fogValue * fogColor.a), inColor.a);\n}\n\nvoid main() {\n" + itemEffect() + "    vec4 color = texture2D(texture, outTexCoord) * colorModulator * texture2D(lightMap, (lightCoord + vec2(8.0)) / 256.0);\n    gl_FragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);\n}\n";
  }
}
