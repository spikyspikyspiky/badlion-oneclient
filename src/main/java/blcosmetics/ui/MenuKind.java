package blcosmetics.ui;

import blcosmetics.BadlionConfig;
import blcosmetics.BadlionCosmetics;
import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.account.Cosmetic;
import blcosmetics.emote.EmoteModels;
import blcosmetics.emote.EmoteSlots;
import blcosmetics.emote.Emotes;
import blcosmetics.spray.SpraySlots;
import blcosmetics.spray.Sprays;
import java.util.ArrayList;
import java.util.List;
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind;

/**
 * What Badlion's cosmetic menu {@code kj_2} and wheel {@code kr_2} switch on ({@code aNI.EMOTE} / {@code aNI.SPRAY},
 * kj_2.java:59-75, kr_2.java:33-47): the slot store ({@code dp_1}: {@code di_1} / {@code ed_2}), the names, the icons,
 * which ids the menu lists ({@code aG}), what a wheel slot does ({@code am}) and the keybinds.
 */
public enum MenuKind {
  /** {@code kv_2} (menu) and {@code kw_2} (wheel). */
  EMOTE("Emote", "Emotes") {
    @Override void validate() { Emotes.validateSlots(); }
    @Override String slot(int n) { EmoteSlots s = Emotes.slots(); return s == null ? "" : s.slot(n); }
    @Override int count() { EmoteSlots s = Emotes.slots(); return s == null ? 0 : s.count(); }
    @Override String title(String id) { EmoteModels m = Emotes.models(); return id.isEmpty() || m == null ? "" : m.title(id); }
    @Override void icon(String id, float x, float y, float s, int color) { Gui.texture(CosmeticWheelScreen.iconPath(id), x, y, s, s, color); }

    /** {@code kj_2.qy()} for emotes: every playable id you own ({@code ej_2.V}), with its lock. */
    @Override List<Entry> entries() {
      EmoteModels m = Emotes.models();
      List<Cosmetic> owned = BadlionCosmetics.ACCOUNT.owned();
      List<Entry> out = new ArrayList<>();
      if (m == null || owned == null) return out;
      for (String id : m.playableIds()) {
        if (!Emotes.owns(id)) continue;
        int cid = m.cosmeticId(id);
        Cosmetic c = owned.stream().filter(o -> o.type == CosmeticType.EMOTE && o.id == cid).findFirst().orElse(null);
        if (c != null) out.add(new Entry(id, m.title(id), c.locked()));
      }
      return out;
    }

    @Override void assign(int slot, String id) { Emotes.setSlot(slot, id); }

    /** {@code kw_2.am(n)}: plays the slot if you own the emote and it isn't locked. */
    @Override void activate(int slot) {
      EmoteModels models = Emotes.models();
      if (models == null) return;
      String id = slot(slot);
      int cosmeticId = models.cosmeticId(id);
      List<Cosmetic> owned = BadlionCosmetics.ACCOUNT.owned();
      if (owned != null && owned.stream().anyMatch(c -> c.type == CosmeticType.EMOTE && c.id == cosmeticId && !c.locked())) Emotes.play(id);
    }

    @Override OneConfigKeybind slotKey(int n) { return BadlionConfig.slotKeys()[n % 6]; }
    @Override OneConfigKeybind wheelKey() { return BadlionConfig.wheelKey; }
    @Override OneConfigKeybind menuKey() { return BadlionConfig.menuKey; }
    @Override ItemBinds binds() { return ItemBinds.EMOTE; }
    @Override String store() { return "https://store.badlion.net/category/emote/badlion?utm_campaign=store&utm_medium=minecraft&utm_source=emotes"; }
    @Override boolean emote() { return true; }
  },

  /** {@code kx_2} (menu) and {@code ky_2} (wheel). */
  SPRAY("Spray", "Sprays") {
    @Override void validate() { SpraySlots s = SpraySlots.get(); if (s != null) s.validate(); }
    @Override String slot(int n) { SpraySlots s = SpraySlots.get(); return s == null ? "" : s.slot(n); }
    @Override int count() { SpraySlots s = SpraySlots.get(); return s == null ? 0 : s.count(); }
    @Override String title(String id) { return SpraySlots.title(id); }

    /** {@code ky_2.aH}/{@code kx_2.aH}: the spray's own texture ({@code aFK.getKey}), bound as {@code aCY.Q} binds it. */
    @Override void icon(String id, float x, float y, float s, int color) {
      int sprayId;
      try {
        sprayId = Integer.parseInt(id);
      } catch (NumberFormatException e) {
        return;
      }
      if (BadlionCosmetics.binder() == null || !BadlionCosmetics.binder().bind(new Equipped(sprayId, CosmeticType.SPRAY, null, null))) return;
      net.minecraft.client.render.platform.GlStateManager.enableBlend();
      Gui.color(color);
      Gui.quad(x, y, s, s, 0, 0, 1, 1);
      net.minecraft.client.render.platform.GlStateManager.color4f(1, 1, 1, 1);
    }

    /** {@code kj_2.qy()} for sprays: every catalog spray ({@code ed_2.iU}) that {@code aFM.X} lets you use; never locked. */
    @Override List<Entry> entries() {
      List<Entry> out = new ArrayList<>();
      for (int id : Sprays.ids()) if (Sprays.owns(id)) out.add(new Entry(String.valueOf(id), SpraySlots.title(String.valueOf(id)), false));
      return out;
    }

    @Override void assign(int slot, String id) { SpraySlots s = SpraySlots.get(); if (s != null) s.set(slot, id); }
    /** {@code ky_2.am(n)}: picks the slot's spray ({@code aFM.a(ed_2.W(n))}). */
    @Override void activate(int slot) { SpraySlots s = SpraySlots.get(); if (s != null) Sprays.pick(s.spray(slot)); }
    @Override OneConfigKeybind slotKey(int n) { return BadlionConfig.spraySlotKeys()[n % 6]; }
    @Override OneConfigKeybind wheelKey() { return BadlionConfig.sprayWheelKey; }
    @Override OneConfigKeybind menuKey() { return BadlionConfig.sprayMenuKey; }
    @Override ItemBinds binds() { return ItemBinds.SPRAY; }
    @Override String store() { return "https://store.badlion.net/category/spray/badlion?utm_campaign=store&utm_medium=minecraft&utm_source=sprays"; }
    @Override boolean emote() { return false; }
  };

  /** {@code kj_2.CB} and the plural used in "Buy {0}" / "Available {0}". */
  final String noun, plural;

  MenuKind(String noun, String plural) {
    this.noun = noun;
    this.plural = plural;
  }

  /** One {@code cj_0} tile's data. */
  record Entry(String id, String title, boolean locked) {}

  abstract void validate();
  abstract String slot(int n);
  abstract int count();
  abstract String title(String id);
  abstract void icon(String id, float x, float y, float size, int color);
  abstract List<Entry> entries();
  abstract void assign(int slot, String id);
  abstract void activate(int slot);
  abstract OneConfigKeybind slotKey(int n);
  abstract OneConfigKeybind wheelKey();
  abstract OneConfigKeybind menuKey();
  /** The per-item binds ({@code Cy.S}). */
  abstract ItemBinds binds();

  /**
   * {@code Cy.S(n)} (ed_2.java:168-179, di_1.java:169-180): the item whose own bind the Auto Keybind field edits, or null
   * (no field) when {@code n % 6} is past the runtime slots. It is the item in slot {@code n % 6}, so on pages 2 and 3
   * the field edits page 1's item, as in Badlion.
   */
  String autoKeyItem(int n) {
    return n % 6 >= count() ? null : slot(n % 6);
  }
  /** {@code qz()}: the Buy button's store page ({@code XS.a(url, "store", "minecraft", plural)}). */
  abstract String store();
  /** Emote-only parts: the Settings button, the tile's repeat and lock icons, the first-open tutorial. */
  abstract boolean emote();
}
