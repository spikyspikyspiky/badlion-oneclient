package blcosmetics.account;

import blcosmetics.Catalog;
import blcosmetics.Category;
import blcosmetics.CosmeticType;
import blcosmetics.ModColor;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * One cosmetic in your own list or the store, Badlion's {@code aCV} (research/src/net/badlion/a/aCV.java) with the fields
 * the menu reads. Mutable like Badlion's: the {@code active} flag and {@code cosmeticData} change in place when you equip
 * or edit it.
 */
public final class Cosmetic {
  public final int id;
  public final CosmeticType type;
  /** {@code cosmeticData} ({@code brx()}). */
  public volatile JsonObject data;
  /** {@code globalData} ({@code brz()}): account-wide settings of the type, e.g. the cloak style; replaced by {@code q()}. */
  public volatile JsonObject global;
  final JsonObject source;
  public volatile boolean active;
  // store fields (response.b)
  public final int productId, price, discountPrice;
  public final String storeName, storeCategory;

  public Cosmetic(int id, CosmeticType type, JsonObject data, JsonObject global, JsonObject source, boolean active,
                  int productId, String name, int price, int discountPrice, String category) {
    this.id = id;
    this.type = type;
    this.data = data;
    this.global = global;
    this.source = source;
    this.active = active;
    this.productId = productId;
    this.storeName = name;
    this.price = price;
    this.discountPrice = discountPrice;
    this.storeCategory = category;
  }

  private String priceText, discountText, cardKey;

  /** The store price as the card shows it, {@code $<price / 100, 2 decimals>}; built once (the price is final). */
  public String priceText() {
    String t = priceText;
    if (t == null) priceText = t = "$" + String.format(java.util.Locale.ROOT, "%.2f", price / 100.0);
    return t;
  }

  /** The pre-discount price, as {@link #priceText()}. */
  public String discountText() {
    String t = discountText;
    if (t == null) discountText = t = "$" + String.format(java.util.Locale.ROOT, "%.2f", discountPrice / 100.0);
    return t;
  }

  /** {@code <type>#<id>}: the menu's per-card particle key. */
  public String cardKey() {
    String k = cardKey;
    if (k == null) cardKey = k = type + "#" + id;
    return k;
  }

  /** {@code aCV.getName()} -> {@code brE()} (aCV.java:245-248): the record's name, else the catalog's. */
  public String name(Catalog catalog) {
    if (storeName != null) return storeName;
    Catalog.Def def = catalog.def(type, id);
    return def == null ? null : def.name;
  }

  public Category category() {
    return Category.of(type);
  }

  private boolean flag(String key) {
    JsonObject d = data;
    if (d == null) return false;
    JsonElement e = d.get(key);
    return e != null && e.isJsonPrimitive() && e.getAsBoolean();
  }

  /** {@code aCV.isLocked()} (aCV.java:520-529). */
  public boolean locked() {
    return flag("locked");
  }

  /** {@code aCV.brR()} (aCV.java:570-576): a {@code rotation_selectable} key exists (monthly cloak rotation). */
  public boolean rotationSelectableKey() {
    JsonObject d = data;
    return d != null && d.get("rotation_selectable") instanceof JsonPrimitive;
  }

  /** {@code aCV.brN()}. */
  public boolean rotationCosmetic() {
    return flag("rotation_cosmetic");
  }

  /** {@code aCV.brO()} (aCV.java:531-542): rotation_time is in the current UTC month. */
  public boolean rotationThisMonth() {
    JsonObject d = data;
    if (d == null || !(d.get("rotation_time") instanceof JsonPrimitive p)) return false;
    ZoneId utc = ZoneId.of("UTC");
    return ZonedDateTime.ofInstant(Instant.ofEpochMilli(p.getAsLong()), utc).getMonth() == ZonedDateTime.now(utc).getMonth();
  }

  /** {@code aCV.brS()} (aCV.java:578-595): the source enum name, or UNRECOGNIZED. */
  public String source() {
    if (source == null || !(source.get("source") instanceof JsonPrimitive p)) return "UNRECOGNIZED";
    return switch (p.getAsString()) {
      case "GAMIFICATION", "PREMIUM", "PREMIUM_PLUS", "COSMETIC_ROTATION", "STORE", "STORE_ADMIN", "STAFF" -> p.getAsString();
      default -> "UNRECOGNIZED";
    };
  }

  /** {@code aCV.brr()}: the catalog allows chroma, i.e. the colour can be customised. */
  public boolean colorCustomizable(Catalog catalog) {
    Catalog.Def def = catalog.def(type, id);
    return def != null && def.allowChroma;
  }

  /** {@code aCV.brs()}: the catalog allows saturation. */
  public boolean saturationCustomizable(Catalog catalog) {
    Catalog.Def def = catalog.def(type, id);
    return def != null && def.allowSaturation;
  }

  /** {@code aCV.Cv()}: {@code cosmeticData.saturation}, default 1. */
  public float saturation() {
    JsonObject d = data;
    return d != null && d.get("saturation") instanceof JsonPrimitive p ? p.getAsFloat() : 1.0f;
  }

  /** {@code aCV.brJ()}: cloak particles shown unless {@code show_cloak_particles} is false. */
  public boolean showCloakParticles() {
    JsonObject d = data;
    return d == null || !d.has("show_cloak_particles") || d.get("show_cloak_particles").getAsBoolean();
  }

  /**
   * The mod colour as {@code aCV.a(aCO, type, id, data)} computes it (aCV.java:471-507): the catalog default (or -1),
   * then {@code data.color}; like Badlion it writes the default into {@code data.color} when absent.
   */
  public ModColor color(Catalog catalog) {
    return colorFromData(catalog).own(type, id); // the account's items are the local player's own
  }

  private ModColor colorFromData(Catalog catalog) {
    Catalog.Def def = catalog.def(type, id);
    int base = def != null && def.defaultColor != null ? def.defaultColor.argb()
        : type == CosmeticType.INSIDER_NAMETAG_ICON && id == 1 ? -80570 : -1;
    JsonObject d = data;
    if (d == null) return ModColor.fixed(base);
    JsonElement value = d.get("color");
    if (value == null) {
      d.addProperty("color", base);
      return ModColor.fixed(base);
    }
    try {
      JsonPrimitive p = value.getAsJsonPrimitive();
      if (p.isNumber()) {
        int argb = p.getAsInt();
        if ((argb >>> 24) == 0) argb |= 0xFF000000;
        return ModColor.fixed(argb);
      }
      return ModColor.mode(base, p.getAsString(), d);
    } catch (RuntimeException bad) {
      return ModColor.fixed(base);
    }
  }

  /** A deep copy of {@code cosmeticData}, for an edit that is sent before it is applied. */
  public JsonObject dataCopy() {
    JsonObject d = data;
    return d == null ? new JsonObject() : d.deepCopy();
  }

  @Override
  public String toString() {
    return type + "#" + id;
  }
}
