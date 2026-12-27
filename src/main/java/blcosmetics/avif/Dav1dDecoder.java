package blcosmetics.avif;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import blcosmetics.BadlionCosmetics;
import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * AVIF through dav1d (the AV1 decoder libavif uses), called with Java's FFM API. Needed because macOS ImageIO can't
 * open Badlion's AVIF image sequences (4:4:4 AV1 with inter frames): {@code CGImageSourceGetCount} returns 0. The mod
 * ships dav1d 1.5.3 for macOS (arm64, x86_64), Linux x86_64 and Windows x86_64 ({@link blcosmetics.Natives}); on other
 * platforms a system dav1d is used when one is installed.
 *
 * <p>Struct offsets are dav1d 1.x's (API version 7; the same on LP64 and Win64, which have no {@code long} fields here): {@code Dav1dSettings} 96 bytes with n_threads at 0 and
 * max_frame_delay at 4; {@code Dav1dPicture} seq_hdr 0, data[3] 16, stride[2] 40, p.w 56, p.h 60, p.layout 64, p.bpc 68;
 * {@code Dav1dSequenceHeader} mtrx 24, color_range 33.
 */
public final class Dav1dDecoder implements AvifDecoder {
  /** DAV1D_ERR(EAGAIN): EAGAIN is 35 on macOS and 11 on Linux and Windows. */
  private static final int EAGAIN = isMac() ? -35 : -11;

  private final MethodHandle defaultSettings, open, close, dataCreate, dataUnref, sendData, getPicture, pictureUnref, version;

  private Dav1dDecoder(SymbolLookup lib) {
    Linker linker = Linker.nativeLinker();
    defaultSettings = handle(linker, lib, "dav1d_default_settings", FunctionDescriptor.ofVoid(ADDRESS));
    open = handle(linker, lib, "dav1d_open", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
    close = handle(linker, lib, "dav1d_close", FunctionDescriptor.ofVoid(ADDRESS));
    dataCreate = handle(linker, lib, "dav1d_data_create", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_LONG));
    dataUnref = handle(linker, lib, "dav1d_data_unref", FunctionDescriptor.ofVoid(ADDRESS));
    sendData = handle(linker, lib, "dav1d_send_data", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
    getPicture = handle(linker, lib, "dav1d_get_picture", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
    pictureUnref = handle(linker, lib, "dav1d_picture_unref", FunctionDescriptor.ofVoid(ADDRESS));
    version = handle(linker, lib, "dav1d_version", FunctionDescriptor.of(ADDRESS));
  }

  /** The library's version string, e.g. {@code 1.5.3}. */
  private String versionString() {
    try {
      return ((MemorySegment) version.invoke()).reinterpret(64).getString(0);
    } catch (Throwable t) {
      return "";
    }
  }

  /**
   * Loads dav1d: the copy bundled for this platform (extracted into {@code nativesDir}), else a system one. Empty when
   * there is none. The struct offsets below are dav1d 1.x's, so a candidate whose {@code dav1d_version()} isn't 1.x is
   * rejected (L12) rather than read with wrong offsets. A load may throw {@link RuntimeException} (an
   * {@code IllegalCallerException} under {@code --illegal-native-access=deny}); each candidate's failure is caught so
   * the mod falls back instead of disabling itself.
   */
  public static Optional<Dav1dDecoder> load(Path nativesDir) {
    Optional<Path> bundled = bundled(nativesDir);
    List<Object> candidates = new ArrayList<>();
    bundled.ifPresent(candidates::add);
    if (isMac()) candidates.addAll(List.of(Path.of("/opt/homebrew/lib/libdav1d.dylib"), Path.of("/usr/local/lib/libdav1d.dylib")));
    candidates.addAll(List.of("libdav1d.so.7", "dav1d.dll", "libdav1d-7.dll"));
    for (Object candidate : candidates) {
      try {
        SymbolLookup lookup = candidate instanceof Path p
            ? SymbolLookup.libraryLookup(p, Arena.global())
            : SymbolLookup.libraryLookup((String) candidate, Arena.global());
        Dav1dDecoder decoder = new Dav1dDecoder(lookup);
        String v = decoder.versionString();
        if (!v.startsWith("1.")) {
          BadlionCosmetics.LOG.warn("Ignoring dav1d {} ({}): only the 1.x ABI is supported", candidate, v.isEmpty() ? "unknown version" : v);
          continue;
        }
        return Optional.of(decoder);
      } catch (RuntimeException notThere) {
        // Try the next one. The bundled copy should always load, so its failure is a warning (H2, A2-L10); the system
        // fallbacks are usually just absent.
        if (bundled.isPresent() && bundled.get().equals(candidate))
          BadlionCosmetics.LOG.warn("Bundled dav1d {} failed to load: {}", candidate, notThere.toString());
        else BadlionCosmetics.LOG.debug("dav1d candidate {} unavailable: {}", candidate, notThere.toString());
      }
    }
    return Optional.empty();
  }

  /** The jar's dav1d for this platform (macOS arm64/x86_64, Linux x86_64, Windows x86_64), extracted. */
  private static Optional<Path> bundled(Path nativesDir) {
    return blcosmetics.Natives.extract(nativesDir, "dav1d", "1.5.3");
  }

  @Override
  public String name() {
    try {
      return "dav1d " + ((MemorySegment) version.invoke()).reinterpret(64).getString(0);
    } catch (Throwable t) {
      return "dav1d";
    }
  }

  @Override
  public Image decode(byte[] avif) throws IOException {
    Isobmff.Av1Streams streams = Isobmff.parse(avif);
    List<Picture> color = decodeStream(streams.color());
    List<Picture> alpha = streams.alpha().isEmpty() ? List.of() : decodeStream(streams.alpha());
    if (color.isEmpty()) throw new IOException("dav1d produced no frames");
    int w = color.get(0).w, h = color.get(0).h;
    List<int[]> frames = new ArrayList<>(color.size());
    for (int i = 0; i < color.size(); i++) {
      Picture c = color.get(i);
      if (c.w != w || c.h != h) throw new IOException("AVIF frames differ in size");
      int[] argb = YuvToRgb.convert(w, h, c.layout, c.fullRange, c.matrix, c.y, c.yStride, c.u, c.v, c.uvStride);
      if (i < alpha.size()) {
        Picture a = alpha.get(i);
        if (a.w == w && a.h == h) YuvToRgb.applyAlpha(argb, w, h, a.y, a.yStride, a.fullRange);
      }
      frames.add(argb);
    }
    return new Image(w, h, frames);
  }

  /** One decoded 8-bit picture copied out of dav1d's buffers. */
  private record Picture(int w, int h, int layout, boolean fullRange, int matrix,
      byte[] y, int yStride, byte[] u, byte[] v, int uvStride) {}

  /** Decodes every sample of one AV1 stream in order, single-threaded with one frame of delay (frame-exact output). */
  private List<Picture> decodeStream(List<byte[]> samples) throws IOException {
    List<Picture> out = new ArrayList<>();
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment settings = arena.allocate(96);
      defaultSettings.invoke(settings);
      settings.set(JAVA_INT, 0, 1); // n_threads
      settings.set(JAVA_INT, 4, 1); // max_frame_delay
      MemorySegment ctxHolder = arena.allocate(ADDRESS);
      int err = (int) open.invoke(ctxHolder, settings);
      if (err != 0) throw new IOException("dav1d_open failed: " + err);
      MemorySegment ctx = ctxHolder.get(ADDRESS, 0);
      MemorySegment picture = arena.allocate(512);
      MemorySegment data = arena.allocate(128);
      try {
        for (byte[] sample : samples) {
          data.fill((byte) 0);
          MemorySegment buf = ((MemorySegment) dataCreate.invoke(data, (long) sample.length)).reinterpret(sample.length);
          MemorySegment.copy(sample, 0, buf, JAVA_BYTE, 0, sample.length);
          try {
            // Dav1dData.sz (offset 8) drops to 0 once dav1d has taken the whole sample; EAGAIN means take pictures first.
            for (int tries = 0; data.get(JAVA_LONG, 8) > 0; tries++) {
              if (tries > 64) throw new IOException("dav1d stopped accepting data");
              int sent = (int) sendData.invoke(ctx, data);
              if (sent != 0 && sent != EAGAIN) throw new IOException("dav1d_send_data failed: " + sent);
              drain(ctx, picture, out);
            }
          } finally {
            // L12: release the Dav1dData's internal ref if any of the sample wasn't consumed (error/bail path).
            if (data.get(JAVA_LONG, 8) > 0) dataUnref.invoke(data);
          }
        }
        // Flush: keep asking until the decoder has nothing left.
        for (int i = 0; i < 16 && drain(ctx, picture, out); i++) {}
      } finally {
        close.invoke(ctxHolder);
      }
    } catch (IOException e) {
      throw e;
    } catch (Throwable t) {
      throw new IOException("dav1d call failed", t);
    }
    return out;
  }

  /** Takes every picture dav1d has ready; true if it gave at least one. */
  private boolean drain(MemorySegment ctx, MemorySegment picture, List<Picture> out) throws Throwable {
    boolean any = false;
    while (true) {
      picture.fill((byte) 0);
      int got = (int) getPicture.invoke(ctx, picture);
      if (got == EAGAIN) return any;
      if (got != 0) throw new IOException("dav1d_get_picture failed: " + got);
      try {
        out.add(copy(picture));
        any = true;
      } finally {
        pictureUnref.invoke(picture);
      }
    }
  }

  private static Picture copy(MemorySegment p) throws IOException {
    int w = p.get(JAVA_INT, 56), h = p.get(JAVA_INT, 60), layout = p.get(JAVA_INT, 64), bpc = p.get(JAVA_INT, 68);
    if (bpc != 8) throw new IOException("Only 8-bit AVIF is supported, got " + bpc);
    MemorySegment seq = p.get(ADDRESS, 0).reinterpret(64);
    int matrix = seq.get(JAVA_INT, 24);
    boolean fullRange = seq.get(JAVA_BYTE, 33) != 0;
    int yStride = (int) p.get(JAVA_LONG, 40), uvStride = (int) p.get(JAVA_LONG, 48);
    byte[] y = plane(p.get(ADDRESS, 16), yStride, h);
    byte[] u = null, v = null;
    if (layout != 0) {
      int ch = layout == 1 ? (h + 1) >> 1 : h;
      u = plane(p.get(ADDRESS, 24), uvStride, ch);
      v = plane(p.get(ADDRESS, 32), uvStride, ch);
    }
    return new Picture(w, h, layout, fullRange, matrix, y, yStride, u, v, uvStride);
  }

  private static byte[] plane(MemorySegment address, int stride, int rows) {
    return address.reinterpret((long) stride * rows).toArray(JAVA_BYTE);
  }

  private static MethodHandle handle(Linker linker, SymbolLookup lib, String name, FunctionDescriptor descriptor) {
    return linker.downcallHandle(lib.find(name).orElseThrow(() -> new IllegalArgumentException("dav1d has no " + name)), descriptor);
  }

  private static boolean isMac() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
  }

}
