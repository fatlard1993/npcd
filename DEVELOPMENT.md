# Development

## Building

```
./gradlew build
```

Compiles against Pandorical's working tree as a subproject, and against PvP Dimensions' built jar (`mc-build pvp-dimensions` first), `compileOnly`, for hide in the crowd.

## How it fits together

The NPCs are Pandorical's (`justfatlard.pandorical.npc`, through `PandoricalApi.npcs()`): the entity, its tasks, walking, programs, skins and handles. This mod is what an op uses to make and script them in game.

| class | what it holds |
|---|---|
| `NpcCommands` | `/npc` |
| `Access` | who may make and direct NPCs: ops, a granted attachment, or the `npcd-justfatlard:create` node |
| `Scripts` | what a click says or runs, and the errands an NPC offers, kept on it as persistent attachments; the click listener that answers an errand first, then the NPC's program, then its clicks; and taking back the clicks and errands an NPC saved by npcd 0.1 kept, which Pandorical holds raw until this asks |
| `SkinSources` | where image skins come from: `config/npcd/skins/<name>.png`, or a URL. Both hand the bytes to Pandorical's `NpcSkins`, which checks and keeps them |
| `SkinFetch` | the one GET for a skin URL: the host resolved once, every address held off private, loopback, link-local, carrier-grade NAT, multicast and reserved ranges, and the socket connected to the checked address, so a name cannot answer one address for the check and another for the connect. TLS still checks the URL's name. Redirects are refused |
| `crowd.HideInTheCrowd` | hide in the crowd, a game of PvP Dimensions declared as its `pvp-dimensions-game` entrypoint and so loaded only beside it: rounds, who hides next, strikes, the hider's bell, and hits heard through `AttackEntityCallback` before any damage |
| `crowd.Crowd` | one arena's crowd of NPCs: made up to the setting's size, wandering the middle, nameless, each wearing the hider's profile set as a data component rather than a `Skin`, so it draws as the hider does whatever dressed them |
| `quests.Quests`, `quests.VillageQuestsLink` | errands offered through Village Quests' `QuestGivers` API. Only `VillageQuestsLink` names its types, and `Quests` makes it once `village-quests-justfatlard` is known to be loaded |

## Village Quests

Village Quests is a soft dependency: `settings.gradle` takes `../village-quests` in as a subproject, as Fletch Craft does, so it compiles here and its gametests load it. A click goes to Pandorical's interact listeners; this mod's answers it with an errand when Village Quests has something to say (one to offer, or one the player carries for or to this NPC), then the program's `on click`, then the clicks set by command. An NPC removed for good calls off the errands from it and to it.

## Tests

```
xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest -Ptest.level=full
```

The smoke test, and `NpcBehaviour`, which lays a floor in the sky and holds an NPC made by this mod's commands and Pandorical's API to the readme. It walks round a wall, a dropped task is told apart from a failed one, a click is answered, a handle cannot be had twice, a blow does not hurt it, and a player's skin becomes its profile. `SkinSafety` holds the skin fetcher's address check to every range it refuses, written every way Java lets an address be written, and its image check to refusing anything but a 64x64 PNG, a header that claims a huge size refused before a pixel is decoded. It needs no world and goes out on no network. `GivesQuests` sets errands on two NPCs by command and plays them through Village Quests on the dialog screen: a fetch offered, handed in and rewarded, the next errand a word passed to the other NPC, and a click left to the NPC's own answers once both are done. `CrowdHides` plays hide in the crowd through four rounds on a stand-in for the arena, the test's player and a fake one taking turns to hide: the crowd nameless, wandering and dressed as each hider, a stray belled, a seeker striking out, the clock running out, a find, a shared lead played off and the leader crowned, and the crowd gone at the end. With `-Ppictures` it also plays a round on open grass in a generated world, the crowd at its default twenty, and takes the hide in the crowd page's picture from a seeker's eye, `screenshots/hide_in_the_crowd`, cropped with `mc-shots --crop 300,400,1720,880`.

## What to check by hand

- An image skin shows on a Pandorical client that joins after the NPC is already in view.
- `model ... wearing skin` draws the image skin on a model.
- A vanilla client sees a mannequin that walks.
