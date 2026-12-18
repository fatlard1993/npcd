# Giving quests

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
