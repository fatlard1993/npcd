# Programs and clicks

## Programs

An NPC can run a program, round and round: the same programs [Copper Golem Workers](https://github.com/fatlard1993/copper-golem-workers) golems run. Fetching, carrying, farming, minding a door:

```
/npc porter program set take any from nearest barrel; put any into nearest chest
/npc crier program set look at nearest player; say Fresh bread at the market!; wait 600
/npc porter program
/npc porter program clear
```

Steps go between `;`. The language is the golem's own: `take`, `put`, `pick up`, `throw toward`, `use`, `use on`, `break`, `place`, `place on`, `walk to`, `look at`, `wait`, `repeat` and `if` with their `end`, and `when powered` or `while powered` to run on a signal. [Copper Golem Workers' readme](https://github.com/fatlard1993/copper-golem-workers/blob/main/docs/programs.md#writing-one) has the whole language. An NPC also has a step a golem does not, `say <words>`, said in chat to everyone within 32 blocks as it would say it by command. And it does not `sort`. `on click`, `ask`, `show` and `choice` are for [answering a click](#answering-a-click), and `on horn` for [answering a goat horn](#answering-a-goat-horn). A run that cannot go on stops, puts back what it was carrying, and goes home (where it was given the program) to start over. `/npc porter program` says which step stopped it and why.

An NPC works with its maker's rights. It opens and breaks only what they could. A container named to a key stays shut to it. So does a chest or door locked against its maker with [Chest Utils](https://github.com/fatlard1993/chest-utils) or [Moredoor](https://github.com/fatlard1993/moredoor), and a block someone else glued with [Kragle](https://github.com/fatlard1993/kragle). An NPC an op made belongs to nobody. It opens only what is open to everyone and breaks nothing anyone has locked: an op's NPC is not a key to the server.

Tasks come first. Tell an NPC running a program to walk somewhere or say something and it does that. The program waits, then picks up where it left off.

## Sailing a ship

With [Big Boats](https://github.com/fatlard1993/big-boats) installed, an NPC can take the helm and carry whoever clicked it to a named berth:

```
/npc ferryman program set on click; ask Where to?; choice Harbour Town; take 1 emerald from clicker; sail to Harbour Town; put emerald into nearest chest; choice Lighthouse; take 1 emerald from clicker; sail to Lighthouse; put emerald into nearest chest; end; end
```

Stand it on the deck of a docked ship. It sails with its maker's rights, so an op's NPC, which belongs to nobody, sails only a ship anyone may. The fare goes back to the passenger if she does not get there. A horn can call her over instead of a click: `on horn ponder; sail to Harbour Town; end`. She comes empty, unless whoever blew it is aboard already. How to name a berth, and what she does when something is in the way, is in Big Boats' [ferry guide](https://github.com/fatlard1993/big-boats/blob/main/docs/ferries.md).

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

`on click` runs the lines down to its `end` when a player right-clicks, `on click with <item>` only for one holding that, and the program carries on from the top after. Inside, `clicker` is the player who clicked: `look at clicker`, `take <item> from clicker` for a payment, all they hold or `take 1 emerald from clicker` for just that many, `give <item> to clicker` to hand over what the NPC holds, `trade <item> for [count] <item>` to sell it, `if clicker holding <item>`. With [Player Trade](https://github.com/fatlard1993/player-trade) installed, a give and a trade open its trade screen, the NPC's side named after it. `ask <words>` shows the question on Pandorical's dialog screen with a button for each `choice` down to its `end`, and runs the lines under the one pressed. `show <screen>` opens a screen of your own instead, written as a JSON file in a datapack (`show mypack:shop` opens `data/mypack/pandorical/screens/shop.json`), each `choice` naming one of its buttons; the format is in [Pandorical's guide](https://github.com/fatlard1993/pandorical/blob/main/DEVELOPMENT.md#screen-files). A program with an `on click` for what the player holds answers before the clicks set above; one without leaves them to answer. Copper Golem Workers' readme has the whole of it, under [Clicks and Questions](https://github.com/fatlard1993/copper-golem-workers/blob/main/docs/programs.md#clicks-and-questions).

## Answering a goat horn

```
/npc porter program set on horn; look at clicker; say Coming!; use nearest #fence_gates; end
```

`on horn` runs the lines down to its `end` when any player blows a goat horn within earshot, 256 blocks for the game's own. `on horn ponder` answers only that call, one of `ponder`, `sing`, `seek`, `feel`, `admire`, `call`, `yearn` and `dream`, or a horn from a datapack or a mod by its whole id. Inside, `clicker` is whoever blew it. An NPC already answering somebody, or sailing, pays a horn no attention.

An NPC in chunks no player is near hears nothing, however far the horn carries, and the call is not kept for later. Copper Golem Workers' readme has the rest, under [Goat horns](https://github.com/fatlard1993/copper-golem-workers/blob/main/docs/programs.md#goat-horns).
