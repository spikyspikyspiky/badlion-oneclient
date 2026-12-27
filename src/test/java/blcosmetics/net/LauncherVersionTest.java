package blcosmetics.net;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Audit 8 L9: the newest release-feed version seen is kept across launches and never replaced by an older one. Stage
 * 14: the file's modification time records the last check, which stays good for {@code FEED_TTL_MS}.
 */
public final class LauncherVersionTest {
  public static void main(String[] args) throws Exception {
    Path file = Files.createTempDirectory("blversion").resolve("blcosmetics").resolve("launcher-version.txt");
    check(LauncherVersion.saved(file) == null, "nothing kept at first");
    LauncherVersion.save(file, "3.9.0-ow");
    check("3.9.0-ow".equals(LauncherVersion.saved(file)), "a feed version is kept");
    LauncherVersion.save(file, "3.8.9-ow");
    check("3.9.0-ow".equals(LauncherVersion.saved(file)), "an older one doesn't replace it");
    LauncherVersion.save(file, "3.10.0-ow");
    check("3.10.0-ow".equals(LauncherVersion.saved(file)), "a newer one does");
    Files.writeString(file, "garbage");
    LauncherVersion.save(file, "3.8.2-ow");
    check("3.8.2-ow".equals(LauncherVersion.saved(file)), "an unreadable file is replaced");
    // Stage 14: a check is good for FEED_TTL_MS; the kept file's modification time is the last check.
    long now = System.currentTimeMillis();
    check(LauncherVersion.fresh(file, now), "a check just now is fresh");
    LauncherVersion.save(file, "3.8.0-ow");
    check("3.8.2-ow".equals(LauncherVersion.saved(file)), "an older answer keeps the newer version");
    java.nio.file.attribute.FileTime old = java.nio.file.attribute.FileTime.fromMillis(now - LauncherVersion.FEED_TTL_MS - 1000);
    Files.setLastModifiedTime(file, old);
    check(!LauncherVersion.fresh(file, now), "a check older than the TTL is stale");
    LauncherVersion.save(file, "3.8.0-ow");
    check(LauncherVersion.fresh(file, System.currentTimeMillis()), "any answer records the check");
    check(!LauncherVersion.fresh(file, now - 60_000), "a check in the future (clock change) is stale");
    Files.writeString(file, "garbage");
    check(!LauncherVersion.fresh(file, System.currentTimeMillis()), "an unreadable file is stale");
    check(!LauncherVersion.fresh(file.resolveSibling("missing.txt"), now), "a missing file is stale");
    System.out.println("LauncherVersionTest passed");
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
