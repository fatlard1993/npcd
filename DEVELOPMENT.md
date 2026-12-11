# Development

## Building

```
./gradlew build
```

Compiles against Pandorical's working tree as a subproject.

## How it fits together

| class | what it holds |
|---|---|
| `Npc` | the entity: a `Mannequin` that walks, turns, talks and answers clicks; its saved look, owner, clicks and program; its task queue, which a program waits behind |
| `Npcd` | the public face for other mods: the entity type, `create`/`find`/`where`/`remove`, the `INTERACT` and `LOAD` events, and keeping handles unique as NPCs load |
| `Task` | one step of a script, and the steps the mod knows |
| `Pathing` | A* over standable blocks. A mannequin is not a `Mob`, so the game's navigation is closed to it. A goal nobody can stand in, a chest, is reached by stopping beside it |
| `NpcWorker` | the NPC as Pandorical's program runner drives it, so it runs copper golem programs: walking by `Pathing`, its owner's rights, and the steps only it does, `say` |
| `Skin`, `Skins` | what an NPC wears; image skins kept under the world by SHA-1 and handed to Pandorical's `SkinApi` once per server life. An image's size is read from its PNG header before it is decoded, so a small file claiming a huge size is never given the memory it asks for |
| `SkinFetch` | the one GET for a skin URL: the host resolved once, every address held off private, loopback, link-local, carrier-grade NAT, multicast and reserved ranges, and the socket connected to the checked address, so a name cannot answer one address for the check and another for the connect. TLS still checks the URL's name. Redirects are refused |
| `NpcIndex` | every NPC by handle, loaded or not, on the overworld: uniqueness, last-seen places, per-player counts |
| `Access` | who may make and direct NPCs: ops, a granted attachment, or the `npcd-justfatlard:create` node |
| `NpcCommands` | `/npc` |
| `quests.Quests`, `quests.VillageQuestsLink` | errands offered through Village Quests' `QuestGivers` API. `Npc` keeps its errands as plain data, saved with or without that mod; only `VillageQuestsLink` names its types, and `Quests` makes it once `village-quests-justfatlard` is known to be loaded |

`Npc` adds no synced data, which is what lets Pandorical run a plain mannequin in its place on the client (`EntityRegistration.base(MANNEQUIN)`) and send vanilla clients a mannequin. The skin reaches every client as the mannequin's profile. An image skin's profile carries a UUID made from the image's hash, and Pandorical's `PlayerSkinRenderCache.lookup` hook dresses that UUID. The image is sent before the profile is set, because a client looks a profile up once when it arrives.

`MannequinAccess` reaches the mannequin's private `setHideDescription`, to take the "NPC" line from under the name.

## The API for other mods

`justfatlard.npcd.Npcd` makes and finds NPCs, and has two events. `Npc` is the NPC itself. `Task` is one step of what it does.

```java
Npc guide = Npcd.create(level, pos, 0F, "guide", null);
guide.setShownName(Component.literal("The Guide"));
guide.setSkin(new Skin.OfPlayer("Notch"));
guide.setModel(Identifier.parse("mymod:wizard"), null, 1F);

guide.then(Task.walk(door));
guide.then(Task.say(Component.literal("This way.")))
    .thenRun(() -> openTheDoor());

Npcd.INTERACT.register((npc, player) -> {
    if (!npc.getHandle().equals("guide")) return InteractionResult.PASS;
    npc.now(Task.lookAt(player));
    return InteractionResult.SUCCESS;
});
```

- **`now(task)`** drops what it was doing and does this. **`then(task)`** queues it. Both return a `CompletableFuture<Boolean>`: `true` when the task finished, `false` when it failed or was dropped (`task.wasDropped()` tells which).
- **`Task.call(npc -> ...)`** runs your own code at its place in the queue. Extend `Task` for something that takes time: `start`, `tick` until `DONE` or `FAILED`, and `stop` if it is dropped.
- **`Npcd.INTERACT`** hears a right-click before the NPC's own clicks do. Return anything but `PASS` to answer it yourself. After it come the program's `on click` lines, if one matches what the player holds, then the clicks set by command.
- **`Skins.fromBytes(server, png, slim)`** keeps a skin image a mod ships in its jar, checked as an uploaded one is, for `npc.setSkin(...)`: PvP Dimensions' demo guides wear their mod's this way.
- **`Npcd.LOAD`** hears an NPC come into the world, made or loaded with its chunk. Its queue is empty then, so this is where a mod picks a script back up.
- **`Npcd.find(server, handle)`** gives a loaded NPC. **`Npcd.where(server, handle)`** says where any NPC is or was last seen.

Compile against it with `compileOnly`, and depend on `npcd-justfatlard` in your `fabric.mod.json`.

## Village Quests

Village Quests is a soft dependency: `settings.gradle` takes `../village-quests` in as a subproject, as Fletch Craft does, so it compiles here and its gametests load it. A click goes to `Npcd.INTERACT` first, then to Village Quests when it has something to say (an errand to offer, or one the player carries for or to this NPC), then to the program's `on click` and the clicks set by command. An NPC removed for good calls off the errands from it and to it.

## Tests

```
xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest -Ptest.level=full
```

The smoke test, and `NpcBehaviour`, which lays a floor in the sky and holds an NPC to the readme. It walks round a wall, a dropped task is told apart from a failed one, a click is answered, a handle cannot be had twice, a blow does not hurt it, and a player's skin becomes its profile. `SkinSafety` holds the skin fetcher's address check to every range it refuses, written every way Java lets an address be written, and its image check to refusing anything but a 64x64 PNG, a header that claims a huge size refused before a pixel is decoded. It needs no world and goes out on no network. `GivesQuests` sets errands on two NPCs by command and plays them through Village Quests on the dialog screen: a fetch offered, handed in and rewarded, the next errand a word passed to the other NPC, and a click left to the NPC's own answers once both are done.

## What to check by hand

- An image skin shows on a Pandorical client that joins after the NPC is already in view.
- `model ... wearing skin` draws the image skin on a model.
- A vanilla client sees a mannequin that walks.
