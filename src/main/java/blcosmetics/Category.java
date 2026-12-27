package blcosmetics;

/**
 * The cosmetics menu categories in Badlion's order ({@code aNH}, research/src/net/badlion/a/aNH.java:13-27) with their
 * labels ({@code add_0}, add_0.java:21-35) and slideout icon names ({@code blc/textures/slideout/cosmetics/<icon>.png}).
 * {@code OTHER} is "All Cosmetics" and has no icon in the menu ({@code jx_1.c}, jx_1.java:150-153).
 */
public enum Category {
  OTHER("All Cosmetics", "cloak", true),
  PREMIUM("Premium", "premium", false),
  CLOAKS("Cloaks", "cloak", true),
  ACCESSORY("Accessories", "hat", true),
  BOOTS("Boots", "boots", true),
  BANDANAS("Bandanas", "bandana", true),
  SHIELDS("Shields", "shield", true),
  WINGS("Wings", "wings", true),
  SPRAYS("Sprays", "spray", true),
  WEAPONS("Weapons", "weapon", true),
  PETS("Companions", "companion", true),
  AURA("Auras", "aura", false),
  NAMETAG_ICONS("Icons", "icons", false);

  public final String label;
  public final String icon;
  /** {@code aNH.isStore}: listed in the Store's Cosmetics tab. */
  public final boolean store;

  Category(String label, String icon, boolean store) {
    this.label = label;
    this.icon = icon;
    this.store = store;
  }

  /** {@code aNI.getCategory()} (aNI.java:15-44). */
  public static Category of(CosmeticType type) {
    return switch (type) {
      case CAPE -> CLOAKS;
      case WINGS -> WINGS;
      case SHIELD -> SHIELDS;
      case INSIDER_NAMETAG_ICON, BLC_NAMETAG_ICON, SUPPORTER_PASS_ICON -> NAMETAG_ICONS;
      case HAT, EARS, NOSE, MOUTH, EYES, NECK, TAIL, MASK, BELT, ARM_BAND, BACK -> ACCESSORY;
      case BOW, SWORD, PROJECTILE -> WEAPONS;
      case BANDANA -> BANDANAS;
      case SPRAY -> SPRAYS;
      case PET, PLAYER_PET -> PETS;
      case AURA -> AURA;
      case BOOTS -> BOOTS;
      case INSIDER_NAMETAG_MESSAGE, EMOTE, HD_SKIN, INSIDER_NAMETAG_BORDER -> OTHER;
    };
  }
}
