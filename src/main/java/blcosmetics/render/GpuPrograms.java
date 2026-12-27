package blcosmetics.render;

import blcosmetics.BadlionCosmetics;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * Vertex-only GLSL 1.20 programs for the stage 19 GPU paths: the fragment stage stays fixed function (texturing, the
 * lightmap on unit 1, fog, the alpha test and blending as GL state sets them), so a program only replaces the vertex
 * transform the CPU did. Render thread.
 */
public final class GpuPrograms {
  private GpuPrograms() {}

  public static final int GL_CURRENT_PROGRAM = 0x8B8D;

  /**
   * Compiles and links {@code source} with {@code attributes[i]} bound to location {@code i}; 0 when that fails (the
   * reason logged as {@code name}'s warning), so the caller keeps its CPU path for the session.
   */
  public static int link(String name, String source, String... attributes) {
    try {
      String version = GL11.glGetString(GL20.GL_SHADING_LANGUAGE_VERSION);
      if (version == null || version.isBlank()) return failed(name, "no GLSL");
      int shader = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
      if (shader == 0) return failed(name, "no vertex shader");
      GL20.glShaderSource(shader, source);
      GL20.glCompileShader(shader);
      if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
        String log = GL20.glGetShaderInfoLog(shader, 2048);
        GL20.glDeleteShader(shader);
        return failed(name, "compile: " + log);
      }
      int program = GL20.glCreateProgram();
      GL20.glAttachShader(program, shader);
      for (int i = 0; i < attributes.length; i++) GL20.glBindAttribLocation(program, i, attributes[i]);
      GL20.glLinkProgram(program);
      GL20.glDeleteShader(shader);
      if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
        String log = GL20.glGetProgramInfoLog(program, 2048);
        GL20.glDeleteProgram(program);
        return failed(name, "link: " + log);
      }
      BadlionCosmetics.LOG.info("Badlion {} on the GPU (GLSL {})", name, version);
      return program;
    } catch (RuntimeException | LinkageError e) {
      return failed(name, e.toString());
    }
  }

  private static int failed(String name, String why) {
    BadlionCosmetics.LOG.warn("Badlion {} on the CPU: {}", name, why.strip());
    return 0;
  }
}
