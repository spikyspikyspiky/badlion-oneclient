package blcosmetics.diff;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.render.CapeRenderer;
import blcosmetics.render.FrameClock;
import blcosmetics.render.RenderContext;
import java.util.*;

/**
 * Cape physics over time: every cape in Badlion's catalog (flat ones through {@code aDX} with {@code aed}/{@code aDZ}
 * strips, MD5 ones through {@code aDI}) in Badlion's default style (dynamic, shoulders), every 10th also in the other
 * styles and without shoulders, worn by one wearer through 240
 * frames of scripted motion: walking off, sprinting, turning, a jump, sneaking, standing still, falling. Each frame the
 * wearer's motion goes to both sides as Badlion's {@code ap_2.a(ada, bet, f)} and the mod's {@code RenderContext.of} take
 * it; the dynamic cape's 60 Hz clock ({@code aDZ.ay} / {@code CapeRenderer.frameTick}) and the cosmetic tick counters
 * ({@code aCY.brZ} / {@code FrameClock.tick}) advance in step. Every other frame's draws are compared as in "Cosmetic
 * draws" (positions, texture coordinates, colours, GL state, bound frame).
 */
final class DiffCapes implements BadlionDiff.Comparison {
  @Override public String name() { return "Cape physics"; }

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`aDX` (`aDZ` waves, `aDZ.ay`), `aDI`, `aCY.brZ`, fed by `ap_2.a(ada, bet, f)`",
        "`CapeRenderer` (`frameTick`), `Md5Cosmetics` cape, `FrameClock.tick`, fed as `RenderContext.of`");
    DiffRender d = DiffRender.ready(env);
    Object cosmetics = DiffRender.cosmetics(env);
    Map<?, ?> registry = (Map<?, ?>) R.get(cosmetics, "registeredCosmetics");
    List<Integer> capes = new ArrayList<>();
    for (Object key : registry.keySet())
      if (R.call(key, "brw").toString().equals("CAPE") && (int) R.call(key, "brv") > 1) capes.add((int) R.call(key, "brv"));
    Collections.sort(capes);
    Class<?> dynamic = env.type("aDZ");
    for (int k = 0; k < capes.size(); k++) {
      int id = capes.get(k);
      if (!args.asset("CAPE#" + id + "#") || d.mod.catalog.def(CosmeticType.CAPE, id) == null) continue;
      boolean everyStyle = k % 10 == 0 || !args.assets().isEmpty(); // every cape in Badlion's default style, every 10th in all
      for (String style : new String[] {"RECTANGLE", "CURVED_RECTANGLE", "DYNAMIC_CURVE"})
        for (boolean shoulders : new boolean[] {true, false}) {
          if (!shoulders && !style.equals("DYNAMIC_CURVE")) continue;
          if (!everyStyle && !(shoulders && style.equals("DYNAMIC_CURVE"))) continue;
          String global = "{\"cloakRenderType\":\"" + style + "\",\"shoulders\":" + shoulders + "}";
          DiffRender.Scenario base = DiffRender.STANDING.with(style + (shoulders ? " with shoulders" : ""), Set.of("CAPE"), false, "{}", global);
          Object item = d.item("CAPE", id, base), ada = d.ada(base);
          Equipped equipped = d.mod.item(CosmeticType.CAPE, id, base);
          RenderContext c = d.mod.context(base);
          // A fresh wearer each run: both sides keep one dynamic cape per wearer (aCY.bsn() / CapeRenderer.dynamic).
          ((Map<?, ?>) R.call(cosmetics, "bsn")).clear();
          ((Map<?, ?>) R.get(R.get(d.mod.renderer, "capes"), "dynamic")).clear();
          for (int i = 0; i < 6; i++) { // first sight: registers textures, loads meshes
            d.drawBadlion(List.of(item), ada, base);
            d.mod.drawMod(List.of(equipped), c, base);
            Direct.flush();
          }
          double walk = 0, yaw = 0;
          for (int frame = 0; frame < 240; frame++) {
            Hooks.millis += 16 + (frame % 7 == 3 ? 9 : 0);
            R.callStatic(dynamic, "ay", Hooks.nanos());
            CapeRenderer.frameTick(Hooks.nanos());
            if (frame % 3 == 0) {
              R.call(cosmetics, "brZ");
              FrameClock.tick();
            }
            // The script: 0-40 walk off, 40-90 sprint and turn, 90-110 jump, 110-150 sneak, 150-190 still, 190-240 fall.
            double speed = frame < 40 ? frame / 40.0 * 0.1 : frame < 90 ? 0.28 : frame < 150 ? 0.12 : frame < 190 ? 0 : 0.05;
            if (frame >= 40 && frame < 90) yaw += 2.5;
            walk += speed;
            boolean sneaking = frame >= 110 && frame < 150;
            double dy = frame >= 90 && frame < 110 ? Math.sin((frame - 90) / 20.0 * Math.PI) * 0.4 : frame >= 190 ? -0.5 - (frame - 190) * 0.02 : 0;
            float bodyYaw = (float) yaw;
            double rad = Math.toRadians(bodyYaw);
            // Cape trail (chasing position minus position): behind the walking direction, lagging by speed.
            DiffRender.Motion m = new DiffRender.Motion(Math.sin(rad) * speed * 1.5, -dy * 0.3, -Math.cos(rad) * speed * 1.5, bodyYaw,
                (float) Math.min(0.1, speed), walk, -Math.sin(rad) * speed, dy, Math.cos(rad) * speed, bodyYaw - 1.5f, bodyYaw + 10, 5);
            DiffRender.Scenario s = new DiffRender.Scenario(base.name() + " frame " + frame, false, sneaking, false, false, false, false,
                (float) walk * 3, (float) Math.min(1, speed * 6), frame, 10, 5, Set.of("CAPE"), false, "{}", global, Map.of());
            R.call(ada, "a", DiffRender.SKIN, sneaking, false, false, false, false, false, false, false, false);
            m.apply(ada);
            c.sneaking = sneaking;
            m.apply(c);
            List<GlRecorder.Draw> bd = d.drawBadlion(List.of(item), ada, s), md = d.mod.drawMod(List.of(equipped), c, s);
            Direct.flush();
            if (frame % 2 != 0) continue;
            long n = Draws.compare(r, "cape", "CAPE " + id + " " + s.name(), bd, md, Draws.Options.ALL);
            r.count("triangles", n);
            r.count("frames");
            if (n == 0 && !(bd.isEmpty() && md.isEmpty())) break;
          }
          r.count("cape runs");
        }
    }
  }
}
