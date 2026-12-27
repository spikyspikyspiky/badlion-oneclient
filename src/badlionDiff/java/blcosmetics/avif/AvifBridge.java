package blcosmetics.avif;

/** badlionDiff: an AVIF file's frame count and size from its container (no decoding), for both sides' named textures. */
public final class AvifBridge {
  private AvifBridge() {}

  public static int frames(byte[] avif) throws java.io.IOException {
    return Isobmff.parse(avif).color().size();
  }

  /**
   * Width and height: a still image's {@code ispe} property (version/flags, width, height), else an image sequence's
   * {@code av01} sample entry (a visual sample entry: 24 bytes after the fourcc, then 16-bit width and height).
   */
  public static int[] size(byte[] avif) throws java.io.IOException {
    var b = java.nio.ByteBuffer.wrap(avif);
    int ispe = find(avif, "ispe");
    if (ispe >= 0) return new int[] {b.getInt(ispe + 8), b.getInt(ispe + 12)};
    int av01 = find(avif, "av01");
    if (av01 >= 0) return new int[] {b.getShort(av01 + 28) & 0xFFFF, b.getShort(av01 + 30) & 0xFFFF};
    throw new java.io.IOException("no size in AVIF");
  }

  private static int find(byte[] a, String fourcc) {
    byte[] f = fourcc.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    outer:
    for (int i = 4; i + 16 <= a.length; i++) {
      for (int k = 0; k < 4; k++) if (a[i + k] != f[k]) continue outer;
      return i;
    }
    return -1;
  }
}
