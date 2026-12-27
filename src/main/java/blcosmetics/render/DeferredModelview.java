package blcosmetics.render;

import net.minecraft.client.render.platform.GlStateManager;

/**
 * Stage 23: Argentum 1.3+ defers the modelview while it captures an entity for instancing (and in its name tag batch).
 * From the capture's start (the head of {@code LivingEntityRenderer.render}, layers included, the cape layer too) its
 * HEAD hooks cancel GlStateManager's push, pop, translate, rotate, scale and multMatrix and keep them in its own matrix
 * stack ({@code DeferredModelView}). GL gets them only when a draw it knows about needs them: {@code
 * GlStateManager.callList}, {@code BufferUploader.end} (the Tesselator), {@code VertexBuffer.draw}, a display-list
 * allocation or {@code GlStateManager.getFloat(GL_MODELVIEW_MATRIX)} call {@code ModelViewDeferral.loadCurrent()}, which
 * pushes GL's matrix and multiplies the deferred one in. After that its hooks let every call through (still tracking
 * them) until the capture ends, which pops what was pushed.
 *
 * <p>This mod's draws reach GL another way: immediate mode (cape strips, {@link ImmediateParts}, OBJ meshes), raw
 * {@code glCallList}, {@code glDrawElements}/{@code glDrawArrays} from its own buffers, programs, and raw
 * {@code glGetFloat} of the modelview. Under a capture they all saw the matrix of the capture's start (the camera,
 * without the wearer's translation, rotation and scale), so every cosmetic drew around the viewer.
 *
 * <p>{@link #load} is called at the start of each guarded path ({@link GlGuard#enter}). As the Lunar mod does (its
 * report 47), it is {@code GlStateManager.callList(0)}: Argentum's hook at its head loads the view (and applies a
 * deferred texture bind, which the path's own binds replace), and GL ignores list 0, which is never a list. No GL read,
 * nothing of Argentum's referenced, so a renamed class can't silently undo it; without such a mod it is one ignored
 * GL command per guarded path.
 */
public final class DeferredModelview {
  private DeferredModelview() {}

  /** Makes GL's modelview the one GlStateManager's calls built; see the class comment. */
  public static void load() {
    GlStateManager.callList(0);
  }
}
