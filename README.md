# NPCs

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/npcd"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Characters for your world: shopkeepers, guides, quest givers, a crowd for a scene. They wear any skin, and on Pandorical clients any model, and they walk, turn, talk and answer a click. This mod is how you make and script them in game, with commands from chat, a function or a command block. The NPCs themselves are [Pandorical](https://github.com/fatlard1993/pandorical)'s, which other mods use to put characters of their own in the world.

![A market stall with a red and white awning, Mabel the Grocer behind the counter with a cake and a lantern, Captain Brand in iron armour with a spear and shield on one side, and The Guide dressed as a villager holding a map on the other, each with a name over their head](screenshots/market.jpg)

## What this mod does

The game already has a figure that wears a player's skin and holds a pose: the mannequin. It cannot go anywhere or do anything. An NPC is a mannequin that can:

- **wear a skin**: a Minecraft account's, by name, an image from a URL, or one an op has put on the server
- **wear a model**: any entity model a mod on the server ships, drawn over the NPC on Pandorical clients
- **walk** to a place, picking its way round walls, up steps and down drops, and around what would hurt it or crack under it, icicles and brittle ice among them
- **follow** a player or a mob
- **turn** to look at a place or at someone, and with nothing to do, watch the nearest player
- **talk**, in chat, to everyone near
- **answer a click** with a line, or a command
- **do these in order**, one after another, as a script

An NPC never despawns and picks no fights. Blows do not hurt it and nothing shoves it. `/kill` and the void still take it.

## Making one

Ops may, and may direct every NPC. Anyone else may once an op grants it.

```
/npc create guide
/npc guide name The Guide
/npc guide skin player Notch
/npc guide walk 120 64 -30
/npc guide then say This is the market.
/npc guide click say Looking for the market? Head east.
```

Each of these drops whatever the NPC was doing and does this now. Put `then` in front and it is done after everything already queued instead, which is how you write a script. An NPC can run a program, round and round: the same programs [Copper Golem Workers](https://github.com/fatlard1993/copper-golem-workers) golems run. With [Village Quests](https://github.com/fatlard1993/village-quests) on the server, an op can give an NPC errands to offer, written by hand.

## Hide in the crowd

With [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) installed, NPCs have a game: one player hides in a wandering crowd that all wears their face, and the rest have to find them with a hit. Every wrong hit is a strike. Everyone takes a turn at hiding, and the most rounds won takes the game.

## Learn more

- [Making and dressing an NPC](docs/making.md): who may make them, handles and names, listing and removing NPCs, skins, equipment, models and disguises.
- [Telling it what to do](docs/directing.md): every step an NPC takes, scripts with `then`, and what happens when one cannot go on.
- [Programs and clicks](docs/programs.md): programs, the maker's rights an NPC works with, and answering a click with a line, a command or a question.
- [Giving quests](docs/quests.md): writing errands for players with Village Quests.
- [Hide in the crowd](docs/crowd.md): the game with PvP Dimensions, how a round goes, and its settings.

## For server owners

### Installation

Drop the jar in the server's `mods/` folder with Pandorical and [Fabric API](https://modrinth.com/mod/fabric-api). [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions), where installed, plays hide in the crowd. It targets the versions in this mod's `gradle.properties`. Players install nothing, though Pandorical on their side shows image skins and models.

### What a client without Pandorical sees

Server-side, with Pandorical. A vanilla client sees NPCs as mannequins. They still walk and talk, and a skin taken from an account's name still shows. Image skins, models and disguises need Pandorical on the client: a vanilla client sees an image skin as the default skin, and a model or disguise as the skin under it. A player needs Pandorical on their client to answer an errand's dialog screen.

### Skins from a URL

The server does not fetch from its own machine or any network it sits on, a carrier-grade NAT or tailnet range included, does not follow redirects, and reads nothing over 64 KB.

### For other mods

Mods make and script NPCs from code through Pandorical's `PandoricalApi.npcs()`, described in [Pandorical's DEVELOPMENT.md](https://github.com/fatlard1993/pandorical/blob/main/DEVELOPMENT.md#npcs). An NPC a mod makes can still be directed with `/npc` like any other.

### Updating from 0.1

NPCs made with npcd 0.1 come through as they were: their handles, looks, programs, clicks and errands. The NPCs moved into Pandorical, so update Pandorical with this mod.

### License

MIT
