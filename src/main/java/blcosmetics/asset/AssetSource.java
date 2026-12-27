package blcosmetics.asset;

import java.io.IOException;
import java.util.Optional;

/**
 * Where Badlion's catalog, textures and models come from, addressed by their path in Badlion's asset bundle
 * ({@code blc/cosmetics/cosmetics.json}, {@code assets/minecraft/blc/textures/cosmetics/...}). Badlion itself reads
 * them from its classpath (the launcher puts the {@code data*.jar} chunks on it, {@code x_0.getResourceAsStream},
 * research/src/net/badlion/clientcommon/util/x_0.java:186). Two sources: a local install ({@link LocalBadlionAssets}),
 * else Badlion's CDN ({@link CdnAssets}), whose reads can wait for a download.
 */
public interface AssetSource {
  /** The file's bytes, or empty when this source doesn't have it. */
  Optional<byte[]> read(String path) throws IOException;

  /** Whether the file exists (cheap; no read). */
  boolean exists(String path);

  /**
   * Whether {@link #read} can return at once (a CDN chunk may still have to be downloaded). Render-thread callers check
   * this, call {@link #prefetch} and try again on a later frame instead of caching a miss.
   */
  default boolean ready(String path) {
    return true;
  }

  /** Starts fetching {@code path} in the background, when this source has to download it. */
  default void prefetch(String path) {}

  /**
   * Which bundle this is, for the decoded-frame cache's marker: it changes only when the assets do. Not
   * {@link #describe}, which can carry live counts (audit 6 M3).
   */
  default String bundleId() {
    return describe();
  }

  /** A short description for the F3 line and logs, e.g. "Badlion install (id 1986)". */
  String describe();

  /** Something a loader thread reads from a source. */
  interface Load<T> {
    T run() throws Exception;
  }

  /**
   * Loader threads only: runs {@code load} until it no longer fails with {@link ChunkUnavailableException}, waiting
   * {@code waitMs} between rounds, so a whole feature built from one read (the catalog, the emote registry) recovers
   * from a network blip without a restart. Any other failure is thrown.
   */
  static <T> T untilAvailable(String what, long waitMs, Load<T> load) throws Exception {
    for (;;) {
      try {
        return load.run();
      } catch (ChunkUnavailableException e) {
        blcosmetics.BadlionCosmetics.LOG.warn("{} waits for Badlion's CDN ({}); trying again in {} s", what, e.getMessage(), waitMs / 1000);
        Thread.sleep(waitMs);
      }
    }
  }
}
