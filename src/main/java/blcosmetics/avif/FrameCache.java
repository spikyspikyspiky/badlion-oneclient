package blcosmetics.avif;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;

/**
 * Decodes AVIF once and keeps the frames as PNGs ({@code <dir>/<sha1 of the file>/<frame>.png}), so later launches
 * skip the AV1 decode. dav1d decodes everything it can; macOS ImageIO is the fallback for stills.
 */
public final class FrameCache {
  private final Path dir;
  private final List<AvifDecoder> decoders;

  public FrameCache(Path dir, List<AvifDecoder> decoders) {
    this.dir = dir;
    this.decoders = List.copyOf(decoders);
  }

  /** The decoders in the order they're tried, by name (for F3). Empty when nothing can decode AVIF here. */
  public String describe() {
    return decoders.isEmpty() ? "no AVIF decoder" : String.join(" + ", decoders.stream().map(AvifDecoder::name).toList());
  }

  public boolean canDecode() {
    return !decoders.isEmpty();
  }

  /** The file's frames, from the cache or freshly decoded (and then cached). */
  public AvifDecoder.Image decode(byte[] avif) throws IOException {
    Path folder = dir.resolve(sha1(avif));
    Optional<AvifDecoder.Image> cached = read(folder);
    if (cached.isPresent()) return cached.get();
    IOException failure = new IOException("No AVIF decoder available");
    for (AvifDecoder decoder : decoders) {
      try {
        AvifDecoder.Image image = decoder.decode(avif);
        write(folder, image);
        return image;
      } catch (IOException | RuntimeException e) {
        // L12: an Isobmff/dav1d RuntimeException must not skip the remaining decoders (e.g. the ImageIO still fallback).
        failure = e instanceof IOException io ? io : new IOException(e.toString(), e);
      }
    }
    throw failure;
  }

  /**
   * L14: drops the whole decoded-PNG cache when the Badlion asset bundle changed, keyed on the bundle's index id. A
   * stale cache (frames for a cosmetic that is no longer in the bundle, or re-encoded) is thrown away on the first
   * launch after a Badlion update. Called once at init.
   */
  public void prune(String indexId) {
    try {
      Path marker = dir.resolve(".bundle");
      String current = indexId == null ? "" : indexId;
      String saved = Files.isRegularFile(marker) ? Files.readString(marker).trim() : null;
      if (current.equals(saved)) return;
      if (Files.isDirectory(dir)) {
        try (java.util.stream.Stream<Path> entries = Files.list(dir)) {
          for (Path folder : entries.filter(Files::isDirectory).toList()) deleteRecursively(folder);
        }
      }
      Files.createDirectories(dir);
      Files.writeString(marker, current);
    } catch (IOException e) {
      // The cache is only a speed-up; leave it as is on failure.
    }
  }

  private static void deleteRecursively(Path folder) throws IOException {
    try (java.util.stream.Stream<Path> files = Files.walk(folder)) {
      files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
        try { Files.deleteIfExists(p); } catch (IOException ignored) {}
      });
    }
  }

  private static Optional<AvifDecoder.Image> read(Path folder) {
    Path first = folder.resolve("0.png");
    if (!Files.isRegularFile(first)) return Optional.empty();
    try {
      List<int[]> frames = new ArrayList<>();
      int w = 0, h = 0;
      for (int i = 0; Files.isRegularFile(folder.resolve(i + ".png")); i++) {
        BufferedImage image = ImageIO.read(folder.resolve(i + ".png").toFile());
        if (image == null) return Optional.empty();
        if (i == 0) { w = image.getWidth(); h = image.getHeight(); }
        if (image.getWidth() != w || image.getHeight() != h) return Optional.empty();
        frames.add(image.getRGB(0, 0, w, h, null, 0, w));
      }
      return Optional.of(new AvifDecoder.Image(w, h, frames));
    } catch (IOException e) {
      return Optional.empty();
    }
  }

  private static void write(Path folder, AvifDecoder.Image image) {
    try {
      Files.createDirectories(folder);
      // Frames are written last-to-first so a half-written cache (no 0.png yet) is never read.
      for (int i = image.frames().size() - 1; i >= 0; i--) {
        BufferedImage out = new BufferedImage(image.width(), image.height(), BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, image.width(), image.height(), image.frames().get(i), 0, image.width());
        Path tmp = folder.resolve(i + ".png.tmp");
        ImageIO.write(out, "png", tmp.toFile());
        Files.move(tmp, folder.resolve(i + ".png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException e) {
      // The cache is only a speed-up.
    }
  }

  private static String sha1(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
