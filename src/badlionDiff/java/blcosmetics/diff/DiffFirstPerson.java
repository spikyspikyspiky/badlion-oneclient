package blcosmetics.diff;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Your arm band in first person: every catalog arm band, on each hand, classic and slim, drawn after each arm through
 * Badlion's {@code adz.a(player, aCV, hand)} (the {@code hooks/a} call at the end of {@code bln}'s renderRightArm /
 * renderLeftArm) against the mod's {@code ArmBandRenderer.firstPerson}, in the entity pass. Only the arm the band is on
 * draws it (the check is {@code hooks/a}'s, mirrored here; {@code adz.a} itself draws on whichever arm it's given).
 */
final class DiffFirstPerson implements BadlionDiff.Comparison {
  @Override public String name() { return "First-person arm band"; }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`adz.a(UQ, aCV, hand)` (`hooks/a`)", "`ArmBandRenderer.firstPerson`");
    DiffRender d = DiffRender.ready(env);
    Object cosmetics = DiffRender.cosmetics(env);
    Object bands = R.call(cosmetics, "bsr");
    Method draw = null;
    for (Method m : bands.getClass().getDeclaredMethods())
      if (m.getName().equals("a") && m.getParameterCount() == 3 && m.getReturnType() == boolean.class) draw = m;
    if (draw == null) throw new IllegalStateException("no adz.a(UQ, aCV, hand)");
    draw.setAccessible(true);
    Class<?> hand = draw.getParameterTypes()[2];
    Map<?, ?> registry = (Map<?, ?>) R.get(cosmetics, "registeredCosmetics");
    List<Integer> ids = new ArrayList<>();
    for (Object key : registry.keySet())
      if (R.call(key, "brw").toString().equals("ARM_BAND")) ids.add((int) R.call(key, "brv"));
    Collections.sort(ids);
    for (int id : ids) {
      if (!args.asset("ARM_BAND#" + id + "#") || d.mod.catalog.def(CosmeticType.ARM_BAND, id) == null) continue;
      for (boolean slim : new boolean[] {false, true})
        for (String side : new String[] {"RIGHT", "LEFT"})
          for (boolean leftArm : new boolean[] {false, true}) {
            String data = "{\"armBandData\":\"{\\\"hand\\\":\\\"" + side + "\\\"}\"}";
            DiffRender.Scenario s = new DiffRender.Scenario("first person, " + (slim ? "slim" : "classic") + ", band " + side
                + ", " + (leftArm ? "left" : "right") + " arm", slim, false, false, false, false, false, 0, 0, 0, 0, 0,
                Set.of("ARM_BAND"), false, data, "{}", Map.of());
            Object item = d.item("ARM_BAND", id, s);
            Map<String, java.util.function.Function<Object[], Object>> player = new HashMap<>();
            Object model = d.blModel(s);
            player.put("Wz", a -> model);
            player.put("Zx", a -> slim ? "slim" : "default");
            Object uq = env.proxy(env.type("UQ"), player);
            Object which = R.enumValue(hand, leftArm ? "LEFT" : "RIGHT");
            Equipped e = d.mod.item(CosmeticType.ARM_BAND, id, s);
            List<GlRecorder.Draw> bd = null, md = null;
            for (int i = 0; i < 4; i++) { // first sight: registers the texture, loads the mesh
              d.entityPass();
              if (side.equals(leftArm ? "LEFT" : "RIGHT")) R.invoke(draw, bands, uq, item, which); // hooks/a: the band's own arm only
              bd = new ArrayList<>(GlRecorder.draws);
              d.entityPass();
              d.mod.renderer.firstPersonArmBand(d.modelFor(s), slim, e, leftArm);
              md = new ArrayList<>(GlRecorder.draws);
              Direct.flush();
            }
            if (bd.isEmpty() && md.isEmpty()) {
              r.count("arm/hand pairs neither side draws");
              continue;
            }
            long n = Draws.compare(r, "arm band", "ARM_BAND " + id + " " + s.name(), bd, md, Draws.Options.ALL);
            r.count("triangles", n);
            r.count("first-person draws");
          }
    }
  }
}
