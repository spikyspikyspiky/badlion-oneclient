package blcosmetics;

import java.util.function.Consumer;
import org.polyfrost.oneconfig.api.toggle.v1.ModToggle;

/**
 * The master switch on the mod's OneConfig card (the {@code oneconfig:toggle} entrypoint; MASTER-TOGGLE.md). While it is
 * off the mod costs next to nothing: every hook returns on its first check of {@link #on}, no request goes out, the
 * background threads park in {@link #awaitOn}, and the GL resources and large caches are freed
 * ({@link BadlionCosmetics#switchedOff}). Switched on again, it signs in and rebuilds the way a fresh launch does
 * ({@link BadlionCosmetics#switchedOn}). Saved with the config ({@link BadlionConfig#masterSwitch}); on by default.
 */
public final class ModSwitch implements ModToggle {
  /**
   * Whether the mod is on: the first thing every mixin, layer and per-frame or per-tick hook reads. A plain field: it is
   * written only on the client thread (under {@link #LOCK}), where the hooks read it. Other threads use {@link #live}.
   */
  public static boolean on = true;
  private static final Object LOCK = new Object();
  /** What a change does: saving it, then the mod's stop or start. Set by the entrypoint; tests set their own. */
  static Consumer<Boolean> changed = enabled -> {};

  @Override
  public boolean isEnabled() {
    return on;
  }

  @Override
  public void setEnabled(boolean enabled) {
    set(enabled);
  }

  /**
   * Switches the mod on or off, on the client thread: at once when called there (OneConfig's card is), else queued to
   * it. Without a game (tests) it applies at once.
   */
  public static void set(boolean enabled) {
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    if (mc == null) apply(enabled);
    else mc.executeTask(() -> apply(enabled)); // runs inline on the client thread (Minecraft.addScheduledTask)
  }

  /** The change itself, on the client thread; a repeat of the current state does nothing. */
  static void apply(boolean enabled) {
    if (enabled == on) return;
    synchronized (LOCK) {
      on = enabled;
      LOCK.notifyAll();
    }
    changed.accept(enabled);
  }

  /** {@link #on} for threads other than the client thread (the network and loader threads). */
  public static boolean live() {
    synchronized (LOCK) {
      return on;
    }
  }

  /** Blocks a background thread while the mod is off; returns at once while it is on. */
  public static void awaitOn() throws InterruptedException {
    synchronized (LOCK) {
      while (!on) LOCK.wait();
    }
  }

  /** The failure every request gets while the mod is off; it is never counted as the server's. */
  public static final class Off extends java.io.IOException {
    public Off() {
      super("Badlion Cosmetics is switched off", null);
    }
  }
}
