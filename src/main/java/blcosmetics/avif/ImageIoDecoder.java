package blcosmetics.avif;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Still AVIF images through macOS ImageIO ({@code CGImageSource}) and CoreGraphics, called with FFM. It can't open
 * Badlion's image sequences (see {@link Dav1dDecoder}), so it is only the fallback for stills when dav1d isn't
 * available. Each frame is drawn 1:1 into an 8-bit RGBA bitmap in the image's own colour space (no colour matching),
 * which CoreGraphics only offers premultiplied, so colour is un-premultiplied afterwards.
 */
public final class ImageIoDecoder implements AvifDecoder {
  private static final int ALPHA_PREMULTIPLIED_LAST = 1, BYTE_ORDER_32_BIG = 4 << 12, BLEND_MODE_COPY = 17;
  private final MethodHandle dataCreate, release, sourceCreate, sourceCount, imageAt, width, height, colorSpace,
      deviceRgb, bitmapCreate, drawImage, setBlend, setInterpolation;

  private ImageIoDecoder() {
    Linker l = Linker.nativeLinker();
    SymbolLookup cf = framework("CoreFoundation"), io = framework("ImageIO"), cg = framework("CoreGraphics");
    dataCreate = l.downcallHandle(cf.find("CFDataCreate").orElseThrow(), FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_LONG));
    release = l.downcallHandle(cf.find("CFRelease").orElseThrow(), FunctionDescriptor.ofVoid(ADDRESS));
    sourceCreate = l.downcallHandle(io.find("CGImageSourceCreateWithData").orElseThrow(), FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
    sourceCount = l.downcallHandle(io.find("CGImageSourceGetCount").orElseThrow(), FunctionDescriptor.of(JAVA_LONG, ADDRESS));
    imageAt = l.downcallHandle(io.find("CGImageSourceCreateImageAtIndex").orElseThrow(), FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_LONG, ADDRESS));
    width = l.downcallHandle(cg.find("CGImageGetWidth").orElseThrow(), FunctionDescriptor.of(JAVA_LONG, ADDRESS));
    height = l.downcallHandle(cg.find("CGImageGetHeight").orElseThrow(), FunctionDescriptor.of(JAVA_LONG, ADDRESS));
    colorSpace = l.downcallHandle(cg.find("CGImageGetColorSpace").orElseThrow(), FunctionDescriptor.of(ADDRESS, ADDRESS));
    deviceRgb = l.downcallHandle(cg.find("CGColorSpaceCreateDeviceRGB").orElseThrow(), FunctionDescriptor.of(ADDRESS));
    bitmapCreate = l.downcallHandle(cg.find("CGBitmapContextCreate").orElseThrow(),
        FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG, ADDRESS, JAVA_INT));
    drawImage = l.downcallHandle(cg.find("CGContextDrawImage").orElseThrow(),
        FunctionDescriptor.ofVoid(ADDRESS, java.lang.foreign.MemoryLayout.structLayout(
            java.lang.foreign.ValueLayout.JAVA_DOUBLE, java.lang.foreign.ValueLayout.JAVA_DOUBLE,
            java.lang.foreign.ValueLayout.JAVA_DOUBLE, java.lang.foreign.ValueLayout.JAVA_DOUBLE), ADDRESS));
    setBlend = l.downcallHandle(cg.find("CGContextSetBlendMode").orElseThrow(), FunctionDescriptor.ofVoid(ADDRESS, JAVA_INT));
    setInterpolation = l.downcallHandle(cg.find("CGContextSetInterpolationQuality").orElseThrow(), FunctionDescriptor.ofVoid(ADDRESS, JAVA_INT));
  }

  /** Empty off macOS. */
  public static Optional<ImageIoDecoder> load() {
    if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) return Optional.empty();
    try {
      return Optional.of(new ImageIoDecoder());
    } catch (RuntimeException e) {
      return Optional.empty();
    }
  }

  private static SymbolLookup framework(String name) {
    return SymbolLookup.libraryLookup("/System/Library/Frameworks/" + name + ".framework/" + name, Arena.global());
  }

  @Override
  public String name() {
    return "macOS ImageIO";
  }

  @Override
  public Image decode(byte[] avif) throws IOException {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment bytes = arena.allocateFrom(JAVA_BYTE, avif);
      MemorySegment data = (MemorySegment) dataCreate.invoke(MemorySegment.NULL, bytes, (long) avif.length);
      MemorySegment source = (MemorySegment) sourceCreate.invoke(data, MemorySegment.NULL);
      release.invoke(data);
      if (source.address() == 0) throw new IOException("ImageIO can't read this AVIF");
      try {
        long count = (long) sourceCount.invoke(source);
        if (count == 0) throw new IOException("ImageIO found no frames (AVIF sequences aren't supported)");
        List<int[]> frames = new ArrayList<>();
        int w = 0, h = 0;
        for (long i = 0; i < count; i++) {
          MemorySegment image = (MemorySegment) imageAt.invoke(source, i, MemorySegment.NULL);
          if (image.address() == 0) throw new IOException("ImageIO failed on frame " + i);
          try {
            int fw = (int) (long) width.invoke(image), fh = (int) (long) height.invoke(image);
            if (i == 0) { w = fw; h = fh; }
            if (fw != w || fh != h) throw new IOException("AVIF frames differ in size");
            frames.add(draw(arena, image, w, h));
          } finally {
            release.invoke(image);
          }
        }
        return new Image(w, h, frames);
      } finally {
        release.invoke(source);
      }
    } catch (IOException e) {
      throw e;
    } catch (Throwable t) {
      throw new IOException("ImageIO call failed", t);
    }
  }

  private int[] draw(Arena arena, MemorySegment image, int w, int h) throws Throwable {
    MemorySegment pixels = arena.allocate((long) w * h * 4);
    MemorySegment space = (MemorySegment) colorSpace.invoke(image);
    boolean ownSpace = space.address() == 0;
    if (ownSpace) space = (MemorySegment) deviceRgb.invoke();
    MemorySegment ctx = (MemorySegment) bitmapCreate.invoke(pixels, (long) w, (long) h, 8L, (long) w * 4, space,
        ALPHA_PREMULTIPLIED_LAST | BYTE_ORDER_32_BIG);
    if (ctx.address() == 0) {
      // The image's space may not be an RGB one CoreGraphics can render into.
      if (!ownSpace) {
        space = (MemorySegment) deviceRgb.invoke();
        ownSpace = true;
        ctx = (MemorySegment) bitmapCreate.invoke(pixels, (long) w, (long) h, 8L, (long) w * 4, space,
            ALPHA_PREMULTIPLIED_LAST | BYTE_ORDER_32_BIG);
      }
      if (ctx.address() == 0) throw new IOException("CGBitmapContextCreate failed");
    }
    try {
      setBlend.invoke(ctx, BLEND_MODE_COPY);
      setInterpolation.invoke(ctx, 1); // kCGInterpolationNone
      MemorySegment rect = arena.allocate(32);
      rect.set(java.lang.foreign.ValueLayout.JAVA_DOUBLE, 16, w);
      rect.set(java.lang.foreign.ValueLayout.JAVA_DOUBLE, 24, h);
      drawImage.invoke(ctx, rect, image);
    } finally {
      release.invoke(ctx);
      if (ownSpace) release.invoke(space);
    }
    byte[] rgba = pixels.toArray(JAVA_BYTE);
    int[] argb = new int[w * h];
    for (int i = 0; i < argb.length; i++) {
      int r = rgba[i * 4] & 0xFF, g = rgba[i * 4 + 1] & 0xFF, b = rgba[i * 4 + 2] & 0xFF, a = rgba[i * 4 + 3] & 0xFF;
      if (a != 0 && a != 255) {
        r = Math.min(255, (r * 255 + a / 2) / a);
        g = Math.min(255, (g * 255 + a / 2) / a);
        b = Math.min(255, (b * 255 + a / 2) / a);
      }
      argb[i] = a << 24 | r << 16 | g << 8 | b;
    }
    return argb;
  }
}
