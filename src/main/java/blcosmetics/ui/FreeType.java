package blcosmetics.ui;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import blcosmetics.BadlionCosmetics;
import blcosmetics.Natives;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.Optional;

/**
 * FreeType 2.13.2 (the version Badlion's {@code libfreetype-jni} links) through FFM, via the flat shim
 * {@code tools/native/blft.c} that is built into the same library ({@code tools/build-freetype.sh}). It covers the calls
 * Badlion's text renderer makes through {@code com.mlomb.freetypejni} (research/src/com/mlomb/freetypejni/*): a
 * library, memory faces, {@code FT_Get_Char_Index}, {@code FT_Set_Pixel_Sizes}, {@code FT_Load_Glyph} with the slot's
 * bitmap, bearings and advance. Use from one thread (the render thread), as Badlion does ({@code df_2.gf()}).
 */
public final class FreeType {
  /** {@code FT_LOAD_RENDER}: what {@code MP.a} ORs into the face's load options (MP.java:272, {@code 4 | aze}). */
  public static final int LOAD_RENDER = 4;

  private final MethodHandle version, newFace, faceMetrics, charIndex, setPixelSizes, loadGlyph;
  private final MemorySegment library;
  /** Out-parameters of {@link #load}, reused (single-threaded). */
  private final MemorySegment out = Arena.global().allocate(JAVA_INT, 7), buffer = Arena.global().allocate(ADDRESS);

  private FreeType(SymbolLookup lib) throws Throwable {
    Linker l = Linker.nativeLinker();
    MethodHandle init = l.downcallHandle(find(lib, "blft_init"), FunctionDescriptor.of(ADDRESS));
    version = l.downcallHandle(find(lib, "blft_version"), FunctionDescriptor.of(JAVA_INT, ADDRESS));
    newFace = l.downcallHandle(find(lib, "blft_new_face"), FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_LONG));
    faceMetrics = l.downcallHandle(find(lib, "blft_face_metrics"), FunctionDescriptor.ofVoid(ADDRESS, ADDRESS));
    charIndex = l.downcallHandle(find(lib, "blft_char_index"), FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
    setPixelSizes = l.downcallHandle(find(lib, "blft_set_pixel_sizes"), FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT));
    loadGlyph = l.downcallHandle(find(lib, "blft_load_glyph"),
        FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS));
    library = (MemorySegment) init.invoke();
    if (library.equals(MemorySegment.NULL)) throw new IllegalStateException("FT_Init_FreeType failed");
  }

  private static MemorySegment find(SymbolLookup lib, String name) {
    return lib.find(name).orElseThrow(() -> new IllegalArgumentException("no " + name));
  }

  /** Loads the bundled library for this platform, or a library at {@code override} (tests). Empty if unavailable. */
  public static Optional<FreeType> load(Path nativesDir) {
    Optional<Path> lib = Natives.extract(nativesDir, "blft", "2.13.2");
    if (lib.isEmpty()) {
      BadlionCosmetics.LOG.warn("No bundled FreeType for this platform; menu text uses the AWT fallback");
      return Optional.empty();
    }
    return loadFrom(lib.get());
  }

  /** Loads the shim library at {@code path}. */
  public static Optional<FreeType> loadFrom(Path path) {
    try {
      return Optional.of(new FreeType(SymbolLookup.libraryLookup(path, Arena.global())));
    } catch (Throwable t) {
      BadlionCosmetics.LOG.warn("FreeType {} failed to load: {}", path.getFileName(), t.toString());
      return Optional.empty();
    }
  }

  /** {@code FT_Library_Version}, e.g. {@code 2.13.2}. */
  public String version() {
    try {
      int v = (int) version.invoke(library);
      return v / 10000 + "." + v / 100 % 100 + "." + v % 100;
    } catch (Throwable t) {
      return "?";
    }
  }

  /** One {@code FT_Face} over font bytes copied to native memory that lives as long as the face (the whole session). */
  public final class Face {
    final MemorySegment face;
    /** {@code units_per_EM}, {@code ascender}, {@code descender}, {@code height}, underline position, thickness. */
    public final int unitsPerEm, ascender, descender, height, underlinePosition, underlineThickness;

    private Face(MemorySegment face, int[] m) {
      this.face = face;
      unitsPerEm = m[0];
      ascender = m[1];
      descender = m[2];
      height = m[3];
      underlinePosition = m[4];
      underlineThickness = m[5];
    }

    /** {@code FT_Get_Char_Index}; 0 when the face lacks the code point. */
    public int charIndex(int codePoint) {
      try {
        return (int) charIndex.invoke(face, codePoint);
      } catch (Throwable t) {
        return 0;
      }
    }

    /** {@code FT_Set_Pixel_Sizes(face, width, height)}; true on success. */
    public boolean setPixelSizes(int width, int height) {
      try {
        return (int) setPixelSizes.invoke(face, width, height) == 0;
      } catch (Throwable t) {
        return false;
      }
    }

    /** {@code FT_Load_Glyph(face, glyph, flags)} and the slot's bitmap, or null when FreeType reports an error. */
    public Glyph load(int glyph, int flags) {
      try {
        if ((int) loadGlyph.invoke(face, glyph, flags, out, buffer) != 0) return null;
        int w = out.getAtIndex(JAVA_INT, 0), rows = out.getAtIndex(JAVA_INT, 1), pitch = out.getAtIndex(JAVA_INT, 2);
        byte[] pixels = new byte[w * rows];
        MemorySegment buf = buffer.get(ADDRESS, 0);
        if (w > 0 && rows > 0 && !buf.equals(MemorySegment.NULL)) {
          // Badlion copies width*rows bytes (MP.java:285-287); with 8-bit grey bitmaps pitch == width, but copy per row
          // so a padded pitch can't shear the glyph.
          MemorySegment src = buf.reinterpret((long) Math.abs(pitch) * rows);
          for (int r = 0; r < rows; r++) MemorySegment.copy(src, JAVA_BYTE, (long) r * Math.abs(pitch), pixels, r * w, w);
        }
        return new Glyph(w, rows, out.getAtIndex(JAVA_INT, 3), out.getAtIndex(JAVA_INT, 4), out.getAtIndex(JAVA_INT, 5), pixels);
      } catch (Throwable t) {
        return null;
      }
    }
  }

  /** A rendered glyph: 8-bit coverage, {@code bitmap_left}, {@code bitmap_top} and {@code advance.x} in 26.6. */
  public record Glyph(int width, int rows, int left, int top, int advance26_6, byte[] pixels) {}

  /** {@code FT_New_Memory_Face(library, bytes, 0)}; null if FreeType can't open the font. */
  public Face newFace(byte[] bytes) {
    try {
      MemorySegment data = Arena.global().allocate(bytes.length);
      MemorySegment.copy(bytes, 0, data, JAVA_BYTE, 0, bytes.length);
      MemorySegment face = (MemorySegment) newFace.invoke(library, data, (long) bytes.length);
      if (face.equals(MemorySegment.NULL)) return null;
      MemorySegment m = Arena.global().allocate(JAVA_INT, 6);
      faceMetrics.invoke(face, m);
      return new Face(face, m.toArray(JAVA_INT));
    } catch (Throwable t) {
      return null;
    }
  }
}
