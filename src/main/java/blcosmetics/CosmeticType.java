package blcosmetics;

/**
 * Badlion's cosmetic types with their texture folder ({@code aNI}, research/src/net/badlion/a/aNI.java:13-43). The
 * names are the wire names in cosmetics.json and HasCosmeticBulk ({@code "t"}).
 */
public enum CosmeticType {
  CAPE("cloak"),
  WINGS("wing"),
  SHIELD("shield"),
  INSIDER_NAMETAG_ICON("insider_nametag"),
  INSIDER_NAMETAG_MESSAGE(null),
  HAT("hat"),
  EARS("ears"),
  NOSE("nose"),
  MOUTH("mouth"),
  EYES("eyes"),
  NECK("neck"),
  TAIL("tail"),
  MASK("mask"),
  BELT("belt"),
  BOW("bow"),
  SWORD("sword"),
  PROJECTILE("projectile"),
  BANDANA("bandana"),
  EMOTE(null),
  SPRAY("spray"),
  HD_SKIN(null),
  BLC_NAMETAG_ICON(null),
  INSIDER_NAMETAG_BORDER(null),
  SUPPORTER_PASS_ICON(null),
  ARM_BAND("armband"),
  BACK("back"),
  PET("pet"),
  PLAYER_PET("player_pet"),
  AURA("aura"),
  BOOTS("boots");

  /** Folder under {@code blc/textures/cosmetics/}, or null. */
  public final String dir;

  CosmeticType(String dir) {
    this.dir = dir;
  }

  /** The type for a wire name, or null for one this build doesn't know (Badlion's {@code aNI.valueOf} would throw). */
  public static CosmeticType parse(String name) {
    try {
      return name == null ? null : valueOf(name);
    } catch (IllegalArgumentException unknown) {
      return null;
    }
  }

  /** The folder name models live under ({@code adm_0.bul}: the dir name, else the lower-case type name). */
  public String modelDir() {
    return dir != null ? dir : name().toLowerCase(java.util.Locale.ROOT);
  }
}
