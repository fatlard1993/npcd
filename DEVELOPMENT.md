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
| `Skin`, `Skins` | what an NPC wears; image skins kept under the world by SHA-1 and handed to Pandorical's `SkinApi` once per server life |
| `NpcIndex` | every NPC by handle, loaded or not, on the overworld: uniqueness, last-seen places, per-player counts |
| `Access` | who may make and direct NPCs: ops, a granted attachment, or the `npcd-justfatlard:create` node |
| `NpcCommands` | `/npc` |

`Npc` adds no synced data, which is what lets Pandorical run a plain mannequin in its place on the client (`EntityRegistration.base(MANNEQUIN)`) and send vanilla clients a mannequin. The skin reaches every client as the mannequin's profile. An image skin's profile carries a UUID made from the image's hash, and Pandorical's `PlayerSkinRenderCache.lookup` hook dresses that UUID. The image is sent before the profile is set, because a client looks a profile up once when it arrives.

`MannequinAccess` reaches the mannequin's private `setHideDescription`, to take the "NPC" line from under the name.

## Tests

```
xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest -Ptest.level=full
```

The smoke test, and `NpcBehaviour`, which lays a floor in the sky and holds an NPC to the readme. It walks round a wall, a dropped task is told apart from a failed one, a click is answered, a handle cannot be had twice, a blow does not hurt it, and a player's skin becomes its profile.

## What to check by hand

- An image skin shows on a Pandorical client that joins after the NPC is already in view.
- `model ... wearing skin` draws the image skin on a model.
- A vanilla client sees a mannequin that walks.
