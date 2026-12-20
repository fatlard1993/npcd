# Hide in the crowd

With [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) on the server, NPCs have a game of their own for two players or more. One of you hides in a crowd of wandering NPCs, every one of them wearing the hider's face. The rest have to find them.

![A round of hide in the crowd on open grass: twenty NPCs wandering the field, every one of them in the same Steve skin, the hider's, with nothing to tell which is which](../screenshots/hide_in_the_crowd.jpg)

An admin makes a preset of it under **From other mods** among the kinds of match, and players join it like any arena. It starts on flat open ground with names over heads hidden and PvP off: nobody is ever hurt.

## A round

1. Somebody who hasn't hidden yet is picked at random, and the crowd changes into their skin. They're set down among it.
2. The seekers are blinded for five seconds while the hider slips away.
3. The seekers have the round's time to find the hider by hitting them. A hit on one of the crowd is a strike. A seeker out of strikes sits the rest of the round out.
4. The first seeker to hit the hider takes the round. If the time runs out, or every seeker strikes out, the hider takes it.
5. For five seconds the hider glows, so everyone sees who it was, and then the next round starts.

The hider is slowed to the crowd's walk. The crowd never runs, jumps or crouches, stops for a few seconds at most, and keeps to the middle of the ground. A hider who runs, jumps, crouches, stands still too long or strays from the crowd rings a bell where they stand, loud enough for everyone to hear.

Once everyone has hidden, whoever has won the most rounds wins. If the lead is shared, everyone hides once more. If the arena's time runs out first, the leader wins, and a shared lead ends it with no winner.

## Settings

On the Game tab of the preset editor:

| Setting | Default | What it changes |
|---|---|---|
| Crowd size | 20 | how many NPCs wander the middle of the ground, from 5 to 60 |
| Round length | 120 seconds | how long the hider has to stay unfound, from 30 seconds to 10 minutes |
| Strikes | 3 | how many wrong hits a seeker gets before sitting the round out, from 1 to 10 |

Names over heads stay hidden whatever the preset says, since the hider's name would give them away. A seeker who arrives while the others count shuts their eyes for the rest of the count too.

## What players need

The crowd wears the hider's own profile, so every client draws it the way it draws the hider: a real account's skin, or the skin [Offline Skins](https://github.com/fatlard1993/offline-skins) gave the player on a Pandorical client. Players install nothing to play.
