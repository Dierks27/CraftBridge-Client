# CraftBridge Client

An **optional** client mod for servers running the [CraftBridge](https://github.com/Dierks27/CraftBridge)
Paper plugin. It exists to remove one ceiling, and it does little else.

At a Linked Workbench the plugin shows JEI what is in nearby storage by writing item stacks
into the 36 free slots of the open crafting menu, because that is where JEI looks when it
decides whether a recipe's [+] is available. That works, and it caps out at **36 item types**.
A real base has hundreds. With this mod installed the counts are sent to the client directly,
so the [+] sees everything in range — and the plugin skips the phantom slots entirely for you,
because you no longer need them.

**Without a CraftBridge server, the mod is inert.** It says hello once after joining; if nothing
answers, it stays dormant for the whole session and JEI behaves as it does with the mod
uninstalled, with one exception on Fabric: recipe updates that reach the client within a second
of the one before are answered by JEI together, with one restart instead of one each (see
Notes). The unicorn's horn (below) does not need CraftBridge either, only a unicorn and its
resource pack. It has no items, no blocks, no keybinds of its own and no config.

## Requirements

| | Minecraft 26.2 | Minecraft 26.3 |
|---|---|---|
| Fabric | loader 0.19.5+, Fabric API 0.160.0+26.2 | loader 0.19.5+, Fabric API 0.161.0+26.3 |
| NeoForge | 26.2.0.82+ | 26.3.0.16-beta+ |
| JEI | 30.32.0.209 | 31.7.0.34 |
| Side | **Client only.** Do not put it on the server. | |
| Server | CraftBridge 0.14+ (link protocol 3); 0.20+ for custom items' real recipes in JEI | CraftBridge 0.14+ on Paper 26.3 (link protocol 3); 0.20+ likewise |

Every target is built from the same sources; download the jar whose name matches your
Minecraft version and loader, e.g. `craftbridge-client-26.3-fabric-0.7.0.jar`.

## What it does

* **Shows you your storage.** A panel down the left of the crafting screen lists every item
  type in range with its count, most numerous first. This is the surface the phantom slots
  used to be, without their 36-type ceiling.
* **At a Combo Chest too.** Opening a Combo Chest shows the same panel beside its terminal
  GUI, over the containers the terminal reads; the terminal itself looks and works as before.
* **Click to take.** Left-click takes a stack to the cursor, right-click takes half a stack,
  shift-click takes as many as fit into your inventory — the same rules as a phantom slot,
  because the server runs both through the same code. The mod moves no items itself: it names
  the item and the click, and the server decides the amount from what is really in range.
* **Keeps it current.** On opening a Linked Workbench the server sends a snapshot of every
  item type in range, then small deltas as things change. Each message carries a sequence
  number, so a dropped or reordered one is noticed rather than quietly leaving the view lying
  about counts; the mod asks for a fresh snapshot instead.
* **Never leaves you with less.** The server keeps your phantom slots until the panel has
  actually drawn a frame — not when the snapshot arrives, but when it is on the screen. A mod
  that cannot show you anything therefore falls back to the server's own view rather than to
  nothing at all.
* **Fills the grid through the server.** JEI's [+] sends the plugin the *name of the recipe*
  and nothing else. The mod never moves an item itself and never tells the server what it has:
  the server holds the inventory, does its own permission and reach checks, and decides what
  may be taken and from where. A modified client gets nothing it could not get by clicking.
* **Choose how many.** At a Linked Workbench, JEI's [+] for a crafting recipe takes a count:
  scroll the mouse wheel over it (shift: steps of 8) and its tooltip shows "Crafts: N"; a
  left-click then fills the grid for that many. Right-click the [+] for a small prompt: type a
  number and press Craft, or pick 1, 8, 16, 64, Max (what shift-click does) or **All but one**
  (as many as possible while every chest slot an ingredient comes from keeps one of it). The
  server fills the grid for at most that many — bounded by what is in range and by stack
  sizes — and says so in chat when it cannot. Without a CraftBridge session the [+] is JEI's
  own and none of this applies.
* **Middle-click to sort.** In a chest, barrel or shulker box screen, middle-click (your
  pick-block binding) over the container's slots sorts the container; over your own slots it
  sorts your main rows. The server does the sorting, by the same rules as `/sort`, and only
  when it has said it will (a flag in its hello: sorting on, `craftbridge.sort`, and the
  "Middle-click sort" toggle in `/sort settings`, which is on by default). Anywhere else, or
  in creative (where middle-click copies a stack), or with an item on the cursor, the click is
  left alone. Another sorting mod that also uses middle-click will not fire while this is on;
  turn the toggle off in `/sort settings` to give the click back to it.
* **Shows the server's custom items.** A plugin's custom item is a vanilla item carrying plugin
  data, not a registry entry of its own, so JEI has no tile for it and no way to look its
  recipes up. The server sends a catalog of them and the mod registers each as a JEI subtype,
  drawn the way you see the item (with the resource pack's picture when your pack loaded) and
  found by name in JEI's search. This includes items no recipe makes, when their plugin lists
  them (crops, seeds).
* **Shows their real recipes.** On a CraftBridge 0.20+ server, JEI's recipe pages show the
  ingredients a recipe really takes: a Brownie is made of Batter and Chocolate, not of the bone
  meal and bricks those are built on, and Fried Chicken is cooked from Breaded Chicken. This
  covers crafting, furnace, smoker, blast furnace and campfire recipes, in JEI's own categories,
  and "show recipe" / "show uses" work from a tile and from the item in your hand, with or
  without the pack's picture on it. On NeoForge, which a Paper server cannot sync recipes to,
  these are the server recipes JEI shows.
* **Puts the unicorn's horn on its head.** HomeCraftManagement's unicorn is a horse in a painted
  coat with an item display for a horn. The server cannot see how a client moves the horse's head,
  so its horn wiggles beside the head when the horse walks, eats or rears. The mod draws the horn
  as part of the head instead, on every unicorn in sight, with the model the server's pack has
  for it.

## Not in scope

No client-side inventory manipulation, no automation, no rendering changes beyond the storage
panel and the unicorn's horn, no replacement for the server's own permission checks. If the
server says no, the answer is no.

## Building

```
./gradlew build                    # Minecraft 26.2, the default (mcTarget in gradle.properties)
./gradlew build -PmcTarget=26.3    # Minecraft 26.3
```

Jars land in `fabric/build/libs/` and `neoforge/build/libs/`, named after their Minecraft
version, so both targets' jars can sit side by side. CI builds every target on each push.

Each target's Minecraft, JEI, Fabric and NeoForge versions are pinned in
`versions/<minecraft>.properties`; everything else is shared. Adding a Minecraft version means
adding a file there and a matrix entry in `.github/workflows/build.yml`.

`./gradlew build` also runs the tests in `common/src/test/java` (through the Fabric module):
the wire protocol, the item identity rules, the recipe building against the game's own item
and recipe classes, and the horn's place on the game's own horse models, for whichever Minecraft
the build targets.

## Layout

```
versions/  per-Minecraft dependency versions, one .properties file per target
common/    shared sources and tests, compiled by both loader modules (not a Gradle project of its own)
fabric/    Fabric entry point and metadata
neoforge/  NeoForge entry point and metadata
```

There is deliberately no Architectury layer. Minecraft ships unobfuscated from the 1.21.11
snapshots onwards, so both loaders build against the same real names: one copy of the shared
code compiles unchanged on either side, and each loader module simply adds
`common/src/main/java` to its own source set. (This is also why the Fabric module declares no
`mappings` dependency — there are no mappings left to apply.)

`common/src/main/java/com/dierks/craftbridge/link/` is **the same code as the plugin's own
`link` package**, copied rather than shared (`LinkProtocol`, `ItemIdentity`, `SnapshotTracker`,
`VarInts`). It is the wire contract: pure framing, no
Minecraft and no Bukkit, so both sides can be sure they agree. Every payload starts with a
protocol version, and a mismatched pair refuses to talk rather than misreading each other:
this release speaks version 3, and on a server that speaks 2 (CraftBridge 0.13) the mod stays
dormant, the log says why, and the server or the mod says so once in chat.
When you change it, change it in both repositories and release them together.

What 0.5.0 adds needed no new version: the recipes come on a channel of their own
(`craftbridge:recipes`), which a server only sends to a mod that listens on it and a mod only
expects from a server whose hello carries the `FLAG_RECIPES` bit; and the rules for telling
custom items apart ride in a per-entry field of the catalog that was always there. So 0.5.0 on
a CraftBridge before 0.20 behaves as 0.4.0 did (and drops any recipes it had stored for that
server), and 0.4.0 on CraftBridge 0.20 is simply not sent the new message.

The two copies of `LinkProtocol` are identical today but for one import line, because the
plugin still keeps `VarInts` beside its JEI code; it moves next to `link` there so the copies
can be diffed byte for byte. `ItemIdentity` is identical outright. Their tests are shared the
same way (`common/src/test/java/.../link/`), and pin every payload's bytes.

The loader-specific classes do two things each: register the payload types, and pass the
connection's join/leave/tick events to `CraftBridgeClient`. (The horn has a small class of its own
on each loader, for that loader's rendering events.) Everything the mod actually does
is in `common/`.

## Notes

* **How the [+] learns about the mouse.** JEI's API has no hook for its transfer button's
  input, but it does call a transfer error's `showError` while the pointer is on the button.
  So for a recipe CraftBridge can fill, the handler answers with a *cosmetic* error that blocks
  nothing and draws no highlight: it keeps the button active, adds the count to its tooltip,
  and records which recipe's button is under the pointer and where. The mod's own screen mouse
  hooks, which see a click or a scroll before JEI's recipe screen does, act only when the
  pointer is exactly where that button was drawn a moment ago.

* **How the horn is drawn.** `client/worn/` holds it. A `WornPiece` says what is worn for it to be
  drawn (an equipment asset), which item model it is, which model part it is fixed to and where it
  sits on that part; a `WornPieceLayer` on the entity's renderer draws it there, after walking the
  model from its root down to the part, so it has every animation the head has. The layer goes on
  through Fabric API's `LivingEntityRenderLayerRegistrationCallback` or NeoForge's
  `EntityRenderersEvent.AddLayers`. The server's own display is recognised by its item model and by
  riding a unicorn (or standing within a block of one, as it does for a moment when the server
  moves the horse), and is emptied out of the gathered picture: Fabric API's
  `LevelExtractionEvents.END_EXTRACTION`, NeoForge's `RegisterRenderStateModifiersEvent`. There is no
  mixin. The horn's place on the head is HomeCraftManagement's default place for the display
  (`unicorn.horn_forward: 1.1`, `horn_up: 0.64`) worked back through the horse's model, and a test
  checks the two against each other on the game's own model; changing those two settings, or
  `unicorn.horn: false`, only affects players without the mod. Another piece on another entity is
  another `WornPiece` with a layer on that entity's renderer.
* **How custom items reach JEI.** JEI decides its item list and its subtypes when it loads its
  plugins, and on joining it does that before the server has answered the hello, so before the
  catalog has arrived. The catalog is written to `config/craftbridge-client/<server>.catalog`
  as it arrives and read back whenever JEI loads its plugins. When a catalog arrives that lists
  items JEI was not given, or gives one another name, lore or model, or no longer lists one JEI
  has, the mod restarts JEI a couple of seconds later (not while JEI's
  recipe screen is open) so they get their tiles without a rejoin. That restart uses JEI's
  internal `restartJei` hook, because JEI's API has none; on JEI 30 (Minecraft 26.2), which has
  no such hook, it runs JEI's own answer to a recipe update, a plain stop and start. If it ever
  fails, the log says so and a rejoin does the same job. On Fabric the results of the server's
  own recipes are used as
  well: they arrive with the recipes, so a recipe an admin saves mid-session brings its custom
  item along. A resource reload (F3+T) does not help: it rebuilds JEI's ingredient filter
  without re-running its plugins, so the catalog is not re-read.
* **One JEI restart for a burst of recipe updates, or none (Fabric).** JEI on Fabric stops and
  starts itself inside the packet handler for every `ClientboundUpdateRecipesPacket`, and a Paper
  server sends one to everybody each time any plugin adds or removes one recipe: a plugin reload
  was a couple of hundred JEI restarts in a row. JEI 31 also drops the recipes the server synced
  whenever such an update comes without a fresh `fabric:recipe_sync`, and then shows the client's
  built-in recipes. JEI's mixin calls the invoker of its own event,
  `JeiLifecycleEvents.AFTER_RECIPES_UPDATED`; the mod puts a gate in that invoker's place
  (`JeiRecipeUpdateGate`, by reflection, since neither JEI's event nor Fabric API's invoker field
  is API). While JEI is not up the gate runs JEI's invoker at once: that is the update JEI starts
  on when joining. On a CraftBridge server (it answered the hello) it holds every update, and
  `RestartPlan` answers the burst from the client tick once it has been quiet for a second: one
  restart if a recipe sync brought other recipes than JEI read
  (`SyncedRecipes.contentFingerprint`, by what the recipes display), if the server changed what
  is in a tag (`TagContent`; a recipe only names its tags) or if the catalog or the exact
  recipes differ from what JEI loaded, none otherwise; never two for data JEI did not load the
  first time, never two
  within five seconds, never from inside a restart, and after ten seconds of updates that never
  pause it decides anyway. On any other server, or one whose hellos all went unanswered, the
  first update of a burst runs JEI's invoker at once, as without the mod, and only the updates
  that follow within a second are held and answered with one run of it. While the hello is
  still out, an update no recipe sync came with waits for the answer (ten seconds at most); the
  sync and update a server sends on a join go straight to JEI. If JEI is found showing
  the client's built-in recipes on a CraftBridge server while Fabric API still holds the synced
  ones, they are announced to it again and it is restarted once. If the gate cannot be installed
  the log says so once and JEI is left exactly as it is without the mod.
* **How a custom item is told apart.** JEI asks, for a stack in its list, in a recipe slot or in
  your hand, what sets it apart from a plain one of its item (`CatalogSubtypes`, rules in the
  shared `link/ItemIdentity`). In order: the plugin-data key the server said names the item,
  when the stack carries one; else its custom name; else, where the server said so for that
  item, its custom data alone, so the resource pack's model on a held food does not make it a
  different item from its tile; else every component, so items told apart by nothing but a
  texture stay apart. The server states the first and third per catalog entry. A catalog from a
  CraftBridge before 0.20 states nothing, which leaves exactly the old rule: the name, or else
  everything.
* **Custom items on an item JEI already tells apart.** JEI keeps one subtype rule per item and
  its own plugin, which loads first, has one for potions (and enchanted books, fireworks and a
  few more). A server's drinks are built on a potion, and JEI's potion rule looks only at the
  potion type, which they do not have: they would all be one ingredient. For such an item the
  mod keeps JEI's rule and lays the custom items over it (`SubtypeLayers`): a stack that is one
  of the server's custom items gets its own key, every other stack of that item is answered by
  JEI's rule as before. JEI's API cannot replace a rule, so this reaches into JEI's
  registration by reflection; a test runs it against the pinned JEI build, and if it ever stops
  working the log says so and the mod registers as it used to.
* **How the real recipes reach JEI.** Recipes synced through Fabric API go through vanilla's
  serializers, which keep a result's components and reduce an ingredient to its item type. The
  link's `craftbridge:recipes` message carries the stacks whole. Each recipe is rebuilt as a
  subclass of the vanilla recipe class it stands for (`ExactRecipes`), with the same recipe id
  and with only `display()` replaced, because that is what JEI's own crafting and cooking
  categories draw from and index by. Once JEI is up, the synced copy with the same id is hidden
  through JEI's recipe manager, so each recipe shows once. They are stored in
  `config/craftbridge-client/<server>.recipes` and read whenever JEI loads its plugins, like
  the catalog; JEI is restarted once when a different set (or a different catalog) arrives, not
  when the same one arrives again. "The same" is what the recipes show, not their bytes: a
  textured head carries a new random profile id every time its plugin builds it. A server that
  stops sending them (an older plugin, or no
  CraftBridge at all at that address) has its stored recipes dropped. One recipe the mod cannot
  read is left out and named in the log; JEI keeps the synced copy of that one.
* **The hello is sent a second after joining, not on the join tick.** A Bukkit server announces
  the channels its plugins listen on shortly after the player joins; a message sent before that
  announcement can be dropped as unknown. It is retried twice and then dropped.
* **On NeoForge the channels are registered as optional**, because the other end is a Paper
  server rather than a NeoForge one. A required payload would refuse the connection outright.
* **The panel needs elbow room**: it keeps to the space left of the crafting window and of an
  open recipe book (JEI says where they are), narrows to fit, and is skipped rather than drawn
  over either when there is no room for at least three columns. Without JEI running it falls
  back to needing a screen 420 scaled pixels wide. Whenever it cannot be shown, the server is
  told, and the phantom slots come back. The mouse wheel scrolls it when there are more item
  types than fit.
