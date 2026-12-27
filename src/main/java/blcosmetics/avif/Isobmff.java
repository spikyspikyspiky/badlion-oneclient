package blcosmetics.avif;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits an AVIF file into AV1 samples: the colour frames and, when the file has one, the alpha frames. Image
 * sequences ({@code avis}) are read from their tracks ({@code moov}); the alpha track is the one with a {@code tref/auxl}.
 * Still images are read from {@code meta}: the primary item and the item whose {@code iref/auxl} points at it. This is
 * all the container structure Badlion's files use (libavif output: one colour and one alpha track or item).
 */
final class Isobmff {
  private Isobmff() {}

  /** The AV1 samples of one file, in presentation order. {@code alpha} is empty for opaque images. */
  record Av1Streams(List<byte[]> color, List<byte[]> alpha) {}

  static Av1Streams parse(byte[] file) throws IOException {
    Map<String, Box> top = children(ByteBuffer.wrap(file));
    Box moov = top.get("moov");
    if (moov != null) return tracks(file, moov);
    Box meta = top.get("meta");
    if (meta == null) throw new IOException("Not an AVIF file (no moov or meta box)");
    return items(file, fullBoxBody(meta));
  }

  // ---- image sequences ----

  private static Av1Streams tracks(byte[] file, Box moov) throws IOException {
    List<byte[]> color = null, alpha = List.of();
    for (Box trak : all(moov, "trak")) {
      Map<String, Box> boxes = children(trak.body());
      boolean isAlpha = boxes.containsKey("tref") && children(boxes.get("tref").body()).containsKey("auxl");
      Box stbl = path(trak, "mdia", "minf", "stbl");
      if (stbl == null) continue;
      List<byte[]> samples = samples(file, stbl);
      if (isAlpha) alpha = samples;
      else if (color == null) color = samples;
    }
    if (color == null) throw new IOException("AVIF sequence has no colour track");
    return new Av1Streams(color, alpha);
  }

  private static List<byte[]> samples(byte[] file, Box stbl) throws IOException {
    Map<String, Box> boxes = children(stbl.body());
    ByteBuffer stsz = fullBoxBody(require(boxes, "stsz"));
    int fixedSize = stsz.getInt(), count = stsz.getInt();
    int[] sizes = new int[count];
    for (int i = 0; i < count; i++) sizes[i] = fixedSize != 0 ? fixedSize : stsz.getInt();

    long[] chunkOffsets;
    if (boxes.containsKey("stco")) {
      ByteBuffer stco = fullBoxBody(boxes.get("stco"));
      chunkOffsets = new long[stco.getInt()];
      for (int i = 0; i < chunkOffsets.length; i++) chunkOffsets[i] = Integer.toUnsignedLong(stco.getInt());
    } else {
      ByteBuffer co64 = fullBoxBody(require(boxes, "co64"));
      chunkOffsets = new long[co64.getInt()];
      for (int i = 0; i < chunkOffsets.length; i++) chunkOffsets[i] = co64.getLong();
    }

    ByteBuffer stsc = fullBoxBody(require(boxes, "stsc"));
    int runs = stsc.getInt();
    int[] firstChunk = new int[runs], perChunk = new int[runs];
    for (int i = 0; i < runs; i++) {
      firstChunk[i] = stsc.getInt();
      perChunk[i] = stsc.getInt();
      stsc.getInt(); // sample description index
    }

    List<byte[]> out = new ArrayList<>(count);
    int sample = 0;
    for (int chunk = 1; chunk <= chunkOffsets.length && sample < count; chunk++) {
      int run = 0;
      while (run + 1 < runs && firstChunk[run + 1] <= chunk) run++;
      long offset = chunkOffsets[chunk - 1];
      for (int i = 0; i < perChunk[run] && sample < count; i++, sample++) {
        out.add(slice(file, offset, sizes[sample]));
        offset += sizes[sample];
      }
    }
    return out;
  }

  // ---- still images ----

  private static Av1Streams items(byte[] file, ByteBuffer meta) throws IOException {
    Map<String, Box> boxes = children(meta);
    Box pitmBox = require(boxes, "pitm");
    ByteBuffer pitm = fullBoxBody(pitmBox);
    int primary = pitmBox.version() == 0 ? Short.toUnsignedInt(pitm.getShort()) : pitm.getInt();

    Map<Integer, byte[]> data = locations(file, require(boxes, "iloc"));
    Integer alphaItem = null;
    if (boxes.containsKey("iref")) {
      Box iref = boxes.get("iref");
      int version = iref.version();
      ByteBuffer refs = fullBoxBody(iref);
      while (refs.remaining() >= 8) {
        int start = refs.position(), size = refs.getInt();
        String type = type(refs.getInt());
        int from = version == 0 ? Short.toUnsignedInt(refs.getShort()) : refs.getInt();
        int n = Short.toUnsignedInt(refs.getShort());
        for (int i = 0; i < n; i++) {
          int to = version == 0 ? Short.toUnsignedInt(refs.getShort()) : refs.getInt();
          if (type.equals("auxl") && to == primary) alphaItem = from;
        }
        refs.position(start + size);
      }
    }
    byte[] color = data.get(primary);
    if (color == null) throw new IOException("AVIF primary item has no data");
    byte[] alpha = alphaItem == null ? null : data.get(alphaItem);
    return new Av1Streams(List.of(color), alpha == null ? List.of() : List.of(alpha));
  }

  /** {@code iloc}: item id to its bytes (all extents joined). Only file-offset items (construction method 0). */
  private static Map<Integer, byte[]> locations(byte[] file, Box iloc) throws IOException {
    int version = iloc.version();
    ByteBuffer b = fullBoxBody(iloc);
    int sizes = Short.toUnsignedInt(b.getShort());
    int offsetSize = sizes >> 12 & 15, lengthSize = sizes >> 8 & 15, baseSize = sizes >> 4 & 15;
    int indexSize = version >= 1 ? sizes & 15 : 0;
    int count = version < 2 ? Short.toUnsignedInt(b.getShort()) : b.getInt();
    Map<Integer, byte[]> out = new HashMap<>();
    for (int i = 0; i < count; i++) {
      int id = version < 2 ? Short.toUnsignedInt(b.getShort()) : b.getInt();
      int method = version >= 1 ? b.getShort() & 15 : 0;
      b.getShort(); // data reference index
      long base = sized(b, baseSize);
      int extents = Short.toUnsignedInt(b.getShort());
      byte[] joined = new byte[0];
      for (int e = 0; e < extents; e++) {
        sized(b, indexSize);
        long offset = sized(b, offsetSize), length = sized(b, lengthSize);
        if (method != 0) continue;
        byte[] part = slice(file, base + offset, (int) length);
        int old = joined.length;
        joined = Arrays.copyOf(joined, old + part.length);
        System.arraycopy(part, 0, joined, old, part.length);
      }
      if (method == 0) out.put(id, joined);
    }
    return out;
  }

  private static long sized(ByteBuffer b, int bytes) {
    return switch (bytes) {
      case 0 -> 0;
      case 4 -> Integer.toUnsignedLong(b.getInt());
      case 8 -> b.getLong();
      default -> throw new IllegalArgumentException("Unsupported iloc field size " + bytes);
    };
  }

  // ---- boxes ----

  /** A box: its four-character type and its body (after the header). */
  private record Box(String type, ByteBuffer body) {
    /** A full box's version byte. */
    int version() { return body.get(0) & 0xFF; }
  }

  /** The boxes in {@code body}, in order. */
  private static List<Box> list(ByteBuffer body) {
    ByteBuffer b = body.duplicate();
    List<Box> out = new ArrayList<>();
    while (b.remaining() >= 8) {
      int start = b.position();
      long size = Integer.toUnsignedLong(b.getInt());
      String type = type(b.getInt());
      if (size == 1) size = b.getLong();
      else if (size == 0) size = b.limit() - start;
      int bodyStart = b.position();
      if (size < bodyStart - start || start + size > b.limit()) break;
      out.add(new Box(type, b.duplicate().position(bodyStart).limit((int) (start + size)).slice()));
      b.position((int) (start + size));
    }
    return out;
  }

  /** The boxes in {@code body} by type (the first of each type). */
  private static Map<String, Box> children(ByteBuffer body) {
    Map<String, Box> out = new HashMap<>();
    for (Box box : list(body)) out.putIfAbsent(box.type(), box);
    return out;
  }

  private static List<Box> all(Box parent, String type) {
    return list(parent.body()).stream().filter(b -> b.type().equals(type)).toList();
  }

  /** A full box's body after its version and flags. */
  private static ByteBuffer fullBoxBody(Box box) {
    return box.body().duplicate().position(4).slice();
  }

  private static Box path(Box box, String... types) {
    Box current = box;
    for (String t : types) {
      current = children(current.body()).get(t);
      if (current == null) return null;
    }
    return current;
  }

  private static Box require(Map<String, Box> boxes, String type) throws IOException {
    Box box = boxes.get(type);
    if (box == null) throw new IOException("AVIF file has no " + type + " box");
    return box;
  }

  private static byte[] slice(byte[] file, long offset, int length) throws IOException {
    if (offset < 0 || length < 0 || offset + length > file.length) throw new IOException("AVIF sample outside the file");
    return Arrays.copyOfRange(file, (int) offset, (int) offset + length);
  }

  private static String type(int fourcc) {
    return new String(new byte[] {(byte) (fourcc >> 24), (byte) (fourcc >> 16), (byte) (fourcc >> 8), (byte) fourcc},
        java.nio.charset.StandardCharsets.ISO_8859_1);
  }
}
