# Changelog

## 0.7.0

Works with every CraftBridge the mod worked with before; nothing in the link changed. The skirts need
HomeCraftManagement 0.70.0 or newer on the server.

### Added

* **The princess dresses have real skirts.** HomeCraftManagement paints a dress on the shape of
  armour, which makes its skirt a pair of trousers. The mod now draws a flared, layered skirt over
  it, with a waistband and a bow, hung from the player's own body: it turns, leans and sneaks with
  it, swings and gives way with every step, and lies over the lap on a unicorn, in a boat or on a
  seat. In the water, in the air and in bed it is pressed flatter. On every player you can see, on
  mannequins (the figure in the Wardrobe's mirror) and on the figure in your inventory; not in
  first person, and not on the invisible.
* It is recognised from what the client already has: worn armour on the chest or the legs with the
  equipment asset `hcm:dress_<name>`, alone or together with wings (`hcm:dress_<name>__<wings>`),
  and the item models `hcm:skirt_<name>`, `hcm:skirt_<name>_seated` and `hcm:skirt_<name>_waist` of
  the server's resource pack. A pack without them changes nothing. Real leggings worn under a dress
  show below its skirt.
* Somebody in a skirt is drawn taking smaller steps, a little over a third of the game's own (it
  swings a runner's legs 80 degrees, which no skirt covers), the Wardrobe's wings are spread wide
  over the skirt instead of hanging through it, and a cape is held out. Only the picture changes,
  not how anybody moves.
* As with the horn there is no mixin, and it cannot take anything else down with it: if anything it
  needs is missing or fails, the skirts are switched off for the rest of the game with one line in
  the log (`no longer draws the dresses' skirts itself`) and the painted dress is what is seen.
* On Fabric and on NeoForge, Minecraft 26.2 and 26.3.
* Known: on Fabric the figure in the inventory keeps the game's own wing angle, so its wings hang
  close to the skirt. A real elytra worn over a dress's leggings is left as the game draws it. With a
  shader pack that draws entity shadows (Iris on Fabric), the shadow of somebody running in a skirt
  still takes the game's long steps, so its feet reach out from under the skirt.

## 0.6.0

Works with every CraftBridge the mod worked with before; nothing in the link changed.

### Added

* **A unicorn's horn sits on the horse's head.** HomeCraftManagement's unicorn is a white horse in
  a painted coat, and its horn is an item display that the server moves along with the body. The
  horse's head is animated by each client (it nods as it walks, goes down to eat, comes up when
  it rears, looks about), so the server's horn wiggled and floated beside it. The mod now draws the
  horn as part of the head, for your own unicorn and for everyone else's, and leaves the server's
  own horn out of the picture. A standing horse looks as it did before.
* It is recognised from what the client already has: a horse whose body armour uses the equipment
  asset `hcm:unicorn`, and the item model `hcm:unicorn_horn` of the server's resource pack. The
  server needs no update and is not told. Without the pack nothing changes, and any other horse,
  horn display or item display is left alone. An invisible unicorn has no visible horn.
* It cannot take anything else down with it: there is no mixin, only the loader's own rendering
  events, and the server's horn is left out only once the mod has drawn one. If anything it needs
  is missing or fails, it switches itself off for the rest of the game with one line in the log
  (`no longer draws the unicorn's horn itself`) and the server's horn is shown as before.
* On Fabric and on NeoForge, Minecraft 26.2 and 26.3.
* Known: with a shader pack that draws entity shadows (Iris on Fabric), the server's horn can still
  cast a small second shadow while the head is down or up.

## 0.5.2

Works with every CraftBridge the mod worked with before; nothing in the link changed.

### Fixed

* **A plugin reload on the server froze the game for most of a minute (Fabric).** JEI stops and
  starts itself, inside the packet handler, for every recipe update the server sends, and a Paper
  server sends one to every player each time any plugin adds or removes a single recipe. A reload
  that re-registers a hundred recipes was about two hundred JEI restarts in a row. The restarts
  were JEI's own, not the mod's; the mod now stands in front of them. On a CraftBridge server
  (one that answered the hello) recipe updates are held, and when they have been quiet for a
  second the whole burst is answered once: with one JEI restart if the server synced other
  recipes than JEI has or sent a different catalog or different recipes, and with none if
  nothing JEI shows changed (the log then says `N recipe update(s) from the server changed
  nothing JEI shows`).
* **The same storm on a server that has not answered the hello.** A reload in the first seconds
  after joining, or on a server whose answer never arrives, froze the game the same way. On a
  server that is not known to be a CraftBridge server, the first update of a burst goes to JEI at
  once, exactly as without the mod, and the updates that follow within a second are held and
  answered with one run of JEI's own handler: two restarts where there were two hundred, and no
  change at all for a server that sends one update at a time. While the hello is still out (up
  to ten seconds after joining), an update that no recipe sync came with waits for the answer,
  so a reload right after joining a CraftBridge server never reaches the handler that would drop
  its recipes. The sync and the recipe update a server sends on a join go straight to JEI, as
  before.
* **A server that sends its recipes again unchanged no longer restarts JEI.** A recipe sync that
  came with a recipe update always restarted JEI, whatever was in it, and a server that syncs
  again whenever its recipes may have changed mostly sends the ones JEI already has. The synced
  recipes are now compared with the ones JEI read
  when it last started, by what they display (in any order, a textured head by its texture and
  not its random profile id), and the same recipes again restart nothing; the log says `it
  synced its recipes again, with the same content`. Where the comparison cannot be made, the
  sync counts as new and costs the one restart it cost before.
* **After such a reload JEI had lost the server's recipes and said "This Paper server does not
  provide recipes to JEI" (JEI 31, Minecraft 26.3).** JEI 31 drops the synced recipes whenever a
  recipe update arrives without a fresh recipe sync, which every one of those updates does, and
  CraftBridge up to 0.20.1 does not sync again after another plugin's reload. Because held updates
  no longer reach JEI's handler on a CraftBridge server, it no longer drops them. Where it has
  dropped them all the same (the gate could not be installed for a while, or the hello was
  answered only after it had been given up on), the mod hands JEI the synced recipes Fabric API
  still holds and restarts it once.
* **A changed item tag shows after a reload.** Recipes only name a tag, so a data pack edit that
  puts another item in one leaves the recipes as they were. The mod compares what is in the
  item, block and fluid tags as well, and restarts JEI once when a recipe update comes after a
  change to them (`/minecraft:reload`).
* **JEI kept the old tile of a custom item whose name, lore or model changed**, and the tile of
  one the server had taken away, when nothing else had changed with it. A catalog now counts as
  the one JEI has only when every item in it looks the same and none is gone. A head's random
  profile id and a plugin's own data on an item do not count: nobody sees them.
* **JEI restarted for recipes that had not changed.** Recipe sets were compared by their bytes. A
  textured head (a mailbox, a Personal Computer) gets a new random profile id every time its
  plugin builds it, and a server lists its recipes in whatever order its map has them, so after a
  plugin reload the same recipes arrived as other bytes. They are now compared by what they show:
  a head by its texture and everything else on the stack, in any order.
* **A restart that did not help is not repeated.** If JEI was restarted for a catalog or a set of
  recipes and still does not have it, the same data arriving again no longer restarts it again.
  Data JEI did load, that was replaced and later comes back, is loaded again.
  Two restarts by the mod are at least five seconds apart.
* **On Minecraft 26.2 the mod's own JEI restart never worked.** It called `restartJei`, which JEI
  30 does not have, so a new custom item waited for a rejoin there (the log said "could not
  restart JEI"). On JEI 30 the mod now restarts JEI the way JEI 30 does itself on a recipe update,
  a plain stop and start.

### Changed

* **The self-check is logged once JEI has been up for a few seconds**, not during every start, and
  once for several starts in a row. The stored catalog is read once per JEI start instead of
  twice.

### Known

* While the updates are held, a restart that is owed waits until JEI's recipe screen is closed,
  as the mod's own restarts always have. That now also holds for JEI's own answer on a server
  without CraftBridge.
* On a CraftBridge server JEI answers a recipe update about a second after the last one, not at
  once.
* On a server without CraftBridge the mod is no longer entirely out of JEI's way: recipe updates
  that come within a second of the one before are answered together, about a second after the
  last. And in the first ten seconds after joining, while the mod is still asking whether the
  server has CraftBridge, a recipe update that no recipe sync came with (not the one JEI starts
  on) is held until the server answers or the mod gives up asking.
* On a server that never answers the hello (no CraftBridge, or its channel never reaches the
  client), JEI 31 still drops the synced recipes when an update comes without a sync: that is
  JEI's own rule, and there it is left to JEI.
* If a server really changes its recipes and never syncs them again, JEI goes on showing the set
  it last synced. The exact recipes from the link are current either way.
* The gate leans on JEI's lifecycle event and on the field Fabric API keeps an event's invoker in;
  neither is API. If one of them moves, the mod says so once in the log and JEI behaves as it does
  without the mod, restarts included. A test runs the swap against the pinned JEI and Fabric API.
* NeoForge: recipe updates are not held there; how JEI on NeoForge answers them was not looked
  at. What the mod shares between the loaders applies there too: recipes compared by what they
  show, a restart that did not help not repeated, the self-check a moment later.

## 0.5.1

### Fixed

* **0.5.0 emptied JEI of the server's recipes on Fabric.** Its exact recipes went into JEI under
  the same ids as the plain copies that arrive through Fabric's recipe sync. JEI treats two
  recipes with one id as one and shows only the first, which was the plain copy; the mod then hid
  the plain copies, so pressing R or U on a custom item found nothing. The exact recipes now have
  ids of their own (the server's, plus `/craftbridge_exact`), and the [+] button still sends the
  server its own id.
* **A plain copy is hidden only when JEI is seen to show the exact one.** After hiding, the mod
  looks for every exact recipe again and, if one is gone, shows the plain copies again. The worst
  case is what 0.4.0 showed.

### New

* **The log says what JEI shows, not what it was asked to show.** Each time JEI starts, a few
  `CraftBridge self-check` lines count the custom items that have a tile, the exact recipes JEI
  returns, and the items R and U find nothing for. An empty file
  `config/craftbridge-client/selfcheck-detail` adds every custom item's recipes and uses.

### Known

* JEI lists a custom item as an input of vanilla recipes that take its base item (Strawberry Jam,
  built on a honey bottle, under Honey Block). Vanilla's recipes name an item type, and JEI
  matches every kind of that item on purpose; its API gives a plugin no way to take one out.

### Build

* The 26.3 target compiles against JEI 31.17.0.109 (was 31.7.0.34).

## 0.5.0

**For the new JEI pages the server needs CraftBridge 0.20.0.** The link is still protocol version
3: this mod works with CraftBridge 0.14 to 0.19 exactly as 0.4.0 did, and 0.4.0 keeps working on
0.20.

### New

* **Real ingredients in JEI.** Recipes for the server's custom items show what they really take:
  a Brownie is Batter and Chocolate, not bone meal and bricks; Fried Chicken is cooked from
  Breaded Chicken, not a rabbit hide. Crafting, furnace, smoker, blast furnace and campfire
  recipes, in JEI's own categories, each shown once.
* **Recipes on NeoForge.** A Paper server cannot sync its recipes to a NeoForge client; with
  CraftBridge 0.20 the server's own recipes now show there too.
* **Tiles look like the item in your hand.** A custom item's tile, and the item in every recipe
  slot, is drawn with the resource pack's picture when your pack loaded and as the plain item
  when it did not.
* **Show recipe / show uses from your hand.** A held custom item matches its tile whether or not
  it has the pack's picture on it, has been renamed, or carries other data. Named items and
  textured heads are matched as before.
* **Items with no recipe get a tile** when their plugin lists them (crops, seeds).

### Fixed

* Custom items built on a potion (a server's drinks) were one JEI ingredient, sharing a tile and
  each other's recipes, and JEI logged "An interpreter is already registered" for the potion.
  Each is its own item now, and vanilla potions are told apart by JEI's own rule as before.

### Changed

* JEI restarts itself once when the server's recipes or item rules differ from what it loaded,
  as it already did for new custom items; not when the same ones arrive again.
* The build runs unit tests now (`./gradlew build`).

## 0.4.0

**Needs CraftBridge 0.14.0 on the server.** The link is now protocol version 3. On a 0.13 server
the mod says so once in chat and stays out of the way (phantom slots keep working).

### New

* **Choose how many to craft.** Over JEI's [+], scroll the mouse wheel to pick a count (shift
  steps by 8); the tooltip shows it and the next left-click fills the grid for that many. Right-click
  [+] to type a number or pick 1, 8, 16, 64, Max or **All but one**, which leaves one of every
  ingredient in storage.
* **Middle-click sort.** Middle-click (your pick-block button) over a container or your inventory
  sorts it, when the server allows it and you have it on in `/sort settings`. Not in creative.
* **Storage panel at the Combo Chest.** The panel now also appears beside an open Combo Chest.
* **Custom items show up in JEI right away.** A new custom item gets its JEI tile without
  rejoining: JEI restarts itself when the server's catalog brings new items, and on Fabric the
  items are also read from the server's synced recipes, so they no longer land on the base item's
  page (the "Sweet Berry Soup under beetroot soup" case).

### Fixed

* Clicking the storage panel with an item on the cursor could drop that item on the ground.
* Middle and side mouse buttons acted as a left-click on the panel.
* The panel lost its link after one unreadable message, and a hidden panel could leave the player
  with neither panel nor phantom slots.
* The panel scrolls now (mouse wheel) instead of cutting off item types, and keeps clear of an open
  recipe book.
* [+] was red when nothing was in range even if the player's own inventory had everything, counted
  worn armour and the offhand, and ignored damaged, enchanted or renamed items that the server
  would accept.
* NeoForge: in singleplayer or LAN, the integrated server handled the client's own hello.
* Better log lines for what the item catalog holds, and one bad entry no longer drops the rest.

## 0.3.0

**Minecraft 26.3 support.** The mod now builds for Minecraft 26.2 and 26.3 from the same
sources, on both loaders: four jars, named `craftbridge-client-<minecraft>-<loader>-0.3.0.jar`.

| Target | NeoForge | Fabric Loader | Fabric API | JEI |
|---|---|---|---|---|
| Minecraft 26.3 | 26.3.0.16-beta | 0.19.5 | 0.161.0+26.3 | 31.7.0.34 |
| Minecraft 26.2 | 26.2.0.82 | 0.19.5 | 0.160.0+26.2 | 30.32.0.209 |

* The 26.2 jars are unchanged in behavior and remain the ones for the live server until the
  switch. Build a target with `./gradlew build -PmcTarget=26.2` (the default) or
  `-PmcTarget=26.3`; its versions are pinned in `versions/<minecraft>.properties`.
* Right-click on the storage panel (take half a stack) now names the button through
  `InputConstants.MOUSE_BUTTON_RIGHT` rather than the literal `1`. Minecraft 26.3 replaced
  GLFW with SDL3 for input, and a hard-coded GLFW button number is not safe across that.
* The NeoForge jar now declares an upper bound on Minecraft (`[26.2,26.3)` / `[26.3,26.4)`),
  so a jar built for one version refuses to load on the next instead of failing at runtime.
  The Fabric jar already did (`~26.2`).
* No protocol changes. The client link is still v2 on `craftbridge:hello`. JEI 31.7's
  recipe-transfer channels and payloads, and Fabric API 0.161's `fabric:recipe_sync` payload,
  are identical to their 26.2 counterparts, so the CraftBridge 0.13 server plugin needs no
  update for 26.3 clients.
