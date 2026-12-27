package blcosmetics.emote;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;

/**
 * One emote mesh on the GPU, {@code em_2} (research/src/net/badlion/a/em_2.java): one buffer holding positions (vec4),
 * normals (vec3), uvs (vec2), joint indices (ivec4 read as floats) and weights (vec4), an index buffer 0..n-1, and
 * Badlion's GPU-skinned draw {@code e(eq_2)} (em_2.java:286-301). Badlion keeps the attribute pointers in a VAO; this
 * sets them per draw and turns them off after, which draws the same.
 */
final class SkinnedMesh {
  final String name;
  final Bobj.Armature armature;
  private Bobj.Arrays4 arrays;
  private final int count;
  private int vbo, ibo;
  private long normalOffset, uvOffset, jointOffset, weightOffset;
  private final FloatBuffer jointMatrices = BufferUtils.createFloatBuffer(320);

  SkinnedMesh(String name, Bobj.Arrays4 arrays) {
    this.name = name;
    this.arrays = arrays;
    this.armature = arrays.armature();
    armature.init();
    this.count = arrays.indices().length;
  }

  /** Deletes the buffers (switched off; render thread). The mesh is dropped with its {@link EmoteModels} after this. */
  void release() {
    if (vbo != 0) GL15.glDeleteBuffers(vbo);
    if (ibo != 0) GL15.glDeleteBuffers(ibo);
    vbo = ibo = 0;
  }

  /** {@code jW()}: uploads once, then the CPU arrays are dropped ({@code pb.free()}). */
  private void upload() {
    Bobj.Arrays4 a = arrays;
    int bytes = (a.positions().length + a.normals().length + a.uvs().length + a.joints().length + a.weights().length) * 4;
    ByteBuffer data = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    data.asFloatBuffer().put(a.positions());
    normalOffset = a.positions().length * 4L;
    data.position((int) normalOffset);
    data.asFloatBuffer().put(a.normals());
    uvOffset = normalOffset + a.normals().length * 4L;
    data.position((int) uvOffset);
    data.asFloatBuffer().put(a.uvs());
    jointOffset = uvOffset + a.uvs().length * 4L;
    data.position((int) jointOffset);
    data.asIntBuffer().put(a.joints());
    weightOffset = jointOffset + a.joints().length * 4L;
    data.position((int) weightOffset);
    data.asFloatBuffer().put(a.weights());
    data.position(0);
    vbo = GL15.glGenBuffers();
    GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
    GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
    IntBuffer idx = BufferUtils.createIntBuffer(a.indices().length);
    idx.put(a.indices()).flip();
    ibo = GL15.glGenBuffers();
    GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, ibo);
    GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, idx, GL15.GL_STATIC_DRAW);
    GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0); // the bindings the guarded path started from (GlGuard)
    GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
    arrays = null;
  }

  /**
   * {@code a(eq_2)} -> {@code ka()} (bind the texture on the current unit) -> {@code e(eq_2)}: the lightmap stays on unit 1
   * (vanilla's entity pass has it bound), the leather overlay on unit 4, the program, uniforms, blend and depth on,
   * colour white, one {@code glDrawElements}. Runs inside {@link blcosmetics.render.GlGuard} ({@code EmoteController.render}):
   * the program before it is none (an inherited one is unbound by the guard and put back after the path), as are the
   * vertex array and buffers, and generic arrays 0-4 start off, so the pointers set here go into the default vertex
   * array and the arrays are off again after (stage 20: it used to end on program 0 whatever was bound before).
   */
  void draw(ModelConfig.Mesh mesh, EmoteTextures textures, int light) {
    if (mesh == null || !mesh.visible) return;
    SkinShader shader = SkinShader.get();
    if (shader == null) return;
    if (vbo == 0) upload();
    textures.bind(mesh.texture);
    if (mesh.overlay != null) { // eq_2.kb(): unit 4
      GlStateManager.activeTexture(GL13.GL_TEXTURE4);
      textures.bind(mesh.overlay);
      GlStateManager.activeTexture(GL13.GL_TEXTURE0);
    }
    GL20.glUseProgram(shader.program);
    jointMatrices.clear();
    Mat4[] skin = armature.skin;
    for (int i = 0; i < skin.length; ++i) if (skin[i] != null) skin[i].get(i * 16, jointMatrices);
    jointMatrices.limit(skin.length * 16);
    shader.uniforms(mesh, jointMatrices, light);
    GlStateManager.enableBlend();
    GlStateManager.enableDepthTest();
    GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
    GL20.glEnableVertexAttribArray(0);
    GL20.glVertexAttribPointer(0, 4, GL11.GL_FLOAT, false, 16, 0L);
    GL20.glEnableVertexAttribArray(1);
    GL20.glVertexAttribPointer(1, 3, GL11.GL_FLOAT, false, 12, normalOffset);
    GL20.glEnableVertexAttribArray(2);
    GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, 8, uvOffset);
    GL20.glEnableVertexAttribArray(3);
    GL20.glVertexAttribPointer(3, 4, GL11.GL_INT, false, 16, jointOffset);
    GL20.glEnableVertexAttribArray(4);
    GL20.glVertexAttribPointer(4, 4, GL11.GL_FLOAT, false, 16, weightOffset);
    GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, ibo);
    GL11.glDrawElements(GL11.GL_TRIANGLES, count, GL11.GL_UNSIGNED_INT, 0L);
    for (int i = 0; i <= 4; i++) GL20.glDisableVertexAttribArray(i);
    GL20.glUseProgram(0); // the previous program: none, inside the guard; the caller unbinds the buffers (EmoteController.drawMeshes)
  }
}
