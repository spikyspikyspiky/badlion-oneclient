package blcosmetics;

import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;

/**
 * {@link DebugText#layout}: every row fits its own room, nothing is lost, breaks fall after "; " where one fits, and a
 * row with too little room stays empty.
 */
public final class DebugTextTest {
  public static void main(String[] args) {
    ToIntFunction<String> width = s -> s.length() * 6; // the 1.8.9 font is about 6 px per character
    String status = "Badlion Cosmetics: 3397 cosmetics, dav1d 1.5.3 + macOS ImageIO; sign-in signed in as Player;"
        + " 4 owned, 0 active; lookup idle, 0 cached, 0 requests; tracker connected; 120 textures";
    String source = "Badlion Cosmetics: Badlion install (assets 1986, the newest known)";
    // Rows beside short right-hand lines, one beside a very long one (row 2), then free rows.
    IntUnaryOperator room = row -> row == 2 ? 40 : row < 6 ? 200 : 400;
    List<String> out = DebugText.layout(List.of(source, status), room, width);
    for (int row = 0; row < out.size(); row++) {
      String l = out.get(row);
      if (width.applyAsInt(l) > Math.max(0, room.applyAsInt(row))) throw new AssertionError("row " + row + " too wide: " + l);
    }
    if (!out.get(2).isEmpty()) throw new AssertionError("a row with too little room stays empty: " + out.get(2));
    String joined = String.join(" ", out).replace(DebugText.INDENT, " ").replaceAll(" +", " ").trim();
    if (!joined.equals(source + " " + status)) throw new AssertionError("text changed: " + joined);

    List<String> two = DebugText.layout(List.of("aaaa; bbbb; cccc"), row -> 6 * 12, width);
    if (!two.equals(List.of("aaaa; bbbb;", "  cccc"))) throw new AssertionError("breaks after \"; \": " + two);
    List<String> one = DebugText.layout(List.of(source), row -> 2000, width);
    if (!one.equals(List.of(source))) throw new AssertionError("a line that fits stays whole: " + one);
    System.out.println("DebugTextTest ok");
  }
}
