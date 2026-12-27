package blcosmetics.asset;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Audit 8 M2: with chunk 1 already on disk while chunk 2 downloads slowly, chunk 1 becomes ready without waiting for
 * the download and reads at once, as the render thread's {@code ready()}-then-{@code read()} callers need; chunk 2 isn't
 * ready until its bytes are there. A chunk whose download fails isn't ready, isn't retried before its delay, and is
 * retried by {@code prefetch} once the delay has passed.
 */
public final class CdnChunksTest {
  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("blchunks");
    byte[] c1 = zip("fonts/a.ttf", "font"), c2 = zip("assets/minecraft/icon.png", "icon"), c3 = zip("sounds/s.ogg", "ogg");
    AssetIndex index = new AssetIndex(7, "test",
        Map.of("fonts/a.ttf", 1, "assets/minecraft/icon.png", 2, "sounds/s.ogg", 3),
        Map.of(1, sha1(c1), 2, sha1(c2), 3, sha1(c3)));
    Files.createDirectories(dir.resolve("chunks"));
    Files.write(dir.resolve("chunks").resolve(sha1(c1) + "-1.zip"), c1);

    CountDownLatch slow = new CountDownLatch(1);
    AtomicInteger chunk3Tries = new AtomicInteger();
    CdnAssets cdn = CdnAssets.forTest(dir, index, 5_000, (name, target, sha1) -> {
      if (name.endsWith("-2.zip")) {
        await(slow); // a slow download: held until the test lets it finish
        Files.write(target, c2);
      } else if (name.endsWith("-3.zip")) {
        if (chunk3Tries.incrementAndGet() == 1) throw new IOException("network blip");
        Files.write(target, c3);
      } else throw new IOException("unexpected " + name);
    });

    check(!cdn.ready("assets/minecraft/icon.png"), "a chunk that was never fetched isn't ready");
    cdn.prefetch("assets/minecraft/icon.png"); // the slow download starts
    waitFor(() -> cdn.ready("fonts/a.ttf"), "the on-disk chunk is checked while the other one downloads");
    check(!cdn.ready("assets/minecraft/icon.png"), "a downloading chunk isn't ready");
    long start = System.nanoTime();
    String font = new String(cdn.read("fonts/a.ttf").orElseThrow(), StandardCharsets.UTF_8);
    long ms = (System.nanoTime() - start) / 1_000_000;
    check(font.equals("font"), "the on-disk chunk's file reads");
    check(ms < 200, "a ready read doesn't wait for the download (" + ms + " ms)");

    slow.countDown();
    waitFor(() -> cdn.ready("assets/minecraft/icon.png"), "the slow chunk is ready once downloaded");
    check(new String(cdn.read("assets/minecraft/icon.png").orElseThrow(), StandardCharsets.UTF_8).equals("icon"), "and reads");

    // downloads share one thread, so this one runs after the slow one
    cdn.prefetch("sounds/s.ogg");
    waitFor(() -> cdn.failures.containsKey(3), "chunk 3's first download fails");
    check(!cdn.ready("sounds/s.ogg"), "a failed chunk isn't ready");
    cdn.prefetch("sounds/s.ogg");
    Thread.sleep(100);
    check(chunk3Tries.get() == 1, "no retry before the delay");
    cdn.failures.computeIfPresent(3, (k, f) -> new CdnAssets.Failure(f.at() - CdnAssets.retryDelay(f.count()), f.count(), 0));
    cdn.prefetch("sounds/s.ogg");
    waitFor(() -> cdn.ready("sounds/s.ogg"), "the retry once due makes it ready");
    check(chunk3Tries.get() == 2 && !cdn.failures.containsKey(3), "one retry, failure cleared");

    check(CdnAssets.retryDelay(1) == 5_000 && CdnAssets.retryDelay(2) == 10_000 && CdnAssets.retryDelay(20) == 300_000,
        "retry delays 5 s doubling, at most 5 min");
    cdn.close();
    System.out.println("CdnChunksTest passed");
  }

  private static byte[] zip(String name, String body) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream z = new ZipOutputStream(out)) {
      z.putNextEntry(new ZipEntry(name));
      z.write(body.getBytes(StandardCharsets.UTF_8));
    }
    return out.toByteArray();
  }

  private static String sha1(byte[] b) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(b));
  }

  private static void await(CountDownLatch latch) throws InterruptedException {
    if (!latch.await(30, TimeUnit.SECONDS)) throw new InterruptedException("test latch timed out");
  }

  private static void waitFor(java.util.function.BooleanSupplier ok, String what) throws InterruptedException {
    long end = System.currentTimeMillis() + 5_000;
    while (!ok.getAsBoolean()) {
      if (System.currentTimeMillis() > end) throw new AssertionError("timed out: " + what);
      Thread.sleep(10);
    }
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
