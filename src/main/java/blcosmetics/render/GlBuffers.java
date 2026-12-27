package blcosmetics.render;

import java.lang.ref.Cleaner;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.lwjgl.opengl.GL15;

/**
 * GL buffer objects that belong to Java objects (an MD5 sub-mesh's elements, a wearer's skinned vertices):
 * created on the render thread when first drawn, deleted on the render thread once their owner is collected
 * ({@link #drain}, fed by a {@link Cleaner}) or all together when the mod switches off ({@link #releaseAll}); an owner
 * still in use then gets a new buffer on its next draw.
 */
public final class GlBuffers {
  private GlBuffers() {}

  /** One buffer: its GL id, 0 until created (and again after {@link #releaseAll}). Render thread, except the queueing. */
  public static final class Buffer implements Runnable {
    public int id;

    /** The owner was collected (Cleaner thread): delete on the render thread. */
    @Override public void run() {
      DEAD.add(this);
    }
  }

  private static final Cleaner CLEANER = Cleaner.create(r -> {
    Thread t = new Thread(r, "Badlion Cosmetics GL buffers");
    t.setDaemon(true);
    return t;
  });
  private static final ConcurrentLinkedQueue<Buffer> DEAD = new ConcurrentLinkedQueue<>();
  private static final Set<Buffer> LIVE = new HashSet<>();

  /** A buffer deleted once {@code owner} is collected; it must not reference the owner. */
  public static Buffer of(Object owner) {
    Buffer b = new Buffer();
    CLEANER.register(owner, b);
    return b;
  }

  /** Render thread: gives {@code b} a GL id if it has none; true when it was created now (its data must be sent). */
  public static boolean ensure(Buffer b) {
    if (b.id != 0) return false;
    b.id = GL15.glGenBuffers();
    LIVE.add(b);
    return true;
  }

  /** Render thread: deletes the buffers whose owners were collected. */
  public static void drain() {
    for (Buffer b; (b = DEAD.poll()) != null; ) {
      if (b.id == 0) continue;
      GL15.glDeleteBuffers(b.id);
      LIVE.remove(b);
      b.id = 0;
    }
  }

  /** Render thread, switched off ({@link blcosmetics.ModSwitch}): deletes every buffer. */
  public static void releaseAll() {
    for (Buffer b : LIVE) {
      GL15.glDeleteBuffers(b.id);
      b.id = 0;
    }
    LIVE.clear();
    DEAD.clear();
  }
}
