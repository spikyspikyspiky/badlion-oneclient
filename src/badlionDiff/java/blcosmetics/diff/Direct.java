package blcosmetics.diff;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * An executor whose tasks run when the harness says so ({@link #flush}), on its thread. Both sides load models,
 * animations and textures on worker threads, and in the game those loads finish between frames; the harness swaps
 * their executors for this one and flushes between draws, so every run sees the same order. (Running tasks at once
 * would not do: Badlion's MD5 animation cache puts its "loading" marker after submitting the load, aDM.java:107-109.)
 */
final class Direct extends AbstractExecutorService {
  static final Direct INSTANCE = new Direct();

  private final ArrayDeque<Runnable> queue = new ArrayDeque<>();

  @Override public synchronized void execute(Runnable r) { queue.add(r); }

  /** Runs every queued task, including ones they queue. */
  static void flush() {
    while (true) {
      Runnable r;
      synchronized (INSTANCE) {
        r = INSTANCE.queue.poll();
      }
      if (r == null) return;
      r.run();
    }
  }

  @Override public void shutdown() {}
  @Override public List<Runnable> shutdownNow() { return List.of(); }
  @Override public boolean isShutdown() { return false; }
  @Override public boolean isTerminated() { return false; }
  @Override public boolean awaitTermination(long t, TimeUnit u) { return true; }
}
