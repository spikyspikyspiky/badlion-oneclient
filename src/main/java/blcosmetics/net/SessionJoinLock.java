package blcosmetics.net;

/**
 * JVM-wide lease on the Mojang session join, shared by the vendor mods (Lunar, Badlion, LabyMod, Dawn; protocol v1).
 * Copied unchanged from the shared spec apart from the package: the constants must agree across the copies.
 */
final class SessionJoinLock {
  private SessionJoinLock() {}

  private static final String MONITOR = "mwe.sessionJoinLock.v1"; // interned: one object per JVM
  static final String KEY = "mwe.sessionJoinLock.v1.holder";
  static final long LEASE_MS = 10_000;
  static final long WAIT_MS = 15_000;

  /** Takes the lease, waiting while another holder's runs; null if WAIT_MS ran out (go ahead anyway). */
  static String acquire(String who) throws InterruptedException {
    long deadline = System.currentTimeMillis() + WAIT_MS;
    synchronized (MONITOR) {
      while (true) {
        long now = System.currentTimeMillis();
        long expiry = expiry(System.getProperty(KEY));
        if (expiry <= now) {
          String token = who + "@" + (now + LEASE_MS) + "#" + Long.toHexString(System.nanoTime());
          System.setProperty(KEY, token);
          return token;
        }
        if (now >= deadline) return null;
        MONITOR.wait(Math.max(1, Math.min(expiry, deadline) - now));
      }
    }
  }

  /** Ends the lease if token still holds it, from any thread, and wakes the waiters. */
  static void release(String token) {
    if (token == null) return;
    synchronized (MONITOR) {
      if (token.equals(System.getProperty(KEY))) System.clearProperty(KEY);
      MONITOR.notifyAll();
    }
  }

  static long expiry(String holder) {
    if (holder == null) return 0;
    int at = holder.lastIndexOf('@'), hash = holder.lastIndexOf('#');
    try {
      return Long.parseLong(holder.substring(at + 1, hash > at ? hash : holder.length()));
    } catch (RuntimeException unreadable) {
      return 0;
    }
  }
}
