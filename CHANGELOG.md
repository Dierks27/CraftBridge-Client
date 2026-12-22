# Changelog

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
