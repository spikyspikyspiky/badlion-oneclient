package blcosmetics.diff;

/**
 * Whole loadouts in sequence with the GL state carried from one cosmetic, and one player, to the next, and the state
 * left for what Minecraft draws afterwards (audit 6 H2): {@link DiffRender#loadouts}.
 */
final class DiffLoadouts implements BadlionDiff.Comparison {
  @Override public String name() { return "Loadouts"; }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`aCY.a(list, ada, model)` over whole loadouts, twice in a row", "`CosmeticRenderer.dispatch` over the same loadouts");
    DiffRender.ready(env).loadouts(r);
  }
}
