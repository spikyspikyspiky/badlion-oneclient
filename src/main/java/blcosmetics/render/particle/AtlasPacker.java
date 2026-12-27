package blcosmetics.render.particle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Badlion's sprite packer ({@code PL}, regions {@code PM}): a guillotine packer over a list of free regions kept sorted
 * smallest-first ({@code PM.compareTo}: shorter side, then longer side). A sprite takes the first free region it fits,
 * which is split until one piece is exactly its size; with no region left the packed area grows right or down, up to
 * {@code maxWidth} x {@code maxHeight}. Ported as is so sprites land where Badlion puts them (the same atlas UVs).
 */
final class AtlasPacker {
  /** A rectangle in the atlas, in pixels. */
  record Region(int x, int y, int width, int height) implements Comparable<Region> {
    @Override
    public int compareTo(Region o) {
      int n = Math.min(width, height) - Math.min(o.width, o.height);
      return n != 0 ? n : Math.max(width, height) - Math.max(o.width, o.height);
    }
  }

  private final List<Region> free = new ArrayList<>();
  private final int maxWidth, maxHeight;
  private int width, height;

  AtlasPacker(int width, int height, int maxWidth, int maxHeight) {
    this.width = width;
    this.height = height;
    this.maxWidth = maxWidth;
    this.maxHeight = maxHeight;
    free.add(new Region(0, 0, width, height));
  }

  /** {@code PL.aF}: a region of exactly {@code w} x {@code h}, or null when the atlas can't grow to fit it. */
  Region take(int w, int h) {
    int i = index(free, new Region(0, 0, w, h));
    for (; ; i++) {
      if (i >= free.size()) return grow(w, h);
      Region r = free.get(i);
      if (r.width >= w && r.height >= h) break;
    }
    Region r = free.get(i);
    while (r.width != w || r.height != h) {
      i = split(i, w, h);
      r = free.get(i);
    }
    return free.remove(i);
  }

  /** {@code PL.I}: cuts free region {@code n} along its longer leftover; returns the index of the piece that holds the sprite. */
  private int split(int n, int w, int h) {
    Region r = free.remove(n--), rest, kept;
    if (r.width - w < r.height - h) {
      rest = new Region(r.x, r.y + h, r.width, r.height - h);
      kept = new Region(r.x, r.y, r.width, h);
    } else {
      rest = new Region(r.x + w, r.y, r.width - w, r.height);
      kept = new Region(r.x, r.y, w, r.height);
    }
    List<Region> head = free.subList(0, n + 1);
    head.add(index(head, rest), rest);
    int k = index(head, kept);
    head.add(k, kept);
    return k;
  }

  /** {@code PL.aG}: extends the packed area to the right, else downward, leaving the uncovered strip free. */
  private Region grow(int w, int h) {
    if (width + w <= maxWidth && h <= maxHeight) {
      if (height > 0) {
        if (height > h) free.add(new Region(width, h, w, height - h));
        else if (height < h) free.add(new Region(0, height, width, h - height));
      }
      int x = width;
      width += w;
      height = Math.max(height, h);
      return new Region(x, 0, w, h);
    }
    if (w <= maxWidth && height + h <= maxHeight) {
      if (width > 0) {
        if (width > w) free.add(new Region(w, height, width - w, h));
        else if (width < w) free.add(new Region(width, 0, w - width, height));
      }
      int y = height;
      height += h;
      width = Math.max(width, w);
      return new Region(0, y, w, h);
    }
    return null;
  }

  private static int index(List<Region> list, Region r) {
    int n = Collections.binarySearch(list, r);
    return n < 0 ? -(n + 1) : n;
  }

  /** The packed area's size ({@code PL.getWidth/getHeight}), which can exceed the atlas texture once it has grown. */
  int width() { return width; }
  int height() { return height; }
}
