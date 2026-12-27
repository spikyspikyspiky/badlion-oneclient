package blcosmetics.asset;

import blcosmetics.BadlionCosmetics;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Picks where Badlion's assets come from, never older than the newest build known: a local Badlion install
 * ({@link LocalBadlionAssets}) only when its {@code assets.json} id is at least the newest known build's, else Badlion's
 * CDN ({@link CdnAssets}) at that build, reading the install's unchanged chunks from disk. Builds are compared by their
 * trailing id ({@code PRODUCTION3-v4.0.1-7ef3fdc-PRODUCTION3-1986} is 1986).
 */
public final class AssetSources {
  private AssetSources() {}

  /**
   * The decision: the local install, or the CDN at {@code newest}, and why (for the log and F3).
   *
   * @param newest the newest known build (newest of {@link CdnAssets#builds})
   */
  record Choice(boolean local, String newest, String why) {}

  /**
   * {@code localId}: the install's assets id, or null without an install. {@code known}: candidate builds, newest
   * first (never empty: it always holds {@link CdnAssets#BAKED}).
   */
  static Choice choose(Integer localId, List<String> known) {
    String newest = known.get(0);
    int newestId = CdnAssets.id(newest);
    if (localId == null) return new Choice(false, newest, ", no Badlion install");
    if (localId > newestId) return new Choice(true, newest, ", newer than " + newestId);
    if (localId == newestId) return new Choice(true, newest, ", the newest known");
    return new Choice(false, newest, ", newer than the install's " + localId);
  }

  /**
   * Opens the source to use. {@code learned}: the build Badlion's version service named this launch, or null.
   * {@code refresh}: asks for the newest build again when a CDN build turns out retired. Empty when there is no install
   * and the CDN index can't be had. When the CDN is chosen but unreachable, an older install is used after all (with
   * that reason on F3) rather than nothing.
   */
  public static Optional<AssetSource> open(Path cdnDir, String learned, Supplier<String> refresh) {
    Optional<LocalBadlionAssets> local = install();
    List<String> known = CdnAssets.builds(cdnDir, CdnAssets.launcherLogs(), learned);
    Choice choice = choose(local.map(l -> l.index().id()).orElse(null), known);
    BadlionCosmetics.LOG.info("Badlion assets: {} (newest known build {}{}; install {})", choice.local() ? "the local install" : "Badlion's CDN",
        choice.newest(), choice.newest().equals(learned) ? ", from Badlion's version service" : "",
        local.map(l -> "assets " + l.index().id()).orElse("none in " + LocalBadlionAssets.candidates()));
    if (choice.local()) {
      local.get().note = choice.why();
      return Optional.of(local.get());
    }
    Optional<CdnAssets> cdn = CdnAssets.open(cdnDir, known, local.orElse(null), refresh);
    if (cdn.isPresent()) {
      CdnAssets c = cdn.get();
      c.note = CdnAssets.id(c.build()) == CdnAssets.id(choice.newest()) ? choice.why() : ", the newest the CDN still has";
      return Optional.of(c);
    }
    if (local.isPresent()) {
      BadlionCosmetics.LOG.warn("Badlion's CDN unreachable; using the older local install");
      local.get().note = ", older than " + CdnAssets.id(choice.newest()) + ": the CDN was unreachable";
      return Optional.of(local.get());
    }
    return Optional.empty();
  }

  /** The local install, if any; one with an unreadable {@code assets.json} counts as none. */
  private static Optional<LocalBadlionAssets> install() {
    try {
      return LocalBadlionAssets.find();
    } catch (IOException unreadable) {
      BadlionCosmetics.LOG.warn("The local Badlion install's assets.json is unreadable ({}); ignoring the install", unreadable.toString());
      return Optional.empty();
    }
  }
}
