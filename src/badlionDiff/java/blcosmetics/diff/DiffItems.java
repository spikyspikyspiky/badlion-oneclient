package blcosmetics.diff;

import blcosmetics.BadlionConfig;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.render.ItemCosmetics;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.Function;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * Item cosmetics (swords, bows): every catalog sword and bow through Badlion's {@code aer_0.a(aes, UQ, vh, aV, aCV)}
 * (aer_0.java:250-310, with {@code aer_0.cxH}'s renderer from the catalog load) against the mod's
 * {@code ItemCosmetics.draw}, for each transform (none, third and first person, inventory, menu preview), each sword
 * material, plain and enchanted (the glint passes), the bow's pull stages, on the back (no hand draw), animated frames at
 * several clock times, and the first-person scale. Badlion's item stacks are proxies of its {@code vh} interface (the
 * item kind, the material by item, enchanted); the mod gets real stacks. "Cosmetic Effects" (the beam's glow
 * framebuffer) is off on both sides here; the framebuffer has its own comparison.
 */
final class DiffItems implements BadlionDiff.Comparison {
  @Override public String name() { return "Item cosmetics"; }

  private static final String[] MATERIALS = {"WOODEN_SWORD", "STONE_SWORD", "IRON_SWORD", "GOLDEN_SWORD", "DIAMOND_SWORD"};
  private static final String[] TRANSFORMS = {"NONE", "THIRD_PERSON_RIGHT_HAND", "FIRST_PERSON_RIGHT_HAND", "GUI", "PREVIEW"};

  @Override
  public void run(Env env, Report r, BadlionDiff.Args args) throws Exception {
    r.describe("`aer_0.a(aes, UQ, vh, aV, aCV)` and `aer_0.cxH` (`aEA`, `aex`, `aey`, `aeu`/`aev`, `aet`), glint `aer_0.c`/`aw`",
        "`ItemCosmetics.draw` and its renderers");
    DiffRender d = DiffRender.ready(env);
    Object cosmetics = DiffRender.cosmetics(env);
    Class<?> aer = env.type("aEr");
    Map<?, ?> renderers = (Map<?, ?>) R.getStatic(aer, "cxH");
    Method draw = null;
    for (Method m : aer.getDeclaredMethods())
      if (m.getName().equals("a") && m.getParameterCount() == 5 && m.getReturnType() == boolean.class) draw = m;
    if (draw == null) throw new IllegalStateException("no aer_0.a(aes, UQ, vh, aV, aCV)");
    draw.setAccessible(true);
    Class<?> aV = env.bl.type("net.badlion.clientcommon.util.aV");
    boot(env);
    Map<?, ?> registry = (Map<?, ?>) R.get(cosmetics, "registeredCosmetics");
    List<Object[]> entries = new ArrayList<>();
    for (Object key : registry.keySet()) {
      String type = R.call(key, "brw").toString();
      if (type.equals("SWORD") || type.equals("BOW")) entries.add(new Object[] {type, (int) R.call(key, "brv")});
    }
    entries.sort(Comparator.comparing((Object[] o) -> (String) o[0]).thenComparing(o -> (Integer) o[1]));
    for (Object[] entry : entries) {
      String type = (String) entry[0];
      int id = (Integer) entry[1];
      if (!args.asset(type + "#" + id + "#")) continue;
      CosmeticType mt = CosmeticType.valueOf(type);
      Object aes = renderers.get(R.construct(env.type("aCX"), new Class<?>[] {int.class, env.type("aNI")}, id, R.enumValue(env.type("aNI"), type)));
      Equipped probe = d.mod.item(mt, id, DiffRender.STANDING);
      ItemCosmetics.Item mr = d.mod.renderer.items().renderer(probe);
      if (aes == null && mr == null) {
        r.count("cosmetics with no item renderer on either side");
        continue;
      }
      if (aes == null || mr == null) {
        r.diff("renderers", type + " " + id + ": Badlion " + (aes != null) + ", mod " + (mr != null));
        continue;
      }
      boolean bow = type.equals("BOW");
      String[] materials = bow ? new String[] {"BOW"} : MATERIALS;
      int[] timers = bow ? new int[] {0, 72000 - 5, 72000 - 15, 72000 - 20} : new int[] {0};
      String[] globals = bow ? new String[] {"{}", "{\"location\":\"BACK\"}"} : new String[] {"{}"};
      boolean animated = d.mod.catalog.def(mt, id).animationData != null;
      long[] clocks = animated ? new long[] {0, 170, 340, 510, 680, 1000, 2333} : new long[] {0};
      boolean first = true;
      for (String material : materials)
        for (boolean enchanted : new boolean[] {false, true})
          for (String transform : TRANSFORMS)
            for (int timer : timers)
              for (String global : globals)
                for (long clock : clocks)
                  for (double scale : transform.equals("FIRST_PERSON_RIGHT_HAND") && material.equals(materials[0]) && !enchanted && clock == 0 ? new double[] {0.65, 0.5, 1.0} : new double[] {0.65}) {
                    String where = type + " " + id + " " + material + (enchanted ? " enchanted" : "") + " " + transform
                        + (timer > 0 ? " in use " + timer : "") + (global.length() > 2 ? " " + global : "") + (clocks.length > 1 ? " at " + clock + " ms" : "")
                        + (scale != 0.65 ? " scale " + scale : "");
                    DiffRender.Scenario s = DiffRender.STANDING.with(global, Set.of(type), false, "{}", global);
                    Object item = d.item(type, id, s);
                    Equipped e = d.mod.item(mt, id, s);
                    Object uq = wearer(env, timer);
                    Object vh = stack(env, material, enchanted);
                    ItemStack stack = modStack(material, enchanted);
                    Object which = R.enumValue(aV, transform);
                    ItemCosmetics.Transform t = ItemCosmetics.Transform.valueOf(transform);
                    setScale(env, scale);
                    List<GlRecorder.Draw> bd = null, md = null;
                    long base = Hooks.millis;
                    for (int i = 0, n = first ? 6 : 4; i < n; i++) { // first sight: registers the textures, loads the meshes (Badlion loads each
                      // animation frame's mesh when it's first drawn and draws it two draws later; the mod loads them all at once)
                      Hooks.millis = base + clock;
                      pass(d, t);
                      R.invoke(draw, null, aes, uq, vh, which, item);
                      bd = new ArrayList<>(GlRecorder.draws);
                      Hooks.millis = base + clock;
                      pass(d, t);
                      ItemCosmetics.draw(mr, timer, stack, t, e);
                      md = new ArrayList<>(GlRecorder.draws);
                      Direct.flush();
                    }
                    Hooks.millis = base;
                    first = false;
                    if (bd.isEmpty() && md.isEmpty()) {
                      r.count("draws neither side makes");
                      continue;
                    }
                    long n = Draws.compare(r, type.toLowerCase(Locale.ROOT), where, bd, md, Draws.Options.ALL);
                    r.count("triangles", n);
                    r.count("item × state draws");
                  }
    }
    setScale(env, 0.65);
  }

  /** Both sides' setup for item draws: the Enchant Glint mod (on, its default colour), no shader mods, the clocks. */
  static void boot(Env env) {
    Object profile = R.get(R.get(env.instance, "kQ"), "aRz");
    if (R.get(profile, "enchantGlint") == null) {
      Object glint = R.allocate(env.bl.type("net.badlion.client.mods.misc.EnchantGlint"));
      R.set(glint, "enabled", true);
      R.set(glint, "glintColor", R.construct(env.type("aCO"), new Class<?>[] {int.class}, -8372020));
      R.set(glint, "enableAllGlints", R.construct(env.bl.type("org.apache.commons.lang3.mutable.MutableBoolean"), new Class<?>[] {boolean.class}, true));
      R.set(glint, "glintSettings", new ArrayList<>());
      R.set(profile, "enchantGlint", glint);
    }
    // db.iV (WG's shader-mod bridge): none present, as in Badlion without OptiFine.
    Class<?> optional = R.field(env.client, "iV").getType();
    R.setStatic(env.client, "iV", R.callStatic(optional, "aCn"));
    env.minecraft.put("Ve", a -> Hooks.millis); // Minecraft.getSystemTime
    // db.minecraft.UX().b(vm): the stacks aeq_0 compares against (the sword per material, bow, shield).
    Map<String, Function<Object[], Object>> stacks = new HashMap<>();
    stacks.put("b", a -> stack(env, ((Enum<?>) a[0]).name(), false));
    Object factory = env.proxy(R.method(env.type("Us"), "UX").getReturnType(), stacks);
    env.minecraft.put("UX", a -> factory);
    ItemCosmetics.systemTime = () -> Hooks.millis;
    // db.jv, the first-person glow buffer (lk_0, built when the game starts): allocated, unused with Cosmetic Effects off.
    if (R.getStatic(env.client, "jv") == null) R.setStatic(env.client, "jv", R.allocate(env.type("Lk")));
    // aF.cGe and the mod's copy: the wearer's light (DiffRender.LIGHT).
    ItemCosmetics.lightX = DiffRender.LIGHT & 0xFFFF;
    ItemCosmetics.lightY = DiffRender.LIGHT >> 16;
    // Cosmetic Effects off on both sides (the beam glow framebuffer is compared on its own).
    Object config = R.get(profile, "betterframesConfig");
    Object effects = R.get(config, "showCosmeticEffects");
    R.invoke(R.method(effects.getClass(), "setValue", boolean.class), effects, false);
    BadlionConfig.cosmeticEffects = false;
  }

  /** Both sides' "Item Cosmetics First-Person Scale" (Badlion's double, the mod's slider float). */
  static void setScale(Env env, double scale) {
    Object config = R.get(R.get(R.get(env.instance, "kQ"), "aRz"), "betterframesConfig");
    Object v = R.get(config, "itemCosmeticsScale");
    R.invoke(R.method(v.getClass(), "setValue", double.class), v, scale);
    BadlionConfig.itemCosmeticsScale = (float) scale;
  }

  private static void pass(DiffRender d, ItemCosmetics.Transform t) {
    if (t == ItemCosmetics.Transform.GUI || t == ItemCosmetics.Transform.PREVIEW) d.guiPass();
    else d.entityPass();
  }

  /** Badlion's holder ({@code UQ}): only its item-use count is read. */
  static Object wearer(Env env, int inUse) {
    Map<String, Function<Object[], Object>> player = new HashMap<>();
    player.put("YP", a -> inUse);
    return env.proxy(env.type("UQ"), player);
  }

  /** Badlion's item stack ({@code vh}, its {@code aOP} as far as the item code asks): the item's kind and identity, enchanted. */
  static Object stack(Env env, String item, boolean enchanted) {
    Map<String, Function<Object[], Object>> kind = new HashMap<>();
    kind.put("aak", a -> item.endsWith("_SWORD")); // isSword
    kind.put("aab", a -> item.equals("BOW"));
    kind.put("aal", a -> false); // shield
    kind.put("a", a -> 72000); // getMaxItemUseDuration (sword and bow)
    Object vf = env.proxy(R.method(env.type("Vh"), "kC").getReturnType(), kind);
    Map<String, Function<Object[], Object>> s = new HashMap<>();
    s.put("kC", a -> vf);
    s.put("aaS", a -> enchanted);
    s.put("isEmpty", a -> false);
    s.put("m", a -> item.equals(ITEMS.get(a[0]))); // the same item (aOP.m: cUz.b() == other.b())
    Object proxy = env.proxy(env.type("Vh"), s, null);
    ITEMS.put(proxy, item);
    return proxy;
  }

  /** Which item each stack proxy holds. */
  private static final Map<Object, String> ITEMS = new IdentityHashMap<>();

  /** The mod's stack: the item, with a Sharpness I enchantment when enchanted. */
  static ItemStack modStack(String item, boolean enchanted) {
    ItemStack stack = new ItemStack(switch (item) {
      case "STONE_SWORD" -> Items.STONE_SWORD;
      case "IRON_SWORD" -> Items.IRON_SWORD;
      case "GOLDEN_SWORD" -> Items.GOLDEN_SWORD;
      case "DIAMOND_SWORD" -> Items.DIAMOND_SWORD;
      case "BOW" -> Items.BOW;
      default -> Items.WOODEN_SWORD;
    });
    if (enchanted) {
      net.minecraft.nbt.NbtCompound tag = new net.minecraft.nbt.NbtCompound();
      net.minecraft.nbt.NbtList ench = new net.minecraft.nbt.NbtList();
      net.minecraft.nbt.NbtCompound sharpness = new net.minecraft.nbt.NbtCompound();
      sharpness.putShort("id", (short) 16);
      sharpness.putShort("lvl", (short) 1);
      ench.addElement(sharpness);
      tag.put("ench", ench);
      stack.setNbt(tag);
    }
    return stack;
  }
}
