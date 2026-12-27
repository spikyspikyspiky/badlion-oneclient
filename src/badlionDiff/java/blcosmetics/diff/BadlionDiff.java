package blcosmetics.diff;

import java.nio.file.*;
import java.util.*;

/**
 * {@code ./gradlew badlionDiff}: runs Badlion Client's own code (installed, decrypted at test time) beside the mod's over
 * Badlion's whole catalog and exits 1 on any difference. Arguments: {@code only=<comparison,...>} runs some comparisons
 * (names as in the report, lower case, prefix match, `_` for a space); {@code asset=<substring,...>} narrows each comparison to matching
 * assets. Skips with a note (exit 0) without Badlion.
 */
public final class BadlionDiff {
  private BadlionDiff() {}

  /** A comparison: Badlion's code against the mod's for one area. */
  interface Comparison {
    String name();

    void run(Env env, Report r, Args args) throws Exception;
  }

  record Args(Set<String> only, List<String> assets) {
    boolean wants(String comparison) {
      if (only.isEmpty()) return true;
      String c = comparison.toLowerCase(Locale.ROOT);
      return only.stream().anyMatch(o -> c.startsWith(o.replace('_', ' ')));
    }

    boolean asset(String name) {
      return assets.isEmpty() || assets.stream().anyMatch(name::contains);
    }
  }

  static final List<Comparison> COMPARISONS = List.of(
      new DiffMd5(),
      new DiffEmotes(),
      new DiffFrames(),
      new DiffRender(),
      new DiffCapes(),
      new DiffCards(), new DiffFirstPerson(), new DiffLoadouts(), new DiffSprays(), new DiffIntegration(),
      new DiffItems(), new DiffEmoteEffects(), new DiffNameTags(), new DiffHdSkins(), new DiffGlState(), new DiffModelview());

  public static void main(String[] argv) {
    int code = 1;
    try {
      code = run(argv);
    } catch (Throwable t) {
      t.printStackTrace();
    } finally {
      System.exit(code); // Badlion's worker threads aren't daemons
    }
  }

  private static int run(String[] argv) throws Exception {
    Set<String> only = new LinkedHashSet<>();
    List<String> assets = new ArrayList<>();
    for (String a : argv) {
      if (a.startsWith("only=")) only.addAll(Arrays.asList(a.substring(5).toLowerCase(Locale.ROOT).split(",")));
      else if (a.startsWith("asset=")) assets.addAll(Arrays.asList(a.substring(6).split(",")));
      else if (!a.isBlank()) throw new IllegalArgumentException("unknown argument " + a);
    }
    Args args = new Args(only, assets);
    Optional<DiffBadlion> bl = DiffBadlion.open();
    if (bl.isEmpty()) return 0;
    Env env = new Env(bl.get());
    boolean failed = false;
    for (Comparison c : COMPARISONS) {
      if (!args.wants(c.name())) continue;
      System.out.println("badlionDiff: " + c.name());
      Report r = new Report(c.name(), "", "");
      long t0 = System.currentTimeMillis();
      try {
        c.run(env, r, args);
      } catch (Throwable t) {
        failed = true;
        r.diff("harness error", t.toString());
        t.printStackTrace();
      }
      r.millis = System.currentTimeMillis() - t0;
      System.out.println("  " + r.coverage + " differences " + r.differenceTotal());
      failed |= r.differenceTotal() > 0;
    }
    Report.write(Paths.get("build/badlionDiff/report.md"));
    System.out.println("badlionDiff: report in build/badlionDiff/report.md" + (failed ? " (differences found)" : " (no differences)"));
    return failed ? 1 : 0;
  }
}
