package blcosmetics;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.entity.Entity;

/**
 * Living next to the Lunar cosmetics mod ({@code lunarviewer}), which draws its capes from a layer of its own and its
 * logo on the same name tags. Capes (audit 6 B2): where the Lunar mod draws a cape for a player, the Badlion cape is
 * left out (the player's other Badlion cosmetics still draw): one cape per player. This mod can't turn the Lunar mod's
 * off (that would mean changing it), so it gives way. Name tags (stage 10): both logos show; {@link #nameTag} tells
 * {@link Icons} how the Lunar mod laid out the tag, so the Badlion icon goes clear of its logo. Looked up by
 * reflection; without the Lunar mod both checks are false.
 *
 * <p>"Draws a cape" is the Lunar mod's own decision, as its cape layer makes it ({@code CapeLayer.render},
 * lunarviewer/CapeLayer.java:43-64): it has a cloak texture for the player ({@code Assets.cape}), the cloak's settings
 * are those of the first visible cloak whose texture has loaded ({@code Viewer.visible} → {@code Equipped.settings},
 * else {@code CosmeticSettings.DEFAULT}), and its draw rules show it with them ({@code DrawRules.cloakDraws}, which
 * skips invisible or emoting players, a static cloak without a Tab entry, a cloth cloak on a spectator, and what its
 * Cosmetics Visibility or cloak switch hides; DrawRules.java:98-101, 151-155). One exception, from
 * {@code Hooks.customCape}: while Lunar's Locker runs its pick or highlight pass over its preview model
 * ({@code LockerPreview.picking}, set only inside {@code LockerPreview.pick}/{@code highlight}, never while the world
 * draws), Lunar hides every other cape on purpose ("or one would stand in for a Lunar cloak"), so the Badlion cape gives
 * way then too. These members are package-private in the Lunar mod, so they are reached reflectively; if they can't be,
 * {@code customCape} alone decides.
 */
public final class LunarInterop {
  private LunarInterop() {}

  private static final MethodHandle CUSTOM_CAPE, NAME_TAG, TAG_LOGO, TAG_PAD;
  /** The Lunar cape layer's decision for a player, or null when the Lunar mod's classes don't have the expected shape. */
  private static final Predicate<ClientPlayerEntity> CLOAK_DRAWS;

  static {
    MethodHandle cape = null, tag = null, logo = null, pad = null;
    Predicate<ClientPlayerEntity> draws = null;
    try {
      Class<?> hooks = Class.forName("lunarviewer.Hooks", false, LunarInterop.class.getClassLoader());
      MethodHandles.Lookup lookup = MethodHandles.publicLookup();
      cape = lookup.findStatic(hooks, "customCape", MethodType.methodType(boolean.class, Entity.class));
      Class<?> nameTag = hooks.getMethod("nameTag", Entity.class, String.class).getReturnType();
      tag = lookup.findStatic(hooks, "nameTag", MethodType.methodType(nameTag, Entity.class, String.class));
      // Hooks.NameTag(logo, icon, badge) is a package-private record: icon() is whether its logo shows, pad() how far
      // it grows the box on each side (Hooks.java:339-342)
      Method icon = nameTag.getDeclaredMethod("icon"), grow = nameTag.getDeclaredMethod("pad");
      icon.setAccessible(true);
      grow.setAccessible(true);
      logo = MethodHandles.lookup().unreflect(icon);
      pad = MethodHandles.lookup().unreflect(grow);
    } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
      // no Lunar mod, or one without these hooks
    }
    if (cape != null) draws = capeLayer();
    CUSTOM_CAPE = cape;
    NAME_TAG = logo != null && pad != null ? tag : null;
    TAG_LOGO = logo;
    TAG_PAD = pad;
    CLOAK_DRAWS = draws;
  }

  /** {@code CapeLayer.render}'s decision (texture, settings lookup, {@code cloakDraws}) through reflection, or null. */
  private static Predicate<ClientPlayerEntity> capeLayer() {
    try {
      ClassLoader cl = LunarInterop.class.getClassLoader();
      Class<?> assets = Class.forName("lunarviewer.Assets", false, cl), entry = Class.forName("lunarviewer.Assets$Entry", false, cl),
          viewer = Class.forName("lunarviewer.Viewer", false, cl), equipped = Class.forName("lunarviewer.Equipped", false, cl),
          rules = Class.forName("lunarviewer.DrawRules", false, cl), wearer = Class.forName("lunarviewer.DrawRules$Wearer", false, cl),
          settings = Class.forName("lunarviewer.DrawRules$Settings", false, cl), item = Class.forName("lunarviewer.CosmeticSettings", false, cl);
      Method texture = assets.getDeclaredMethod("cape", UUID.class), visible = viewer.getDeclaredMethod("visible", UUID.class),
          of = wearer.getDeclaredMethod("of", ClientPlayerEntity.class), current = settings.getDeclaredMethod("current"),
          decide = rules.getDeclaredMethod("cloakDraws", wearer, settings, item);
      Field catalog = assets.getDeclaredField("catalog"), textures = assets.getDeclaredField("textures"),
          category = entry.getDeclaredField("category"), id = equipped.getDeclaredField("id"),
          own = equipped.getDeclaredField("settings"), def = item.getDeclaredField("DEFAULT"),
          picking = Class.forName("lunarviewer.LockerPreview", false, cl).getDeclaredField("picking");
      for (AccessibleObject a : new AccessibleObject[] {texture, visible, of, current, decide, catalog, textures, category, id, own, def, picking})
        a.setAccessible(true);
      // Method handles typed with Object for the Lunar mod's types, called with invokeExact: no argument arrays or
      // boxing per call, unlike Method.invoke and Field.get (stage 14).
      MethodHandles.Lookup l = MethodHandles.lookup();
      MethodHandle textureOf = l.unreflect(texture).asType(MethodType.methodType(Object.class, UUID.class)),
          visibleOf = l.unreflect(visible).asType(MethodType.methodType(Object.class, UUID.class)),
          wearerOf = l.unreflect(of).asType(MethodType.methodType(Object.class, ClientPlayerEntity.class)),
          currentSettings = l.unreflect(current).asType(MethodType.methodType(Object.class)),
          cloakDraws = l.unreflect(decide).asType(MethodType.methodType(Object.class, Object.class, Object.class, Object.class)),
          catalogOf = l.unreflectGetter(catalog).asType(MethodType.methodType(Object.class)),
          texturesOf = l.unreflectGetter(textures).asType(MethodType.methodType(Object.class)),
          categoryOf = l.unreflectGetter(category).asType(MethodType.methodType(Object.class, Object.class)),
          idOf = l.unreflectGetter(id).asType(MethodType.methodType(int.class, Object.class)),
          settingsOf = l.unreflectGetter(own).asType(MethodType.methodType(Object.class, Object.class)),
          pickingNow = l.unreflectGetter(picking).asType(MethodType.methodType(boolean.class));
      Object defaults = def.get(null);
      return p -> {
        try {
          if ((boolean) pickingNow.invokeExact()) return true; // the Locker's pick/highlight pass: every other cape hidden
          UUID uuid = p.getUuid();
          if ((Object) textureOf.invokeExact(uuid) == null) return false;
          Object cloak = defaults;
          if ((Object) visibleOf.invokeExact(uuid) instanceof List<?> shown) {
            Map<?, ?> entries = (Map<?, ?>) (Object) catalogOf.invokeExact(), loaded = (Map<?, ?>) (Object) texturesOf.invokeExact();
            for (Object e : shown) {
              Integer key = (int) idOf.invokeExact(e);
              Object found = entries == null ? null : entries.get(key);
              if (found != null && "cloak".equals((Object) categoryOf.invokeExact(found)) && loaded.containsKey(key)) {
                cloak = (Object) settingsOf.invokeExact(e);
                break;
              }
            }
          }
          Object wearerNow = (Object) wearerOf.invokeExact(p), settingsNow = (Object) currentSettings.invokeExact();
          return !"NONE".equals(String.valueOf((Object) cloakDraws.invokeExact(wearerNow, settingsNow, cloak)));
        } catch (Throwable e) {
          return customCape(p); // can't tell: give way as customCape says
        }
      };
    } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
      return null;
    }
  }

  private static boolean customCape(Entity e) {
    try {
      return (boolean) CUSTOM_CAPE.invoke(e);
    } catch (Throwable t) {
      return false;
    }
  }

  /** The Lunar mod draws a cape for this player: its cape layer would draw one ({@link #capeLayer}). */
  public static boolean lunarCape(Entity e) {
    if (CUSTOM_CAPE == null) return false;
    if (CLOAK_DRAWS != null && e instanceof ClientPlayerEntity p) return CLOAK_DRAWS.test(p);
    return customCape(e);
  }

  /** How the Lunar mod decorates a name tag: whether its logo shows, and how far it grows the box on each side. */
  public record NameTag(boolean logo, int pad) {}

  /** The Lunar mod's additions to this label ({@code Hooks.nameTag}), or null when it adds none (or isn't there). */
  public static NameTag nameTag(Entity e, String label) {
    if (NAME_TAG == null) return null;
    try {
      Object tag = NAME_TAG.invoke(e, label);
      return tag == null ? null : new NameTag((boolean) TAG_LOGO.invoke(tag), (int) TAG_PAD.invoke(tag));
    } catch (Throwable t) {
      return null;
    }
  }
}
