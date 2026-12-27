package blcosmetics.render.md5;

import blcosmetics.render.md5.Md5Math.Quat;
import blcosmetics.render.md5.Md5Math.Vec3;
import blcosmetics.render.md5.Md5Mesh.Joint;
import blcosmetics.render.md5.Md5Mesh.SubMesh;
import blcosmetics.render.GlBuffers;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.BitSet;
import java.util.OptionalInt;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

/**
 * One wearer's skinned copy of one {@link Md5Mesh}: {@code aht_0} (research/src/net/badlion/a/aht_0.java:70-578) on its
 * no-shader path, with {@code ahu_0}'s per-sub-mesh buffers. It owns the current {@link Md5Playback}, the 0.2 s blend
 * when a driver switches animation, and the hidden-joint set. Vertices are skinned once each, only when the pose changed
 * ({@code dW} returns a dirty flag), and sent to a vertex buffer drawn with {@code glDrawElements} from the mesh's element
 * buffer, as Badlion streams the same interleaved data into a VBO (with {@code glBufferSubData}).
 *
 * <p>Badlion skins on the GPU with its {@code #version 150} shader when one compiles ({@code ahs_0.byq}); the skinned
 * result is the same, so the CPU path is kept here.
 */
public final class Md5Instance {
  /** {@code ahu_0}: one sub-mesh's skinned vertices and its interleaved position/normal/texcoord buffer. */
  private static final class Buffers {
    final SubMesh sub;
    /**
     * 8 floats per vertex: x y z ({@code byI()}, each {@code ahv_0.position}), nx ny nz ({@code byK()}), u v; the layout
     * {@code aht_0.a(ahu_0)} writes (stride 32). Skinned in place, copied to {@link #data} in one bulk put per upload.
     */
    final float[] vertices;
    /** The joint-space normals {@code ahv_0.awk}, 3 floats per vertex. */
    final float[] awk;
    final FloatBuffer data;
    /** {@link #data} as a GL vertex buffer (stage 17), sent again when {@code dirty}. */
    final GlBuffers.Buffer vertexBuffer = GlBuffers.of(this);
    boolean dirty = true;
    /** {@code cBf}: uploaded at least once. */
    boolean uploaded;

    Buffers(SubMesh sub) {
      this.sub = sub;
      int n = sub.vertexCount();
      vertices = new float[n * 8];
      awk = new float[n * 3];
      for (int v = 0; v < n; v++) {
        vertices[v * 8 + 6] = sub.u[v];
        vertices[v * 8 + 7] = sub.v[v];
      }
      data = ByteBuffer.allocateDirect(n * 8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    /** {@link #vertices} into {@link #data} (position 0, limit at the end), to be sent to the vertex buffer. */
    void vertices() {
      data.clear();
      data.put(vertices);
      data.flip();
      dirty = true;
    }
  }

  private final Md5Mesh mesh;
  private final Buffers[] cAH;
  private float transitionTime;
  private float cAT;
  private Joint[] cAU;
  private Joint[] cAV;
  private boolean cAW;
  private int cuC;
  private Md5Playback cAX;
  private final BitSet cAY = new BitSet();
  private final Vec3 t1 = new Vec3(), t2 = new Vec3(), t3 = new Vec3();
  /**
   * Per joint of the pose being skinned: its rotation as {@link Quat#factors} (9 floats), its position (3) and whether
   * it is hidden; filled once per skin pass ({@link #skinAll}) instead of per weight (stage 17).
   */
  private float[] jointRot = new float[0], jointPos = new float[0];
  private boolean[] jointHidden = new boolean[0];
  /**
   * Whether the draw under way can read normals ({@link #normalsRead}): GL lighting on, or a program bound. Without
   * either, fixed function ignores the normal array, so skinning leaves the normals as they were ({@code normalsStale})
   * and a later draw that reads them skins them from the same joint factors first (stage 17).
   */
  private boolean normals = true, normalsStale;

  /** {@code new aht_0(ahs_0)} then {@code init(0)}, as {@code adg_0.btV} creates one. */
  public Md5Instance(Md5Mesh mesh) {
    this.mesh = mesh;
    cAH = new Buffers[mesh.subMeshes.length];
    for (int i = 0; i < cAH.length; i++) cAH[i] = new Buffers(mesh.subMeshes[i]);
    init(0);
  }

  /** {@code init(int)}: the cape's main sub-mesh index, then the bind pose, normals and indices of every sub-mesh. */
  private void init(int n2) {
    cuC = n2;
    for (Buffers b : cAH) {
      Vec3[] positions = bindPose(b);
      initNormals(b, positions);
    }
  }

  /** {@code ahs_0.a(ahu_0, joints)} (ahs_0.java:112-133): bind-pose positions from the mesh's joints. */
  private Vec3[] bindPose(Buffers b) {
    SubMesh s = b.sub;
    Vec3[] positions = new Vec3[s.vertexCount()];
    for (int v = 0; v < s.vertexCount(); v++) {
      Vec3 p = positions[v] = new Vec3();
      for (int k = 0; k < s.weightCount[v]; k++) {
        int w = s.weightStart[v] + k;
        Joint j = mesh.joints[s.weightJoint[w]];
        Vec3 r = j.quat.rotate(s.weightPos[w], t1.zero());
        p.add(j.pos.add(r, t2.zero()).mul(s.weightBias[w]));
      }
      b.vertices[v * 8] = p.x;
      b.vertices[v * 8 + 1] = p.y;
      b.vertices[v * 8 + 2] = p.z;
    }
    return positions;
  }

  /**
   * {@code aht_0.b(ahu_0)} (aht_0.java:454-489): per-vertex normals as the sum of the face normals
   * {@code (c - a) x (b - a)}, normalized, then carried into joint space as {@code awk} (each weight's bind rotation
   * applied to the normal, weighted).
   */
  private void initNormals(Buffers b, Vec3[] positions) {
    SubMesh s = b.sub;
    int[] tris = s.tris;
    Vec3[] sum = new Vec3[s.vertexCount()];
    for (int v = 0; v < sum.length; v++) sum[v] = new Vec3();
    for (int t = 0; t < tris.length; t += 3) {
      Vec3 a = positions[tris[t]], bb = positions[tris[t + 1]], c = positions[tris[t + 2]];
      Vec3 n = c.sub(a, t1.zero()).cross(bb.sub(a, t2.zero()), t3.zero());
      sum[tris[t]].add(n);
      sum[tris[t + 1]].add(n);
      sum[tris[t + 2]].add(n);
    }
    for (int v = 0; v < s.vertexCount(); v++) {
      Vec3 normal = sum[v].normalize(new Vec3());
      b.vertices[v * 8 + 3] = normal.x;
      b.vertices[v * 8 + 4] = normal.y;
      b.vertices[v * 8 + 5] = normal.z;
      Vec3 awk = new Vec3();
      for (int k = 0; k < s.weightCount[v]; k++) {
        int w = s.weightStart[v] + k;
        Joint j = mesh.joints[s.weightJoint[w]];
        awk.add(j.quat.rotate(normal, new Vec3()).mul(s.weightBias[w]));
      }
      b.awk[v * 3] = awk.x;
      b.awk[v * 3 + 1] = awk.y;
      b.awk[v * 3 + 2] = awk.z;
    }
  }

  /** {@code a(T)}: the first playback, no blend. */
  private void setPlayback(Md5Playback t) {
    cAX = t;
    dW(1.0e-6f);
  }

  /** {@code a(T, float)}: switch playback, blending from the current pose over {@code f2} seconds. */
  public void transitionTo(Md5Playback t, float f2) {
    if (cAX == null) {
      setPlayback(t);
      return;
    }
    if (cAW) cAV = cAU;
    cAW = true;
    cAT = 0.0f;
    transitionTime = f2;
    cAX = t;
  }

  /**
   * {@code byF().byd().get(i).cAn}: joint {@code i}'s position in the current animation's pose (not the blend), or null
   * when there is no animation or fewer joints ({@code afl_0} reads joint 9 of the cape this way).
   */
  public float[] jointPosition(int i) {
    if (cAX == null) return null;
    Joint[] poses = cAX.poses();
    if (poses == null || poses.length <= i || poses[i] == null || poses[i].pos == null) return null;
    return new float[] {poses[i].pos.x, poses[i].pos.y, poses[i].pos.z};
  }

  /** {@code byF}. */
  public Md5Playback playback() {
    return cAX;
  }

  /** {@code hZ}/{@code ia}: hide or show a joint (its vertices collapse to the origin while hidden). */
  public void hideJoint(int joint, boolean hidden) {
    cAY.set(joint, hidden);
  }

  /**
   * {@code b(float, boolean, aCO)} (aht_0.java:152-188): advance by {@code f2} seconds when {@code animate}, else rewind
   * to the start; then draw every sub-mesh. {@code tint} is the ARGB to tint with, empty for chroma (no tint).
   */
  public void draw(float f2, boolean animate, OptionalInt tint, int light) {
    GlBuffers.drain();
    GlStateManager.pushMatrix();
    try {
      boolean gpu = Md5Gpu.recording();
      if (!gpu) normals = normalsRead();
      boolean bl2 = true;
      if (cAX != null) {
        if (animate) {
          bl2 = dW(f2);
        } else if (cAX.position() != 0.0f) {
          cAX.reset();
          dW(0.0f);
          skinAll(cAX.poses());
        } else {
          bl2 = false;
        }
      }
      if (gpu && gpuFits()) {
        // stage 19: recorded for Md5Gpu's draw after the entity pass, with the pose the CPU skinning would read
        for (Buffers b : cAH) {
          Md5Gpu.record(b.sub, b.awk, jointRot, jointPos, poseJoints, tint, light);
          drawnOnGpu = true;
          recorded(tint);
          if (cAW) continue;
          cAV = byC();
        }
        return;
      }
      if (gpu) normals = normalsRead();
      skinPending();
      bl2 |= sinceGpu();
      bl2 |= freshenNormals();
      for (Buffers b : cAH) {
        if (bl2 || !b.uploaded) {
          b.uploaded = true;
          upload(b);
        }
        drawBuffers(b, tint, light, OptionalInt.empty());
        if (cAW) continue;
        cAV = byC();
      }
    } finally {
      GlStateManager.popMatrix();
    }
  }

  /**
   * {@code a(boolean, boolean, float, aCV)} (aht_0.java:193-225), the MD5 cape: only the main sub-mesh ({@code cuC})
   * unless {@code shoulders}; while sneaking the main sub-mesh is tilted by {@link Md5Playback#dX}. Untinted
   * ({@code aCO.afV}, white).
   */
  public void drawCloak(boolean shoulders, boolean sneaking, float f2, int light, OptionalInt glint) {
    GlBuffers.drain();
    GlStateManager.pushMatrix();
    try {
      boolean gpu = Md5Gpu.recording() && glint.isEmpty();
      if (!gpu) normals = normalsRead();
      boolean bl3 = true;
      // The no-shader path never takes Badlion's "byP() && !byq()" re-upload override (byP is false there).
      if (cAX != null) bl3 = dW(f2);
      if (gpu && gpuFits()) {
        // stage 19 (see draw): the sneak tilt moves the joints only after they were captured, as for the CPU skin
        for (int i = 0; i < cAH.length; i++) {
          if (!shoulders && i != cuC) continue;
          boolean tilt = sneaking && i == cuC && cAX != null;
          if (tilt) cAX.dX(30.0f);
          Md5Gpu.record(cAH[i].sub, cAH[i].awk, jointRot, jointPos, poseJoints, WHITE, light);
          drawnOnGpu = true;
          recorded(WHITE);
          if (tilt) cAX.dX(-30.0f);
        }
        return;
      }
      if (gpu) normals = normalsRead();
      skinPending();
      bl3 |= sinceGpu();
      bl3 |= freshenNormals();
      for (int i = 0; i < cAH.length; i++) {
        Buffers b = cAH[i];
        if (!shoulders && i != cuC) continue;
        boolean tilt = sneaking && i == cuC && cAX != null;
        if (tilt) cAX.dX(30.0f);
        if (bl3 || !b.uploaded) {
          b.uploaded = true;
          upload(b);
        }
        drawBuffers(b, WHITE, light, glint);
        if (tilt) cAX.dX(-30.0f);
      }
    } finally {
      GlStateManager.popMatrix();
    }
  }

  private static final OptionalInt WHITE = OptionalInt.of(0xFFFFFFFF);

  /** {@code aht_0.a(ahu_0)}: write the interleaved vertex data (one bulk copy of the skinned array). */
  private static void upload(Buffers b) {
    b.vertices();
  }


  /**
   * {@code aht_0.a(ahu_0, aCO, aCV)} (aht_0.java:255-321), the no-shader branch: front-face culling around the draw
   * ({@code de(1028)}, back to {@code de(1029)}), the tint unless chroma, texture unit 2 enabled with the entity's light
   * coordinates as its texcoord (no texture is bound there on 1.8.9, so this changes nothing visible), the arrays and
   * {@code glDrawElements} (and the cape's glint), then {@code disableCull} ({@code aek}).
   *
   * <p>The vertices come from a vertex buffer, sent only after the pose changed, and the triangles from an element buffer
   * made once per mesh, as Badlion keeps them in buffers (it streams the vertices with {@code glBufferSubData}); stage 16
   * drew the same arrays from client memory, which Apple's GL copied (and scanned the indices of) on every draw. The
   * bindings go back to none afterwards, as aht_0.java:308-309 restores its cached ones (A3-M3), even if the draw throws,
   * so no later client-array draw reads from these buffers: the path runs inside {@link blcosmetics.render.GlGuard},
   * which started it with no buffer, vertex array, stray client array or other client unit (stage 20: drawn from a
   * dirty state, the arrays went into another mod's vertex array and a stray colour array was read), and puts back
   * whatever another mod had bound.
   */
  private static void drawBuffers(Buffers b, OptionalInt tint, int light, OptionalInt glint) {
    GlStateManager.cullFace(GL11.GL_FRONT);
    if (tint.isPresent()) {
      int c = tint.getAsInt();
      GlStateManager.color4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
    }
    GlStateManager.activeTexture(GLX.GL_TEXTURE2);
    GlStateManager.enableTexture();
    GlStateManager.activeTexture(GLX.GL_TEXTURE0);
    GLX.multiTexCoord2f(GLX.GL_TEXTURE2, light & 0xFFFF, light >> 16);
    try {
      if (GlBuffers.ensure(b.vertexBuffer)) b.dirty = true;
      GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, b.vertexBuffer.id);
      if (b.dirty) {
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, b.data, GL15.GL_DYNAMIC_DRAW);
        b.dirty = false;
      }
      SubMesh s = b.sub;
      boolean fresh = GlBuffers.ensure(s.elements);
      GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, s.elements.id);
      if (fresh) {
        IntBuffer indices = ByteBuffer.allocateDirect(s.tris.length * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
        indices.put(s.tris).flip();
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, indices, GL15.GL_STATIC_DRAW);
      }
      GL11.glVertexPointer(3, GL11.GL_FLOAT, 32, 0L);
      GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
      GL11.glNormalPointer(GL11.GL_FLOAT, 32, 12L);
      GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
      GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 32, 24L);
      GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
      int count = s.tris.length;
      GL11.glDrawElements(GL11.GL_TRIANGLES, count, GL11.GL_UNSIGNED_INT, 0L);
      // aht_0.java:304-307: the cape's glint (aCV.brT), the same elements again under aDW's texture-matrix passes
      if (glint.isPresent()) blcosmetics.render.CosmeticGlint.draw(glint.getAsInt(), () -> GL11.glDrawElements(GL11.GL_TRIANGLES, count, GL11.GL_UNSIGNED_INT, 0L));
    } finally {
      GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
      GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
      GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
      // the bindings the path started from: none (GlGuard; stage 20, no glGet per draw)
      GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
      GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
    }
    GlStateManager.activeTexture(GLX.GL_TEXTURE2);
    GlStateManager.disableTexture();
    GlStateManager.activeTexture(GLX.GL_TEXTURE0);
    GlStateManager.cullFace(GL11.GL_BACK);
    GlStateManager.disableCull();
  }

  /**
   * {@code aht_0.dW} (aht_0.java:323-357): during a blend, interpolate from the blend source to the new playback's
   * (not yet advancing) pose by {@code smoothstep(cAT / transitionTime)} and re-skin; otherwise advance the playback and
   * re-skin when it moved. Returns whether the vertices changed.
   */
  private boolean dW(float f2) {
    if (cAW) {
      Joint[] from = byD(), to = cAX.poses();
      Joint[] blended = new Joint[from.length];
      float f3 = smoothstep(0.0f, 1.0f, cAT / transitionTime);
      for (int i = 0; i < from.length; i++) blended[i] = Joint.blend(from[i], to[i], f3, new Joint());
      cAU = blended;
      skinAll(blended);
      cAT += f2;
      if (cAT >= transitionTime) cAW = false;
      return true;
    }
    if (cAX.step(f2)) {
      skinAll(cAX.poses());
      return true;
    }
    return false;
  }

  /** {@code XH.w}: smoothstep. */
  private static float smoothstep(float f2, float f3, float f4) {
    f4 = Math.max(0.0f, Math.min(1.0f, (f4 - f2) / (f3 - f2)));
    return f4 * f4 * (3.0f - 2.0f * f4);
  }

  /**
   * {@code aht_0.b(ahu_0, poses)} for every sub-mesh: each joint's rotation factors, position and hidden flag once, then
   * {@link #skin} per sub-mesh.
   */
  private void skinAll(Joint[] poses) {
    int n = poses.length;
    if (jointHidden.length < n) {
      jointRot = new float[n * 9];
      jointPos = new float[n * 3];
      jointHidden = new boolean[n];
    }
    for (int i = 0; i < n; i++) {
      Joint j = poses[i];
      j.quat.factors(jointRot, i * 9);
      jointPos[i * 3] = j.pos.x;
      jointPos[i * 3 + 1] = j.pos.y;
      jointPos[i * 3 + 2] = j.pos.z;
      jointHidden[i] = cAY.get(i);
    }
    poseJoints = n;
    pending = true;
    pendingNormals = normals;
  }

  /** Joints in the pose {@link #skinAll} captured last, and whether its vertices still wait for {@link #skinPending}. */
  private int poseJoints;
  private boolean pending, pendingNormals;

  /**
   * The CPU draw's skinning (stage 19: deferred from {@link #skinAll} until a CPU draw needs the vertices, so a pose drawn
   * on the GPU never skins them): every sub-mesh from the captured joints, normals if the draw that captured them read
   * them (as skinning right then did; {@link #freshenNormals} adds them for a later draw that reads them). It doesn't
   * decide the upload: as before, only {@code dW}'s result does, so a pose skinned outside a draw (the first playback,
   * set from {@code configure}) waits for the next pose change to be sent, as Badlion's dirty flag has it.
   */
  private void skinPending() {
    if (!pending) return;
    pending = false;
    // with or without normals as the skin would have been made then (the draw that captured the pose)
    for (Buffers b : cAH) skin(b, poseJoints, pendingNormals);
    normalsStale = !pendingNormals;
  }

  /** Whether a draw went to {@link Md5Gpu} since the CPU last drew: then the vertices are sent again (true once). */
  private boolean sinceGpu() {
    boolean was = drawnOnGpu;
    drawnOnGpu = false;
    return was;
  }

  private boolean drawnOnGpu;

  /** Whether the captured pose can be skinned by {@link Md5Gpu} for every sub-mesh. */
  private boolean gpuFits() {
    if (cAX == null && poseJoints == 0) return false; // never posed: the bind-pose vertices, on the CPU
    for (Buffers b : cAH) if (!Md5Gpu.fits(b.sub, poseJoints, jointHidden)) return false;
    return true;
  }

  /**
   * What the CPU draw ({@link #drawBuffers}) leaves set besides the draw itself, so the state after a recorded draw is
   * the same: the tint as the current colour, culling off with the back face as its mode.
   */
  private static void recorded(OptionalInt tint) {
    if (tint.isPresent()) {
      int c = tint.getAsInt();
      GlStateManager.color4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
    }
    GlStateManager.cullFace(GL11.GL_BACK);
    GlStateManager.disableCull();
  }

  /**
   * Whether this draw can read the normal array: lighting on (mirrored). A program another mod bound (it may read
   * {@code gl_Normal}) is unbound by {@link blcosmetics.render.GlGuard} around every path, so none is bound here.
   */
  private static boolean normalsRead() {
    return blcosmetics.render.GlMirror.lighting;
  }

  /**
   * A draw that reads normals after a skin that skipped them: the normals from the factors that skin used (the joints
   * may have moved since without a re-skin, as the cape's sneak tilt moves them); true when it did (upload again).
   */
  private boolean freshenNormals() {
    if (!normals || !normalsStale) return false;
    for (Buffers b : cAH) skinNormals(b);
    normalsStale = false;
    return true;
  }

  /**
   * {@code aht_0.b(ahu_0, poses)} (aht_0.java:359-393): skin each vertex once, into the vertex array. A weight on a hidden
   * joint resets the position accumulated so far to the origin (later weights still add), as Badlion does. Each product
   * is {@link Quat#rotate}'s, from the same factors, in the same order, so the floats are the same as rotating per weight.
   * {@code joints}: how many joints the pose has (a weight past them fails, as indexing the pose would).
   */
  private void skin(Buffers b, int joints, boolean withNormals) {
    SubMesh s = b.sub;
    float[] out = b.vertices, awk = b.awk, wp = s.weightXyz, bias = s.weightBias, rot = jointRot, pos = jointPos;
    int[] start = s.weightStart, count = s.weightCount, wj = s.weightJoint;
    boolean[] hidden = jointHidden;
    for (int v = 0, nv = s.vertexCount(); v < nv; v++) {
      float px = 0, py = 0, pz = 0, nx = 0, ny = 0, nz = 0;
      float ax = awk[v * 3], ay = awk[v * 3 + 1], az = awk[v * 3 + 2];
      for (int w = start[v], end = w + count[v]; w < end; w++) {
        int joint = wj[w];
        if (joint >= joints) throw new ArrayIndexOutOfBoundsException(joint);
        int r = joint * 9, p = joint * 3;
        float f = bias[w];
        float vx = wp[w * 3], vy = wp[w * 3 + 1], vz = wp[w * 3 + 2];
        if (!hidden[joint]) {
          px += (pos[p] + (rot[r] * vx + (rot[r + 1] * vy + rot[r + 2] * vz))) * f;
          py += (pos[p + 1] + (rot[r + 3] * vx + (rot[r + 4] * vy + rot[r + 5] * vz))) * f;
          pz += (pos[p + 2] + (rot[r + 6] * vx + (rot[r + 7] * vy + rot[r + 8] * vz))) * f;
        } else {
          px = py = pz = 0;
        }
        if (!withNormals) continue;
        nx += (rot[r] * ax + (rot[r + 1] * ay + rot[r + 2] * az)) * f;
        ny += (rot[r + 3] * ax + (rot[r + 4] * ay + rot[r + 5] * az)) * f;
        nz += (rot[r + 6] * ax + (rot[r + 7] * ay + rot[r + 8] * az)) * f;
      }
      int o = v * 8;
      out[o] = px;
      out[o + 1] = py;
      out[o + 2] = pz;
      if (!withNormals) continue;
      out[o + 3] = nx;
      out[o + 4] = ny;
      out[o + 5] = nz;
    }
  }

  /** The normal half of {@link #skin}, from the factors of the last {@link #skinAll}. */
  private void skinNormals(Buffers b) {
    SubMesh s = b.sub;
    float[] out = b.vertices, awk = b.awk, bias = s.weightBias, rot = jointRot;
    int[] start = s.weightStart, count = s.weightCount, wj = s.weightJoint;
    for (int v = 0, nv = s.vertexCount(); v < nv; v++) {
      float nx = 0, ny = 0, nz = 0;
      float ax = awk[v * 3], ay = awk[v * 3 + 1], az = awk[v * 3 + 2];
      for (int w = start[v], end = w + count[v]; w < end; w++) {
        int r = wj[w] * 9;
        float f = bias[w];
        nx += (rot[r] * ax + (rot[r + 1] * ay + rot[r + 2] * az)) * f;
        ny += (rot[r + 3] * ax + (rot[r + 4] * ay + rot[r + 5] * az)) * f;
        nz += (rot[r + 6] * ax + (rot[r + 7] * ay + rot[r + 8] * az)) * f;
      }
      int o = v * 8;
      out[o + 3] = nx;
      out[o + 4] = ny;
      out[o + 5] = nz;
    }
  }

  /** {@code byC}: the pose being drawn. */
  private Joint[] byC() {
    return cAW ? cAU : cAX.poses();
  }

  /** {@code byD}: the blend source. */
  private Joint[] byD() {
    return cAV != null ? cAV : cAX.poses();
  }

  /** Test hook: one vertex's current position and normal (bind pose until a playback is set and stepped). */
  float[] vertex(int sub, int v) {
    return java.util.Arrays.copyOfRange(cAH[sub].vertices, v * 8, v * 8 + 6);
  }

  /** Test hook: skin every sub-mesh to {@code poses}. */
  void skinForTest(Joint[] poses) {
    skinAll(poses);
    skinPending();
  }

  /** Test hook: skin positions only (an unlit draw), then the normals a lit draw would freshen. */
  void skinUnlitThenLitForTest(Joint[] poses) {
    normals = false;
    skinAll(poses);
    skinPending();
    normals = true;
    freshenNormals();
  }

  /** Test hook: pose the vertices at frames {@code a}/{@code b} blended by {@code f} ({@code ahq_0.i}) and skin. */
  void poseForTest(Md5Playback playback, int a, int b, float f) {
    cAX = playback;
    playback.i(a, b, f);
    skinAll(playback.poses());
    skinPending();
  }

  /** Test hook: the captured pose as {@link Md5Gpu}'s bones (12 floats a joint) and the sub-mesh's joint-space normals. */
  float[] gpuBonesForTest() {
    float[] bones = new float[poseJoints * 12];
    for (int j = 0; j < poseJoints; j++) {
      int o = j * 12, r = j * 9, q = j * 3;
      bones[o] = jointRot[r]; bones[o + 1] = jointRot[r + 1]; bones[o + 2] = jointRot[r + 2]; bones[o + 3] = jointPos[q];
      bones[o + 4] = jointRot[r + 3]; bones[o + 5] = jointRot[r + 4]; bones[o + 6] = jointRot[r + 5]; bones[o + 7] = jointPos[q + 1];
      bones[o + 8] = jointRot[r + 6]; bones[o + 9] = jointRot[r + 7]; bones[o + 10] = jointRot[r + 8]; bones[o + 11] = jointPos[q + 2];
    }
    return bones;
  }

  /** Test hook: sub-mesh {@code sub}'s mesh data and joint-space normals. */
  Md5Mesh.SubMesh subForTest(int sub) {
    return cAH[sub].sub;
  }

  float[] awkForTest(int sub) {
    return cAH[sub].awk;
  }
}
