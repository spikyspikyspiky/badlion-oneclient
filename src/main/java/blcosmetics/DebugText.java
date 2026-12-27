package blcosmetics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;

/** Lays the mod's F3 lines out beside F3's right-hand column ({@code DebugOverlayMixin}). */
public final class DebugText {
  private DebugText() {}

  /** Continuation lines start with this, so a wrapped line still reads as one. */
  static final String INDENT = "  ";
  /** A row with less room than this (a long line on the right) stays empty; F3 skips empty lines but keeps the row. */
  static final int MIN_ROOM = 60;

  /**
   * Splits {@code lines} into rows, each no wider than its row's room ({@code room} of the row index, counted from the
   * first of these rows): breaks after "; ", then ", ", then a space, and only mid-word for a word wider than the room on
   * its own. A row with less than {@link #MIN_ROOM} is left empty.
   */
  public static List<String> layout(List<String> lines, IntUnaryOperator room, ToIntFunction<String> measure) {
    List<String> out = new ArrayList<>();
    for (String line : lines) {
      String rest = line;
      boolean first = true;
      while (true) {
        int width = room.applyAsInt(out.size());
        if (width < MIN_ROOM) {
          out.add("");
          continue;
        }
        String text = (first ? "" : INDENT) + rest;
        if (measure.applyAsInt(text) <= width) {
          out.add(text);
          break;
        }
        int end = fit(text, width, measure);
        int cut = breakAt(text, end, first ? 0 : INDENT.length());
        out.add(text.substring(0, cut).stripTrailing());
        rest = text.substring(cut).stripLeading();
        first = false;
        if (rest.isEmpty()) break;
      }
    }
    return out;
  }

  /** The longest prefix of {@code text} that fits, at least one character past {@code INDENT} so the layout ends. */
  private static int fit(String text, int width, ToIntFunction<String> measure) {
    int lo = INDENT.length() + 1, hi = text.length();
    while (lo < hi) {
      int mid = (lo + hi + 1) >>> 1;
      if (measure.applyAsInt(text.substring(0, mid)) <= width) lo = mid;
      else hi = mid - 1;
    }
    return lo;
  }

  /** Where to cut {@code text[0, end)}: after the last "; ", else ", ", else space, else at {@code end}. */
  private static int breakAt(String text, int end, int start) {
    for (String sep : new String[] {"; ", ", ", " "}) {
      int i = text.lastIndexOf(sep, end - sep.length());
      if (i > start) return i + sep.length();
    }
    return end;
  }
}
