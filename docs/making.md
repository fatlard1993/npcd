# Making and dressing an NPC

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
