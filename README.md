# NPCs

Characters for your world: shopkeepers, guides, quest givers, a crowd for a scene. They wear any skin, and on Pandorical clients any model, and they walk, turn, talk and answer a click. You script them with commands, from chat, a function or a command block. Other mods script them from code.

## What This Mod Does

The game already has a figure that wears a player's skin and holds a pose: the mannequin. It cannot go anywhere or do anything. An NPC is a mannequin that can:

- **wear a skin**: a Minecraft account's, by name, an image from a URL, or one an op has put on the server
- **wear a model**: any entity model a mod on the server ships, drawn over the NPC on Pandorical clients
- **walk** to a place, picking its way round walls, up steps and down drops
- **follow** a player or a mob
- **turn** to look at a place or at someone, and with nothing to do, watch the nearest player
- **talk**, in chat, to everyone near
- **answer a click** with a line, or a command
- **do these in order**, one after another, as a script

An NPC never despawns and picks no fights. Blows do not hurt it and nothing shoves it. `/kill` and the void still take it.

Server-side, with Pandorical. A vanilla client sees NPCs as mannequins. They still walk and talk, and a skin taken from an account's name still shows. Image skins and models need Pandorical on the client.

## Who May Make Them

Ops may, and may direct every NPC. Anyone else may once an op grants it:

```
/npc grant <player>
/npc revoke <player>
```

A permissions mod can grant it instead, with the node `npcd-justfatlard:create`. A granted player directs only the NPCs they made, and makes no more than the server setting **NPCs each player may make** allows (5 to start with). Players without the grant do not see `/npc` at all.

## Making One

```
/npc create guide
```

This puts an NPC called `guide` where you stand, facing you. The handle (`guide`) is how commands find it, so it is unique on the server: up to 32 lower case letters, digits, `_` and `-`. The name over its head starts as the handle; change it with `name`:

```
/npc guide name The Guide
```

`/npc list` lists the NPCs you can direct and where they are. One whose chunk is not loaded is shown grey, with where it was last seen. `/npc guide info` says more about one. `/npc guide remove` takes it away for good.

## Dressing It

| Command | What it wears |
|---|---|
| `/npc guide skin player Notch` | That account's skin. Every client looks it up, vanilla ones too |
| `/npc guide skin url <url>` | A 64x64 PNG from the web |
| `/npc guide skin file <name>` | `config/npcd/skins/<name>.png`, put there by an op. `/npc skins` lists them |
| `/npc guide skin reset` | The mannequin's own |
| `/npc guide arms slim` / `wide` | Three-pixel or four-pixel arms, for an image skin |
| `/npc guide equip <slot>` | What is in your hand, moved onto it: `head`, `chest`, `legs`, `feet`, `mainhand`, `offhand`. An empty hand takes the slot off and gives it back |

Vanilla clients see an image skin as the default skin. A URL must be a plain address on the open internet. The server does not fetch from its own machine or network, does not follow redirects, and reads nothing over 64 KB.

**Models.** Any entity model a mod on the server ships, in Pandorical's model format, can be worn:

```
/npc guide model gold-golem-justfatlard:gold_golem
/npc guide model gold-golem-justfatlard:gold_golem 0.5
/npc guide model somemod:wizard wearing somemod:textures/entity/wizard_red.png
/npc guide model somemod:robot wearing skin
/npc guide model reset
```

The number scales how big it is drawn, not what can be hit. `wearing` puts another texture on the model, and `wearing skin` puts on the NPC's own image skin. A model with the player's parts (`head`, `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg`) walks and swings its arms like the player does. A model without them is drawn standing still.

## Telling It What To Do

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

A walk with no way there, or one stuck for three tries, is given up and the queue goes on. You are told when that happens. With nothing to do, an NPC watches the nearest player within 8 blocks. `/npc guide watch off` stops that.

The queue is not saved. After a restart, or when the chunk unloads, the NPC stands where it was with nothing to do. A function that should keep it busy starts it again.

## Programs

An NPC can run a program, round and round: the same programs [Copper Golem Workers](https://github.com/fatlard1993/copper-golem-workers) golems run. Fetching, carrying, farming, minding a door:

```
/npc porter program set take any from nearest barrel; put any into nearest chest
/npc crier program set look at nearest player; say Fresh bread at the market!; wait 600
/npc porter program
/npc porter program clear
```

Steps go between `;`. The language is the golem's own: `take`, `put`, `pick up`, `throw toward`, `use`, `use on`, `break`, `place`, `place on`, `walk to`, `look at`, `wait`, `repeat` and `if` with their `end`, and `when powered` or `while powered` to run on a signal. Copper Golem Workers' readme has the whole language. An NPC also has a step a golem does not, `say <words>`, said in chat to everyone within 32 blocks as it would say it by command. And it does not `sort`. A run that cannot go on stops, puts back what it was carrying, and goes home (where it was given the program) to start over. `/npc porter program` says which step stopped it and why.

An NPC works with its maker's rights. It opens and breaks only what they could. A container named to a key stays shut to it. So does a chest or door locked against its maker with Chest Utils or More Doors, and a block someone else glued with Kragle. An NPC an op made belongs to nobody. It opens only what is open to everyone and breaks nothing anyone has locked: an op's NPC is not a key to the server.

Tasks come first. Tell an NPC running a program to walk somewhere or say something and it does that. The program waits, then picks up where it left off.

## Answering a Click

```
/npc guide click say Looking for the market? Head east.
/npc guide click run give @s bread 1
/npc guide click list
/npc guide click clear
```

A right-click runs everything set, in order. `say` speaks to the player who clicked, and to nobody else. `run` runs a command as the player who clicked, so `@s` is them, from where the NPC stands.

A command an op set runs at op level. One set by anyone else runs with only what every player may do. A player cannot leave a trap for an op to click.

## For Other Mods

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
- **`Npcd.INTERACT`** hears a right-click before the NPC's own clicks do. Return anything but `PASS` to answer it yourself.
- **`Npcd.LOAD`** hears an NPC come into the world, made or loaded with its chunk. Its queue is empty then, so this is where a mod picks a script back up.
- **`Npcd.find(server, handle)`** gives a loaded NPC. **`Npcd.where(server, handle)`** says where any NPC is or was last seen.

Compile against it with `compileOnly`, and depend on `npcd-justfatlard` in your `fabric.mod.json`.

## Installation

Drop the jar in the server's `mods/` folder with Pandorical and Fabric API. It targets the versions in this mod's `gradle.properties`. Players install nothing, though Pandorical on their side shows image skins and models.

## License

MIT
