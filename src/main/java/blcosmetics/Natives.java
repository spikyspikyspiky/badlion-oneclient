package blcosmetics;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The native libraries bundled in the jar ({@code natives/<platform>/}, built from source by {@code tools/build-*.sh}):
 * dav1d and FreeType for macOS (arm64, x86_64, minimum macOS 11), Linux x86_64 (glibc 2.17) and Windows x86_64.
 * {@link #extract} copies this platform's copy into {@code config/blcosmetics/natives} so the FFM code can load it by
 * path.
 */
public final class Natives {
  private Natives() {}

  /** {@code <os>-<arch>} of this JVM, e.g. {@code macos-aarch64}, or empty on a platform nothing is bundled for. */
  public static Optional<String> platform() {
    return platform(System.getProperty("os.name", ""), System.getProperty("os.arch", ""));
  }

  static Optional<String> platform(String osName, String osArch) {
    String os = osName.toLowerCase(Locale.ROOT), arch = osArch.toLowerCase(Locale.ROOT);
    boolean arm = arch.equals("aarch64") || arch.equals("arm64"), x64 = arch.equals("x86_64") || arch.equals("amd64");
    if (os.contains("mac")) return arm ? Optional.of("macos-aarch64") : x64 ? Optional.of("macos-x86_64") : Optional.empty();
    if (!x64) return Optional.empty();
    if (os.contains("win")) return Optional.of("windows-x86_64");
    if (os.contains("linux")) return Optional.of("linux-x86_64");
    return Optional.empty();
  }

  /** The library file name for {@code name} on {@code platform}: {@code libX.dylib}, {@code libX.so} or {@code X.dll}. */
  static String fileName(String platform, String name) {
    return platform.startsWith("windows") ? name + ".dll" : platform.startsWith("macos") ? "lib" + name + ".dylib" : "lib" + name + ".so";
  }

  /**
   * Extracts the bundled library {@code name} (e.g. {@code dav1d}, {@code blft}) for this platform into
   * {@code nativesDir} as {@code <name>-<tag>-<platform>.<ext>}, replacing a copy whose bytes differ. Empty when the jar
   * has none for this platform or the copy fails.
   */
  public static Optional<Path> extract(Path nativesDir, String name, String tag) {
    Optional<String> platform = platform();
    if (platform.isEmpty()) return Optional.empty();
    String file = fileName(platform.get(), name);
    try (InputStream in = Natives.class.getResourceAsStream("/natives/" + platform.get() + "/" + file)) {
      if (in == null) return Optional.empty();
      byte[] bytes = in.readAllBytes();
      Files.createDirectories(nativesDir);
      int dot = file.lastIndexOf('.');
      Path target = nativesDir.resolve(file.substring(0, dot) + "-" + tag + "-" + platform.get() + file.substring(dot));
      // Compare contents, not just size, so a same-size stale or damaged copy is replaced (A2-L10).
      if (!Files.isRegularFile(target) || !Arrays.equals(Files.readAllBytes(target), bytes)) {
        Path tmp = Files.createTempFile(nativesDir, name, ".tmp");
        Files.write(tmp, bytes);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      }
      return Optional.of(target);
    } catch (IOException e) {
      BadlionCosmetics.LOG.warn("Couldn't extract the bundled {}: {}", file, e.toString());
      return Optional.empty();
    }
  }
}
