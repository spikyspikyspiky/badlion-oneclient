# Badlion Cosmetics for OneClient

An unofficial client-side mod for OneClient's Minecraft 1.8.9 (Fabric, Ornithe). It shows Badlion Client players'
cosmetics (capes, hats and other accessories, wings, shields, arm bands, particles, sword and bow skins with the beam
glow, projectile trails, companions and their emotes, Mini Me, HD skins, sprays), Badlion's nametag and Tab icons,
name tag borders and messages, your own cosmetics, Badlion's cosmetics menu, emotes and sprays, all drawn the way
Badlion draws them. One deliberate exception: the nametag and Tab icons are laid out like the Lunar mod's logo. See
[DESIGN.md](DESIGN.md) for how and why.

## Install

1. The mod never uses Badlion assets older than the newest build it knows of. Once signed in it asks Badlion's version
   service for the current build, as Badlion's launcher does before every launch. If Badlion Client is installed on the
   same computer and its assets are that new, the mod reads Badlion's cosmetic catalog, textures, emote models and menu
   fonts from the install (`assets/blclient`). Otherwise it downloads them from Badlion's CDN the way Badlion's
   launcher does, a part (about 50 MB) at a time as they're first needed, and keeps them in
   `config/blcosmetics/assets`; parts an older install already has unchanged are read from it instead. F3 shows which
   source and build are in use, and why. The game never waits for a download: what isn't there yet appears once it is. A part
   that fails (a network drop, a stalled download) is tried again a little later, and what needed it appears then,
   without a restart. A part whose bytes never match their checksum is given up after three tries until the next
   launch.
2. Drop `badlion-oneclient-<version>.jar` into the 1.8.9 Fabric instance's mods folder. It needs OneConfig 1.9+.

## Updates

From 0.2.0 the mod updates itself. At launch, at most every six hours, it asks this repository's GitHub releases for a
newer version. A newer jar is only accepted with a valid signature from the release key, whose public half is built
into the mod. It downloads in the background, a toast says "Badlion Cosmetics updated, restart to apply", and the new
jar replaces the old one in the mods folder when the game closes. The file keeps its old name; OneClient picks up the
new jar at the next launch. Turn **Auto-update** off on the Badlion Cosmetics page (Updates) to stop it; with the mod
switched off it doesn't update either. Updates are logged to the game log, and the swap to
`config/blcosmetics/update/swap.log`. Versions before 0.2.0 have to be replaced by hand once.

## Using it

- Other players' Badlion cosmetics appear a few seconds after you first see them, and their emotes play when they
  emote near you.
- Your own Badlion cosmetics: the mod signs your OneClient account in to Badlion the way Badlion's launcher does (on
  by default; `-Dblcosmetics.signIn=false` turns it off) and shows what you have equipped.
- Cosmetics menu: the "Open Cosmetics" button on the mod's OneConfig page. It is Badlion's menu: Your Cosmetics
  (equip, unequip, each cosmetic's settings popup, the colour picker on chroma cosmetics, search, a rotating preview)
  and the Store tabs (Featured, Cosmetics, Premium). Buying opens store.badlion.net in your browser; nothing is bought
  in game. A failed change shows Badlion's notification in the bottom right.
- Emotes: B (G next to the Lunar mod) opens the emote wheel (the Emote 1-6 keys, 1-6 by default, or a click plays a slot), H opens the Emotes
  menu (assign slots, favourites). All of these keys can be changed on the OneConfig page, and the menus show the keys
  you set. If the Lunar mod is installed too (its wheels are on B and Y), this mod's Emotes Wheel and Sprays Wheel
  default to G and J instead, so one press opens one wheel. A key you chose yourself is never changed, and without the
  Lunar mod the defaults go back to B and Y. While you play a Badlion emote, the other cosmetics mods' cosmetics (Lunar,
  LabyMod, Dawn) follow the emote. Slots are saved in `config/blcosmetics/emotes.json`; on first run they are imported from
  Badlion's active profile when one exists. The Emotes menu shows Badlion's one-time "New Emote Settings" note the
  first time it opens.
- Sprays: Y (J next to the Lunar mod) opens the spray wheel (Spray 1-6 or a click picks a slot), U the Spray menu. With a spray picked its
  outline follows your crosshair; left click places it on the block face (for 10 seconds, with Badlion's spray sound),
  ESC drops it. Spray 40 is everyone's. Other Badlion players' sprays appear where they place them. Slots are saved in
  `config/blcosmetics/sprays.json`, imported from Badlion's profile on first run.
- Each spray and emote can also have a key of its own: in the Spray or Emotes menu, select its slot, click the Auto
  Keybind box and press a key (ESC clears it). The key picks the spray or plays the emote while it's in one of your
  slots. These keys are saved with the slots (and imported from Badlion's profile on first run). As in Badlion, they
  don't fire while you type in chat, a sign, an anvil, a menu's search or any other text field.
- Companions: the Cyberpunk Companion's emotes (Draw Katana, Launch Drone, Drone Swing) have keybinds under
  Keybinds, Pet Emotes (unbound by default). A Mini Me can wear another player's skin (Companion Settings, Companion
  Skin).
- Nametag and Tab icons: a Badlion player's icon (yours too) sits in front of the name, as the Lunar mod places its
  logo. OneClient's own ping and badges are left as they are.
- If the Lunar mod is installed too and draws a cape for a player, the Badlion cape gives way so a player never shows
  two. Where the Lunar mod doesn't draw its cape (its visibility settings, an invisible or emoting player, a static
  cloak on a player missing from Tab, a cloth cloak on a spectator), the Badlion cape shows. A player with both logos
  shows both: Badlion's icon, then Lunar's logo, then the name.
- On/off: the switch on the mod's card in OneConfig (Right Shift) turns the whole mod off and on, and is remembered.
  Off, nothing is drawn, nothing is sent (every connection closes) and the mod frees its textures and caches, so it
  costs next to nothing; its menus and keys do nothing. On again, it signs in and loads as at launch.
- Settings: Right Shift, then the "Badlion Cosmetics" page (Badlion's Cosmetics and Emotes settings, UI Scale for
  the menus). F3 shows the mod's status, including sign-in (by account name only, never a token).
- Textures are AVIF and the menus use Badlion's fonts; the mod brings its own dav1d decoder and FreeType for macOS
  11+ (Apple silicon and Intel), Linux x64 and Windows x64. Elsewhere it uses a system dav1d if one is installed, and
  Java's own font rasterizer.

## Privacy and connections

Switched off (the card switch), the mod makes no connection at all; everything below starts again when it is switched
on.

Without a Badlion install that has the current assets, the mod downloads Badlion's asset index and asset parts from
`client-jars-cdn77.badlion.net` (or `client-jars.badlion.net`), with no account data. To learn the current build it
reads Badlion's launcher version from Badlion's update feed (`client-updates.badlion.net`, no account data) and, once
per launch after sign-in, asks Badlion's version service on `launchermessenger.badlion.net` (`GetMinecraftClientVersions`
with no account data, then `CheckForBundleUpdateV4` with your UUID and Badlion JWT, encrypted as Badlion's launcher
sends it).

All of the mod's Badlion calls below share one connection to `launchermessenger.badlion.net`, as Badlion's do.

To look up which cosmetics other players wear, the mod sends their UUIDs to Badlion's cosmetics service
(`launchermessenger.badlion.net`, `HasCosmeticBulk`), as Badlion does. That request carries no account data or token,
and never your own UUID. Like Badlion, it does this only once you are signed in (with sign-in turned off, without).

Sign-in (on unless `-Dblcosmetics.signIn=false`): your Microsoft access token goes only to Mojang's session-join
endpoint (to prove the account); the resulting Badlion JWT is used for the same calls Badlion makes, encrypted the same
way: reading your cosmetics (`AvailableCosmeticsPlain`), and, only when you click them in the menu, equipping,
unequipping and saving cloak settings (`EnableCosmeticPlain`, `DisableCosmeticPlain`, `UpdateCosmeticDataPlain`).
Playing an emote or placing a spray sends `PlayCosmetic` so other Badlion players see it, and a `PlayerTracker/Track` stream subscribes to
the players in your current world (their UUIDs only; the list starts over on every world change) so you see theirs. The
stream is kept alive with HTTP/2 pings every 25 s as Badlion's client does, reconnects with growing delays (up to two
minutes) if it drops, and stops if Badlion refuses it. You are signed in once per session (a second sign-in happens only if an account call is refused as unauthenticated,
once). Switching accounts in game (OneClient's account switcher) works like Badlion's restart on a switch: the
connection closes before anything is sent for the new account, which then signs in at once and gets its own list. The store list (`store.Products/GetClient`) carries
your UUID and no token. Once signed in the mod reads Badlion's menu panels (`menuservice.MenuService/FetchMenuOptions`, no
account data), and opening the Store downloads the promo image they name (from assets.badlion.net), as Badlion does. The monthly-cloak selection is never sent. Picking a skin for a Mini Me looks the player up on Mojang's public
profile endpoints (`api.mojang.com`, `sessionserver.mojang.com`), as Badlion does. Tokens are never written to disk or logs. Signing
in may make the account look online to Badlion, as using Badlion itself does. Decoded textures are cached under
`config/blcosmetics`. The self-updater asks GitHub's API for this repository's latest release and downloads release
files from GitHub; it sends nothing but a generic User-Agent. The mod has no telemetry of its own.

This project is not affiliated with or endorsed by Badlion or Polyfrost. The jar contains no Badlion assets. The
licences of dav1d (BSD-2) and FreeType (FreeType Project Licence, portions of this software are copyright © The
FreeType Project, www.freetype.org) are in `META-INF/licenses`.

## Build

Requires JDK 25.

```sh
JAVA_HOME=/path/to/jdk-25 ./gradlew build     # build/libs/badlion-oneclient-<version>.jar, runs the tests
JAVA_HOME=/path/to/jdk-25 ./gradlew blTest    # tests only (AvifTest uses a local Badlion install when present)
JAVA_HOME=/path/to/jdk-25 ./gradlew badlionDiff   # compares the mod's drawing with Badlion's own code (see below)
```

`badlionDiff` needs Badlion Client installed on the same computer: it decodes Badlion's client at test time into
`build/badlionDiff` (nothing of Badlion's is kept in the repository), runs Badlion's cosmetic code next to the mod's on
the same inputs, and compares what both draw over the whole catalog. Without Badlion it prints a note and succeeds.
DESIGN.md (stage 5) describes it.

The bundled natives are built from source with `tools/build-dav1d.sh` and `tools/build-freetype.sh` (macOS 11+ with
the Xcode command-line tools; Linux x64 and Windows x64 cross-compiled with `zig`; dav1d also needs `ninja`,
`python3` and `nasm`). They are only needed when regenerating the libraries.
