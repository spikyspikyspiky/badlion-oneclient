package blcosmetics.emote;

import blcosmetics.BadlionCosmetics;
import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * The emote skinning program {@code er_2} (research/src/net/badlion/a/er_2.java:24-102). On macOS 1.8.9 Badlion compiles
 * the {@code #version 120} variant with its own {@code mat3 inverse} ({@code aNC.bHi}, aNC.java:77), which is not a
 * correct inverse: the per-face shading of an emoting body changes with the camera, exactly as in Badlion on a Mac. The
 * sources are copied verbatim; other systems get the {@code #version 150} variant with GLSL's own {@code inverse}.
 */
final class SkinShader {
  private static final boolean MAC = System.getProperty("os.name", "").toLowerCase().contains("mac");
  /** {@code aF.cGa}, {@code aF.cGb}: constants set in the EntityRenderer constructor (bfk.java:156-157). */
  private static final float[] LIGHT0 = {0.2f, 1.0f, -0.7f}, LIGHT1 = {-0.2f, 1.0f, 0.7f};
  private static final FloatBuffer PROJECTION = BufferUtils.createFloatBuffer(16), MODELVIEW = BufferUtils.createFloatBuffer(16);

  /**
   * Takes the current GL matrices once per player draw (A4-L7); every mesh of that draw uses them, as Badlion's meshes
   * use its mirrored matrices ({@code aF}) instead of querying GL per mesh. Stage 21: in the entity pass from
   * {@link blcosmetics.render.Modelview} (the modelview followed on the CPU, the projection read once a pass), so no
   * glGet per emoting player; read from GL elsewhere.
   */
  static void captureMatrices() {
    if (blcosmetics.render.Modelview.copy(SCRATCH) && blcosmetics.render.Modelview.projection(SCRATCH_P)) {
      if (blcosmetics.render.RenderFlags.checkModelview) blcosmetics.render.Modelview.check(SCRATCH);
      MODELVIEW.clear();
      MODELVIEW.put(SCRATCH).flip();
      PROJECTION.clear();
      PROJECTION.put(SCRATCH_P).flip();
      return;
    }
    PROJECTION.clear();
    GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION);
    MODELVIEW.clear();
    GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODELVIEW);
  }

  private static final float[] SCRATCH = new float[16], SCRATCH_P = new float[16];

  final int program;
  private final int projection, modelView, joints, fogStart, fogEnd, fogColor, light0, light1, lightCoords, enchant,
      enchantOffsets, armorColor, hasOverlay;

  private static SkinShader instance;
  private static boolean failed;

  /** The program, built on first use; null if it didn't compile (logged once). */
  static SkinShader get() {
    if (instance == null && !failed) {
      try {
        instance = new SkinShader();
      } catch (RuntimeException e) {
        failed = true;
        BadlionCosmetics.LOG.warn("Emote shader failed: {}", e.getMessage());
      }
    }
    return instance;
  }

  private SkinShader() {
    // er_2.java:27-28: #version 150 unless macOS (before 1.17) or no GL 3.2.
    boolean glsl150 = !MAC && gl32();
    int vs = compile(GL20.GL_VERTEX_SHADER, vertex(glsl150)), fs = compile(GL20.GL_FRAGMENT_SHADER, fragment(glsl150));
    program = GL20.glCreateProgram();
    GL20.glAttachShader(program, vs);
    GL20.glAttachShader(program, fs);
    GL20.glBindAttribLocation(program, 0, "position");
    GL20.glBindAttribLocation(program, 1, "normal");
    GL20.glBindAttribLocation(program, 2, "texCoord");
    GL20.glBindAttribLocation(program, 3, "jointIndices");
    GL20.glBindAttribLocation(program, 4, "jointWeights");
    GL20.glLinkProgram(program);
    if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) throw new RuntimeException("link: " + GL20.glGetProgramInfoLog(program, 2048));
    projection = GL20.glGetUniformLocation(program, "projectionMatrix");
    modelView = GL20.glGetUniformLocation(program, "modelViewMatrix");
    joints = GL20.glGetUniformLocation(program, "jointMatrix");
    fogStart = GL20.glGetUniformLocation(program, "FogStart");
    fogEnd = GL20.glGetUniformLocation(program, "FogEnd");
    fogColor = GL20.glGetUniformLocation(program, "FogColor");
    light0 = GL20.glGetUniformLocation(program, "lightDirection0");
    light1 = GL20.glGetUniformLocation(program, "lightDirection1");
    lightCoords = GL20.glGetUniformLocation(program, "lightMapCoords");
    enchant = GL20.glGetUniformLocation(program, "enchantOverlay");
    enchantOffsets = GL20.glGetUniformLocation(program, "enchantOffsets");
    armorColor = GL20.glGetUniformLocation(program, "ArmorColor");
    hasOverlay = GL20.glGetUniformLocation(program, "HasOverlay");
    GL20.glUseProgram(program);
    GL20.glUniform1i(GL20.glGetUniformLocation(program, "textureSampler"), 0);
    GL20.glUniform1i(GL20.glGetUniformLocation(program, "lightSampler"), 1);
    GL20.glUniform1i(GL20.glGetUniformLocation(program, "OverlayTexture"), 4);
    GL20.glUseProgram(0);
  }

  /** {@code aPE.aeD()}: the context is OpenGL 3.2 or newer. */
  private static boolean gl32() {
    String v = GL11.glGetString(GL11.GL_VERSION);
    try {
      String[] p = v.split("[. ]");
      int major = Integer.parseInt(p[0]), minor = Integer.parseInt(p[1]);
      return major > 3 || major == 3 && minor >= 2;
    } catch (RuntimeException unreadable) {
      return false;
    }
  }

  private static int compile(int type, String src) {
    int s = GL20.glCreateShader(type);
    GL20.glShaderSource(s, src);
    GL20.glCompileShader(s);
    if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0) throw new RuntimeException("compile: " + GL20.glGetShaderInfoLog(s, 2048));
    return s;
  }

  /**
   * {@code er_2.a(eq_2, em_2)} (er_2.java:60-90): matrices (captured once per player by {@link #captureMatrices}), joints, fog, lights, lightmap
   * coordinate, colour and glint fields.
   */
  void uniforms(ModelConfig.Mesh mesh, FloatBuffer jointMatrices, int light) {
    PROJECTION.rewind();
    GL20.glUniformMatrix4(projection, false, PROJECTION);
    MODELVIEW.rewind();
    GL20.glUniformMatrix4(modelView, false, MODELVIEW);
    GL20.glUniformMatrix4(joints, false, jointMatrices);
    // FogStart = VR.adD() (fog on) ? GlStateManager fog start : 20000; OP.aEl (a container screen) pushes it out too.
    boolean container = Minecraft.getInstance().screen instanceof InventoryMenuScreen;
    boolean fog = blcosmetics.render.GlMirror.fog && !container;
    GL20.glUniform1f(fogStart, fog ? blcosmetics.render.GlMirror.fogStart : 20000.0f);
    GL20.glUniform1f(fogEnd, blcosmetics.render.GlMirror.fogEnd);
    float[] fc = blcosmetics.render.GlMirror.fogColor();
    GL20.glUniform4f(fogColor, fc[0], fc[1], fc[2], fc[3]);
    GL20.glUniform3f(light0, LIGHT0[0], LIGHT0[1], LIGHT0[2]);
    GL20.glUniform3f(light1, LIGHT1[0], LIGHT1[1], LIGHT1[2]);
    GL20.glUniform2i(lightCoords, light % 65536, light / 65536);
    GL20.glUniform1i(hasOverlay, mesh != null && mesh.overlay == null ? 0 : 1);
    if (mesh != null) {
      int c = mesh.color;
      GL20.glUniform4f(armorColor, (c >> 16 & 0xFF) / 255.0f, (c >> 8 & 0xFF) / 255.0f, (c & 0xFF) / 255.0f, mesh.alpha);
      GL20.glUniform1i(enchant, mesh.glint ? 1 : 0);
      GL20.glUniform2f(enchantOffsets, mesh.glintU, mesh.glintV);
    } else {
      GL20.glUniform1i(enchant, 0);
      GL20.glUniform2f(enchantOffsets, 0.0f, 0.0f);
    }
  }

  // ---- er_2.C / er_2.D, verbatim ----

  private static String vertex(boolean bl) {
    return (bl ? "#version 150\n" : "#version 120\n") + "const int MAX_JOINTS = 20;\nconst int MAX_WEIGHTS = 4;\n\n" + (bl ? "in" : "attribute") + " vec4 position;\n" + (bl ? "in" : "attribute") + " vec3 normal;\n" + (bl ? "in" : "attribute") + " vec2 texCoord;\n" + (bl ? "in" : "attribute") + " vec4 jointIndices;\n" + (bl ? "in" : "attribute") + " vec4 jointWeights;\n\n" + (bl ? "out" : "varying") + " vec3 outNormal;\n" + (bl ? "out" : "varying") + " vec2 outTexCoord;\n" + (bl ? "out" : "varying") + " float vertexDistance;\n\nuniform mat4 projectionMatrix;\nuniform mat4 modelViewMatrix;\nuniform mat4 jointMatrix[MAX_JOINTS];\n\n" + (!bl ? INVERSE_120 : "") + "\n\nvoid main()\n{\n\n    vec4 resultVertex = vec4(0.0);\n    vec3 resultNormal = vec3(0.0);\n\n    int count = 0;\n\n    for (int w = 0; w < MAX_WEIGHTS; w++)\n    {\n        float weight = jointWeights[w];\n\n        if (weight > 0)\n        {\n            int index = int(jointIndices[w]);\n            mat4 matrix = jointMatrix[index];\n            resultVertex += matrix * vec4(position.xyz, 1.0) * weight;\n\n            resultNormal += mat3(matrix) * normal * weight;\n            count++;\n        }\n    }\n\n    if (count == 0) {\n        resultVertex = vec4(position.xyz, 1.0);\n        resultNormal = normal;\n    }\n\n    outNormal = transpose(inverse(mat3(modelViewMatrix))) * resultNormal;\n    outTexCoord = texCoord;\n    vertexDistance = length((modelViewMatrix * position).xyz);\n\n    gl_Position = projectionMatrix * modelViewMatrix * resultVertex;\n}";
  }

  private static String fragment(boolean bl) {
    return (bl ? "#version 150\n" : "#version 120\n") + "\n#define MINECRAFT_LIGHT_POWER   (0.6)\n#define MINECRAFT_AMBIENT_LIGHT (0.4)\n\n" + (bl ? "in" : "varying") + " vec3 outNormal;\n" + (bl ? "in" : "varying") + " vec2 outTexCoord;\n" + (bl ? "in" : "varying") + " float vertexDistance;\n\n" + (bl ? "out vec4 fragColor;\n" : "\n") + "\nuniform sampler2D textureSampler;\nuniform sampler2D lightSampler;\nuniform vec3 lightDirection0;\nuniform vec3 lightDirection1;\nuniform ivec2 lightMapCoords;\nuniform bool enchantOverlay;\nuniform vec2 enchantOffsets;\nuniform float FogStart;\nuniform float FogEnd;\nuniform vec4 FogColor;\nuniform vec4 ArmorColor;\nuniform sampler2D OverlayTexture;\nuniform bool HasOverlay;\n\nvec4 linear_fog(vec4 inColor, float vertexDistance, float fogStart, float fogEnd, vec4 fogColor) {\n    if (vertexDistance <= fogStart) {\n        return inColor;\n    }\n\n    float fogValue = vertexDistance < fogEnd ? smoothstep(fogStart, fogEnd, vertexDistance) : 1.0;\n    return vec4(mix(inColor.rgb, fogColor.rgb, fogValue * fogColor.a), inColor.a);\n}\n\n\nvec4 minecraft_sample_lightmap(sampler2D lightMap, ivec2 uv) {\n    return " + (bl ? "texture" : "texture2D") + "(lightMap, clamp(uv / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));\n}\n\nvec4 minecraft_mix_light(vec3 lightDir0, vec3 lightDir1, vec3 normal, vec4 color) {\n    lightDir0 = normalize(lightDir0);\n    lightDir1 = normalize(lightDir1);\n    float light0 = max(0.0, dot(lightDir0, normal));\n    float light1 = max(0.0, dot(lightDir1, normal));\n    float lightAccum = min(1.0, (light0 + light1) * MINECRAFT_LIGHT_POWER + MINECRAFT_AMBIENT_LIGHT);\n    return vec4(color.rgb * lightAccum, color.a);\n}\n\nvoid main()\n{\n    if (enchantOverlay) {\n        vec4 color = " + (bl ? "texture" : "texture2D") + "(textureSampler, (outTexCoord + enchantOffsets) / 5.0).rgba;\n        if (color.a == 0.0) {\n            discard;\n        }\n\n        if (HasOverlay) {\n            vec4 overlayTexture = " + (bl ? "texture" : "texture2D") + "(OverlayTexture, outTexCoord);\n            color = mix(color, overlayTexture, overlayTexture.a);\n        }\n\n" + (bl ? "fragColor" : "gl_FragColor") + " = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);\n    } else {\n        vec4 color = " + (bl ? "texture" : "texture2D") + "(textureSampler, outTexCoord).rgba * ArmorColor;\n        if (color.a == 0.0) {\n            discard;\n        }\n\n        if (HasOverlay) {\n            vec4 overlayTexture = " + (bl ? "texture" : "texture2D") + "(OverlayTexture, outTexCoord);\n            color = mix(color, overlayTexture, overlayTexture.a);\n        }\n\n        vec4 lightMapColor = minecraft_sample_lightmap(lightSampler, lightMapCoords);\n        color = lightMapColor * minecraft_mix_light(lightDirection0, lightDirection1, normalize(outNormal), color);\n" + (bl ? "fragColor" : "gl_FragColor") + " = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);\n    }\n}";
  }

  /** {@code aNC.bHi()} (aNC.java:76-78), verbatim. */
  private static final String INVERSE_120 = "mat3 inverse(mat3 m) {\n    float a = m[1].y * m[2].z - m[1].z * m[2].y;\n    float b = m[1].x * m[2].z - m[1].z * m[2].x;\n    float c = m[1].x * m[2].y - m[1].y * m[2].x;\n    float d = m[0].y * m[2].z - m[0].z * m[2].y;\n    float e = m[0].x * m[2].z - m[0].z * m[2].x;\n    float f = m[0].x * m[2].y - m[0].y * m[2].x;\n    float g = m[0].y * m[1].z - m[0].z * m[1].y;\n    float h = m[0].x * m[1].z - m[0].z * m[1].x;\n    float i = m[0].x * m[1].y - m[0].y * m[1].x;\n    float det = a * i - b * h + c * g;\n    det = 1.0 / det;\n    return mat3(\n        vec3(m[1].y * i - m[2].y * h, m[0].y * i - m[2].y * g, m[0].y * h - m[1].y * g) * det,\n        vec3(m[2].x * h - m[1].x * i, m[0].x * i - m[2].x * g, m[1].x * g - m[0].x * h) * det,\n        vec3(m[1].x * m[2].y - m[2].x * m[1].y, m[2].x * m[0].y - m[0].x * m[2].y, m[0].x * m[1].y - m[1].x * m[0].y) * det\n    );\n}\n";
}
