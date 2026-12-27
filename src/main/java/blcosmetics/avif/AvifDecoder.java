package blcosmetics.avif;

import java.io.IOException;
import java.util.List;

/**
 * Turns an AVIF file into RGBA frames, as Badlion's native {@code Wrapper.loadResource(ByteBuffer, AVIFInfo)}
 * does (research/src/net/badlion/client/Wrapper.java:1026): one buffer per frame of an image sequence, all the same size,
 * straight (not premultiplied) alpha. Frame timing is not used: Badlion times frames from cosmetics.json.
 */
public interface AvifDecoder {
  Image decode(byte[] avif) throws IOException;

  /** A short name for logs and F3. */
  String name();

  /**
   * Decoded frames. Each frame is {@code width * height} pixels as {@code 0xAARRGGBB} ints, rows top to bottom (the
   * layout of {@code BufferedImage.TYPE_INT_ARGB}). {@code frames} is a mutable list owned by the caller, which may
   * null out entries it has consumed to free memory early ({@code CosmeticTextures.load}).
   */
  record Image(int width, int height, List<int[]> frames) {}
}
