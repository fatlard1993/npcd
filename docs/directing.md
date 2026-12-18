# Telling it what to do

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
