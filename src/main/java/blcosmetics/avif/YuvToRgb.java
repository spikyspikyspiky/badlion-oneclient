package blcosmetics.avif;

/**
 * libavif's YUV to RGB conversion ({@code avifImageYUVToRGB}, its exact float path, 8-bit): Y and the chroma planes are
 * normalised by the stream's range, the matrix coefficients from the AV1 sequence header pick Kr and Kb, and each
 * channel rounds as {@code (int) (v * 255 + 0.5)}. Badlion's files are 8-bit 4:4:4, BT.601 matrix, full range
 * ({@code colr nclx 1/13/6, full}); 4:2:0 and 4:2:2 use nearest chroma, enough for any other file.
 */
final class YuvToRgb {
  private YuvToRgb() {}

  /** AV1 matrix_coefficients (ISO/IEC 23091-4) to {Kr, Kb}; 0 is identity (GBR), handled separately. */
  static float[] coefficients(int matrix) {
    return switch (matrix) {
      case 1 -> new float[] {0.2126f, 0.0722f}; // BT.709
      case 4 -> new float[] {0.30f, 0.11f}; // FCC
      case 5, 6 -> new float[] {0.299f, 0.114f}; // BT.470BG, BT.601
      case 7 -> new float[] {0.212f, 0.087f}; // SMPTE 240
      case 9, 10 -> new float[] {0.2627f, 0.0593f}; // BT.2020
      default -> new float[] {0.299f, 0.114f}; // unspecified: libavif falls back to BT.601
    };
  }

  /**
   * Converts one 8-bit picture. {@code layout} is dav1d's (0 = 4:0:0, 1 = 4:2:0, 2 = 4:2:2, 3 = 4:4:4); planes are given
   * with their strides. Alpha is filled with 255; {@link #applyAlpha} merges an alpha plane afterwards.
   */
  static int[] convert(int w, int h, int layout, boolean fullRange, int matrix,
      byte[] y, int yStride, byte[] u, byte[] v, int uvStride) {
    float[] k = coefficients(matrix);
    float kr = k[0], kb = k[1], kg = 1 - kr - kb;
    int[] out = new int[w * h];
    for (int row = 0; row < h; row++) {
      int cRow = layout == 1 ? row >> 1 : row;
      for (int col = 0; col < w; col++) {
        int cCol = layout == 1 || layout == 2 ? col >> 1 : col;
        float yy = unormY(y[row * yStride + col] & 0xFF, fullRange);
        float r, g, b;
        if (layout == 0) {
          r = g = b = yy;
        } else {
          float cb = unormUV(u[cRow * uvStride + cCol] & 0xFF, fullRange);
          float cr = unormUV(v[cRow * uvStride + cCol] & 0xFF, fullRange);
          if (matrix == 0) { // identity: G=Y, B=U, R=V
            g = yy;
            b = cb + 0.5f;
            r = cr + 0.5f;
          } else {
            r = yy + (2 * (1 - kr)) * cr;
            b = yy + (2 * (1 - kb)) * cb;
            g = yy - ((2 * ((kr * (1 - kr) * cr) + (kb * (1 - kb) * cb))) / kg);
          }
        }
        out[row * w + col] = 0xFF000000 | channel(r) << 16 | channel(g) << 8 | channel(b);
      }
    }
    return out;
  }

  /** Puts an 8-bit alpha plane (the alpha stream's Y) into {@code argb}; limited range expands to full, as libavif does. */
  static void applyAlpha(int[] argb, int w, int h, byte[] a, int stride, boolean fullRange) {
    for (int row = 0; row < h; row++)
      for (int col = 0; col < w; col++) {
        int value = a[row * stride + col] & 0xFF;
        if (!fullRange) value = Math.max(0, Math.min(255, Math.round((value - 16) * 255f / 219f)));
        int i = row * w + col;
        argb[i] = (argb[i] & 0x00FFFFFF) | value << 24;
      }
  }

  private static float unormY(int value, boolean full) {
    return full ? value / 255f : (value - 16) / 219f;
  }

  private static float unormUV(int value, boolean full) {
    return full ? value / 255f - 0.5f : (value - 128) / 224f;
  }

  private static int channel(float v) {
    float clamped = Math.max(0, Math.min(1, v));
    return (int) (clamped * 255 + 0.5f);
  }
}
