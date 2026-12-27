package blcosmetics.diff;

import java.nio.file.*;
import java.util.*;

/**
 * One comparison's tally: what was compared (coverage counters), the differences (the first few of each kind kept with
 * their numbers) and what was left out and why. {@link #write} renders every comparison into
 * {@code build/badlionDiff/report.md}, the table 19-stage5-differential.md quotes.
 */
final class Report {
  String name, badlion, mod;
  final Map<String, Long> coverage = new LinkedHashMap<>();
  final Map<String, List<String>> differences = new LinkedHashMap<>();
  final Map<String, Long> differenceCounts = new LinkedHashMap<>();
  final List<String> notes = new ArrayList<>();
  double worst;
  String worstAt = "";
  long millis;

  static final List<Report> all = new ArrayList<>();
  static final boolean DUMP = Boolean.getBoolean("badlionDiff.dump");

  Report(String name, String badlion, String mod) {
    this.name = name;
    this.badlion = badlion;
    this.mod = mod;
    all.add(this);
  }

  /** The Badlion and mod code a comparison runs, for the report's table. */
  void describe(String badlionCode, String modCode) {
    badlion = badlionCode;
    mod = modCode;
  }

  void count(String what, long n) { coverage.merge(what, n, Long::sum); }

  void count(String what) { count(what, 1); }

  /**
   * Features the mod doesn't have yet, by the start of a difference's detail: counted as coverage ("known gap"), not as
   * differences, so the task still fails on anything else. Each names its audit 17 inventory entry (stage 6).
   */
  static final Map<String, String> KNOWN_GAPS = Map.of();

  /** A difference of some kind; the first 8 of each kind are kept with their detail. */
  void diff(String kind, String detail) {
    for (Map.Entry<String, String> gap : KNOWN_GAPS.entrySet())
      if (detail.startsWith(gap.getKey())) {
        count("known gap: " + gap.getValue());
        return;
      }
    differenceCounts.merge(kind, 1L, Long::sum);
    List<String> l = differences.computeIfAbsent(kind, k -> new ArrayList<>());
    if (l.size() < 8) l.add(detail);
    if (DUMP || differenceCounts.get(kind) <= 3) System.out.println("  DIFF [" + name + "] " + kind + ": " + detail);
  }

  /** Compares two numbers within {@code tol}; records the largest gap seen. */
  boolean close(String kind, String where, double badlionValue, double modValue, double tol) {
    double d = Math.abs(badlionValue - modValue);
    if (Double.isNaN(badlionValue) && Double.isNaN(modValue)) return true;
    if (Double.isNaN(d)) d = Double.POSITIVE_INFINITY;
    if (d > worst && d <= tol) {
      worst = d;
      worstAt = where;
    }
    if (d > tol) {
      diff(kind, where + ": Badlion " + badlionValue + ", mod " + modValue);
      return false;
    }
    return true;
  }

  long differenceTotal() {
    return differenceCounts.values().stream().mapToLong(Long::longValue).sum();
  }

  void note(String n) { notes.add(n); }

  static void write(Path out) throws java.io.IOException {
    StringBuilder b = new StringBuilder("# badlionDiff report\n\n| Comparison | Badlion code | Mod code | Coverage | Differences |\n|---|---|---|---|---|\n");
    for (Report r : all) {
      StringJoiner cov = new StringJoiner(", ");
      r.coverage.forEach((k, v) -> cov.add(String.format("%,d %s", v, k)));
      b.append("| ").append(r.name).append(" | ").append(r.badlion).append(" | ").append(r.mod).append(" | ").append(cov)
          .append(" | ").append(r.differenceTotal()).append(" |\n");
    }
    for (Report r : all) {
      b.append("\n## ").append(r.name).append(String.format(" (%.1f s)\n\n", r.millis / 1000.0));
      if (r.worstAt.length() > 0) b.append(String.format("Largest gap within tolerance: %.3g (%s)\n\n", r.worst, r.worstAt));
      r.differences.forEach((k, l) -> {
        b.append("- **").append(k).append("** (").append(r.differenceCounts.get(k)).append(")\n");
        for (String d : l) b.append("  - ").append(d).append('\n');
      });
      for (String n : r.notes) b.append("- ").append(n).append('\n');
    }
    Files.createDirectories(out.getParent());
    Files.writeString(out, b);
  }
}
