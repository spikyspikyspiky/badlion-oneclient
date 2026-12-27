# Design notes

A OneClient 1.8.9 Fabric (Ornithe, Feather names, OneConfig 1.9) mod that shows Badlion Client cosmetics. The rule is
to port Badlion's own code (decompiled client, `research/src/` in the review folder): its formulas, constants, GL state
order and timing. Every ported routine cites the Badlion class and lines it comes from in a comment.

## Stage 1: the viewer core

### Build

- Same setup as the Lunar mod: Loom + Ploceus, Feather build 2, OneConfig 1.9.3, Pylon for compiling only.
- **Java release 22, not 21.** The AVIF decoders call native code through the FFM API (`java.lang.foreign`), which
  is final since Java 22 and only a preview in 21. OneClient runs JDK 25 and OneConfig's Java 21 artifacts compile fine
  against release 22. The mixin config keeps `compatibilityLevel: JAVA_21`, which is a minimum.
- Java 25 prints a one-time "restricted method" warning for FFM in the log when no `--enable-native-access` flag is
  given. That's a warning only.

### Assets (`asset/`)

- `AssetSource` is the interface: `read(path)`, `exists(path)`, `describe()`. Paths are paths in Badlion's bundle
  (`blc/cosmetics/cosmetics.json`, `assets/minecraft/blc/textures/cosmetics/...`). `AssetSources.open` picks the
  source: never a build older than the newest known (stage 11, below).
- `LocalBadlionAssets` reads a local Badlion install: `<minecraft>/assets/blclient/assets.json` maps each file to a
  chunk id, and chunk n is `objects/data<n>.jar`. Badlion itself reads these through its classpath (`x_0`).
  It checks `~/Library/Application Support/minecraft` (macOS), `%APPDATA%/.minecraft` (Windows) and `~/.minecraft`.
- The install is used only when its `assets.json` id is at least the newest known build's. Otherwise, and with no
  install, the mod downloads Badlion's assets from Badlion's CDN (`CdnAssets`, stage 4b), reading an older install's
  unchanged chunks from disk. Only when that fails too (offline on first run, no install) does it draw nothing, with the
  reason on F3.
- No Badlion art is shipped in the jar.

### AVIF

- Badlion decodes AVIF natively (`Wrapper.loadResource`). Each frame of an image sequence becomes its own texture.
  Frame timing comes from cosmetics.json, not from the AVIF.
- **macOS ImageIO can't open Badlion's image sequences.** They are 4:4:4 AV1 (profile 1) with inter frames.
  `CGImageSourceGetCount` returns 0 for them, and `sips` crashes on them. ImageIO does decode Badlion's still images.
- So the decoder is **dav1d** (BSD-2, the decoder libavif uses), called through FFM:
  - `Isobmff` splits the file into AV1 samples: sequence tracks (`moov`, alpha track = `tref/auxl`) or still items
    (`meta`: `pitm`, `iloc`, `iref/auxl`).
  - `Dav1dDecoder` decodes the samples single-threaded with one frame of delay.
  - `YuvToRgb` is libavif's float YUV-to-RGB path: matrix from the sequence header, full or limited range, rounding
    `(int) (v * 255 + 0.5)`. Badlion's files are BT.601 matrix, full range.
- dav1d 1.5.3 is bundled in the jar for macOS arm64/x86_64, Linux x86_64 and Windows x86_64 (`natives/<os-arch>`,
  licence in `META-INF/licenses`, stage 4b) and extracted to `config/blcosmetics/natives`. Elsewhere a system dav1d is
  used if one is installed (`libdav1d.so.7`, `dav1d.dll`, Homebrew).
- `ImageIoDecoder` (CoreGraphics through FFM) is the fallback for stills when dav1d isn't there. On stills it agrees
  with dav1d within 3 levels per channel (`AvifTest`).
- Decoded frames are cached as PNGs in `config/blcosmetics/cache/<sha1 of the file>/`.

### Other players' cosmetics (`net/`)

- `HasCosmeticBulk` is sent the way Badlion's `CosmeticLookupThread` (`abx_0`) sends it:
  - A player is queued once, when their skin is first requested (`PlayerInfo.registerTextures`, Badlion's `bdc.j`).
    Only version-4 UUIDs, and only if not already cached.
  - The thread wakes every second. It waits 5 polls after the queue becomes non-empty, then sends everything queued
    as one `{"uuids":[...]}` request.
  - A reply containing "error" queues the batch again, and the 5-poll wait starts over.
  - Results expire 3 minutes after their last use (Badlion's Caffeine `expireAfterAccess`).
- The request is plaintext and carries no viewer identity.
- The gRPC framing is `Grpc`: one JSON string as protobuf field 1, sent with Java's HTTP/2 client to
  `launchermessenger.badlion.net`.
- **Headers:** Badlion's Java code shows none. The native library sets them, and the harness couldn't see them. The
  mod sends `content-type: application/grpc`, `te: trailers` and the Java client's default user agent; it doesn't
  pretend to be Badlion's native client.
- `-Dblcosmetics.logRequests=true` logs each request as `[request] gRPC HasCosmeticBulk -> <host> (n players)`. It
  never logs headers or bodies.
- **Your own player** never goes through the lookup. Your list comes from sign-in (stage 2, "Your own list" below).
- Badlion adds the BLC icon to your own list locally (`aCY.java:332`), and so does the mod. Other Badlion players see
  your icon only while you're online in Badlion itself.
- **Preview list:** `-Dblcosmetics.preview=CAPE:147:RECTANGLE,HAT:2`, or a file named by
  `-Dblcosmetics.previewFile` (re-read when it changes; it may hold Badlion's `{"cosmetics":[...]}` JSON), replaces your
  own list. It's for checking renders without changing the account and is never sent anywhere.

### Rendering (`render/`)

- **Hook.** Badlion draws every cosmetic from the cape layer's slot (`bkp` -> `ap_2.renderCosmetic`). The mod injects
  at `CapeLayer.render` HEAD with priority 400 (below the Lunar mod's 500), so it runs before LegacyWaveyCapes' HEAD inject (1000). When a Badlion
  cape drew, the rest of the layer is cancelled: vanilla's cape, WaveyCapes', Poly+'s and OptiFine-style capes. Otherwise
  the vanilla layer draws the vanilla cape. Badlion's own vanilla path (`aDX` with no cosmetic) is the vanilla
  LayerCape formula with its own sneak offset, (0, 0.192, −0.0356) where vanilla uses (0, 0.142, −0.0178)
  (`aDX.java:94-95, 186`; audit 18 N13d).
- **Blend around the player.** Badlion's `bln.doRender` turns blending on (770, 771, 1, 0) around the living-entity
  render. `PlayerRendererMixin` does the same at the same call. It showed no visible change with OneClient's mods.
- **GL path.** Badlion on macOS runs its GL 2.1 fallback paths: display lists and client arrays, lighting off for
  capes, OBJ accessories, OBJ wings, flame wings, shields and arm bands, with the entity's lightmap coordinate on
  unit 1.
  - The mod draws the same vertices in immediate mode. Vanilla has already set the entity's lightmap coordinate, so
    the result is texture x colour x lightmap, unshaded, like Badlion's.
  - OBJ meshes send a `glNormal` per vertex anyway: per the Lunar finding, normals put through BufferBuilder don't reach
    OneClient's lighting.
  - The lit parts (cape shoulder pads, dragon wings) are vanilla `ModelPart`s, as in Badlion.
- **Capes** (`CapeRenderer`, `CapeGeometry`): `aDX` + `aed_0` + `aDZ`.
  - RECTANGLE and CURVED_RECTANGLE use the Bezier strips vertex for vertex. DYNAMIC_CURVE rebuilds its wave every
    frame from the 60 Hz counter (`aDZ.ay`, counted once per frame from `Minecraft.runGame`, so below 60 fps the wave
    slows, as in Badlion).
  - Sneak offsets, the 90-degree clamp, sizing data, second layers (`-1`) and shoulder pads are ported.
  - Badlion's `aDZ.cvz` static (which RECTANGLE and CURVED capes also read) is reproduced.
  - The style comes from the cape's global data, with Badlion's default DYNAMIC_CURVE + shoulders.
- **Frames** (`FrameClock`): `millis / frameDelay % frames`, and the per-id `customFrameDelay` tables on the tick
  counters `csM` and `csL`.
- **Accessories** (`AccessoryRenderer`, `HeadOffsets`): `aem_0` with the `aei_0` helmet and skin-layer table,
  ported verbatim.
  - Without a helmet, the table reads the wearer's skin file from the skin cache (`assets/skins`), as Badlion's
    `aEj` does.
  - Also ported: alpha GREATER 0, culling left on, glow (lightmap 255/0, no depth writes), bandana 1.01 scale and its
    player-head redraw, sub-model textures, and the multi-layer pass.
- **Wings.** OBJ wings use `aFR`, with the 2 s flap clock per wing id and the mirrored second wing culled at the front.
  Dragon wings (`aFP`) and flame wings (`aFQ`) are vanilla-style `ModelPart`s with Badlion's flap formulas.
- **Shields** (`aFH`, arm or back from the global data) and **arm bands** (`aDT`) are ported.
- **Mod colour** (`ModColor`): fixed ARGB or CHROMA (`W.getChromaColor`, speed 0.5 for other players).
- **Cull mode.** Wing renderers set the cull mode in GL and in GlStateManager's cache. In OneClient the cache and GL
  can disagree, which lost a wing in testing.

### Nametag and Tab icons (`Icons`)

Since stage 10 the icons use the Lunar mod's layout, not Badlion's. This is the user's choice and a deliberate
difference: the icons line up with the Lunar mod's logo, and Badlion's Tab spot before its ping numbers doesn't fit
OneClient, which draws its own ping. Which player gets which icon, the art and the tint stay Badlion's.

- **Which icon (Badlion's rules).** Nametags take an `INSIDER_NAMETAG_ICON` (wins) or a `BLC_NAMETAG_ICON`
  (`ap_2.c`). Tab takes the first of either in list order (`aCY.a(UUID,int,int)`). Your own list ends with the BLC
  icon, as Badlion appends it, so your own entry and tag get it. The id-1 icon is tinted by its mod colour. A tag
  gets an icon only on the label containing the player's name, and not while they sneak, spectate, or are beyond 64
  blocks. Icon textures are mipmapped and animated as in Badlion.
- **Nametag (the Lunar mod's `renderLivingLabel` layout).** The box grows 6 on each side for a 10 x 10 icon 1 px
  inside its left edge and 1.5 px above the text line (10 higher on a "deadmau5" label), and the text moves 6 right.
  The icon draws at alpha 0.15 after the see-through text (depth off) and at full alpha before the opaque text.
  - An inner `Tesselator.end` wrapper (priority 900) widens PolyNametag's box, and an outer text wrapper (1100) moves
    the text, as in the Lunar mod. The icons draw inside `renderNameTag`, so PolyNametag's transforms and cancels apply.
  - Next to the Lunar mod's logo on the same tag: that mod fixes its logo just left of the name, so the Badlion icon
    goes to its left. The box grows 12 on the left only and the text stays. Left to right: Badlion icon, Lunar logo,
    name, Lunar badge. With only the Lunar badge, the Badlion icon keeps its own layout. `LunarInterop.nameTag` reads
    the Lunar mod's decision (`Hooks.nameTag`: whether its logo shows, and how far it grows the box).
- **Tab (the Lunar mod's Tab layout).** An 8 x 8 icon at the name's x, the name 9 right, and that player's name column
  9 wider. The icons draw after the list, so Argentum's batched slot backgrounds don't cover them. HyInfo's name
  edits are left alone. No ping number is drawn: OneClient's ping isn't touched.
  - The mixin has priority 1100, so next to the Lunar mod's wrapper of the same name draws (1000) it is the outer one.
    The Badlion icon takes the name's x and the Lunar logo follows: Badlion icon, Lunar logo, name, as on the tag.
- badlionDiff doesn't compare icon placement (the icon types are "drawn elsewhere" there), so this layout needs no
  exception in the harness.

### Coexisting with the Lunar mod and others

- A player with both Lunar and Badlion cosmetics shows both. Nothing tries to merge them, the same rule the Lunar mod
  uses with Poly+.
- The Lunar mod's cape is its own extra layer, so if a player wears both capes, Lunar's draws over Badlion's.
  (Superseded: one cape per player since stage 7, refined in stage 8. One logo per player from stage 7 to 9; since
  stage 10 both logos show, side by side.)
- OptiFine/cera and Poly+ capes show when the player has no Badlion cape.

### OneConfig page "Badlion Cosmetics"

- **Cosmetics:** Cloaks, Wings, Shields, Hats, Item Cosmetics, Head Cosmetics With Helmet (on: the getter reads
  `headCosmeticsWithHelmet2`) and Wings Scale (1-5, default 5). These use Badlion's labels, descriptions and order.
- **Name Tags:** Show Name Tag Icons. **Tab:** Show BLC Icons.
- Rows for features that don't exist yet come with those features.

### Not in stage 1

- MD5 models: MD5 capes, MD5 wings and hats, tails, pets. An MD5 cape still counts as a cape and hides the vanilla
  one, as in Badlion.
- Also not yet: Mini Me, boots and aura particles, cosmetic particles, back bows and item cosmetics, glint, sprays,
  emotes, sign-in, and per-vertex chroma on OBJs (they draw in the flat chroma colour). Sign-in and per-vertex chroma
  came in stage 2.

## Stage 2: sign-in, your own cosmetics, MD5, and audit fixes

### Sign-in (`net/SignIn.java`, `net/LauncherVersion.java`, `net/Ws.java`)

The mod signs the OneClient account in to Badlion the way the real Lunar launcher does, with no native module, over
the JDK HTTP/WebSocket client (so no websocket dependency is added):

1. **Lunar authenticator** `wss://authenticator.lunarclientprod.com/launcher-v3`, headers `User-Agent`,
   `Accept: application/x-protobuf`, `X-Initiator: LAUNCHER_BADLION_AUTHENTICATE`. A `HelloMessage` with your UUID
   (two `fixed64`s) and username, then on the challenge a **Mojang session join** (SHA-1 serverId; the access token goes
   only here), then the RSA-wrapped secret back, then the `encryptedJwt` is **AES-128-GCM** decrypted under that secret
   (`SignIn.successJwt`, copied from the Lunar mod's `Backend.successJwt`). Result: a Lunar JWT.
2. **owlmessenger** `wss://owlmessenger.badlion.net` socket.io, spoken as the launcher's socket.io-client 2.5.0 speaks it
   (Engine.IO v3: `EIO=3`, the server sends `40`, the client pings `2` every `pingInterval`): event
   `auth-Auth-moonsworthAuth` `{jwt, fill_ip:true}` -> the Badlion JWT.
3. **Your own cosmetics**: `cosmetics.CosmeticsService/AvailableCosmeticsPlain` with the Badlion JWT in the request
   body. (Stage 2 sent it as plaintext and got no answer; since stage 3 every call is sealed with Badlion's native AES
   key, see "Stage 3: Calls" and "Stage 4a: The AES key".) The active cosmetics come back and are shown on your own player, with a BLC nametag icon
   appended as Badlion appends it (`aCY.java:332`). A `rate_limited` reply is retried once after 5.1 s
   (`aCY.java:297-301`); an error reply keeps the current list. Badlion passes `"{}"` and its native module adds the
   identity (confirmed live in stage 3).

- The presented **launcher version** User-Agent self-updates like the Lunar mod's `LauncherVersion`: the newest of the
  baked `3.8.2-ow`, the locally installed Lunar Client, and Lunar's public release feed (its website, never GitHub).
  Since stage 14 the feed is asked at most once a day (the kept version's file time is the last check), and at once
  after an authenticator HTTP 403.
- **Once per account.** The launcher authenticates once per launch (`getBadlionJWT`, lunar-main.js:116183), so the mod
  signs in once per account per session and again only when the account switches (3 s after it since stage 12) or a call is
  rejected as unauthenticated (stage 4a: the Badlion JWT has no expiry claim). It never signs in while a server connection is being set up, since a session
  join then would break that server's `hasJoined` check.
- **Giving up.** Lunar throws on every sign-in error and never retries in a loop. Terminal errors (`NO_ACCOUNT`,
  `INVALID_TOKEN_PAYLOAD`, Mojang `InsufficientPrivileges`/`UserBanned`/`InvalidCredentials` or any 403, a 403 on a
  websocket upgrade) stop at once; transient ones (network, timeouts, `INTERNAL_ERROR`, `EXPIRED_TOKEN`) stop after three
  tries 15 s and 30 s apart. Either way nothing more is sent until the account changes, and F3 says so. A failed join
  sends Lunar's `encryptionFail{reason}` before closing. A lost join (the authenticator closes with "Invalid session
  (HTTP_ERROR_204)") first gets two fast retries, 3 s and 6 s, that don't count as tries (stage 13).
- JWTs and the AES secret (from `SecureRandom`) are never logged; sign-in failures show on F3 and in the log with the
  account name and a fixed message only, never reply text.
- **Not done on purpose: the `auth` emit.** Right after `MoonsworthAuth` Lunar emits `auth {jwt}` on the same socket
  (lunar-main.js:116093-116094), which registers the launcher session with Badlion's presence. The mod disconnects
  instead (RULES 6, no presence features). It is a visible protocol difference.
- **Handshake fingerprints** (not byte-identical, unlikely to matter): Node's `ws` offers `permessage-deflate` and the
  JDK WebSocket offers no extensions; the Mojang join goes out with Java's User-Agent, not axios's, and without
  axios-retry's three retries on network errors (lunar-main.js:85361-85371).
- **No state-changing calls** in stage 2 (stage 3 added the menu's enable/disable/update and `PlayCosmetic`); never
  `SELECT_MONTHLY_CLOAK`. Your own UUID is never sent through `HasCosmeticBulk` (logged-in Badlion doesn't do that either).
- Sign-in was opt-in in stage 2b and is on by default again since stage 3 (`-Dblcosmetics.signIn=false` turns it off).
- The `HasCosmeticBulk` request now also carries Badlion's real gRPC User-Agent
  (`grpc-c++/1.72.2 grpc-c/47.0.0 (osx; chttp2)`) and `grpc-accept-encoding`, matching the native client's wire
  headers as far as they are derivable from `libbadlion_electron.dylib`. Whether the native channel adds an
  `authorization` header to `HasCosmeticBulk` could not be captured (it carries no viewer JWT in the proto, so the
  mod sends none); this is the one sign-in-adjacent item still pending a live wire capture.

### Your own list

- Badlion keeps your owned cosmetics in their own field (`aCY.csP`), loaded once at startup, and reads the active ones
  through `bse()` for your UUID wherever it would read the lookup cache for anyone else (`aCY.java:872`, `:1149`).
  The mod does the same: `SignIn.own` holds your active list for the session, and
  `BadlionCosmetics.cosmetics(uuid)` returns it (or the preview list) for your session UUID and the lookup for others.
- So your list never expires and a world unload doesn't drop it: `hooks/f.java:37` clears only the other players'
  cache. The texture purge on unload (`aCY.bsh`, `aCY.java:1203-1222`) keeps the textures of your own list, which is
  `bse()`: your active cosmetics (`adp_0.java:28` filters on `isActive`), not every owned one.

### MD5 cosmetics (`render/md5/`, `render/Md5Cosmetics.java`)

MD5 capes, wings, hats/ears/tails and companions are ported from Badlion's classes, each routine citing its source:

- **Parsing**: `.md5mesh` (`ahm_0`/`ahs_0`) and `.md5anim` with the per-frame absolute joints (`ahl_0`/`aho_0.byf`).
  Like Badlion, a mesh with fewer than `numMeshes` meshes or an anim with fewer than `numFrames` frames fails, and a
  cosmetic whose mesh or sub-model mesh fails to load is never drawn (e.g. `deviltail_v2`, whose models.json lists
  `.md5anim`/`.md5mesh` file names as sub-models).
- **Math** (`Md5Math`): JOML 1.9.25's formulas as Badlion ships them, including `Quaternionf.transform`'s divide by
  `|q|^2` and its `slerp`.
- **Playback** (`Md5Playback` = `ahq_0`, whole): `init`/`u`/`ap` from each driver's `aDM.b` spec, `dW` with the `hX`
  ping-pong wrap, `dY` for the dynamic-curve cape, and `dX`, the cape's sneak tilt. One playback per wearer per
  cosmetic, as Badlion keeps them in `ada_0`/`adg_0`.
- **Instance** (`Md5Instance` = `aht_0`): bind pose, per-vertex normals, the 0.2 s (models.json `transitionTime`)
  blend when a driver switches animation, the hidden-joint set (pets 14 and 15), and the draw state: front-face culling
  around each draw, back to BACK, then `disableCull`. Vertices are skinned once each and only when the pose changed,
  then drawn from a direct buffer with client arrays and `glDrawElements` (GL 2.1). Badlion skins on the GPU with its
  `#version 150` shader when it compiles; the result is the same, so the CPU path is kept on every Mac.
- **Drivers** (`Md5Cosmetics`), behind `aDH`'s state (blend on, rescale-normal on, lighting off; then blend off,
  lighting on, rescale-normal off):
  - **Cape** `aDI`: its transform; only the cape mesh unless the cloak's `shoulders` is on and no chestplate; the time
    step from movement (forward 1.2x while moving, rewinding 1.6x to rest while still, half speed sneaking, 0 paused) on
    the cosmetic tick clock plus the partial tick.
  - **Wings** `aDR`: its transform, the Wings Scale setting, one wing then the same mesh mirrored, wall-clock time
    step, mod colour when the wing allows chroma.
  - **Hats, ears, tails and the other head/body slots** `aDN`: head or body anchor, helmet hiding, Badlion's head
    offsets, models.json translation and scale; MOVE models switch to `animation_1` above 0.05 horizontal speed.
    Models load from `hat/models/` except ears and tails, as in `aDN.ak`.
  - **Companions** `aDP`: shoulder/floating/head placement from the wearer's `petData`, the cosmetic's sizing, the pet's
    lighting/culling/smooth flags, POSE_SWITCH (pose picks the animation and mesh file) or FRAME_CYCLE, mod colour, and
    the pause after each loop. Gated by the **Companions** setting (Badlion's `showPets`, default on). Mini Me
    (`PLAYER_PET`) is a different renderer and is not drawn.
- **Not ported**: the drivers' cosmetic particles, pet name tags, pet emote animations (no emotes yet), enchant glint
  on MD5, and Badlion's 1.7/1.15+/1.17+ branches. The anim cache doesn't expire after 10 minutes as Badlion's does.
- **Live check still needed**: MD5 has not been compared side by side with Badlion yet; the code matches Badlion's.

### Per-vertex OBJ chroma (`render/ObjMesh.drawChroma`)

Chroma cosmetics on the coloured OBJ pass now draw Badlion's per-vertex chroma (`aDD.M`): each vertex's hue is
`frac(x + y + phase)` in the normalized `modelview * projection` space Badlion uses, saturation `W.O` of the base
colour, value 1, phase `(tick % period)/period` with `period = (0.99 - speed) * 200`. Previously these drew in the
flat chroma colour. The chroma **dragon-wing** shader is a separate GLSL program (see "Not ported" below).

### dav1d rebuilt for macOS 11+ (`tools/build-dav1d.sh`)

The first bundled dav1d was a Homebrew bottle built for macOS 26, so `dlopen` refused it on older Macs and animated
cosmetics vanished. `tools/build-dav1d.sh` builds dav1d 1.5.3 from source with `-mmacosx-version-min=11.0` for both
arm64 and x86_64 (a meson cross-file for the non-host arch), ad-hoc signs each, and writes
`resources/natives/{macos-aarch64,macos-x86_64}/libdav1d.dylib`; both now report `minos 11.0`. `Dav1dDecoder` extracts
the dylib for the running CPU, checks `dav1d_version()` is 1.x before using the 1.x struct offsets, and falls back
cleanly (catching `RuntimeException`, so `--illegal-native-access=deny` disables only the decoder, not the mod).

### Audit fixes (06-audit1)

Every finding is resolved in code or dismissed with a reason in the review report `08-stage2.md`. Notes that live in
this design doc:

- **L4**: the vanilla cape's Badlion sneak offset is **not reproduced** in OneClient — WaveyCapes owns that cape, so
  the mod leaves the vanilla/WaveyCapes cape layer alone when there is no Badlion cape. (Badlion moves its vanilla
  cape to (0, 0.192, −0.0356) while sneaking, vanilla to (0, 0.142, −0.0178): 0.8 px higher, 0.3 px nearer. Deliberate.)
- **L13**: the local Badlion data jars are opened once and kept open for the session. Harmless on macOS; on Windows an
  open handle would block Badlion's updater from replacing `data<n>.jar` while OneClient runs. Badlion's own game keeps
  them open the same way while it runs; still open (stage 4b ships Windows natives).
- **L16**: there is no Name Tags master toggle, so Badlion's "icons show even when Name Tags is disabled"
  (`afb_2.awM`) has nothing to key off; the icons follow the "Show Name Tag Icons" switch alone. Relevant only if a
  Name Tags feature is added later.
- **M9** (Argentum nametag batching capturing the icon with the wrong texture) is a **needs-live** item: the icon is
  drawn by binding raw GL ids inside `renderNameTag`; if Argentum's batch defers it, it could draw with the font
  atlas. The robust fix (register each frame's texture with the `TextureManager` under an `Identifier`, as the Lunar
  mod does) is noted for when a live check with Argentum confirms it is needed.
- **L8** (shoulder-pad lighting vs model-instancing mods) is **needs-live** likewise.

### Still not ported (reasons)

Stage 2b ported the shader effects, glint, back bows and particles (below). Still left: Mini Me, sprays, emotes, and
the chroma dragon-wing shader (part of the MD5/`#version 150` shader path).

## Stage 2b ports

These supersede the M1, glint, back-bow, particle, aura and boots entries of "Still not ported" above.

### Shader-effect cosmetics (`render/FxShaders.java`, audit M1)

- Cape 891 (`cloakFX`, program `aDZ.buS`) and shield 250 / bandana 345 (`shieldFX` / `bandanaFX`, program
  `aDD.buS`). The two `#version 120` programs are copied verbatim from Badlion's string builders (`aDZ.buT/buU` with
  `bvj`/`hm`, `aDD.buT/buU` with `buR`/`hl`). Uniforms as in `aed_0.java:402-411`, `aDZ.java:393-402` and
  `aDD.java:264-272`: `iTime` (seconds since class load; one clock for both programs, where Badlion has one per class),
  `FogStart`/`FogEnd`/`FogColor`, `texture` = 0, `lightMap` = 1.
- Fog: Badlion reads GlStateManager's fog start/end and the colour `EntityRenderer.setupFog` stores (`VR`); the mod
  reads the same values back with `glGetFloat`. `OP.aEl` (set while a `GuiContainer` is open) is reproduced as
  `screen instanceof InventoryMenuScreen`, which moves FogStart to 20000.
- Binding follows Badlion's draw boundaries: every cape strip (both layers); the shield's main mesh only (its sub-models
  draw with a null `aCV`, `adm_0.java:150-161`); every bandana mesh pass (main, sub-models, `-1` layer), ended before the
  player-head redraw. A compile/link failure is logged once and the cosmetic draws plain (Badlion would bind id -1).
- No GLSL validator offline: the sources are Badlion's own, which compile on macOS's GL 2.1 driver. Live check pending.

### Cape glint (`render/CosmeticGlint.java`)

- `cosmeticData.glintData` is a JSON string `{"glint": bool, "glintColor": {"enabled": bool, "color": {"red", "green",
  "blue", "alpha"}, "mode": ...}}` (Gson names of `adl_0` / `aCO`; defaults glint true, colour -8372020). Only capes
  carry it (`aCV.brU`). The draw is `aDW.a(Runnable, aCO)`: two texture-matrix passes of `enchanted_item_glint.png`
  with blend (768, 1) over each strip (`aed_0.java:439-442`, `aDZ.java:440-443`) and the shoulder pads (`aDX.java:213-220`).
- **Viewer gate.** `aCV.brp` turns every parsed glint off unless the *viewer's* account has the `premiumplus`
  permission. That permission comes from Badlion's encrypted permissions call, which the mod doesn't make, so it draws as
  for a viewer without it (no glint). `-Dblcosmetics.viewerPremiumPlus=true` draws as for a premium+ viewer.
- Not ported: the MD5 cape's glint (`aht_0.java:304-307`, Md5Cosmetics), and CHROMA/RAINBOW/BREATHING glint colours
  (Badlion re-colours them on its account-wide clock, `aCO.awr`); they draw their stored colour.

### Back bows (`render/BackBowRenderer.java`)

- `aCY.java:1013-1018`: BOW cosmetics with global `location: BACK`, gated by Item Cosmetics, drawn by `aep_0` (body
  transform, `s(sneaking, chest)`, scale 0.4) through the bow's item renderer with `aV.NONE` (`aeu_0.bvK`), texture
  `bow/<id>/bow.avif`, the `string` extra model at the pull-stage frame, the `arrow` while pulled, then the bow.
- Badlion computes the pull stage from the **local player** (`db_2.minecraft.UQ()`) and a diamond-sword stack's use
  duration, not from the wearer, so every back bow pulls while you use an item. Ported as is.
- `itemData.arrowFireOffset` is taken as 0: `Catalog.Def` doesn't carry `itemData`, and every still bow has 0.
- **Animated bows (ids 3, 4, `aet_0`) are not drawn.** Their frame is `aes_0.ckr / frameDelay`, and `ckr` is only
  reset by `aes_0.bvM()` when Badlion renders a *held* item cosmetic, so on the back the frame depends on held-item
  history the mod doesn't model.

### Cosmetic particles, auras and boots (`render/particle/`, `render/BootsRenderer.java`)

Badlion's own particle engine (not vanilla's `EffectRenderer`), ported from decoded.jar. `aFh`, `aFm`, `aFn`, `aFj`,
`aDa` and most particle classes collide with other names on a case-insensitive disk and are missing or misnamed in
`research/src`; CFR them one class at a time from `research/decoded.jar`.

- **Engine.** `Particle` = `NH` (20 Hz tick, camera-facing quad, lightmap captured at construction), the per-type
  placement of `NN` in `Particles.Attached`, and the manager `ParticleManager` = `aFj`: ticked from the client tick,
  drawn once per frame where Badlion fires WORLD_RENDER (after translucent and clouds, before the hand,
  `bfk.java:1193-1196`) with depth on, no depth writes, no culling, alpha > 0, lightmap on, in two batches (the
  sprite atlas, then `mc-particles.png` for vanilla-sheet cape particles).
- **Atlas** (`NJ`/`PN`/`PM`): `particles/<name>.avif` packed into one 2048x2048 nearest/clamped texture by Badlion's
  guillotine packer (`PL`, `particle/AtlasPacker`, since stage 5), UV = the sprite's pixel rectangle. Both clients pack
  a sprite on first use, so the layout follows use order (invisible; the harness packs every sprite in one order on
  both sides); the atlas doesn't grow past 2048 (`PN.Tk` would; the sprites fill a corner). Sprites decode through the mod's loader and are copied in with `glGetTexImage`; a
  particle whose sprite is still loading is skipped for that frame (Badlion loads them synchronously).
- **Math.** `Vec` reproduces the JOML 1.9.25 operations Badlion uses (Badlion's BLClient.json loads joml-jdk8 1.9.25),
  including JOML's non-normalized `setAngleAxis` and the `1/|q|^2` in `Quaternionf.transform`, which matter for
  Badlion's arm offsets (`aDa.a(Wc, v, v2)` converts radians with `toRadians` again and rotates about 16-long axes).
- **Limb positions** (`PlayerPose` = `aDa.a(Wb, ...)`): world positions and orientations of the head, arms, legs and
  body from the player model each frame, through the 1.8.9 `RendererLivingEntity` chain (remote sneak drop, body yaw,
  vehicle clamp, death tilt, sleeping, 0.9375 scale, sneak 0.2). Attached particles keep references to these live
  vectors and quaternions, so they follow the limb, as in Badlion.
- **Spawning** (`Emitters` = `aFh` and subclasses): gated by the cosmetic's `show_cloak_particles`, "Cosmetic
  Particles", the once-per-tick flag (`aCY.bsH`: set each client tick, cleared after the world renders) and, for your
  own player in first person, "Cosmetic Particles in First Person". Spawners: aura `aFm` (Power Up 17 per tick on a
  circle, Money Rain 2 per tick), boots `aFn` (`particleSpawnRate` per leg), hats/bandanas `aFp` (from the OBJ
  accessory renderer), shields `aFs` (3 per tick), wings `aFt` (OBJ wings and dragon wings), flat capes `aFo` (2 tries
  per tick at `cloakParticleData.spawnRate` on the cape's bottom edge, using `aDX.cwB/cwC`).
- **Suppliers** (`Suppliers` = `aEK`): money, sun, moon, fire/lightning/bubble boots, flower, heart, heart_alt, skull,
  snow, water, sun_fire, power_up, money rain, and per-cape `cloakParticleData` (`NL` sprites or `NQ` sheet cells).
- **Boots and auras** (`BootsRenderer` = `aDA` + `aDU`/`aDV`): AURA is ungated; BOOTS needs "Boots". Boots 4-7 also
  draw their OBJ model on both legs (`aDA`, 1.5x wider over boot armour).
- **Settings:** "Cosmetic Particles", "Cosmetic Particles in First Person" and "Boots" rows (Badlion's labels and
  defaults, `wx_2.java:665`, `df_1.java:96-98`).
- **Not ported, with reasons:**
  - Glow pass (`NI`/`Lk` blur framebuffer for `hasGlow` particles): only with Badlion's Particles mod and "glow cloak
    particles" on, both off by default.
  - (MD5 cape particles `aFl`: ported in stage 4b.) Pet particles (`aFq`: dragon fire and
    warden, timed off the MD5 animation clock) and MD5 hats/wings (`aDN`/`aDR` call `aFp`/`aFt`): the MD5 renderers
    aren't part of this port's files. Affected ids include capes 313-315, 413, 426, 464, 712, 872, 1404, wings 108,
    hat 288, pets 19 and 70.
  - Projectile particles (`aFr`, `aFg`/`aEM`/`aEN`): projectile cosmetics aren't drawn.
  - Badlion's shadow-pass guards in `aFj.b` and the scaled-entity branch in `NH.d` belong to Badlion features with no
    counterpart here.

## Stage 2b: live side by side and what it changed

Every renderer was compared against real Badlion with the same cosmetic list in both clients (Badlion through a
local, in-memory injection of its own cosmetic list; OneClient through the preview file below). Fixes from that:

- **Texture filters re-asserted on bind** (`CosmeticTextures.bind`). On a OneClient instance with an older mod set,
  something reset cosmetic textures' min filter to GL's default `GL_NEAREST_MIPMAP_LINEAR` after the upload; with no
  mipmaps the texture is incomplete and samples white (capes drew white). The bind now sets `j_0`'s filters again, and
  the upload binds raw GL and restores the previous binding, so GlStateManager's cache stays true.
- **Model-part wings and cape shoulders drawn in immediate mode** (`ImmediateParts`, a port of 1.8.9's
  `ModelRenderer.render` and `TexturedQuad.draw`). A model-batching mod deferred `ModelPart.render` on our dummy models
  and drew it later with whatever texture was bound then: dragon and flame wings showed the player's skin (stage 1
  saw a hat's texture) and wrong shapes. Drawing the parts where Badlion draws them fixes texture, shape and lighting.
- **Per-vertex chroma saturation** (`ModColor.saturation`). In CHROMA mode `W.O(aCO)` reads `aCO.color`, which
  `aCO.bO` (bind) has just set to the current chroma colour, not the base; with a white base the gradient came out
  white.
- **Sign-in is opt-in** (`-Dblcosmetics.signIn=true`): see README; `AvailableCosmeticsPlain` doesn't answer a plain
  gRPC client.

Known differences that are not porting errors:

- Sneaking with a cape: OneClient's OverflowAnimations (1.7 sneak animation) poses the torso differently from vanilla,
  so Badlion's sneak offsets (`aDX.java:89-96`) put the cape top inside the body.
- Tab: Badlion's Tab mod draws ping numbers and places the icon before them; OneClient draws no ping number, so the
  icon takes the no-ping-numbers spot (`awh`'s BEFORE_PING with `(11 - width)/2` doesn't apply).
- MD5-driven particles other than the cape's (`aFl`, ported in stage 4b) aren't spawned.

### Test-only parity probe (`src/probe`, `./gradlew probeJar`)

A separate mod jar, never shipped, that the side-by-side harness adds with `-Dfabric.addMods` and calls through its
ctl agent: open/create the world, perspective, HUD, Tab, sneak, PolyNametag's "show own nametag" (in memory), respawn,
marking a loaded own cosmetic locked in memory (stage 3, for the locked-card look), and two diagnostics (`debug`: the F3 line; `tex TYPE ID`: a cosmetic texture read back from GL). The preview file
(`-Dblcosmetics.previewFile`) also accepts Badlion's own `{"cosmetics":[...]}` JSON, so both clients read the same
list.


## Stage 3: your own cosmetics, the cosmetics menu, emotes

### Calls (`net/BadlionApi.java`, `account/`)

- Badlion's native module sends every cosmetics call as the request JSON with `uuid` and `jwt` merged in, PKCS7-padded,
  AES-256-ECB-encrypted and base64'd, in protobuf field 1; replies are plain JSON. `AvailableCosmeticsPlain` ignores a
  plaintext body (why it "didn't answer" in stage 2), so `BadlionApi` seals every call the same way. With
  `-Dblcosmetics.logBodies=true` the request log shows each body before the merge (no uuid, no jwt), which is what was
  compared against Badlion's own log.
- `Account` is `aCY`'s own-cosmetics half: loaded after sign-in (plus the BLC icon and the store list sorted by
  `latestProductIds`), toggled with enable/disable (the previous item comes back if the call fails), edited with
  update. An update with cosmetic id -1 replaces the type's global data (`aCV.q`), e.g. cloak style and shoulders,
  which every cloak shares. Calls run on one "Cosmetic Thread 0", as in Badlion. `Account.equipped(uuid)` replaces
  stage 2's `SignIn.own` for your own UUID; the lookup cache stays separate.
- Sign-in is on by default again (`-Dblcosmetics.signIn=false` opts out). (Stage 3 refreshed the JWT on a timer; stage
  4a keeps it for the session, see below.)
- `SELECT_MONTHLY_CLOAK` is never called. Monthly rotation cloaks that are locked and selectable are filtered out of
  Your Cosmetics exactly as `jx_1` does, so the action never shows.

### gui3 port (`ui/`)

- Drawing (`Gui`): an ortho over the window's real pixels; every Badlion px value is multiplied by the mod's UI Scale
  (Badlion's Menus setting, `kb_0`: 0.5 / 1 / 1.5 / 2). Rounded rects use Badlion's corner textures; borders are 1 px
  inside the box at the style's colour; images in icon buttons keep their aspect (`ae_0` BOTH).
- Text (`Fonts`): Badlion's TTFs, rasterized with FreeType 2.13.2 exactly as Badlion's text renderer does it (stage 4b).
- `CosmeticsScreen`: header, Store/Your Cosmetics, the Store's Featured (What's Hot and its timer), Cosmetics
  (category separators) and Premium tabs, card grids with Badlion's thumbnails (`bx_0` per-type size and offsets; bows
  and shields worn on the back), toggles, locked cards (forced toggle, the "Re-subscribe" tooltip, and `JR`'s luminance pass over the thumbnail,
  `ui/Grayscale`), the cloak settings popup (`ka_2`), search, smooth scroll (`gl_1`) and the
  player preview (`afx_0`: 36°/s until the first click, then 0.5°/px drag, no zoom). Tooltips draw after the
  frame's content, outside every clip, as gui3's do. The landing tab: Badlion opens the Store when the
  feature flag `cosmetics_landing_page_store` is on (`yc_2.java:219-222`, flags from its streams service) and Your
  Cosmetics otherwise. The mod doesn't open that service (no presence features), so it can't read the flag and always
  opens the Store, what flagged accounts (the test account) see; an account without the flag sees Your Cosmetics first
  in Badlion (audit 17 A5-L13). Buy buttons open store.badlion.net.
- `CosmeticWheelScreen` (575 px wheel, keys 1-6, three pages) and `CosmeticMenuScreen` (slots, key fields, favourites,
  infinite toggle, search, the catalog in `ek_2`'s HashSet order).
- Entry points: the OneConfig page's "Open Cosmetics" and "Open Emotes" buttons, and the B/H keybinds. OneClient's
  pause and title screens are its own Compose screens, so Badlion's ESC/title buttons have nowhere to go and weren't
  added. The background blur is OneClient's (it blurs the world, not the HUD; OneClient's HUD stays on top of
  screens).

### Emotes (`emote/`)

- Models: `ek_2`'s loading (default/slim BOBJ with armor merged, every action file merged in, props loaded on first
  use, `*wear` meshes last), 168 emotes registered for the current asset set.
- Playback: `o_0`/`ew_2` ported (5-tick start delay, keyframes CONSTANT/BEZIER/linear, head and held items, armor and
  glint, the perspective switch and restore), skinned on the GPU with `er_2`'s `#version 120` shader, including the mat3
  inverse that is broken on macOS, as Badlion ships it.
- Network: `ej_2` messages (keepAlive 0 start, 2 every 5 s, 1 stop) through `PlayCosmetic`; other players' emotes
  arrive on the `PlayerTracker/Track` stream (`net/PlayerTracker.java`: `lx_0`'s subscription set fed from the
  world's remote players, `aBG`'s 1 s sender, `aBF`'s receiver dispatched each frame). The subscription starts over on
  every world load (stage 4a); a remote emote times out after 11 s without a keepalive.
- Slots: `config/blcosmetics/emotes.json` in `di_1`'s shape, imported once from the `emoteSettings` of Badlion's active
  profile when present.
- Per-entity state (`PlayerData`, a field on `PlayerEntity`) holds the render context, pose and emote controller, so
  nothing is keyed by player and nothing outlives the entity (A3-H1).

### OneConfig page

- Badlion: "Open Cosmetics", "Open Emotes". Menus: UI Scale.
- Cosmetics: Badlion's 18 rows with its labels, descriptions, defaults and ranges. Sprays, Spray Sound, Elytras,
  Cosmetic Effects (`aey_0`'s framebuffer glow), HD Skins, GUI Item Cosmetics and Item Cosmetics First-Person Scale
  are there for parity but change nothing: those features aren't ported. Since stage 4a their descriptions end with
  "(Not drawn by this mod.)" so the page doesn't pretend otherwise.
- Emotes: Badlion's 9 rows. Keybinds: Emotes Wheel (B, works in screens) and Emotes Menu (H).
- Badlion's per-type rows for owned cosmetics (Cloak Type, Shield/Bow/Face/Bandana Location and so on) are in the
  cards' settings popups (stage 4a: every `BK.D` popup), where Badlion's menu edits them too; they aren't repeated on
  the page.

### Known interop risk: Argentum entity instancing (A3-M4)

Argentum's instancing can cancel `GlStateManager` matrix calls while it captures an entity, but the cosmetic renderers
draw with raw GL (display lists, `glBegin`, `glDrawElements`). If Argentum captures the player layer with
`suppressFixedFunction` set, the transforms are swallowed and cosmetics draw at the untransformed matrix. Checked live in
stage 4a with `-Dblcosmetics.argentumCheck=true` (`render/ArgentumCheck`, read with the probe's `argentum`): on the
test instance a capture is open around every cape-layer call (16,572 samples) and `suppressFixedFunction` was never
set, so nothing is swallowed. Other Argentum settings remain untested; the check stays available.
**Stage 23: this risk came true in Argentum 1.3**, in a new form (a deferred modelview, not `suppressFixedFunction`); see
"Stage 23" below. `ArgentumCheck` now counts captures whose modelview is still deferred at the cape layer.

### Not ported (stage 3)

- Emote progress particles and held-item overrides; the Emotes menu's first-open tutorial; the per-emote "Auto
  Keybind" (shown as NONE, not editable); sprays. (Toasts, the colour picker and the promo image came in stage 4a.)

## Stage 4a: audit 4 fixes, the remaining menu ports, measured parity

### The Track stream (`net/PlayerTracker.java`, `net/H2Call.java` (since stage 4b `H2Channel`), `net/Hpack.java`)

- **Own HTTP/2 call with Badlion's keepalive.** `GRPCWrapper::AddLocation` in `libbadlion_electron.dylib` (0x40230-
  0x40424) builds every channel with `grpc.keepalive_time_ms` 25000, `keepalive_timeout_ms` 10000,
  `keepalive_permit_without_calls` 1, `http2.min_time_between_pings_ms` 25000, `max_pings_without_data` 0 and
  `bdp_probe` 1. The JDK HTTP client can't send PINGs, so the Track stream runs on a small client of its own (TLS with
  ALPN h2, one stream, literal request headers, full HPACK decoding with the RFC tables, flow control, trailers): a
  PING every 25 s and the connection closed when its ACK takes over 10 s. Live, an idle stream stayed connected for the
  whole session (one `Track` open). (Stage 4b moved the unary calls onto the same connection.)
- **Backoff (A4-H1).** `AddLocation` sets no reconnect arguments, so gRPC core's defaults apply: 1 s, x1.6, +-20 %
  jitter, 120 s cap. The step is taken on every open and reset only when a message arrives; an open counts as
  connected only once the reply headers come. `grpc-status` 7/16 or HTTP 401/403 stop the stream until a new JWT (16 and
  401 also ask the sign-in for one). A send that can't get flow-control credit within 10 s closes the call (A4-L4).
- **Framing (A4-M1/M2).** The stream opens when there is a frame to send; its first frame is one `fullUpdate` with
  everyone subscribed. The subscription starts over on every `Minecraft.setWorld` (`hooks/f.cU`, so dimension changes
  and proxy server switches too); the caches still clear only when the world goes away. Badlion's own log shows the same
  two `{"fullUpdate":true,"players":[]}` frames at a singleplayer join.
- **Identity (A4-M3/M4).** The stream is closed when the account changes or the identity goes. `Account` drops queued
  calls whose account is no longer the signed-in one and sends the others with the current JWT. A refresh that gives up
  signs out (`Account.signOut`: no more calls, the lists stay so your cosmetics keep rendering).
- Robustness: a malformed message is skipped (A4-L3); a CAPE -1 for your own UUID is ignored and a lookup refresh keeps
  the old result until the reply (A4-L1/L2).

### JWT lifetime (A4-L6)

The Badlion JWT carries no `exp`/`iat` (claims: `uuid`, `ticket`, `username`, `usingLunarClient`; checked live with the
probe's `jwtShape`, which prints claim names only). Lunar's launcher doesn't cache such a token ("no expiry claim",
lunar-main.js:72438-72444) and fetches one per game launch, so the mod signs in once per account per session and signs
in again only after a call is rejected as unauthenticated, at most every 10 minutes. (Before, the unreadable expiry
made it re-run the Lunar + Mojang + owlmessenger chain every 10 minutes.)

### The AES key (A4-M5)

`net/BadlionApi.KEY` is the native module's protocol key: every Badlion client ships it, and the server expects every
request sealed with it. It is in the source and the jar, which means anyone with the jar has it; it is not a user
secret (no account or token), and it is never logged. If Badlion rotates it the sealed calls stop working until the
constant is updated. Reports elsewhere print only its length; this file names the constant so a reader knows it is
there.

### Menus (`ui/`)

- **Input goes to what was drawn.** While drawing, a screen records its clickable boxes and scroll containers, each
  cut to the clip in force; presses and the wheel go to the topmost one under the mouse (`Gui3Screen.click`/
  `scrollArea`). This replaced the hand-copied press layouts that drifted from the drawing (A4-M5/M6/M8, L4).
- `Gui3Screen`: the open animation is `yx_1`'s centre clip with Menu Animations / Menu Animation Speed; `IJ` tooltips
  (`Tooltip`: after 5 ticks, above the element, clamped, fading in); ESC and the exit buttons close the menu and any
  popup with `close(true)` and return to the screen it came from; the int wheel delta and `displayHeight - Mouse.getY()`.
- `Scroll` is `gl_1` with the theme's margins (8 right, 6 top, 6 bottom; the Emotes list's measured 8/8/8), a track
  drag that centres the thumb on the cursor, and Page Up/Down; scroll containers keep the bar's 17 px out of their
  content.
- Settings popups (`Popup`, `CosmeticPopups`): `BK.D` for every type: Cloak Settings (`ka_2`, with Saturation and Show
  Particles; it edits the cape live like `adj_0`), Bandana/Location Settings (`kb_2`, Cancel/Save), Shield/Bow Settings
  (`jZ`, Arm/Back, shield Height), Companion Settings (`kh_2`), Saturation Settings (`ki_2`), Arm Band Settings (`jY`)
  and the boots' reset button (`BT`). Each sends exactly what Badlion's sends on close, including Companion Settings'
  update on every close (seen in Badlion's own request log).
- `ColorPicker` is `AY`/`AZ` for chroma-capable cards (square, hue and alpha sliders, presets and recent colours,
  Effect, Hex, RGBA, Speed); closing sends `aCY.P` as `AY` does. Speed is local, as `aCO`'s is: it sets the animation
  speed of your own item's chroma/rainbow/breathing colour for the session (`ModColor.ownSpeed`), and isn't sent.
- `Toasts` are `gp_0` notifications (Bottom Right, rounded, outlined), shown over the game and over menus; the
  failed-equip warning and the OneConfig page's "Show Example Notification" use them.
- `StorePromo`: `menuservice.MenuService/FetchMenuOptions` once at startup (an empty request, no account data), the
  first main panel's image downloaded when the Featured tab opens and freed when the menu closes.
- `Fonts` rasterizes per code point with `MT`'s fallback fonts and reads `§` codes; `Widgets.Search` edits like `EC`.
- Layout rules found by measuring Badlion (kept where the code didn't explain them, each commented): the header tabs
  wrap onto two lines when the centre half is too narrow; the promo button keeps its last positive height (`kg_0.bo`)
  and pushes What's Hot out of a short window; the store category tabs start at the left edge when they overflow and a
  tab that doesn't fit isn't drawn; the Your Cosmetics category list's scroll extent is 9 px longer than its tabs.

### Keybinds

Emotes Wheel (B), Emotes Menu (H) and Emote 1-6 (1-6, play the wheel's slot while it's open) are OneConfig binds; the
menus show the bound keys. OneConfig's key codes aren't LWJGL's, so the harness's synthetic key events can't reach them;
the parity probe's `key` posts the bound key to OneConfig's `KeybindManager` instead, the path a real key press takes.

### Coexisting with the Lunar mod (A4-L8)

Both mods cancel `PlayerRenderer.render` at HEAD while their own emote plays (same priority, so load order decides).
While you play a Badlion emote your Lunar cosmetics aren't drawn, and the other way round. Real Badlion has no Lunar
cosmetics, so this isn't a Badlion difference; README mentions it.

### Still not ported (reasons)

- Companion Settings' Mini Me skin field and its Reload Skin Automatically toggle (a Mojang profile lookup of another
  player's skin) and the per-pet emote keybinds; Glint / Glint Color in Cloak Settings (shown only with the
  `premiumplus` permission, which the sign-in doesn't read).
- The Menu Font setting; the session-skin preview and panorama when no world is loaded; Badlion's HiDPI mouse scaling.
- The landing-tab flag `cosmetics_landing_page_store` comes from Badlion's streams service, which the mod doesn't open
  (no presence features): the menu always opens on the Store, as for flagged accounts (see Menus).

## Stage 4b: FreeType text, one connection, the CDN, other OSes, versions, MD5 cape particles

### Text exactly like Badlion (`ui/FreeType`, `ui/Fonts`, `tools/native/blft.c`, `tools/build-freetype.sh`)

- Badlion's text renderer (`KN`, faces `MP`/`MN`, font lists `MT`, loader `KQ`) calls FreeType through freetype-jni.
  Its `libfreetype-jni.dylib` links FreeType **2.13.2** statically with default settings (TrueType interpreter v40, the
  Adobe CFF engine, no stem darkening; read through its exported `FT_Library_Version`/`FT_Property_Get`).
- The mod builds the same FreeType from the release tarball (pinned SHA-256) with its default module set and default
  `ftoption.h`, plus a flat C shim (`blft.c`) so no FreeType struct layout reaches Java (LP64 and Win64 differ), and
  calls it through FFM. Bundled for macOS arm64/x86_64 (minimum macOS 11), Linux x86_64 (glibc 2.17) and Windows
  x86_64; Linux and Windows are cross-built with `zig cc`. FreeType's licence (FTL) is in `META-INF/licenses`.
- What `Fonts` ports, with the lines: pixel size = the float size **truncated** (`FT_Set_Pixel_Sizes(face, 0, size)`
  through a JNI that converts with `fcvtzu`); load flags `FT_LOAD_RENDER | MT.renderLoadOptions` = 4 (default hinting,
  8-bit AA); glyph quad at `(round(x) + bitmap_left, round(baseline) - bitmap_top)`; pen += `(int) (advance.x / 64)`;
  widths sum `(int) (w + advance)`; no kerning. `MN` keeps its faces **reversed**, so ascent/descent come from the
  list's *last* file (Kurinto Sans for Roboto and Open Sans; at 18 px Kurinto gives ascent 18.00/descent -6.75 where
  Roboto's own `hhea` gives 16.70/-4.39: the 1-3 px vertical offsets of stage 4a), while a glyph comes from the first
  file that has it.
- Checked against Badlion's own library: every code point 32-0x24F of the 22 menu font files at 6-48 px renders
  bit-identically (312,223 glyphs: bitmaps, bearings, advances); `FontTest` keeps three of those numbers. Live on the
  Air, the menu text regions align pixel for pixel with Badlion's (`shots/stage4b/pairs/INDEX.md`).
- On a platform without the bundled library, AWT rasterizes with the same layout rules (close, not identical).

### One connection (`net/H2Channel`)

- One HTTP/2 connection to launchermessenger carries the Track stream and every unary call (HasCosmeticBulk, the
  sealed cosmetics calls, store, menu), as Badlion's native channel does. Same keepalive as stage 4a (PING after 25 s
  without traffic, also with no call open; closed when the ACK takes over 10 s), plus gRPC's default 30 min client idle
  timeout. GOAWAY stops new calls on that connection and ends only the calls above its last stream id (A5-L2). A call
  after a drop connects again; the Track reopen keeps its gRPC backoff, now reset when the server accepts the call
  (A5-M1). TLS checks the server's hostname and sends SNI (A5-H1; `TlsTest`).

### Badlion's CDN (`asset/CdnAssets`, `asset/AssetIndex`)

- Observed in Badlion's launcher log with a chunk moved aside: the index `common-assets-v2/<build>-assets.json` and the
  chunks `common-assets-v2/assets/chunks/<chunkHash>-<n>.zip` (the zip is byte-identical to `objects/data<n>.jar`),
  tried on `client-jars-cdn77.badlion.net` first, then `client-jars.badlion.net`.
- A chunk is downloaded when a file in it is first read, checked against `chunkHash` (SHA-1) and kept in
  `config/blcosmetics/assets/chunks`. Cosmetic files are spread over all ten chunks, so the chunks fetched are the
  ones actually read. A new build re-fetches changed chunks on use and deletes stale files (whole downloads; the
  launcher's binary patches aren't used).
- Render-thread readers (`UiTextures`, `Fonts`, the particle sheet, emote textures, the spray sound's pack, and since
  stage 10 cosmetic textures) ask `AssetSource.ready` first and try again on a later frame instead of caching a miss;
  the worker-thread loaders wait for the chunk. Since stage 9 `ready` means checked or downloaded (see "Stage 9");
  stage 10's retries and download deadline are in "Stage 10".
- The build: since stage 11 the mod asks Badlion's version service as the launcher does (see "Stage 11"). Before, it
  took the newest of the launcher logs' build, a cached index and the baked one.

### Versions

- The mod sends two version strings: the Lunar launcher User-Agent of the sign-in hops (newest of the baked value, the
  installed Lunar Client and Lunar's release feed, as before; now an authenticator HTTP 403 re-checks the feed and
  retries once with a newer version) and the gRPC user-agent `grpc-c++/1.72.2 grpc-c/47.0.0`, baked from Badlion's
  native module. The gRPC agent appears in no request a vendor makes in the clear (TLS inside the native module), and
  no server check on it was observed. Since stage 11 the version-service request carries Badlion's launcher version
  (`launcherVersion`, newest of the baked `4.5.13` and Badlion's update feed).

### MD5 cape particles (`render/Md5Cosmetics`, `render/particle/Emitters.md5Cape`)

- `aFl` ported: after the cape draws (aDI.java:110-112), two tries per frame-of-tick at `spawnRate`, on the 12-unit
  segment through joint 9 of the cape's current animation pose, through aDI's transform (5 forward, no sizing data).
  Side by side with Badlion's 3.0 Alpha: same particles, place and spread (`shots/stage4b/pairs/md5-cape-*`).
- Emote particles and extra draws (`progressAnimation`, 37 classes) stay unported (audit 5 #21, stage 5).


## Stage 5: a differential harness against Badlion, and what it changed

### badlionDiff (`src/badlionDiff`, `./gradlew badlionDiff`, `tools/badlion-decode.py`)

Badlion's own cosmetic code runs next to the mod's in one JVM. Both get the same inputs (the same wearer pose, data,
clock and random numbers) and draw into one recording fake of LWJGL 2's GL; the recorded triangles are compared: eye-space
positions, texture coordinates, normals where fixed-function lighting is on, colours, the lightmap coordinate and the GL
state of each draw (caps, blend, alpha and depth functions, bound texture by name). It is modelled on the Lunar mod's
lunarDiff.

- **Badlion's classes** come from the installed client at test time: `tools/badlion-decode.py` decrypts `BLClient.dat`
  with keys it derives from Badlion's native library (never printed or written) into `build/badlionDiff/`. Nothing of
  Badlion's is committed. Without a Badlion install the task prints a note and succeeds.
- **Loading.** A child class loader holds the decoded client, Badlion's 1.8.9 jar, its libraries (from `BLClient.json`)
  and asset jars, and none of the mod's classes; it shares only the fake GL and the harness hooks. Objects whose
  constructors reach the live client are allocated with `Unsafe`; `Env` sets the fields Badlion's `Wrapper` constructor
  sets and answers the few Minecraft calls the draw code makes through proxies. ASM rewrites send Badlion's clocks to one
  scripted clock, its randomness to a seeded stream (each side reads its own copy where both draw particles), texture
  registration to named frames, and switch the replay module and GPU shaders off (both clients take the GL 2.1 paths
  Badlion takes on a Mac).
- **The mod** runs from its own classes with a Java agent that applies its accessor/invoker mixins and the
  GlStateManager mirror, on Feather's GlStateManager.
- **Comparisons** (`BadlionDiff.COMPARISONS`): MD5 models and animation; emotes (BOBJ meshes, actions, bone matrices,
  clock, props); texture animation frames; cosmetic draws (every catalog cosmetic through both dispatchers, standing,
  walking, sneaking, armoured, slim, cape styles, shield/bow places, colours, setting toggles, mid-emote); cape physics
  over 240 frames of scripted motion; the cosmetics menu's cards (every cosmetic through `bx`/`aFx` with its preview
  particles, ticked for 30 frames); the first-person arm band. `./gradlew badlionDiff -PbadlionDiff.args="only=menu
  asset=CAPE#313#"` narrows a run, `-PbadlionDiff.dump=true` prints the draws of a difference. The report goes to
  `build/badlionDiff/report.md`; any difference fails the task, except the features listed in `Report.KNOWN_GAPS`
  (stage 6: the animated back bows), which count as coverage. A new comparison implements `BadlionDiff.Comparison` and
  gets both sides booted from `DiffRender.ready(env)`.
- **In game.** The parity probe adds `npc TYPE:id,... distance yaw` (a remote player whose cosmetics arrive through the
  lookup cache as a HasCosmeticBulk reply would) and `npcEmote id` (a Track EMOTE message through the tracker's own
  handling), for the receive path offline.

### What it changed

- Emote bone matrices round as JOML 1.9.25 does (`emote/Mat4`). Colours hold state as Badlion's `aCO` (`ModColor`,
  `ColorClock`), chroma sweeps in Badlion's camera matrices on the client-tick clock; default colours truncate
  (`W.E`).
- Sub-models with their own texture draw only when Badlion's key check passes (hats 159, 186). The belt hangs from the
  emote body bone. The dynamic cape keeps waving while paused.
- Menu previews: cards tick and keep their own particles; bandana cards draw the head (the default skin without a
  player); icon cards blend and tint as `bx` does; the preview wearer's head and legs turn with the body only (the
  current `aDa`), cape particles sit 0.1 lower in previews, the dynamic cape's lightmap is (240, 240) there; the helmet
  check looks the shown player up in the world. Particles: Badlion's atlas packer, water particles' random order, MD5
  hats spawn head particles; hat/boots/wing/shield spawners stop mid-emote and cape spawners hang from `low_body`.
  OBJ wings flap with Badlion's `XH` sine table (double, 65536 entries), not vanilla's.
- Your arm band draws in first person (`adz` from `bln.renderRightArm/LeftArm`).
- Menu textures are mipmapped as Badlion's registry sets up its menu textures (`LINEAR_MIPMAP_LINEAR`, six levels,
  clamped); the chain is built in Java, because GL-generated chains came out incomplete under OneClient's LWJGL 2 layer.
  Menus: companion value labels at 22 px, store tabs that don't fit wrap to a next column, the picker and exit buttons
  scale with UI Scale, icon cards keep nearest filtering.

### Deliberate differences

- `fire_shield`'s frame: Badlion's `(int) (ms / 166) % 7` (`aFH.java:113-117`) overflowed to negative indices and
  throws on six of seven frames, which drops the rest of that player's layers for the frame. Not copied: the mod clamps
  to frame 0 (`ObjModel`).
- The vanilla cape's sneak offset (above, Rendering) and the landing tab (Menus).
- The particle atlas doesn't grow past 2048 (Badlion's would; never reached).

## Stage 6: the remaining visible features

This section supersedes earlier "not ported" notes for: animated back bows and item cosmetics (2b), Mini Me and pet
name tags (stage 2), MD5 cape glint and glint colours (2b), emote progress particles and held-item overrides (3, 4b),
projectile particles (2b), HD Skins / GUI Item Cosmetics / Item Cosmetics First-Person Scale rows (3), the
session-skin preview (4a).

### Item cosmetics (`render/ItemCosmetics`, `mixin/ItemRendererMixin`, `mixin/LightmapMixin`)

- `aer_0` with its renderers: one renderer per sword/bow cosmetic built with the catalog (`aEA` per material texture,
  `aex` animated, `aey` beam, `aeu`/`aev` bow with string and arrow at the pull stage, `aet` animated bow). Badlion's
  `RenderItem.renderItem` asks `aer_0.as` first; the transform comes from `renderItemModelForEntity` (third/first person,
  the holder's UUID) and `renderItemModelIntoGUI` (GUI). The mod hooks the same three places. 1.8 branches: scale 0.4
  for `NONE`, 0.25 otherwise, the first-person scale setting, the glint (`aer_0.c` on the model, `aw` on the icon) for
  enchanted stacks with Badlion's Enchant Glint colour (on by default, -8372020).
- Textures as Badlion registers them: linear per the cosmetic's `filtering`, mipmapped; inventory icons linear.
- Back bows (`aep_0`) now draw through the same renderers, so animated back bows count frames from the renderer's
  clock (built at catalog load, restarted whenever that bow draws as an item), as `aes_0.ckr`.
- Menu cards and previews draw swords and bows as items (`afx_0.java:272-331`: in the right hand in SKIN previews,
  on their own in cards).
- The beam pass (`aey_0`) draws its `glow` texture at full light in the beam colour; the glow framebuffer around it
  ("Cosmetic Effects", `render/BeamGlow` = `lk_0`/`pz_0`/`PB`) is on by default since stage 7 (below).

### Projectile trails (`mixin/ProjectileTrailMixin`, `mixin/FishingTrailMixin`, `render/particle`)

`hooks/l` from `RenderArrow`/`RenderFish`: an arrow or fishing hook a player shot spawns that player's projectile
cosmetic's particles (`afr_0`, suppliers `aFg`/`aEM`/`aEN`) at its eye position each frame; projectile cards spawn
them in the preview.

### Emote extras (`emote/EmoteEffects`, `EmoteContext`, `EmoteParticles`, `Vec4`)

Badlion's 37 `Emote` subclasses, picked by `classImpl`, one shared instance per emotes.json entry (as Badlion's).
`EmoteContext` is `eh_1`/`r_0`: bone positions (`o_0.a(pr, eb, ...)`, JOML-exact through `Mat4.transform`), vanilla
particles through `bec.getParticle`'s table, Badlion's own end-rod/popcorn/salt particles, item and block crack
particles, the held-item override (`cE`/`cF`/`cG`, drawn by `heldItems`), prop textures, block draws, snowballs
(client-only, next tick), fireworks and the capture pig (client-only, no AI). Progress runs every frame the emote
draws, not paused, inside the emote's root transform.

### Mini Me, name tags (`render/MiniMeRenderer`, `PetNameTag`, `NameTagBorder`, `NameTagMessage`, `HdSkins`)

- Mini Me (`aDC`): companion placement, the wearer's walk and arm swing (`afx_0.a`'s pose with Badlion's `XH` table),
  the wearer's skin or the picked one (`petSkin`, fetched from textures.minecraft.net by its hash, as `ado_0.blw`).
- Companion and Mini Me names (`hooks/m.a` with Name Tags at Badlion's defaults), name tag borders (`LH`/`aCM`) on the
  player's name tag, the message line and pet tags, and name tag messages (`aEJ`).
- HD skins (`aak_0`): the `skinUrl` downloaded once per id, converted as a 1.8 skin, used as the player's skin; three
  minutes' expiry.
- Glint: the MD5 cape's glint (`aht_0.java:304-307`); glint colours move per tick only on chroma capes whose data has a
  colour (`load/a.java:52` → `aCV.awr`). The viewer's `premiumplus` permission still comes only from
  `-Dblcosmetics.viewerPremiumPlus`: Badlion reads it through native `getWebPermissions` (`bF.java:50-75`).

### Menus

Previews without a world show your own skin and model (vanilla's `SkinManager` for the session profile) or your HD
skin (`BW.java:52`, `afx_0.java:187-191`).

### badlionDiff additions

Item cosmetics, emote effects, name tag borders and HD skin comparisons; Mini Me in cosmetic draws and cards; item,
projectile and Mini Me cards; premium+ cape glint scenarios. `Report.KNOWN_GAPS` is empty. The harness agent now also
sends the mod's `java.util.Random` calls to the shared stream, as `Redirect` does Badlion's. `only=` takes `_` for a
space (`only=emote_effects`).

### Not ported (stage 6)

Sprays (placement, wheel, menu, keybinds, sound, network), the particle glow pass (`NI`), the Mini Me skin field and
Reload Skin Automatically, pet emotes and their keybinds, the Emotes menu's first-open tutorial (`ze_1`), the Menu Font
setting, MD5 wings' and companions' particles (`aFt` from `aDR`, `aFq`): see the stage 6 report for each.

## Stage 7: sprays, the remaining features, audit 6

This section supersedes the stage 6 "not ported" list.

### Sprays (`spray/`, `ui/MenuKind`, `mixin/SprayInputMixin`, `mixin/SoundMixin`)

- `Sprays` is `aFM`: one `aFK` per catalog SPRAY (1.5 x 1.5 blocks, ids in ascending order as Badlion's
  `HashMap<Integer, aFK>` iterates them), the picked spray, and placed sprays by spray id (a newer one replaces an
  older one of the same id), each 200 ticks, aged on the client tick while not paused. Spray 40 is everyone's
  (`aFM.X`).
- `SprayRenderer` is `aFI` + `ar_2` + `aFN`: the square on the face, one quad per solid full block it covers
  (`BlockPos.iterateRegion` order), each quad's UVs the part of the image over that block, 0.001 off the face. Badlion
  passes a per-spray index for a growing offset, but `aFN`'s constructor reads it before setting it, so it is always 0.
- Flow as `ym_0`/`ave`: the picked spray's ghost (alpha 0.25) at the crosshair on the WORLD_RENDER event; the attack
  key's press places it instead of attacking (`doAttack`, only with attack on the left button: stage 8), ESC drops it
  instead of pausing (the world key loop's pause call only: stage 8), the held attack waits 500 ms after either; a
  world change or your own player joining a world drops the pick. Placing plays `badlion.spray` (registered after every
  sound reload, the ogg served from Badlion's assets by the mod's own built-in resource pack: stage 8) and sends
  `playCosmetic` SPRAY with the `aFL` JSON; Track SPRAY messages place other players' sprays (`aBF.java:74-86`).
- The Spray menu and wheel are `kj_2`/`kr_2` with `aNI.SPRAY` (`kx_2`/`ky_2`): `MenuKind` holds what the two screens
  switch on (slot store `di_1`/`ed_2`, names, icons, which ids are listed, what a slot does, binds). The spray tiles have
  no repeat or lock icons and the menu no Settings button. Slots (`SpraySlots` = `ed_2`) are imported once from
  Badlion's profile. Binds: Sprays Wheel Y, Sprays Menu U, Spray 1-6; per-spray binds came in stage 8.
- badlionDiff: Sprays (every catalog spray, six faces, hit points, three block layouts, ghost and placed, camera offsets;
  Badlion's `aFI` subclassed in its own loader with the scripted blocks).

### Beam glow on

`lk_0` clears with a raw `glClearColor(0, 0, 0, 0)` that leaves GlStateManager's clear-colour cache holding the fog
colour. Badlion's HUD cache framebuffer (`mt_0.bind`) sets the clear colour through the cache every frame, which puts it
back in step; OneClient has no such call, so the next frame's fog `clearColor` matched the stale cache, was skipped, and
the world cleared to black where the sky leaves a gap at the horizon. `BeamGlow` clears through the cache (the same
GL state) and is on by default; `-Dblcosmetics.beamGlow=false` turns it off.

### Companions

- The MD5 pet driver's particles (`aFq` after `aDP` draws): dragon fire (`NP`, pet 19) between 5.7 and 6.7 s into the
  animation, three nudged to the mouth by joint 0; the warden's sonic boom (`Ow` on `NK`, pet 70) between 6.3 and 6.4
  s, eight in a line; other suppliers one per frame-of-tick. The MD5 wings driver `aDR` has no spawner, so MD5 wings
  have no particles in Badlion either; OBJ and dragon wings spawn theirs (`aFt`, ported in stage 2b).
- Companion emotes (`du_1`, `aDP.java:66-68,184-202`): pet 95's three emotes have unbound OneConfig binds (Badlion
  registers one per catalog pet emote; the catalog has only these). A press sets your player's `petEmote` (`ada.btH`);
  the pet driver plays its `<modelName>.md5anim` (one spec kept per emote: a new spec would restart the animation),
  holds still for the frame the emote changes, and clears it when the animation wraps.
- Mini Me Companion Skin and Reload Skin Automatically (`kh_2` rows 3-4): a name is looked up on Mojang's public
  endpoints as `aap_0.ls`/`lr` do (`account/PetSkins`) and written and sent at once; the reload button looks the
  current skin up again; with the toggle on, the Mini Me's skin is looked up again at load (`aCY.brX`, local only).

### Menus

- The Emotes menu's first-open tutorial (`ui/InfoPopup` = `ze_1` as `ym_1` runs it): the card beside Settings with
  its arrow, the 50 % backdrop with holes for the card and the button, Done saving the progress
  (`viewedInfoPopups`, read once from Badlion's settings).
- Menu Font (`df_1.defaultFont`): `Fonts.Face.MENU` is the face of text with no font of its own, Roboto Regular,
  Open Sans SemiBold or Open Sans Regular; the cosmetics menu's category tabs and card titles keep Roboto as their
  styles name it.

### Audit 6 fixes

- Account: a refused Track stream no longer signs in again (Badlion never does in game); an account call refused as
  unauthenticated (16/401) asks for one new JWT per account; 7/403 don't. A 10 s TLS handshake timeout. An account
  switch clears the identity, ends Track and closes the shared connection on the next tick. Lookups and the menu fetch
  wait for the first sign-in (since stage 8: for a successful one). HD skins: https only, timeouts, retried after 3 minutes; also in the tab list
  (`bdc.g`). The decoded-frame cache keys on the asset bundle's id.
- Name tag messages follow `aCY.t` (not in F1; vanilla's `canRenderName`); companion and Mini Me names hide in F1.
- One cosmetic texture upload per frame, four while a Badlion menu is open (`j_0.bAb`).
- A mod that skips the cape layer's call (Argentum Extras' "capes" off) no longer hides every cosmetic: the
  non-cape ones draw after the layers (`CapeLayerFallbackMixin`).
- Next to the Lunar mod: where it draws a cape or its name tag logo for a player, the Badlion cape or icon is left out
  (`LunarInterop`, by reflection; refined in stage 8; since stage 10 both name tag logos show).
- A looked-up player's cosmetics are grouped by type in `aNI` order (`adp_0`'s `EnumMap`), which sets the draw order;
  beam items draw last (`aCY.aK`). Both found by badlionDiff's new comparisons.

### badlionDiff additions

- Integration: both sides from the cape layer's entry (`ap_2.renderCosmetic` / `BadlionCosmetics.renderCosmetics`)
  with player entities in motion (a Java test double; an ASM subclass of Badlion's `bet` with a real DataWatcher and
  its own `aov_0` bridge), partial ticks 0.13-0.92, burning/armoured/sneaking/invisible players, the world particles
  each side spawns (positions, size, colour, light), pets 19/70/95 and particle wings.
- Loadouts: whole loadouts twice in a row from one start state, and the GL state left behind (except face culling,
  which the mod turns off after a player's cosmetics: stage 2 L1).
- Texture-matrix UVs, projections, lines/points/quad strips compared; the effect programs of cape 891, shield 250 and
  bandana 345 build in the fake GL (GLSL 1.20, as a Mac's GL 2.1 context) and are compared by GLSL text and uniforms;
  entries that never draw are reported by reason.

### Not ported or deliberate (stage 7)

- Premium+ permission: Badlion reads it with `getWebPermissions`, which is `auth.Auth/GetEncryptedPermissions` in its
  native module. `launchermessenger` answers that method 502 "unavailable" for every request the Java side can build
  (the cosmetics calls' sealed `{uuid, jwt}`, `{jwt}`, the raw JWT, an empty body, `VerifyEncryptedJWT`'s reply), and
  `VerifyEncryptedJWT` replies in a block the shared request key doesn't decrypt; the JWT's claims carry no
  permissions. So the glint rows stay behind `-Dblcosmetics.viewerPremiumPlus` (off: a viewer without premium+).
- The particle glow pass (`NI`): unreachable in 1.8.9. `NI.isSupported()` needs `aFj.QS()` (its glow list non-empty),
  which only takes particles that are `NN` with `hasGlow`; `NN` always passes `false`, and the cloak particles that
  carry `hasGlow` (`NL`) aren't `NN`. Its framebuffer's composite is never called either.
- Per-spray and per-emote "Auto Keybind" binds read NONE (as since stage 4a; ported in stage 8).

## Stage 8: audit 7, the coexistence rule, the spray sound, live checks

### Your own list, grouped by type (audit 7 M1)

Badlion draws your own cosmetics from `aCY.bse()` = `response.a.bwQ().buF()`, an `adp_0` over the active items: an
`EnumMap<aNI, ...>`, so the list comes out by type in `aNI` order, reply order within a type (response/a.java:33-60,
adp_0.java:22-29), the same as a looked-up player's. `Equipped.byType` now builds both (the account's list in
`Account.refreshEquipped`, the lookup cache, and the test-only preview list, which stands in for the own list). Draw
order, "first cape wins" and the Tab icon follow it.

### Sign-in gate (audit 7 M5, audit 6 A-L3)

The other-player lookups and the menu-panel fetch wait for a successful sign-in, however long that takes; a failed or
given-up sign-in keeps them held until a retry or the next account succeeds. Real Badlion is always signed in before
it calls anything. With sign-in turned off (`-Dblcosmetics.signIn=false`) they run signed out: a deliberate difference.

### Spray input (audit 7 L1, L2)

- Badlion sees ESC as a spray drop only in the world's own key loop (`avb.a` from `ave.java:1777`, which runs with no
  screen or an `allowUserInput` one, `ave.java:1711`), and then skips that loop's pause. A screen's ESC (chat,
  inventory) goes to the screen: it closes and the pick stays. The mod wraps the key loop's `pauseGame` call
  (MixinExtras `@WrapWithCondition`), so the lost-focus pause (from `GameRenderer`) can't be mistaken for an ESC.
  Checked live: chat + ESC keeps the pick, ESC with no screen drops it.
- A click places only when attack is on the left mouse button (Badlion's `es_1` carries `attackKey + 100` and the spray
  takes key 0, `ave.java:1460`, `ym_0.java:833`). Badlion's click limiter before it (`ae_0.hz`) is off on macOS and
  Linux and unset without a server.

### Per-spray and per-emote binds (`ui/ItemBinds`, `mixin/ItemBindKeyMixin`, `mixin/ItemBindScreenMixin`)

- `ed_2.sprayKeybindConfigs` / `di_1.emoteKeybindConfigs`: one bind per item id, unbound by default, kept in
  `sprays.json` / `emotes.json` in Badlion's JSON shape (`keyCode` as `KEY_<name>` or `KEY_MOUSE_*`, CTRL/ALT/SHIFT
  flags), so Badlion's are imported with the slots on first run. A press uses the item only while it is in a slot (`eg`
  / `dL` loop over the runtime slots): a spray is picked, an emote plays.
- Badlion hands every key and mouse event to its keybind manager in `KeyBinding.setKeyBindState` (`avb.a`, mouse as
  `button - 100`, no key repeats) and, with a screen open, in `GuiScreen.handleInput` before the screen (except the
  book and sign editors; a used key doesn't reach the screen, axu.java:474-483). The two mixins do the same. Codes are
  LWJGL 2's (Badlion's own), not OneConfig's: OneConfig's key codes are HID usages, and these binds never pass through
  it. They are hidden from Controls in Badlion (`gn_2(..., false)`), so they aren't mirrored there.
- The menus' Auto Keybind field is `fe_0`: a click on its box listens ("____" blinking); the next key binds it, a
  CTRL/ALT/SHIFT first adds that modifier (a second, different modifier or a modifier + F-key cancels), ESC clears it,
  a mouse button binds `-100 + button`, releasing a key while listening saves. Badlion explains the two refusals in a
  popup; the mod just cancels. The field edits `S(slot % 6)`'s item, so on pages 2 and 3 it edits page 1's item, as in
  Badlion. While it listens neither these binds nor OneConfig's fire.
- `fe_0` centres its text by its width in Open Sans Bold but draws it in the style's font (fe_0.java:181-217), which is
  why "NONE" sits left of centre in Badlion; the key boxes (menu fields and the wheel's) do the same now, and the
  menu's key box has the keybind style's outline.

### Next to the Lunar mod: one cape, refined

The Badlion cape gives way where the Lunar mod's draw rules show its cloak, not merely where it has one. The Lunar
mod's `Hooks.customCape` is true whenever a Lunar cloak texture has loaded, but its cape layer still draws nothing for
an invisible or emoting player, a player without a Tab entry, or when its Cosmetics Visibility (Mine) or cloak switch
hides it (`DrawRules.cloakDraws`, lunarviewer/DrawRules.java:98-102, 151-155). Giving way on `customCape` alone left
such a player with no cape at all (found live: an offline npc without a Tab entry). `LunarInterop` asks
`DrawRules.cloakDraws` reflectively (package-private in the Lunar mod, which this project doesn't change) and falls
back to `customCape` if that shape is missing. (Stage 9: with the cloak's own settings, as Lunar's `CapeLayer` does.) The name
tag logo rule (`Hooks.nameTag`) already only answers when Lunar draws its logo. Live (OneClient on a test machine with the
installed Lunar mod): your own player with both shows the Lunar cape and Badlion's other cosmetics; a player Lunar
won't draw a cape for shows Badlion's; one logo per name tag (Lunar's; both since stage 10); both menus open; B opens
Badlion's wheel.

### Spray sound

OneClient's SoundFix loads every sound through the resource manager, which OSL replaces (`ResourceManagerAdapter`),
so the old `SoundEngine.getSoundUrl` hook never ran there and the ogg failed to load. A one-file built-in pack
(`SpraySound.Pack`, added to Minecraft's required packs before every resource reload, read lazily from Badlion's
assets) serves `blcosmetics:sounds/spray.ogg` to any loader; the hook is gone.

### Wheel logo

`fl_0("abstract-cosmetic-wheel")` (175 x 50): gui3 takes the icon's 20 % after its own 8 px margin (the rule the logo
container's height already follows), the image keeps the texture's aspect (`ae_0` HORIZONTAL: 33.4 x 38.5 from
78 x 90) and is drawn at whole pixels; the text element is as wide as its text, so it starts right after the margin.
Live: icon 33 x 39 (Badlion 32 x 39), text at Badlion's x. The menus' header logo (`center-menu-logo`) already
matched and is unchanged.

### badlionDiff additions

- Integration enters Badlion through its cape layer `bkp.a` (the 9-argument `ap_2.renderCosmetic`, `new aPF(bln.g())`)
  and the mod through `CapeLayerMixin`'s body followed, when it doesn't cancel, by vanilla's own `CapeLayer.render`.
  Three modes: another player (lookup cache), your own player (`ave.h` as an ASM subclass of `bew`, `aCY.bse()` over a
  `response.a` in a non-type reply order / the account's list, `Minecraft.player`), and a vanilla cape (`bet.a()` and
  `k()` answering, a real `apl_0`/`bmj` texture path, so `ap_2`'s fallback and vanilla's cape layer both run when no
  Badlion cape drew; compared without face culling, the stage 2 L1 deviation, and not sneaking, the N13d one).
  Mixins aren't applied in that JVM, so the mixin's body is called in its place.
- Sprays: every placement's `playCosmetic` argument against Badlion's own Gson (`aO.bBD().create()`, `request.e`,
  `aFL`): identical text.
- TAILs 117-119 (`deviltail_v2`): Badlion's loader loads every `subModels` entry as `<name>.md5mesh`, so
  `deviltail_v2_anim.md5anim.md5mesh` is missing, `ahm_0.lK` throws (a null stream into `InputStreamReader`) and the
  cosmetic is never marked loaded (aDM.java:72-92, 127-131): neither side draws it. Confirmed live in Badlion (its log
  shows that exception for TAIL/117). These items aren't in Badlion's store.

### Measured (live, test laptop, 1280 x 720)

40 players 4-11 blocks ahead in F5: 0.52 ms a frame without the mod, 0.53 ms with the mod and no cosmetics on them,
5.1-5.7 ms with mixed heavy loadouts (capes, OBJ and MD5 wings, MD5 pets with particles, auras, boots). Forty of one
item: BOOTS 1 11 ms (its particles), PET 19 3.8 ms, AURA 1 and HAT 288 2.4 ms, the rest 0.75-1.5 ms. Argentum's entity
instancing on: its capture is open for every cape-layer call and never suppresses (A3-M4 not triggered).


## Stage 9: audit 8

### Item binds and text fields (audit 8 M1, L2)

Badlion keeps one flag, "a text field has focus" (`yq_1.UD`, set by `yq_1.bc`): a vanilla `GuiTextField` gaining focus
sets it and losing focus clears it (`avw.b`, avw.java:459-469; chat focuses its field in `awv.b`), its own fields do
the same (`EC`, `fe_0`, `fh_0`, `IL`), and every `displayGuiScreen` clears it first (ave.java:924). While it is set
the keybind manager skips every bind built with `mu()` false (gj_2.java:226), which the per-spray and per-emote binds
are (ed_2.java:221). The mod mirrors it in `ItemBinds.textFocused`: `TextFieldFocusMixin` on
`TextFieldWidget.setFocused` (chat, anvils, any vanilla field), `Widgets.Search` (the menus' search, popup fields and
the colour picker's hex field), and a reset in `Minecraft.openScreen`. OneConfig's own "typing" state
(`TextInputFocus.isTyping`, a focused Compose field) holds them back too. Live (OneClient, a test machine): with the default
emote bound to G, G in the world plays it; in chat, typing "gg" gives "gg" in the field and no emote.

The menus' fields now share one focus, as `EC`s do: any left press takes it away before the click handlers run (EC's
LOSE_FOCUS), so a popup with two fields never has both focused, and a popup or picker closing clears the flag
(`EC.nQ`).

### CDN chunks never block the render thread (audit 8 M2)

`CdnAssets.ready` is true only for a chunk that has been checked (SHA-1 of the file on disk) or downloaded. Chunks on
disk are checked from `open` on a thread of their own, downloads run on another, so a check never waits behind a
download. A failed chunk isn't ready; `prefetch` (and a loader thread's `read`) tries it again after 5 s, doubling up
to 5 min. The render-thread readers keep asking `ready` and trying on a later frame; the spray sound's pack does too
(no sound until its chunk is there) and answers `hasResource` without reading. Tested in `CdnChunksTest`: chunk 1 on
disk becomes ready and reads in under 200 ms while chunk 2's download is held; chunk 2 isn't ready until it lands; a
failed chunk isn't retried early and is retried once due. (What stage 9 left, a loader that read a failing chunk got
an error and cached the miss for the session, including the catalog and the emote registry, is fixed in stage 10.)

### Next to the Lunar mod: the cloak's own settings (audit 8 L1)

`LunarInterop` now makes the Lunar cape layer's whole decision (`CapeLayer.render`, lunarviewer/CapeLayer.java:43-64):
a Lunar cloak texture (`Assets.cape`), the settings of the first visible cloak whose texture has loaded
(`Viewer.visible` → `Equipped.settings`, else `CosmeticSettings.DEFAULT`), then `DrawRules.cloakDraws` with them. A
cloth cloak draws without a Tab entry and not on a spectator, which the default settings got backwards. While Lunar's
Locker runs its pick or highlight pass (`LockerPreview.picking`, only inside the Locker's own preview draws) Lunar
hides every other cape on purpose, so the Badlion cape keeps giving way then. Live: an npc without a Tab entry shows
Badlion's cape next to a static Lunar cloak and only Lunar's cloth cloak next to a cloth one; your own player with a
Lunar cloth cloak shows only Lunar's.

### Smaller fixes (audit 8 L3-L9)

- The runtime spray and emote slots are re-validated (`ed_2`/`di_1.validate`) when the slots load, after every owned
  list install and after an account switch, on the client thread, so per-item binds work from sign-in on and stop for
  items the new account doesn't own (L3).
- `Account.load` doesn't install a list or identity if an account switch happened while it ran (L4).
- A cosmetic that throws mid-draw leaves no program, matrix mode, front culling, depth or blend state behind (L5).
- The beam glow reads the frame's framebuffer before (re)creating its own and binds it back after (L6).
- The colour picker's gradient saves and restores `GL_CURRENT_BIT` around its raw per-vertex colours (L7).
- The slot files are written to a temp file and renamed atomically (`AtomicFiles`, L8).
- The newest Lunar release-feed version seen is kept in `config/blcosmetics/launcher-version.txt` and is a candidate
  on later launches (L9).

### badlionDiff additions

Integration's crowd mode (audit 7 L6): two different players (different loadouts, poses, UUIDs) drawn back to back in
one frame through the world path on both sides, with only `LivingEntityRenderer.render`'s `disableCull` between them,
so what one player's cosmetics leave set is what the next one's start from; the draws, the GL state left after both
and the world particles are compared. A deliberate leak (`depthMask(false)` after a player's cosmetics) shows up there.

## Stage 10: audit 9, Lunar-style icons

### CDN loaders recover from a blip (audit 9 R1, R2)

- **Reads retry.** A loader thread's `CdnAssets.read` of a failing chunk waits out the chunk's retry delay and tries
  again, 3 tries in all (5 s, then 10 s, for a fresh failure). Then it throws `ChunkUnavailableException`. It throws
  at once on the render thread, which never reaches a not-ready read anyway, and when the next retry is more than
  20 s away.
- **No cached misses.** `ChunkUnavailableException` means "not now", not "missing", so loaders don't cache it:
  - the catalog (`BadlionCosmetics.init`) and the emote registry (`Emotes.init`) try again every minute through
    `AssetSource.untilAvailable`, so the mod and emotes come up once the network is back, with no restart;
  - cosmetic textures are queued only once their chunk is ready, and a transient failure frees the slot;
  - an OBJ mesh is loaded again from `ObjModel.ready` once its chunk is ready;
  - MD5 models and animations are dropped from their caches and loaded again on the next request;
  - a transient failure in one of the optional emote `.bobj` files fails the whole registry load (to be retried)
    instead of silently cutting the list short.
- **Download deadline.** A chunk downloads with `HttpClient.sendAsync(..., BodyHandlers.ofFile)`: 60 s for the
  headers, 10 minutes for the whole body. A transfer past its deadline is cancelled and the next host tried. Downloads
  share one thread, so before this a stalled transfer (no reset after a network change) held up every chunk queued
  behind it for the session.
- **Bad bytes.** A chunk whose copy from every host fails its SHA-1 check 3 times is given up for the session, as
  Badlion's launcher stops on a failed asset check. Before, it was fetched again every 5 minutes (about 1 GB an hour).
- Tested in `CdnRecoveryTest`: a stalled download (a local server that sends 8 bytes and stops) is cancelled at its
  1 s deadline and the chunk behind it downloads; a chunk that fails four times fails a loader's read with
  `ChunkUnavailableException` after 3 tries, and a catalog read through `untilAvailable` returns once the fifth
  download works; a chunk with mismatched bytes is downloaded 3 times and never again.

### Smaller fixes (audit 9 R3, I1)

- A cosmetic that throws mid-glint also leaves no texture-matrix push behind: the catch pops the texture stack to its
  base and loads the identity (R3).
- `Emotes.models` and `slots` are volatile, and the emote thread's slot validation runs on the client thread like
  every other, so a validation that read the registry before it was published can't land after the one that read it
  after (I1).

### Lunar-style nametag and Tab icons

See "Nametag and Tab icons" above. The probe's `npcTab true|false` gives the npc a Tab entry for the live check.

## Stage 11: never older than the newest known assets build

Two ways the mod could go stale: it preferred any local Badlion install even when that install's assets were older
than the newest build known, and without Badlion installed it knew no build newer than its baked one (the launcher
logs it read exist only where Badlion runs).

### Where the current build comes from (`net/BadlionVersions`)

- **Not Lunar's launch API.** Lunar's launcher launches Badlion by downloading Badlion's own launcher (its update
  feed `client-updates.badlion.net/moonsworth/<channel>.yml`), forking Badlion's native `launcher.node` and calling its
  `checkForJarUpdates(uuid, "1.8.9", insider, test, 4, optifine)` and `launchClient` (Lunar's main.js: `aLe`, `IIe`,
  `BIe`, `hL`). It never calls `POST /launcher/launch` for a Badlion profile, and `GET /launcher/metadata/versions/badlion`
  lists only the modules ("Badlion", "Badlion + OptiFine"), no build.
- **Badlion's version service.** The native module asks `versionservice.MinecraftPatcherService` on
  `launchermessenger.badlion.net`. Captured from a real launch with gRPC's own `GRPC_TRACE=secure_endpoint` (plaintext
  before TLS) and decoded in memory with tokens redacted:
  - at load, anonymous: `GetMinecraftClientVersions{version: 2, message: seal("{}")}`;
  - per launch, signed in: `CheckForBundleUpdateV4` with the usual sealed JSON `{uuid, jwt, jarHash, blcJarSuperHash,
    blcOptifineJarSuperHash, mcVersion: "1.8.9", buildType: "PRODUCTION4", optifineSuperHash, launcherVersion}`.
  - Requests are sealed with the protocol key (`BadlionApi.KEY`). Replies are base64 AES-256-ECB under a second key,
    the 32 bytes Lunar's launcher uses to encrypt what it hands Badlion's native module (`aL` in Lunar's main.js); stage
    4b had tried only the protocol key, so it took the replies for unreadable.
  - The `CheckForBundleUpdateV4` reply names `assetsJsonDownloadUrls` (`common-assets-v2/<build>-assets.json`, here
    `…-1986`), `assetsJsonHash` (the SHA-1 of the install's `assets.json`) and the client manifest and bundle URLs
    (`versions/v3/v4.4.4-f8775e4-PRODUCTION4/...`).
- **What the service needs** (probed in game with the mod's JWT, `ParityProbe.versions`): a signed-in JWT, and
  `optifineSuperHash` set to the 1.8.9 PRODUCTION4 entry's `optifineLibrarySuperhash` from `GetMinecraftClientVersions`.
  Without either it answers `launcherVersionSupported: false` and no URLs. The other hashes are those of installed
  Badlion jars (Badlion's own "superhash", not a SHA-1 or MD5), so the mod sends them empty, as for missing jars.
- **When.** `BadlionCosmetics.init` starts sign-in first, waits up to 20 s for its first attempt
  (`SignIn.awaitFirstAttempt`), then makes the two calls once (about 2 s), before it picks the source. With sign-in off,
  without a Microsoft account, or when the service fails, nothing is learned and the other candidates decide.
- Blind probing is impossible: the build string holds a commit hash and its id isn't sequential per commit (`…-1985`
  and `…-1987` with the same commit answer 403), and the CDN (S3 behind CloudFront and Cloudflare) refuses listings.

### Which source (`asset/AssetSources`)

- Candidates, newest (trailing id) first: the version service's build, the launcher logs', cached indexes, the baked
  `PRODUCTION3-v4.0.1-7ef3fdc-PRODUCTION3-1986` (`CdnAssets.builds`).
- The install is used when its `assets.json` id is at least the newest candidate's; otherwise the CDN at that build.
  If the CDN can't be reached, an older install is used after all rather than nothing.
- The log says which and why ("Badlion assets: Badlion's CDN (newest known build …, from Badlion's version service;
  install assets 1900)"), and F3 shows it on the mod's first line: "Badlion install (assets 1986, the newest known)",
  "Badlion CDN (assets 1986, newer than the install's 1900; 1/10 chunks cached, 9 read from the install)". The
  catalog, decoder, sign-in, lookup, tracker and texture state moved to a second line, to keep the first one short.
- **Unchanged chunks from the install.** With the CDN chosen over an older install, a chunk whose `chunkHash` is the
  same in both indexes is read from the install's `objects/data<n>.jar` after a SHA-1 check on the check thread; only
  changed chunks are downloaded.

### Retired builds

- 403/404 from every host for an index or chunk is a retired build (`CdnAssets.Retired`; the CDN answers 403 for a
  missing key). At open, the version service is asked once more and its newer build tried next (`CdnAssets.first`).
  For a chunk, `CdnAssets.retire` asks once, loads the newer build's index on a thread of its own, and from then on every
  read, `ready`, `prefetch` and F3 line goes to that successor. Files already loaded stay; a render-thread read never
  waits for this.

### Tests

- `CdnBuildTest`: candidate order (version service, log, cache newer than baked) and install vs CDN (older, equal,
  newer, none).
- `BadlionVersionsTest`: the request's fields and order; the OptiFine superhash from a saved GetMinecraftClientVersions
  reply; a saved CheckForBundleUpdateV4 reply sealed under the reply key decrypts and parses to the build and client
  version; a signed-out reply and off-site URLs name nothing. Fixtures hold no tokens.
- `CdnRetireTest`: an unchanged chunk read from the install's jar (no download), a changed one downloaded, a retired
  chunk read from the newest build (asked and loaded once), a retired index refreshed once at open, and 403/404 from
  every host vs a 500.

## Stage 12: switching accounts in game

OneClient switches accounts in game: Poly+'s `AccountSwitch.apply` replaces `Minecraft`'s session (name, UUID, token)
without a relaunch and gives your player the new account's skin. Badlion has no such switch: picking another account
restarts the client. So on a switch the mod does what that restart would, in `BadlionCosmetics.accountSwitched`
(called on the main thread when the session object changes):

- **The old identity goes first.** `Account.clear()` bumps the account's generation and forgets the owned list,
  queued calls drop, the Track stream and the shared connection close, a picked spray is dropped and your own emote stops
  locally (nothing is sent: the old account's server state is left alone).
- **The new account signs in 3 s later.** `SignIn.wake()` ends the poll's wait, and the sign-in waits 3 s
  (`SWITCH_SETTLE_MS`) before it starts. Poly+'s switcher logs the new account in to Poly+ at once, and the Lunar mod
  signs it in to Lunar, each with a Mojang session join. A join replaces the account's pending `serverId`, so an
  authenticator that checks after another join fails ("websocket closed"). Before the wait, the first attempt after
  nearly every switch failed that way and the account signed in 15 s later, on its retry. (Since stage 13 the other
  vendor mods queue behind a shared lease; the wait stays for Poly+.) The poll state (`SignIn.Poll`) starts over
  on every switch, including A→B→A between two polls (the account's generation changed): `gaveUp` and the attempt
  count were per account, so before this an account that gave up (B with no Badlion account) never tried again, and
  switching back to A left A signed out while SignIn believed it signed in.
- **A sign-in overtaken by a switch is dropped.** The generation is read before `signIn()` and checked after it and in
  `Account.load` (before each call, before the rate-limit retry, and under the lock that installs the list), so a slow
  sign-in or list fetch for the old account can never install its list or identity under the new one
  ("Badlion sign-in for X dropped: the account switched while it ran").
- **Tracking resumes.** The tracker restarts its backoff and queues a full update (as the world load after Badlion's
  restart does), sent on a new stream once the new account is signed in; with no identity nothing is sent. Before
  this, switching back left the stream closed until the world changed.
- **You are still you.** Your player entity keeps the UUID it joined with until you rejoin, while the session has the
  new one. `BadlionCosmetics.isSelf(uuid)` is true for either, so your player shows the session account's cosmetics,
  its Tab and name-tag icon fall back to yours, and it is never looked up as somebody else.
- **Open menus follow.** The cosmetics menu already rebuilds when `Account.version()` changes (A4-L17); an open popup
  or colour picker is now discarded unsent (its edit was for the old account's item). The spray and emote menus rebuild
  their tiles on a version change and revalidate their slots. The menu preview draws the session account's skin
  (re-requested per account) instead of the player's once they differ.

Measured live (stage 12 report): no request under the old identity after a switch; an account without Badlion gets one
attempt (one join) and stops on `NO_ACCOUNT`; switching back signs in on a new connection and resumes Track.

The same join race happens at launch, where the Lunar mod, Poly+ and this mod sign in together. The loser retried
15 s later and succeeded. Stage 13 replaces that with the shared session-join lease and a 3 s retry (below).

### Other mods' layers during a Badlion emote (`emote/EmoteLayers`)

A Badlion emote replaces the whole player draw (`PlayerRendererMixin`), as Badlion's does, so the layers other mods add
to the player renderer disappeared during one: LabyMod's, Dawn's and the Lunar mod's cosmetics (LabyMod compat audit
#4). After the emote draws, `EmoteLayers` runs those layers on the emote's pose. The setup works like this:

- The layers draw inside the emote's body frame: the body bone's transform (rotation and translation, its scale
  dropped) goes on the GL matrix.
- Each body part of the renderer's `PlayerModel` takes the pivot and angles of the bone Badlion's own cosmetics attach
  to (`EmoteController.attach`), relative to that body frame, so the body part itself is at rest. The second skin
  layer's parts follow their base parts.
- Why the body frame: a layer that reads a part's pivot and angles (LabyMod) ends up with the bone's exact transform
  either way. A layer that copies only the angles and keeps its own rest pivots (Dawn's anchor bones,
  `GeoCosmetic.render`: `matchModelPartRot`) would otherwise leave its items where the parts are at rest while the emote
  moves the body. In the body frame those items move with the body, and limb items sit right wherever the emote keeps
  shoulders and hips at vanilla's offsets from the body. Exact for limbs as well needs the layer to read the part's
  pivot too (`ModelPart.x/y/z`, in 1/16 block, minus its rest pivot).
- The layers run in vanilla's model space (`LivingEntityRenderer`'s translate, yaw, flip, 0.9375 and lift), scaled by
  the emote model's size relative to the player's. Each bone's transform relative to that space is then a rotation
  plus a translation, which a `ModelPart` can hold. It is read back from GL (built from the identity, so the camera
  plays no part) and split into `rotZ · rotY · rotX` angles, the order `ModelPart.transform` applies.
- The parts are put back after the layers.

What it skips and how it behaves:

- **Not drawn:** vanilla's layers (armour, held items, cape, stuck arrows, deadmau5 ears) and this mod's. The emote
  draws armour, held items and Badlion's cosmetics itself and skips the rest, as Badlion does, so Badlion's own
  rendering is unchanged and nothing draws twice.
- **Cost:** seven modelview readbacks (the body frame, then the six parts) per emoting player per frame, only when another mod's layer is on the renderer.
- **Name tags and badges:** these draw from the name tag call the emote already makes, so the other mods' name-tag
  hooks run as before.

**Capes in emotes.** One cape per player holds during emotes too:
- Badlion's emote cape gives way to a Lunar cape (`LunarInterop.lunarCape`), whose layer now draws on the emote pose.
- `CapeLayerState.ran` is set as the cape layer's callback sets it outside emotes (true unless Badlion's cosmetics are
  hidden in emotes). Dawn's and LabyMod's cape rules read that flag and give way the same way.

The Lunar cape hangs from model space as vanilla's does, so it doesn't follow the emote's body bones.

### Wheel keys next to the Lunar mod (`WheelKeys`)

Badlion's Emotes Wheel and Sprays Wheel defaults, B and Y, are the Lunar mod's wheel defaults too, so with both mods
one press opened two wheels. With the Lunar mod (`lunarviewer`) loaded, the two default to **G** and **J** instead,
next to H and U (this mod's menus). The keys were checked against every bind in a OneClient instance, and G and J are
bound by none of these:
- vanilla 1.8.9 and the bundled mods' vanilla binds (`options.txt`);
- every OneConfig keybind config (`config/*.json`);
- the Lunar mod (B, Y), the LabyMod mod (X, F, M, V) and the Dawn mod (none);
- this mod (H, U, 1-6).

Rules:
- Only a bind still at the other default moves. A key the user chose stays.
- `config/blcosmetics/lunar-wheel-keys` records that the substitutes are in place. A user who binds B again next to
  the Lunar mod keeps it.
- Once the Lunar mod is gone, binds still on G and J go back to B and Y.
- OneConfig's reset-to-default follows the same defaults.
- The menus' bind labels read the binds, so they show G and J.

Without the Lunar mod, nothing changes. This is a deliberate difference from Badlion.

### F3 lines fit beside the right-hand column (`DebugText`)

The mod's two F3 lines (asset source; network state) are long. At 1280×720 they ran into F3's right-hand column.
`DebugOverlayMixin` now measures that column each frame (`getSystemInfo`, other mods' lines included) and wraps the
lines to the room left of it, breaking after "; ", then ", ", then a space. Continuation lines are indented by two
spaces. That holds at any GUI scale and window size, with a floor of 100 px.

### Request log tags

With `-Dblcosmetics.logRequests=true`, every Badlion request line says which account it is for (`as 1a2b3c4d`, the
first 8 hex digits of the UUID) and which connection carries it (`connection #N to host`, `<method> on connection #N`,
`connection #N closed (account changed)`).

### Tests

- `AccountTest.accountSwitch`: `clear()` bumps generation and version and forgets the list; a load started under an
  older generation fails before sending anything.
- `SignInTest.accountSwitchPolls`: A→B→A between polls signs A in again; B with no Badlion account gives up without
  retries, and gets one new try on the next switch to it; transient failures still stop after three tries.
- `EmoteLayersTest`: angles split from random `rotZ · rotY · rotX` matrices (with scale) rebuild the same rotation;
  a part made relative to the body frame and put back on it is the part again.
- `WheelKeysTest`: B moves to G only on the first start next to the Lunar mod; a chosen key stays; G goes back to B
  once the Lunar mod is gone. Only a single plain key moves, and OneConfig's null key or mouse arrays don't throw
  (the first stage 12 jar crashed at startup on a null mouse array).
- `DebugTextTest`: the F3 wrap keeps every piece within the room, loses no text and breaks after "; " first.

## Stage 13: one session join at a time (`net/SessionJoinLock`)

Mojang keeps one pending `serverId` per account: a second session join replaces the first, and the first vendor's
has-joined check then fails. At launch and on an account switch, the Lunar, Badlion, LabyMod and Dawn mods (and Poly+)
all join within the same second, so one of them lost: for this mod, the authenticator closed with "Invalid session
(HTTP_ERROR_204)" and the sign-in came 15 s later.

- **The lease.** `SessionJoinLock` is the shared protocol v1 class (`SESSION-JOIN-LOCK.md` in the review folder),
  the doc's code copied unchanged apart from the package (taken from the Dawn mod's copy): an interned-string monitor and a String system property
  `mwe.sessionJoinLock.v1.holder`, a 10 s lease, a 15 s wait, after which the sign-in goes ahead without it. Every
  vendor mod carries its own copy and they exclude each other across class loaders.
- **What it covers.** `SignIn.authenticate` (hop 1) runs under `SignIn.joinLeased`: the lease is taken before the
  authenticator websocket opens and released in a `finally` when AuthSuccess arrives or the hop fails. The owlmessenger
  exchange (hop 2) and the account calls don't join, so they run without it. The wait is on the sign-in thread.
- **Retries.** Poly+ joins without the lease, so it can still replace ours. `Ws` now keeps the server's close reason
  (only for this check; it is never logged), and a close whose reason has `HTTP_ERROR_204` after our join is a lost
  join (`Failure.joinLost`). It retries after 3 s, then 6 s (Lunar's `util.bc` session-join backoff, as the Lunar
  mod uses), without using one of the account's three tries; after that it is an ordinary transient failure. Neither
  the Lunar launcher nor Badlion retries a failed authenticator sign-in (`getBadlionJWT` throws), so there was no
  vendor rule to copy.
- **The 3 s settle after a switch stays.** The lease makes it unnecessary against the other vendor mods, but Poly+'s
  switcher joins at the moment of the switch without the lease. Waiting 3 s keeps the two joins apart, so neither
  login fails, which costs about the same as losing and taking the 3 s retry but sends one join fewer and doesn't break
  Poly+'s login.

### Tests

- `SignInTest.joinLease`: the lease is ours before the exchange starts, another mod's `acquire` waits until the
  exchange returns and then gets the lease, and the lease is released after a result, a `Failure` and an unexpected
  exception (each propagated unchanged).
- `SignInTest.joinLostRetries`: 3 s, 6 s, then none; they don't count as tries; a success or a new account resets them.

## Stage 14: as close to zero cost as the same output allows

Measured on the test laptop with the perf audit's harness.
Nothing drawn or sent for a Badlion function changed; `badlionDiff` stays at 0 differences.

### Network

- **Lunar release feed**: asked at most once a day (`LauncherVersion.FEED_TTL_MS`). The kept version's file time is
  the last successful check, and every answer rewrites the file (keeping the newer version), so within the day the
  kept version is a candidate as before and the presented version is never older than the newest known. An
  authenticator HTTP 403 still checks at once and retries once. Neither Lunar's game nor Badlion sends this request.
- **One TLS record per frame group** (`H2Channel`): the connection's output is buffered and flushed where it was
  flushed before. Unbuffered, a frame's header and payload were two records, so the idle keepalive PING (Badlion's own,
  every 25 s after the last read) was two socket writes. The HTTP/2 bytes are the same.

### Render paths

Rules the hot paths now follow:
- **Nothing allocated per frame where the same work can reuse storage**: the camera matrices, the particle pose
  (`PlayerPose` keeps scratch matrices, vectors and quaternions; `Vec.Mat4.rotate/mul` reuse per-matrix scratch and keep
  the arithmetic order, so results are bit-identical), Tab icon slots, index loops over the cosmetic lists (an
  immutable list's iterator isn't scalar-replaced in these hooks).
- **Derived strings built once**: texture paths (`Binder`, on `Catalog.Def`), model keys (`Models`), colour keys
  (`ModColor.own`), store prices and keys (`Cosmetic`).
- **No boxing in lookups**: `Catalog.def` is an array by type and id; font atlases and Latin-1 glyphs are arrays.
- **Parse once per value** (`render/ParsedData`): name-tag border style, arm-band side, pet settings. Keyed by the
  data element, which an in-place edit replaces, and by the catalog entry.
- **Cheapest check first**: no Badlion cosmetics → no Lunar-mod cape check; no icon → no name-tag regexes (and none
  for a string without `§`); no border → no box bounds; an idle emote controller isn't called; sprays return when
  nothing is picked or placed.
- **Reflection by method handle** (`LunarInterop`): `invokeExact` on handles typed with Object.
- **GL queries once per program** (`BeamGlow` uniform and attribute locations).
- The store's Featured lists are rebuilt only when the store list, catalog or search changes; truncated labels are
  cached per string, face, size and width (not while the fonts are still loading).

Left as they are, for exactness: the per-wearer modelview-depth read and the MD5 buffer-binding reads (they restore
state Badlion restores), `ItemCosmetics`' lookup order (it decides when the transform resets), and the store's fresh
`Equipped` per card per frame (colour animation state lives on it). `GlStateManagerMixin` keeps its HEAD hooks
(`badlionDiff`'s agent emulates them); `GlMirror`'s fields are plain now, since only the render thread uses them.

## Stage 15: the master switch (`ModSwitch`)

The switch on the mod's OneConfig card: `ModSwitch` implements mod-toggles' `ModToggle` under the `oneconfig:toggle`
entrypoint (the API is compile-only; OneConfig 1.10 ships it and reads the entrypoint in `ModGates`). Its state is
saved with the config as `BadlionConfig.masterSwitch`, an `@Include` field (saved, never on the page); it isn't named
`enabled` because OneConfig takes a root boolean of that name as a master switch of its own. On by default.

- **The check.** `ModSwitch.on` is a plain static boolean, written only on the client thread (OneConfig's card calls
  `setEnabled` there; `set` queues to it from elsewhere) and read first by every mixin handler (wrapped operations call
  the original and return), the OneConfig keybind actions (`BadlionConfig.bind`), the page's buttons, and the entry
  points other mods read: `BadlionCosmetics.cosmetics` and `Icons.nameTag` answer null, `items()` is null (no renderer),
  and `CapeLayerState.ran` is cleared, so the LabyMod and Dawn mods see "not drawing". Two hooks stay unconditional:
  the resource-reload ones that add the spray sound (`MinecraftMixin.blcosmetics$sprayPack`, `SoundMixin`). They never
  run per frame, and a reload while off would otherwise leave the sound missing after switching on.
- **Background threads** (sign-in, lookup, tracker) park in `ModSwitch.awaitOn` (a monitor, so other threads see the
  change), and `ModSwitch.live()` gates the requests made off the client thread.
- **Off** (`BadlionCosmetics.switchedOff`): the mod's screens close; the Track stream ends and the shared gRPC
  connection closes (`BadlionApi.setOn(false)`, after which `H2Channel` refuses every call with `ModSwitch.Off` without
  connecting); the account's identity, own list and queued calls drop (`Account.clear`, as on an account switch); a
  sign-in in progress is interrupted (`SignIn.pause`: the authenticator websocket closes, a Mojang join, lease wait or
  PolyPlus wait ends; it counts as no failure); CDN downloads in flight are cancelled (`CdnAssets.switchedOff`, not a
  chunk failure either); the lookups go. Then what was drawn: emotes (every player's controller, the registry's vertex
  buffers and prop textures), particles and the 2048² atlas, placed sprays, notifications, HD skin and Mini Me skin
  textures, the beam glow's framebuffers, the menus' textures and font atlases, the per-player render state, and the
  renderer with its cosmetic textures and OBJ display lists. The catalog, the asset source, the frame cache, the slots
  and the config stay loaded; shader programs (a few, tiny) stay too.
- **On** (`BadlionCosmetics.switchedOn`): `GlMirror` is read back from GL (it missed GlStateManager's calls), the
  network opens, sign-in runs the normal flow (`PolyPlusGate`, the `SessionJoinLock` lease; lookups and the menu panels
  wait for it as at launch), a new renderer and emote registry are built over the loaded catalog (or init runs, if it
  never finished: switched off at launch nothing loads at all), and the world's players and the tab list are announced
  to the tracker and looked up as joining the world would. Everything else fills again as it is drawn.

### Tests

`ModSwitchTest`: a change runs once and a repeat does nothing; a background thread parks while off and goes on when
switched on; `cosmetics()` returns while off without touching the game; a gRPC call while off fails at once with
`ModSwitch.Off` (no connect).


## Stage 16: switched off costs what no mod costs

Switched off, every hook returned on its first check, yet a crowd of 20 players allocated 4-35 KB more per frame on
the render thread than without the mod (four launch pairs on the Air), and frame time read 0.1-0.3 ms higher in stage
15's runs. The cause wasn't our code running: it was our hooks' bytecode. The per-player render methods
(`EntityRenderer.renderNameTag`, `LivingEntityRenderer.renderLayers`, `PlayerRenderer.render`, the skin getters) are
already wrapped by PolyNametag, Argentum, Cera and OverflowAnimations, and C2 compiles them near its inlining budget.
Our three `@WrapOperation`s and two `@Inject`s in `renderNameTag` pushed it over (`-XX:+PrintInlining`: "size >
DesiredMethodLimit", "callee uses too much stack" for our handlers), and the 54- and 81-byte layer and emote handlers
were sometimes "too large" to inline. Whatever then fails to inline lets its objects escape: the other mods' wrapper
lambdas, `Object[]` argument arrays and boxed floats (the JFR diff, `perf/results/prof16-r1-diff.txt`), plus our own
`CallbackInfoReturnable` per skin read. Argentum's instancing state is identical either way (23 entities, 21 players,
3 draws).

So the hooks in hot per-player paths now cost nothing whether C2 inlines them or not, and are small enough that it does:
- **Value hooks instead of wrappers.** The name text's shift is a `@ModifyArg` on the draw's x and the icon passes are
  `@ModifyExpressionValue`s after each draw (`NameTagTextMixin`, priority 900, which also replaces
  `EntityRendererMixin`). Applied before the other mods' wrappers of those draws, they wrap the call itself: PolyNametag
  and the Lunar mod still receive the shifted x, and the icon still draws after the whole wrapped draw. The HD skin is a
  `@ModifyReturnValue` in `HdSkinMixin` and `PlayerInfoMixin` (vanilla's getter now runs for HD wearers too; same
  texture back). The box widening stays a `@WrapOperation` (`NameTagBackgroundMixin`): a value hook before the call
  would run before PolyNametag's wrapper replaced the box.
- **Tiny handlers.** Each remaining handler is the switch check and one static call: `Emotes.renderPlayer` (the emote
  check, lambda and name-tag message), `BadlionCosmetics.capeLayer` and `layersEnd`, `Icons.beforeNameTagBox`. Under 35
  bytes, they inline even where C2 isn't counting them hot, so their `CallbackInfo` is scalar-replaced.
- `PlayerInfoMixin.registerTextures` stays an `@Inject`: a `@ModifyExpressionValue` on its field read stopped your own
  skin from loading, and the method only runs until a skin is requested.

Measured on the Air (six rounds, configs interleaved and rotated, each paired with no mod in the same Air hold): the
switched-off crowd of 20 is +0.05 ms/frame (median +0.07, range -0.04 to +0.09) against no mod, whose own runs span
1.13-1.42 ms; idle +0.01. Stage 15's 0.1-0.3 ms gap was mostly a fixed run order on a thermally drifting Air.

The rest stayed: `GlStateManagerMixin`'s 10 handlers (12-28 bytes) inline everywhere ("inline (hot)"), as do the
lightmap and per-frame hooks. If the remaining ~0.05 ms matters, they are the next candidate: `GlMirror` could read
GlStateManager's own state instead (access widening, and badlionDiff's agent emulation of those hooks would change). Off still loads the mixins; there is no way to unapply them at runtime, and the switch must
come back on without a restart.

### Probe loadouts stick

The parity probes give NPCs Badlion loadouts through `CosmeticLookup.put`. Their made-up UUIDs were also queued for a
real `HasCosmeticBulk`, whose empty replies replaced the loadouts a few seconds in, so a switched-on crowd barely drew.
`put` now marks the player local-only: out of the queue, never queued again, and a reply in flight doesn't replace the
list; `clear()` (world unload, switch-off) ends it. Real players never go through `put`, so their lookups are unchanged.
Test: `LocalLookupTest`.

## Stage 17: the switched-on cost

With 20 wearers in view, the mod cost +2.18 ms/frame over no mod on the test laptop (stage 16). Timers in the frame
(a probe build, never shipped) put the time in three places: the world particles (about 6,150 a frame in that crowd:
the fire boots alone keep ~1,000 alive per wearer), the MD5 models (pets, the halo hat, the MD5 cape, tail and dragon
wings: ~48,000 joint weights skinned a frame), and per-draw GL work across the ~100 cosmetic draws. Everything below
gives the same output: the particle and skinning paths are bit-identical to stage 16's (tests below), the GL draws
send the same vertices, and `badlionDiff` has 0 differences with its tolerances unchanged.

Measured on the Air (five rounds, no mod / on / off interleaved and rotated in one lock hold each): the crowd of 20
wearers costs **+1.17 ms/frame** over no mod (median +1.08, range +0.95 to +1.59), against +1.88 for stage 16's jar in
two same-session pairs (+2.18 in stage 16's own rounds); idle, nobody around, stays within ±0.04. The target was about
0.2 ms; what remains is listed under "Not done".

### World particles (`render/particle`)

- **Quads as bulk vertex data.** Each quad was 20 `BufferBuilder` element calls, each looking its element up through
  `VertexFormat.getElement` (an `ArrayList.get`). `Particle.quad` now writes the bytes those calls would write
  (positions plus the buffer's translation, read through `BufferBuilderAccessor`; `(int) (c * 255)` colour bytes; the
  lightmap shorts) and `ParticleManager.QuadWriter` hands 128 quads at a time to `vertices(int[])`, vanilla's bulk call
  (Argentum and Sarcio patch it too). A big-endian buffer, or one without the accessor, still takes the element calls.
- **Camera turn once per batch** (`Particle.Camera`): `NH.d`'s yaw and pitch quaternions, as rotation factors, and the
  camera position, plus who counts as "your own player in first person" for `NN.QK`.
- **Two corners turned, two negated.** `(-h, -h, 0)` and `(-h, h, 0)` are the first two corners negated, and each
  rotation is linear with sign-symmetric rounding, so the same floats come out (up to the sign of an exact zero).
- **Kept between frames:** a bone rotation's factors while the same quaternion holds the same values (one leg's
  particles share it and sit together in the list); a particle's rolled corners while its angle, size and axis are
  unchanged; its sprite UV per sprite name (a packed sprite never moves while the atlas lives). `setAngleAxis(0, ...)`
  skips the trig (sin +0 = +0, cos +0 = 1). Power Up's per-frame feet delta allocates nothing.
- Test: `ParticleQuadTest` draws random particles over several frames (shared bones that move, size and axis changes,
  rolling and still) through stage 16's draw (copied into the test) and the new path: same bytes (positions compared
  as floats).

### MD5 models (`render/md5`)

- **Skinning from per-joint factors.** `Quat.rotate`'s nine factors depend only on the quaternion, so they are computed
  once per joint per pose (`Quat.factors`) and each weight is three dot products into flat arrays, in the same order:
  the same floats as rotating per weight (`Md5Test` checks 14,900 vertices bit for bit against stage 16's code).
- **Normals only when something reads them:** GL lighting on, or a program bound (`glIsEnabled`/`glGetInteger`, the
  real state, per draw). Otherwise skinning leaves them, and the next draw that reads them fills them in from the
  factors the positions used (the joints can move in place without a re-skin, as the cape's sneak tilt does).
- **GL buffers, as Badlion keeps them.** The triangles are an element buffer per mesh, made once; each wearer's skinned
  vertices are a vertex buffer, sent only after the pose changed (Badlion streams them with `glBufferSubData`; this
  uses `glBufferData`). Stage 16 drew from client memory, which Apple's GL copied and index-scanned on every draw: the
  MD5 draws went from 325 to 174 µs a frame in the crowd. The previous buffer bindings come back in a `finally`, so a
  failing cosmetic can't leave these buffers bound under a vanilla client-array draw. `GlBuffers` owns the ids: deleted
  on the render thread once the owner is collected (a `Cleaner` feeds a queue drained at each MD5 draw), or all at
  once when the mod switches off (`CosmeticRenderer.release`).

### Capes

The dynamic cape's mesh array is reused and rebuilt only when the 60 Hz phase or the amplitude changed (the mesh and
`cwP` are functions of those two). Drawing the strips from vertex buffers and the shoulder pads from a display list
was tried and measured no faster (capes 135 vs 140 µs a frame), so the strips stay in immediate mode.

### Not done, and why

- **GPU skinning** (done in stage 19, below, with one program bind per frame). After the changes above, skinning is
  ~0.18 ms a frame in the crowd, mostly the lit Painful Dragon
  pet (4,358 weights). A shader path would also need GL 2.1 lighting, fog and the texture matrices emulated, a
  program switch per MD5 draw (the cost LabyMod measured on Apple GL) and a GLSL evaluator in `badlionDiff`; the most
  it could save is that 0.18 ms.
- **Per-draw GL state in the layer** (capes 0.14 ms, OBJ wings 0.15, hats 0.09, boots 0.05 a frame): Badlion's own
  state order per cosmetic (cull face, unit 2 texturing, blend and texture binds), which `badlionDiff` compares.
  Batching across players would reorder blended draws.
- **Particles** are now ~55 ns each in the frame (~0.34 ms for 6,150), mostly the per-particle `frame()` calls and
  memory traffic of ~10 small objects per particle; less needs a different particle layout.

## Stage 19: particles and MD5 models on the GPU

Stage 17 left the switched-on crowd at +1.17 ms/frame over no mod (fire-boot crowd). This stage moves the particles
and the MD5 models to vertex shaders and skips pose work nobody reads. Each path has a flag in
`render/RenderFlags` (system property `blcosmetics.<flag>=false` at launch, or `RenderFlags.set` at run time for the
bench) and the CPU path stays as the fallback. The new setting "GPU Rendering" (Cosmetics, default on) turns both
shader paths off.

### What it costs now

Measured on the Air (stage 19 report `37-stage19-gpu.md`). Inside one game, the master switch flipped off and on
three times per scene (the Air's drift cancels; medians): the fire-boot crowd costs **+0.64 ms/frame** with this
build against +1.09 for stage 17's jar, the mixed crowd (a typical spread of capes, hats, wings, pets and a few
particle items) **+0.47** against +0.51. In five interleaved rounds against no mod (separate
launches, rotated order) the mixed crowd is +0.39 (+0.35 to +0.45); the fire-boot crowd ran in two states on the Air,
+0.17/+0.19 in two rounds and +0.94 to +1.11 in three. Switched off stays within noise of no mod (idle -0.008, mixed
-0.03, fire +0.17 with a -0.32 to +0.65 spread from the Air's state). The target, about +0.3, isn't met; what's left is below.

### World particles on the GPU (`render/particle/GpuParticles`, flag `gpuParticles`)

- Each batch (atlas, sheet) keeps one 104-byte record per drawn particle in Badlion's list order, in a GL buffer, and
  draws them with one instanced draw (`ARB_instanced_arrays`/`ARB_draw_instanced`; a static corner index and a static
  0-1-2, 0-2-3 element buffer). A GLSL 1.20 vertex shader does `NH.d`'s per-frame work: lerps the previous and current
  position by the partial tick, applies the owner's bone (rotation factors and offset from a uniform array of up to 96
  slots), turns the rolled corners to the camera (pitch, then yaw), places them, then the fixed-function vertex stage
  (modelview and projection, both texture matrices, fog distance). The fragment stage stays fixed function.
- **Records are rebuilt only when the particles change other than by a frame:** a tick, a spawn or a clear
  (`ParticleManager.version`), or a change of first-person player. Between ticks a frame uploads the bones and rewrites
  only the particles whose frame changes them (`Particle.frameStatic` false: Money Rain, water, the cloak particles; a
  roll that changes within the tick; a sprite still loading), from the first such record to the last
  (`glBufferSubData`). In the fire-boot crowd: ~6,100 records, rebuilt once per tick (1,292 of 35,939 frames).
- **Power Up stays on the GPU too:** its frame lerps the colour toward its target by the partial tick and follows the
  feet. Between rebuilds the shader takes the colour from the record and the product of the frames' `1 - partial`
  (`target + (colour - target) * keep`, then `(int) (c * 255)` as `color(float...)` stores it) and the feet's move from
  a per-wearer slot; `GpuParticles.catchUp` makes the same changes on the particles before anything else reads them (a
  tick, a rebuild, the CPU path).
- Exactness: float rounding only. `GpuParticleTest` runs the shader's GLSL source (Dawn's GLSL interpreter, copied
  into the tests) on records of random particles (bones shared and moving, rolled and still, random cameras and buffer
  translations) against the CPU quads: positions within 2.5e-4 blocks (camera-relative, ~1,000 blocks out), UVs,
  colour bytes and lightmap exact; Power Up-style lerps within one colour step.
- CPU path when: setting or flag off, no instanced arrays or GLSL, too few vertex uniforms, a compile or link failure
  (logged once), lighting on, or a big-endian platform. (Stage 19 also fell back when another program was bound; since
  stage 20 the guard unbinds it for every path, so the fallback no longer kept that program and was removed.)
- Measured alone (flag off/on three times in one game): fire-boot crowd -0.233, -0.177, -0.086 ms; mixed crowd -0.020,
  +0.048, +0.016 (few particles there).

### MD5 models on the GPU (`render/md5/Md5Gpu`, flag `gpuMd5`)

- Inside the world's entity pass (`WorldRendererMixin`: `renderEntities` HEAD to RETURN, not while entity outlines
  render) an MD5 draw is recorded instead of drawn: the pose (each joint's rotation factors and position, exactly what
  the CPU skin reads), the modelview (read back at the draw), texture, colour, lightmap coordinate, cull, shade, blend,
  alpha-test and depth state, and the lighting switches for lit draws (since stage 20 from `GlMirror`, GlStateManager's
  cache, not ~20 glGets per draw). When the pass returns the records draw in order
  under one program bind: a GLSL 1.20 vertex shader skins each vertex from a static buffer of its weights (up to 8:
  `(pos + R w) * bias` summed in weight order, `R awk * bias` for the normal) and applies the fixed-function vertex stage
  (GL 2.1 lighting with colour material as `RenderHelper` sets it, rescaled normals, fog distance, texture matrices).
- One program bind per frame, not per item: LabyMod measured the per-item switch costing as much as it saved on this
  Mac GL. The CPU skin is deferred until a CPU draw needs the vertices (`Md5Instance.skinPending`), so a pose drawn on the
  GPU never skins on the CPU; uploads still follow `dW`'s result, as Badlion's dirty flag has it.
- Not exact in one way: MD5 models now draw after the rest of the entity pass instead of inside each player's layer.
  They're depth-tested and depth-written, so only blending where a model's semi-transparent texels overlap something
  drawn later in the pass can differ.
- CPU path: outside the entity pass (menus, previews, first person), with the cape glint, a hidden joint, more than
  8 weights a vertex or a pose missing a joint, the setting or flag off, or a compile failure (stage 19's "another
  program bound" went with stage 20's guard).
- Checks: `Md5GpuTest` runs the GLSL source on random meshes and poses against the CPU skin (positions within 1e-6,
  normals within 2e-6) and its lighting against GL 2.1's equations written out (within 5e-7). `badlionDiff`'s MD5
  section draws every mesh and animation a second time through the GPU path: the fake GL compiles the program,
  `GlRecorder.skinDraw` evaluates each draw from its attribute buffers and uniforms, and every 37th vertex also runs the
  GLSL source; compared with Badlion's draws at the existing 1e-4 tolerance.
- Measured alone (flag off/on three times in one game): fire-boot crowd -0.060, -0.268, -0.205 ms; mixed -0.036,
  -0.056, -0.030. Shots of the reordering: review folder `shots/stage19/s19shots-r3-*-gpuMd5-*` and `-r4-*`.

### Work skipped

- `PlayerPose.bones` (the limb positions particles follow) only for wearers whose cosmetics can spawn particles or who
  have live attached particles (`PlayerPose.refs`, counted by `ParticleManager`); it's a function of that frame's model
  alone, so a frame nobody reads changes nothing.
- An identity rotation (a particle's own, never set) isn't worked through `Quat.factors` per particle.

### Tried and dropped

- **Capes from client arrays** (one draw call per strip instead of two GL calls per vertex): exact, but the in-game A/B
  measured no change (mixed crowd +0.445 vs +0.426 to +0.446 ms), so the immediate-mode loops stay.
- **Capes batched across players** (relaxed: every plain cape's strip and pads recorded in eye space and drawn after
  the entity pass, one draw per texture): `badlionDiff` matched the triangles, but the flag's own A/B measured
  -0.003, +0.024, +0.013 ms in the mixed crowd: no saving, so it isn't shipped.

### Not done, and why

- The rest is the per-cosmetic layer work in Badlion's order: in the mixed crowd the capes cost about 0.15-0.25 ms
  (17 capes), hats 0.07-0.11 (6), wings 0.05 (4), pets 0.02 (5, on the GPU now), particles 0.03 (in-game A/Bs of the
  mod's own switches). Fewer draws didn't move the capes, so what's left there is CPU work per cape and per player
  rather than the draw calls; finding it needs finer timers than JFR gives on this GL.

## Stage 20: the GL state every path assumes (`render/GlGuard`)

A Windows friend saw torn, garbled cosmetics with the Lunar mod; the Lunar thread's dirty-state fuzz found GL-state
bugs that work on Apple only because its driver forgives them (`GL-STATE-GUARD.md`, Lunar report 44). This mod had the
same pattern. Stage 20 makes every cosmetic draw path set up the GL state it assumes and put back the state it
inherited, on every driver, and ports the fuzz into `badlionDiff`. Report: `38-stage20-gl-guard.md`.

### The guard

- **What a path starts from:** no program, vertex array (GL 3.0/ARB or Apple's), array or element buffer of another
  mod bound; texture unit 0 active (server and client side); the modelview matrix mode; filled polygons; an identity
  texture matrix on unit 0; no client array (position, normal, colour, unit 0 and 1 coordinates) and no generic array
  0-11 enabled (NVIDIA aliases 0/2/3/8/9 onto the fixed-function inputs; the mod's own programs use 0-11).
- **What it puts back:** exactly what it changed, in reverse (the default vertex array's arrays and element buffer,
  then the vertex array, the array buffer and the program), in `try/finally` at every entry point. Nested entries do
  nothing. GlStateManager's cache stays in step: the active unit and matrix mode go through GlStateManager; a unit
  changed behind its back is set raw and then synced.
- **Where:** `CosmeticRenderer.dispatch` (world cosmetics, emote bones, menu previews), the first-person arm band,
  `EmoteController.render` (meshes, effects, other mods' layers on the emote), `ItemCosmetics.draw` (held items,
  inventory icons, cards), the name tag icon and border, the Tab icons, `SprayRenderer.draw`, `ParticleManager.render`
  (CPU and GPU particles), `Md5Gpu.flush`, `BeamGlow.composite*`, and `Gui3Screen.render` (the menus).
- **Cost, no per-player glGet:** the inherited state is read once per pass (26 reads), at the pass's first guarded
  entry; `GlGuard.pass()` starts a pass at the camera setup, the entity pass, the world's last pass, after the world (the
  GUI) and at the frame's end. Later entries in the pass trust that read: where it found the clean state (the usual
  case) an entry costs a counter; where it found another mod's state, the entry writes the clean values and puts the
  read ones back, without reading again. The price: if another mod changes this state between two players of one
  pass, the later entry acts on the earlier read.
- **Other reads removed:** `Md5Gpu.record` (about 20 per MD5 draw) takes the fragment and lighting state from
  `GlMirror` (GlStateManager's setters mirrored by `GlStateManagerMixin`; only the modelview, and the colour for chroma
  draws, are still read); `Md5Instance` no longer reads the buffer bindings and lighting per draw, `GpuParticles` the
  bindings and vertex array per batch, `EmoteController` the bindings per emoting player, the dispatch the modelview
  stack depth per wearer (`GlMirror.modelviewDepth` counts GlStateManager's modelview pushes; the exception recovery
  pops back to it). Inside the guard every path ends on no buffer and program 0, which is what it started from.

### Measured (stage 20 report)

- GL reads per frame in the 20-wearer crowd, in game on the Air (every `glGet*`/`glIsEnabled*` from the mod's classes,
  counted by call site with a harness-only ctl transformer): fire-boot crowd 717 before, **109** after; mixed crowd 326
  before, **86** after. What's left: the guard's two snapshots (entity pass, particle pass: 52), `Md5Gpu.flush`'s state
  to put back (15, once a frame), the camera matrices (2), and one modelview per recorded MD5 draw (40 and 17: the
  deferred draw's own matrix).
- On vs no mod, three interleaved rounds on the Air: mixed crowd +0.05 ms/frame, fire-boot crowd +0.86 (stage 19: +0.39
  and +0.70, the fire runs spanning +0.17 to +1.11): no regression. Switched off: mixed -0.06, fire +0.28 (stage 19's
  spread for the same comparison: -0.32 to +0.65).

### Fixes the fuzz found

- `SkinnedMesh.draw` ended on program 0 whatever was bound; `Md5Gpu.flush` and the emote meshes set attribute pointers
  into whatever vertex array was bound; `Md5Instance` drew with a stray colour array, another client unit or aliased
  generic arrays on; the beam glow's quad came from client memory (an offset into another mod's array buffer, and LWJGL
  2 refuses it). All paths drew through an inherited program, bound textures on whichever unit was active, followed an
  inherited texture matrix, matrix mode and polygon mode, and the vanilla tesselator draws they use failed or misdrew
  with another array buffer, vertex array or client arrays on. The guard covers all of these; the beam glow's quad is
  now a vertex buffer.
- The GPU MD5 and particle paths no longer fall back to the CPU when another program is bound (the guard unbinds it for
  both paths, so the fallback no longer kept it).

### badlionDiff: "Dirty inherited GL state" (`DiffGlState`)

- Every draw path, through its entry point: the mixed and fire crowds' 25 loadouts and two of the loadout section's
  (each on the CPU and the GPU MD5 path, two wearers per pass), cosmetics on an emote's bones, the emote meshes, held
  swords (one a beam) and a bow in three transforms, the beam glow's composite, the first-person arm band, a spray and
  its ghost, world particles on the CPU and GPU, a name tag border and four menu cards (the last two below their entry
  point, so the guard is put around them as their entry does).
- From the pass's clean state, then from 39 others: Lunar's 14 (a program, vertex array, array or element buffer bound;
  client arrays on; client unit 1; generic arrays on; unit 1 active; texture matrix mode; a texture matrix; line mode;
  clockwise front face; an instancing mod's whole state), the colour and normal arrays on with pointers, unit 1 active
  behind GlStateManager's back, and 24 seeded random mixes.
- Each dirty run must make the same draws as the clean run (vertices bit for bit, matrices, unit 0's texture and texture
  matrix, a program draw's generic array values), none through the inherited program, vertex array, array or element
  buffer, aliased generic arrays or line mode, and leave the inherited state, every other vertex array object and
  GlStateManager's cache as they were (unit 1's texture matrix may be vanilla's lightmap transform, which
  `enableLightMap` writes).
- The fake GL now keeps client and generic arrays, pointers, divisors and the element buffer per vertex array object,
  a texture matrix per unit, the polygon mode, program draws fed by generic arrays (instanced ones too), and refuses a
  client-memory pointer with an array buffer bound, as LWJGL 2 does. GL 3.0, instanced arrays and the emote and glow
  programs are turned on for this section only.


## Stage 21: GL reads per frame don't grow with the crowd (`render/Modelview`)

Each `glGet` can stall NVIDIA's threaded driver. Stage 20 still read one modelview per recorded GPU MD5 draw (the
deferred draw's own matrix), so the reads grew with the number of MD5 wearers. Stage 21 builds that matrix on the CPU
from the transform chain the game is making. Report: `39-stage21-flat-reads.md`.

### The modelview on the CPU

- **Seed:** `Modelview.begin` reads GL's modelview (the camera transform) and matrix mode once as the world's entity
  pass starts (`WorldRendererMixin`), and `end` stops at the pass's return. The mode matters because another mod may
  have switched it behind GlStateManager; the dirty-state fuzz found that case.
- **Following:** in between, every GlStateManager modelview call (push, pop, loadIdentity, translatef/d, rotatef,
  scalef/d, multMatrix; `GlStateManagerMixin` HEAD hooks, only in modelview mode) is applied to a CPU stack in GL's
  order, each product in double and stored as float as GL stores it.
  - Vanilla's entity rendering makes every modelview change through GlStateManager: the dispatcher's translation,
    `LivingEntityRenderer`'s rotations, death tilt, upside-down, flip and scale, `ModelPart.transform`. (The client jar
    has no raw `GL11` matrix call outside GlStateManager, checked with javap.)
  - So the stack's top is GL's matrix to float rounding, with sneaking, riding, emotes and partial ticks included as the
    game applies them.
  - The emote paths' raw `GL11` matrix calls (`EmoteController.draw`/`multiply`, `EmoteLayers`) now go through
    GlStateManager. They are the same GL calls, so the mirror sees them.
- **Readers:**
  - `Md5Gpu.record`: the deferred draw's matrix.
  - `SkinShader.captureMatrices`: the emote meshes. The projection is read once a pass, at the first emote.
  - `EmoteLayers.matrix`: the bone matrices for other mods' layers on an emote. They are built from identity, so no
    seed is needed.
  - Outside the pass, or with the mirror off, each reads GL as before.
- **Safety net:** a mod that changes the modelview with raw `GL11` calls in the pass would make the mirror wrong.
  - One MD5 record a pass (a different one each frame) is read back and compared, column-relative tolerance 1e-4.
  - On a mismatch, that record takes GL's matrix, the mirror is off for the session (every reader reads GL, as in stage
    20), and a warning is logged once.
  - Popping below the seed or an `ortho` on the modelview stops the mirror for the rest of the pass.
- **Chroma colour:** a chroma MD5 record's colour now comes from `GlMirror` (GlStateManager's `color4f` as its cache
  holds it). It is read from GL only after vanilla's `clearColor()`, which follows a draw with per-vertex colours.
- **Harness switch:** `RenderFlags.checkModelview` (`-Dblcosmetics.checkModelview=true` or `RenderFlags.set`) checks
  every record, skin-shader capture and emote-layer matrix. `Modelview.stats()` reports the counts.

### Measured (stage 21 report)

- **GL reads per frame, in game on the Air:** **72** in the fire and the mixed crowd, with 1 wearer and with 20. Stage
  20 read 109 and 86 at 20 wearers and 73 and 72 at 1: one modelview per MD5 draw. The 72:
  - the guard's two pass snapshots: 52;
  - `Md5Gpu.flush`'s state to put back: 15;
  - the camera matrices: 2;
  - `Modelview.begin`: 2;
  - the check: 1.
- **Every record checked in game** (20 wearers, 80+ mods): 316,032 matrices, 0 mismatches, largest column-relative
  difference 1.1e-7.
- **On vs no mod, three Air rounds:** fire +0.69 ms/frame, mixed +0.28 (stage 20: +0.86, +0.05). Switched off: +0.03,
  +0.18 (with the same −0.25 to +0.49 spread as the no-mod runs): no regression.

### badlionDiff: "Modelview mirror" (`DiffModelview`)

- **Poses:** the camera is set before the pass. Then each player gets vanilla's own chain:
  - `PlayerRenderer.applyTranslation` at a partial-tick position (a sneaking remote player 0.125 lower);
  - `applyRotation` with the yaw interpolated by `getRotatedAngle`. Riding: the head yaw clamped against the vehicle's,
    as `render` does; also dying (`deathTicks`) and upside down ("Dinnerbone");
  - the flip, `applyScale` and the model offset;
  - the mod's dispatch on the posed model: riding legs, sneaking, head turned.

  Emoting players get the emote root, the emote meshes (skin shader) and the cosmetics on the emote's bones. That's 5
  poses × 4 variants and 3 emotes, at 6 partial ticks, with 3 MD5 loadouts (one chroma), two players a pass. Every
  record, capture and chroma colour is compared against GL.
- **Call fuzz:** 400 random sequences of every GlStateManager matrix call, with projection- and texture-mode calls
  between, compared after each call.
- **Raw GL:** a raw `glTranslatef` in the pass must be caught (the mirror off, the records reading GL).
- The existing GPU sections (MD5, dirty GL state) now run with the mirror live, as the game does. The badlionDiff agent
  matches a HEAD hook's target by its arguments (for `clearColor()`'s overload).

## Stage 22: binds by location survive Argentum's deferred binds (`CosmeticTextures.bind(Identifier)`)

- **The cause:** Argentum 1.1.1 and later defers `TextureManager.bind` while it captures a living entity's render
  (`EntityInstancing.deferTexture`). It applies the pending bind at the next `GlStateManager.callList`, at the head of
  `BufferUploader.end` (the Tesselator's draw), or at the batch's flush. It drops the pending bind at a
  `GlStateManager.bindTexture` on the same unit, and skips the bind when that unit's cache already holds the texture.
  So a cosmetic that binds by location and then draws in immediate mode, from its own arrays or buffers, or through a
  program uses whatever was bound before, usually the previous cosmetic's texture.
- **Safe already:** the main cosmetics bind their GL ids through `CosmeticTextures.bind(Frames, ...)`, which calls
  `GlStateManager.bindTexture`.
- **The fix:** every bind by location in the mod now goes through `CosmeticTextures.bind(Identifier)`. It works in
  two steps:
  1. the TextureManager loads or registers the texture;
  2. its GL id is bound through GlStateManager, which also drops Argentum's pending bind.

  Without such a mod, step 2 is a cache hit and makes no GL call. Nothing is deferred or reordered.
- **The paths that broke:** they draw without the Tesselator, and the fuzz finds each one:
  - Mini Me's skin (immediate mode);
  - the emote meshes (`EmoteTextures`, a program);
  - the cape glint (`CosmeticGlint`, immediate, and from the MD5 cape's own buffer);
  - the held items' glint (`ItemCosmetics`, immediate).
- **The paths changed for consistency:** they draw through the Tesselator or outside a capture, so they were already
  right:
  - the emote props (`EmoteEffects`) and the block in hand (`EmoteController`);
  - the emote particles;
  - the bandana's head redraw;
  - the GUI item glint;
  - the first-person arm's skin rebind;
  - the menu preview.

  `TextureManager.bind` is no longer called anywhere else in the mod.
- **Live (test laptop, Argentum 1.1.2, instancing on, a capture open at every cape-layer call):** with an MD5 pet
  before Mini Me, the old jar drew the three NPCs' Mini Mes with the parrot's texture. The fixed jar draws them with
  the skin. The bandana's head redraw was right with both jars, because it draws through the Tesselator.
- **GL_NORMALIZE (Lunar's report 45 §4):** the mod never turns GL_NORMALIZE on or off, so it has no restore to get
  wrong. `GlMirror.normalize`, which follows GlStateManager's cache, feeds only `Md5Gpu.record`. That runs in the
  world's entity pass, and the previews that enable GL_NORMALIZE with raw GL run in GUIs after the world.

### badlionDiff: two more dirty states (`DiffGlState`, `Argentum`)

- **"an entity capture deferring TextureManager binds (Argentum 1.1.1+)":** `Argentum` copies 1.1.2's logic.
  - The fake client's TextureManager (`Argentum.Textures`) defers while a capture is open.
  - The harness agent adds Argentum's HEAD hooks on `GlStateManager.bindTexture` (drop), `callList` and
    `BufferUploader.end` (apply). The agent now also hooks instance methods.
  - The capture starts with the skin bound.
  - A bind still pending when the path ends counts as a problem, because it would land on the entity's next list.
- **"GL_NORMALIZE on behind GlStateManager's cache":** the fake GL's state now includes `normalize`, so a path that
  changes it is caught.
- **New paths:**
  - the snowball and snow-cloud emote props;
  - a glinted plain cape and a glinted MD5 cape;
  - bandana 368, which redraws the head.
- **The texture check:** unit 0's texture is now compared only for draws that sample it (a program, or texturing
  on). An untextured name tag border with a different texture bound isn't a difference.

## Stage 23: Argentum 1.3's deferred modelview (`render/DeferredModelview`)

- **The cause:** OneClient's mod update brought Argentum 1.3.2 (from 1.2.0). Its entity capture now defers the
  modelview. From the head of `LivingEntityRenderer.render` until the capture ends (the model, every layer, the cape
  layer included), its cancellable HEAD hooks on GlStateManager's `pushMatrix`, `popMatrix`, `translate`, `rotate`,
  `scale` and `multMatrix` skip GL's call and keep it in its own stack (`DeferredModelView`). GL gets the matrix only when
  `ModelViewDeferral.loadCurrent()` runs, at the head of `GlStateManager.callList`, `BufferUploader.end`,
  `VertexBuffer.draw`, `MemoryTracker.getLists` and `GlStateManager.getFloat(GL_MODELVIEW_MATRIX)`. Vanilla's parts are
  recorded with the tracked matrix and never load it.
- **What broke:** every cosmetic draw reaches GL another way: immediate mode (cape strips, `ImmediateParts`, OBJ
  meshes), raw `glCallList`, `glDrawElements` from the mod's buffers, programs, raw `glGetFloat` of the modelview. So all
  of them drew at the capture's starting matrix: the camera, without the wearer's translation, rotation and scale. In
  first person everyone's capes, wings, hats and the bandana's skin-textured head were drawn around the camera; in F5
  the view was covered from inside them. The user's "cape inside the body" and "odd faces".
- **The fix:**
  1. `GlGuard.enter` (the start of every guarded path) calls `DeferredModelview.load()`: `GlStateManager.callList(0)`,
     as the Lunar mod does (its report 47). Argentum's hook at the head of `callList` loads the view (pushes GL's
     matrix and multiplies the deferred one in, as before a Tesselator draw); Argentum then lets every call through
     (still tracking it) and pops at the capture's end. GL ignores list 0. No read, and nothing of Argentum's
     referenced. Every raw draw and raw modelview read of the mod (`Md5Gpu` 201/391, `Md5Instance` 356/358,
     `BeamGlow` 258, `ObjMesh` 114, the cape strips, `ImmediateParts`, `SkinShader`, `EmoteLayers`) runs inside a
     guarded path. `Modelview.begin`'s once-per-pass read is at the head of `renderEntities`, before any capture opens.
  2. `GlStateManagerMixin` has priority 900. HEAD callbacks run lowest priority first (Mixin finds every mixin's HEAD
     before applying any, then inserts each just before the original first instruction). At Argentum's default 1000
     the order is undefined, and a callback after Argentum's cancel never runs, so `Modelview` (the stage 21 mirror the
     GPU MD5 records and emote shaders read) would miss the wearer's transform.
- **Not the cause (bisected live):** `bettercloaks` 1.0.1 (replaces LegacyWaveyCapes), LegacySkinLayers 1.1.1 and
  OverflowAnimations 5.1.15. With Argentum's entity instancing off, the old jar draws correctly.
- **bettercloaks and the one-cape rule:** bettercloaks draws its cloth from inside vanilla's `CapeLayer.render`
  (a `@WrapWithCondition` on `PlayerModel.renderCape`) and adds cape sources to `getCapeTextureLocation`. This mod
  cancels the whole layer at HEAD when a Badlion cape drew, so bettercloaks never draws over a Badlion cape; a Lunar
  cape cancels it the same way. The rule is unchanged.
- **Live (test laptop, a current OneClient mod set, Argentum 1.3.2, instancing on):** a capture with a deferred
  modelview at every cape-layer call (153,509 of 153,509 samples). Old jar: every cosmetic at the camera. Fixed jar:
  all on their wearers in first person, F5 back, front and sneaking, during an emote, in the menu.

### badlionDiff: "an entity capture deferring the modelview and TextureManager binds (Argentum 1.3+)"

- `Argentum` models 1.3.2's `DeferredModelView`: the view opens with the capture, tracks and cancels the matrix calls
  until loaded, re-pushes on a pop below its load depth, gives up on `loadIdentity`, and at its end pops what it
  pushed (or multiplies a net transform left at depth 0 into GL). `callList`, `BufferUploader.end` and
  `getFloat(GL_MODELVIEW_MATRIX)` load it.
- The harness agent supports cancellable HEAD hooks (a handler returning true returns from the target) and orders HEAD
  callbacks as Mixin does: lowest priority first, Argentum's first at a tie (the order that hides calls from the mod).
- The fake GL's state now includes the modelview itself, so a path or capture that leaves it changed is caught. The
  modelview compare allows double rounding (the view multiplies its product in at once).
- **New path, "world cosmetics in an entity render, MD5 on the GPU":** the game's order. The mirror starts with the
  entity pass, then the capture opens, then the player's own transform (`renderLivingAt`, the body yaw,
  `PlayerRenderer.scale`) is applied in the modelview mode, then the cosmetics draw twice. Under the new state that
  transform is deferred before the guard runs, so it tests the mirror's priority as well as the guard's load.
- **Results (83 paths × 42 states):** the old `src/main`: 71 problems, all under the new state (61 immediate,
  8 array and 2 program draws with the wrong modelview). The fix without the priority change: 2 (the GPU MD5 draw
  of the entity render, whose record took a mirror that missed the deferred transform, and that corrupted mirror
  carried into the next state's run). The fix: 0, and all 16 sections at 0 differences.


## Self-updater (`Updater`)

Not a Badlion feature: friends running the mod should get fixes without reinstalling by hand. `Updater` is one portable
file (JDK, Gson, SLF4J and Fabric Loader only), copied unchanged from the Lunar mod but for its package line and shared
with the Dawn and LabyMod ports; `AUTO-UPDATE.md` beside the repos is the port spec. Started at the end of
`BadlionCosmetics.onInitializeClient`, after the config and the master switch load.

- **Source.** GitHub's `releases/latest` for `spikyspikyspiky/badlion-oneclient`, unauthenticated (60 requests an hour
  per IP; the mod asks at most every six hours, remembered by `config/blcosmetics/update/last-check`).
- **Trust.** A release must carry `badlion-oneclient-<version>.jar` and `.jar.sig`: an Ed25519 signature (the JDK's own
  EdDSA, no new library) over the jar's SHA-256, checked against the public key in `Updater.PUBLIC_KEY`. The jar's
  own fabric.mod.json must be `blcosmetics` at the tag's version, so an older signed jar re-served under a newer tag
  is refused. Versions compare as dotted numbers; anything unparseable, equal or older never installs.
- **Swap.** OneClient's mod list is its database; the cluster's `mods/` entries are symlinks into its package store
  (hard links or copies on Windows), rebuilt at launch. Its launch-time sync treats a plain file at an entry's name
  with a new hash as "replaced by hand": it imports the new file and switches the old copy off. Right after the game
  exits it only imports unknown file names, so it leaves a replaced entry alone. So the updater keeps the entry's
  name, copies the verified jar beside it as a dotfile (OneClient skips those) and renames it over the entry in a
  shutdown hook. On macOS and Linux a rename replaces the link itself while the JVM keeps its open store file. On
  Windows the entry's file is the open jar and can't be replaced while the game runs, so the rename fails and
  `Updater.Swap`, extracted as a single class file, runs in its own JVM, waits for the game's PID to exit and
  renames then. OneClient stops games by PID (not by process group), so the helper outlives the game.
- **Killed games.** OneClient's stop button on Windows ends the game without shutdown hooks. The pending jar stays,
  is re-verified at the next launch and armed again.
- **The toast.** `Toasts.show(INFO, ...)`, which hops to the client thread (the updater calls it from its own).
- **Opt-out.** Auto-update (Updates) on the config page, read at launch and at shutdown. With the master switch off
  the mod makes no requests (MASTER-TOGGLE.md), so it doesn't update either.
- **Versions.** 0.2.0 is the first release with the updater; earlier jars are replaced by hand once. `tools/Sign.java`
  and `tools/release.sh` (unchanged from the Lunar mod) sign and publish a release; the coordinator runs them.
