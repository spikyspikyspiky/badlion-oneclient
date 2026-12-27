package blcosmetics;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * One cosmetic a player wears, as Badlion's {@code aCV} holds it for other players (research/src/net/badlion/a/aCV.java):
 * id, type, its per-player data ({@code cosmeticData}, {@code "o"}) and global data ({@code "h"}). For capes the global
 * data carries the cloak style and shoulders ({@code adj_0}, parsed in {@code abx_0.L}, abx_0.java:120-133).
 */
public final class Equipped {
  public final int id;
  public final CosmeticType type;
  public final JsonObject data;
  public final JsonObject global;
  /** For capes: the style and shoulders from the global data, Badlion's defaults (DYNAMIC_CURVE, shoulders) if absent. */
  public final CloakStyle cloakStyle;
  public final boolean shoulders;
  /** One of the local player's own items (the account's list, its menu previews): its colour speed is the picker's. */
  public boolean own;
  private ModColor color;

  public enum CloakStyle { RECTANGLE, CURVED_RECTANGLE, DYNAMIC_CURVE }

  public Equipped(int id, CosmeticType type, JsonObject data, JsonObject global) {
    this.id = id;
    this.type = type;
    this.data = data;
    this.global = global;
    CloakStyle style = CloakStyle.DYNAMIC_CURVE;
    boolean shoulders = true;
    if (type == CosmeticType.CAPE && global != null) {
      // abx_0.L: Gson into adj_0 {cloakRenderType, shoulders}; a failure keeps no cloak data (= the defaults).
      try {
        JsonElement render = global.get("cloakRenderType");
        if (render != null && !render.isJsonNull()) style = CloakStyle.valueOf(render.getAsString());
        JsonElement s = global.get("shoulders");
        if (s != null && !s.isJsonNull()) shoulders = s.getAsBoolean();
      } catch (RuntimeException bad) {
        style = CloakStyle.DYNAMIC_CURVE;
        shoulders = true;
      }
    }
    this.cloakStyle = style;
    this.shoulders = shoulders;
  }

  /**
   * The mod colour ({@code aCV.getModColor} / {@code aCV.a(aCO, type, id, data)}, aCV.java:471-507): the catalog's
   * defaultColor or white (-80570 for insider icon 1), replaced by {@code cosmeticData.color}: an ARGB int (alpha 0
   * reads as 255) or a mode name.
   */
  public ModColor color(Catalog catalog) {
    if (color == null) {
      Catalog.Def def = catalog.def(type, id);
      int base = def != null && def.defaultColor != null ? def.defaultColor.argb()
          : type == CosmeticType.INSIDER_NAMETAG_ICON && id == 1 ? -80570 : -1;
      ModColor c = ModColor.fixed(base);
      JsonElement value = data == null ? null : data.get("color");
      if (value instanceof JsonPrimitive p) {
        try {
          if (p.isNumber()) {
            int argb = p.getAsInt();
            if ((argb >>> 24) == 0) argb |= 0xFF000000;
            c = ModColor.fixed(argb);
          } else c = ModColor.mode(base, p.getAsString(), data);
        } catch (RuntimeException bad) {
          // Badlion logs and keeps the default.
        }
      }
      color = own ? c.own(type, id) : c;
    }
    return color;
  }

  /**
   * Whether Badlion tints this cosmetic with its mod colour when binding its texture ({@code load/a.java:52-56}):
   * the catalog allows chroma and the player's data exists ({@code aCV.a} always adds a {@code color} key to it).
   */
  public boolean tinted(Catalog catalog) {
    Catalog.Def def = catalog.def(type, id);
    return def != null && def.allowChroma && data != null;
  }

  /** Badlion's {@code aCV.brt()}: capes whose second layer always draws. */
  public boolean alwaysOverlay() {
    return type == CosmeticType.CAPE && (id == 159 || id == 483 || id == 842);
  }

  /**
   * {@code new adp_0(list)} (adp_0.java:22-29), the list Badlion draws for any player: the items grouped by type in an
   * {@code EnumMap<aNI, ...>}, so {@code buF()} lists them by type in {@code aNI}'s order ({@link CosmeticType} declares
   * the same order), in list order within a type. Other players' lookups ({@code abx_0} -> {@code adp_0}) and your own
   * list ({@code aCY.bse()} = {@code response.a.bwQ().buF()}, response/a.java:33-45, 55-60) both go through it. The draw
   * order, "first cape wins" and the Tab icon's "first icon" all follow this order.
   */
  public static java.util.List<Equipped> byType(java.util.List<Equipped> list) {
    java.util.List<Equipped> sorted = new java.util.ArrayList<>(list);
    sorted.sort(java.util.Comparator.comparingInt(e -> e.type.ordinal())); // stable: list order within a type
    return java.util.List.copyOf(sorted);
  }

  @Override
  public String toString() {
    return type + "#" + id;
  }
}
