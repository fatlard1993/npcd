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

## Who may make them

Ops may, and may direct every NPC. Anyone else may once an op grants it:

```
/npc grant <player>
/npc revoke <player>
```

A permissions mod can grant it instead, with the node `npcd-justfatlard:create`. A granted player directs only the NPCs they made, and makes no more than the server setting **NPCs each player may make** allows (5 to start with). Players without the grant do not see `/npc` at all.

## Making one

```
/npc create guide
```

This puts an NPC called `guide` where you stand, facing you. The handle (`guide`) is how commands find it, so it is unique on the server: up to 32 lower case letters, digits, `_` and `-`. The name over its head starts as the handle; change it with `name`:

```
/npc guide name The Guide
```

`/npc list` lists the NPCs you can direct and where they are. One whose chunk is not loaded is shown grey, with where it was last seen. `/npc guide info` says more about one. `/npc guide tp <pos>` moves it there at once. `/npc guide remove` takes it away for good.

## Dressing it

| Command | What it wears |
|---|---|
| `/npc guide skin player Notch` | That account's skin. Every client looks it up, vanilla ones too |
| `/npc guide skin url <url>` | A 64x64 PNG from the web |
| `/npc guide skin file <name>` | `config/npcd/skins/<name>.png`, put there by an op. `/npc skins` lists them |
| `/npc guide skin reset` | The mannequin's own |
| `/npc guide arms slim` / `wide` | Three-pixel or four-pixel arms, for an image skin |
| `/npc guide equip <slot>` | What is in your hand, moved onto it: `head`, `chest`, `legs`, `feet`, `mainhand`, `offhand`. An empty hand takes the slot off and gives it back |

A URL must be a plain address on the open internet, 64 KB at most.

**Models.** Any entity model a mod on the server ships, in Pandorical's model format, can be worn:

```
/npc guide model gold-golem-justfatlard:gold_golem
/npc guide model gold-golem-justfatlard:gold_golem 0.5
/npc guide model somemod:wizard wearing somemod:textures/entity/wizard_red.png
/npc guide model somemod:robot wearing skin
/npc guide model reset
```

The number scales how big it is drawn, not what can be hit. `wearing` puts another texture on the model, and `wearing skin` puts on the NPC's own image skin. A model with the player's parts (`head`, `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg`) walks and swings its arms like the player does. A model without them is drawn standing still.

**Disguises.** An NPC can be drawn as any mob in the game instead:

```
/npc guide disguise minecraft:pillager
/npc guide disguise minecraft:villager
/npc guide disguise reset
```

It walks, looks and swings as that mob, at that mob's size, holding what the NPC holds, with its name over it. Only the look changes: what can be hit, what it does and how it sounds stay the NPC's. A disguise is drawn over a model.

## Telling it what to do

```
/npc guide walk 120 64 -30
/npc guide walk 120 64 -30 running
/npc guide look at @p
/npc guide look 100 70 -20
/npc guide follow @p
/npc guide follow @p 4
/npc guide say Welcome to town.
/npc guide wait 40
/npc guide swing
/npc guide pose crouch
/npc guide stop
```

Each of these drops whatever the NPC was doing and does this now. Put `then` in front and it is done after everything already queued instead, which is how you write a script:

```
/npc guide walk 120 64 -30
/npc guide then say This is the market.
/npc guide then wait 60
/npc guide then look at @p
/npc guide then say Mind the stalls.
/npc guide then walk 100 64 -10
```

| Step | What it does |
|---|---|
| `walk <pos>` | Walks there, round what is in the way. `running` runs |
| `look at <entity>` / `look <pos>` | Turns to face it |
| `follow <entity> [distance]` | Keeps within that many blocks of it (2.5 to start with) until told otherwise, or until it is gone |
| `say <text>` | Says it in chat, under its name, to everyone within 32 blocks |
| `wait <ticks>` | Stands still. Twenty ticks is a second |
| `swing` | Swings its arm |
| `pose <pose>` | `stand`, `crouch`, `swim`, `glide` or `sleep` |
| `run <command>` | Runs a command as the NPC, at op level, with `@s` the NPC. Ops only |
| `stop` | Drops everything and stands still |

A walk with no way there, or one stuck for three tries, is given up and the queue goes on. You are told when that happens. With nothing to do, an NPC watches the nearest player within 8 blocks. `/npc guide watch off` stops that, and `watch on` brings it back.

The queue is not saved. After a restart, or when the chunk unloads, the NPC stands where it was with nothing to do. A function that should keep it busy starts it again.

## Programs

An NPC can run a program, round and round: the same programs [Copper Golem Workers](https://github.com/fatlard1993/copper-golem-workers) golems run. Fetching, carrying, farming, minding a door:

```
/npc porter program set take any from nearest barrel; put any into nearest chest
/npc crier program set look at nearest player; say Fresh bread at the market!; wait 600
/npc porter program
/npc porter program clear
```

Steps go between `;`. The language is the golem's own: `take`, `put`, `pick up`, `throw toward`, `use`, `use on`, `break`, `place`, `place on`, `walk to`, `look at`, `wait`, `repeat` and `if` with their `end`, and `when powered` or `while powered` to run on a signal. [Copper Golem Workers' readme](https://github.com/fatlard1993/copper-golem-workers#writing-one) has the whole language. An NPC also has a step a golem does not, `say <words>`, said in chat to everyone within 32 blocks as it would say it by command. And it does not `sort`. `on click`, `ask`, `show` and `choice` are for [answering a click](#answering-a-click). A run that cannot go on stops, puts back what it was carrying, and goes home (where it was given the program) to start over. `/npc porter program` says which step stopped it and why.

An NPC works with its maker's rights. It opens and breaks only what they could. A container named to a key stays shut to it. So does a chest or door locked against its maker with [Chest Utils](https://github.com/fatlard1993/chest-utils) or [Moredoor](https://github.com/fatlard1993/moredoor), and a block someone else glued with [Kragle](https://github.com/fatlard1993/kragle). An NPC an op made belongs to nobody. It opens only what is open to everyone and breaks nothing anyone has locked: an op's NPC is not a key to the server.

Tasks come first. Tell an NPC running a program to walk somewhere or say something and it does that. The program waits, then picks up where it left off.

## Answering a click

```
/npc guide click say Looking for the market? Head east.
/npc guide click run give @s bread 1
/npc guide click list
/npc guide click clear
```

A right-click runs everything set, in order. `say` speaks to the player who clicked, and to nobody else. `run` runs a command as the player who clicked, so `@s` is them, from where the NPC stands.

A command an op set runs at op level. One set by anyone else runs with only what every player may do. A player cannot leave a trap for an op to click.

A program can answer a click instead, with lines of its own and a question on the player's screen:

```
/npc baker program set on click; look at clicker; ask Want some Bread?; choice Yes; say Here you go.; give bread to clicker; choice No; say Suit yourself.; end; end
```

`on click` runs the lines down to its `end` when a player right-clicks, `on click with <item>` only for one holding that, and the program carries on from the top after. Inside, `clicker` is the player who clicked: `look at clicker`, `take <item> from clicker` for a payment, `give <item> to clicker` to hand over what the NPC holds, `trade <item> for [count] <item>` to sell it, `if clicker holding <item>`. With [Player Trade](https://github.com/fatlard1993/player-trade) installed, a give and a trade open its trade screen, the NPC's side named after it. `ask <words>` shows the question on Pandorical's dialog screen with a button for each `choice` down to its `end`, and runs the lines under the one pressed. `show <screen>` opens a screen of your own instead, written as a JSON file in a datapack (`show mypack:shop` opens `data/mypack/pandorical/screens/shop.json`), each `choice` naming one of its buttons; the format is in [Pandorical's guide](https://github.com/fatlard1993/pandorical/blob/main/DEVELOPMENT.md#screen-files). A program with an `on click` for what the player holds answers before the clicks set above; one without leaves them to answer. Copper Golem Workers' readme has the whole of it, under [Clicks and Questions](https://github.com/fatlard1993/copper-golem-workers#clicks-and-questions).

## Giving quests

With [Village Quests](https://github.com/fatlard1993/village-quests) on the server, an op can give an NPC errands to offer, written by hand: a grandmother who wants wheat for her bread, then sends you to tell grandpa supper's on.

```
/npc grandma quest fetch wheat minecraft:wheat 3 Three wheat, dear, and I'll bake.
/npc grandma quest talk supper grandpa Tell your grandpa supper's on.
/npc grandma quest deliver pie grandpa Take this to your grandpa, would you?
/npc grandma quest wheat thanks Lovely. Take a loaf.
/npc grandma quest wheat reward
/npc grandma quest wheat repeatable on
/npc grandma quest list
/npc grandma quest wheat remove
/npc grandma quest clear
```

| Errand | What the player does |
|---|---|
| `fetch <key> <item> <count> <ask>` | Brings the NPC that many of the item, and hands them over |
| `deliver <key> <npc> <ask>` | Is handed a copy of what you hold, and carries it to the other NPC |
| `talk <key> <npc> <ask>` | Goes and speaks to the other NPC |

The key names the errand on this NPC: up to 32 lower case letters, digits, `_` and `-`. `<ask>` is what the NPC says when it offers the errand. `thanks` sets what is said at the end, by the NPC for a fetch and by the other NPC for the rest; without it they say a plain thank you. `reward` takes a copy of what you hold as what is handed over at the end, and an empty hand takes the reward off. Setting an errand again with the same key rewrites it where it was in the list, and keeps its thanks, reward and repeat setting.

A click on the NPC opens the conversation on the dialog screen, with what to bring or what is handed over shown under the line, and the player accepts or says not now. Each player is offered the first errand in the list they have not finished, so errands written in order tell a story; `repeatable on` offers one again after it is done. Once a player has finished everything, the NPC's own clicks and program answer them as before. Clicked while the player is carrying something for it, or for another NPC who sent them, it asks about that first.

The errand goes in the player's quest book among the three they can carry, and is reminded of like a villager's. Finishing one the first time earns standing with the village whose bell is nearest the NPC that gave it. An NPC out of reach of any bell gives standing to nobody, and its errands count all the same. Walking away from one costs that village a little, and takes back anything the NPC handed over for it. A removed NPC calls off every errand from it or to it. Like any quest, an errand does not last through a server restart; something an NPC handed over that is still in the player's pack is known again when they take the errand back on, and not handed over twice.

Only ops set errands, since they earn standing and hand over rewards. Without Village Quests, errands are kept on the NPC and saved, and offered to nobody until it is installed.

## For server owners

### Installation

Drop the jar in the server's `mods/` folder with Pandorical and [Fabric API](https://modrinth.com/mod/fabric-api). It targets the versions in this mod's `gradle.properties`. Players install nothing, though Pandorical on their side shows image skins and models.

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
