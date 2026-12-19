package justfatlard.npcd.crowd;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import justfatlard.npcd.Main;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pvp_dimensions.api.ArenaGame;
import justfatlard.pvp_dimensions.api.GameRun;
import justfatlard.pvp_dimensions.api.Setting;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import org.jspecify.annotations.Nullable;

/**
 * Hide in the crowd: each round one player, picked at random from those who have not hidden yet,
 * hides among a crowd of wandering NPCs all wearing that player's own face. The rest have the
 * round's time to find them with a hit. A hit on one of the crowd is a strike, and a seeker out of
 * strikes sits the round out. Found, the seeker takes the round; never found, the hider does. Once
 * everyone has hidden, the most rounds won takes the game.
 *
 * <p>The hider is slowed to the crowd's walk, and running, jumping, crouching, standing still too
 * long or straying from the crowd rings a bell where they are.
 *
 * <p>A game of PvP Dimensions, loaded only where that mod is, by its {@code pvp-dimensions-game}
 * entrypoint. Its preset turns PvP off and hides names over heads; hits are heard here, before any
 * damage, so nobody is ever hurt.
 */
public final class HideInTheCrowd implements ArenaGame {
	public static final String ID = Main.MOD_ID + ":hide_in_the_crowd";

	static final Setting.Number CROWD = new Setting.Number(Main.MOD_ID + ":crowd_size", "Crowd size",
		"How many look-alikes wander the middle of the ground", 20, 5, 60, 5, "people");
	static final Setting.Number ROUND = new Setting.Number(Main.MOD_ID + ":round_length", "Round length",
		"How long the hider has to stay unfound", 120, 30, 600, 30, "seconds");
	static final Setting.Number STRIKES = new Setting.Number(Main.MOD_ID + ":strikes", "Strikes",
		"How many of the crowd a seeker may hit by mistake before sitting the round out", 3, 1, 10, 1, "");

	/** Seconds the seekers spend blind while the hider slips in. */
	static final int COUNT = 5;
	/** Seconds between rounds, the last hider glowing for all to see. */
	static final int BREAK = 5;
	/** Seconds the hider may stand still: the crowd never stops for longer than four. */
	static final int STILL = 8;
	/** Seconds between bells, so one long sprint is not a peal. */
	static final int BELL_EVERY = 3;

	private static final String WINS = "npcd-justfatlard.crowd_wins";
	private static final String HIDDEN = "npcd-justfatlard.crowd_hidden";
	private static final String ROUNDS = "npcd-justfatlard.crowd_round";
	private static final String SERIAL = "npcd-justfatlard.crowd_serial";
	/** Half again slower: a player walks at about 4.3 blocks a second, an NPC at about 2. */
	private static final AttributeModifier PACE = new AttributeModifier(Main.id("crowd_pace"), -0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

	enum Phase { WAITING, COUNTING, SEEKING, BETWEEN, OVER }

	/** What a run keeps between its seconds; who has won and hidden is also in its saved data. */
	static final class State {
		final GameRun run;
		final Crowd crowd;
		Phase phase = Phase.WAITING;
		int left;
		int round;
		@Nullable UUID hider;
		final Map<UUID, Integer> wins = new HashMap<>();
		final Set<UUID> hidden = new HashSet<>();
		final Map<UUID, Integer> strikes = new HashMap<>();
		@Nullable Vec3 lastSpot;
		int still;
		int jumps;
		int bellWait;
		int bells;
		boolean warnedNames;

		State(GameRun run) {
			this.run = run;
			this.crowd = new Crowd(run.id());
		}
	}

	private final Map<String, State> states = new HashMap<>();

	public HideInTheCrowd() {
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> hit(player, entity));
		// The crowd goes before the world saves, so a restart finds no strangers on the ground.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (State state : states.values()) {
				try {
					unslow(hiderOf(state));
					state.crowd.clear();
				} catch (RuntimeException e) {
					Main.LOGGER.warn("Hide in the crowd could not clear an arena as the server stopped", e);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> states.clear());
	}

	@Override
	public String id() {
		return ID;
	}

	@Override
	public String name() {
		return "Hide in the crowd";
	}

	@Override
	public String icon() {
		return "minecraft:player_head";
	}

	@Override
	public String about() {
		return "One of you hides in a crowd wearing their face. Hit them to win the round, but every wrong hit is a strike";
	}

	@Override
	public List<Setting> settings() {
		return List.of(CROWD, ROUND, STRIKES);
	}

	// --- The run ---

	@Override
	public void begin(GameRun run) {
		keepCrowd(state(run));
	}

	@Override
	public void joined(GameRun run, ServerPlayer player) {
		State state = state(run);
		if (player.getUUID().equals(state.hider)) {
			slow(player);
			return;
		}
		if (state.phase == Phase.COUNTING || state.phase == Phase.SEEKING) {
			player.sendSystemMessage(Component.literal(nameOf(state) + " is hiding in the crowd. Hit them to win the round; "
				+ run.number(STRIKES) + " wrong hits and you sit it out."));
		}
	}

	@Override
	public void left(GameRun run, ServerPlayer player) {
		State state = states.get(run.id());
		if (state == null) return;
		unslow(player);
		if (!player.getUUID().equals(state.hider) || state.phase != Phase.COUNTING && state.phase != Phase.SEEKING) return;
		run.tell(player.getPlainTextName() + " left, so the round is off.");
		state.hider = null;
		between(state);
	}

	@Override
	public void tick(GameRun run) {
		State state = state(run);
		keepCrowd(state);
		switch (state.phase) {
			case WAITING -> {
				if (run.players().size() >= 2) startRound(state);
			}
			case COUNTING -> {
				ServerPlayer hider = hiderOf(state);
				if (hider == null || run.players().size() < 2) {
					off(state);
				} else if (--state.left <= 0) {
					state.phase = Phase.SEEKING;
					state.left = run.number(ROUND);
					state.lastSpot = hider.position();
					state.jumps = jumps(hider);
					run.tell("Eyes open. Find " + hider.getPlainTextName() + "!");
				}
			}
			case SEEKING -> {
				ServerPlayer hider = hiderOf(state);
				if (hider == null || run.players().size() < 2) {
					off(state);
				} else {
					watch(state, hider);
					if (--state.left <= 0) roundWon(state, hider, hider.getPlainTextName() + " stayed hidden till the end of the round.");
				}
			}
			case BETWEEN -> {
				if (--state.left > 0) return;
				if (run.players().size() >= 2) startRound(state);
				else state.phase = Phase.WAITING;
			}
			case OVER -> { }
		}
	}

	@Override
	public @Nullable String status(GameRun run, ServerPlayer player) {
		State state = state(run);
		int won = state.wins.getOrDefault(player.getUUID(), 0);
		boolean hiding = player.getUUID().equals(state.hider);
		return switch (state.phase) {
			case WAITING -> "Waiting for a second player";
			case COUNTING -> hiding ? "Get lost in the crowd: " + state.left : "Eyes shut: " + state.left;
			case SEEKING -> hiding ? "Hiding, " + clock(state.left) + " to go. Rounds won: " + won
				: state.strikes.getOrDefault(player.getUUID(), 0) >= run.number(STRIKES) ? "Out till the next round"
				: "Find " + nameOf(state) + ": " + clock(state.left) + ", strikes " + state.strikes.getOrDefault(player.getUUID(), 0) + " of " + run.number(STRIKES);
			case BETWEEN -> "Next round in " + state.left + ". Rounds won: " + won;
			case OVER -> "Rounds won: " + won;
		};
	}

	@Override
	public boolean timeUp(GameRun run) {
		ServerPlayer best = leader(state(run));
		if (best == null) return false;
		run.winPlayer(best, "the most rounds won in the crowd");
		return true;
	}

	@Override
	public void end(GameRun run) {
		State state = states.remove(run.id());
		if (state == null) return;
		unslow(hiderOf(state));
		state.crowd.clear();
	}

	// --- Rounds ---

	/** The run's state, read back from its saved data the first time it is asked for after a restart. */
	State state(GameRun run) {
		return states.computeIfAbsent(run.id(), id -> {
			State state = new State(run);
			CompoundTag wins = run.data().getCompoundOrEmpty(WINS);
			for (String key : wins.keySet()) {
				UUID player = uuid(key);
				if (player != null) state.wins.put(player, wins.getIntOr(key, 0));
			}
			for (String key : run.data().getCompoundOrEmpty(HIDDEN).keySet()) {
				UUID player = uuid(key);
				if (player != null) state.hidden.add(player);
			}
			state.round = run.data().getIntOr(ROUNDS, 0);
			return state;
		});
	}

	private void keepCrowd(State state) {
		GameRun run = state.run;
		state.crowd.keep(run.level(), run.center(), Crowd.radius(run.width()), run.number(CROWD), () -> {
			int next = run.data().getIntOr(SERIAL, 0) + 1;
			run.data().putInt(SERIAL, next);
			return next;
		});
	}

	/** Someone who has not hidden yet, picked at random, slipped in among the crowd while the rest count. */
	private void startRound(State state) {
		GameRun run = state.run;
		List<ServerPlayer> players = run.players();
		List<ServerPlayer> waiting = new ArrayList<>(players.stream().filter(player -> !state.hidden.contains(player.getUUID())).toList());
		if (waiting.isEmpty()) {
			ServerPlayer best = leader(state);
			if (best != null) {
				state.phase = Phase.OVER;
				run.winPlayer(best, "the most rounds won in the crowd");
				return;
			}
			run.tell("Everyone has hidden and the lead is shared, so everyone hides once more.");
			state.hidden.clear();
			waiting.addAll(players);
		}
		ServerPlayer hider = waiting.get(run.level().getRandom().nextInt(waiting.size()));
		state.hider = hider.getUUID();
		state.hidden.add(hider.getUUID());
		state.round++;
		state.strikes.clear();
		state.still = 0;
		state.bellWait = 0;
		state.lastSpot = null;
		state.phase = Phase.COUNTING;
		state.left = COUNT;
		run.data().putInt(ROUNDS, state.round);

		state.crowd.dressAs(hider);
		hider.removeEffect(MobEffects.GLOWING);
		slow(hider);
		BlockPos spot = null;
		for (int tries = 0; spot == null && tries < 16; tries++) spot = Crowd.spot(run.level(), run.center(), Crowd.radius(run.width()), run.level().getRandom());
		if (spot != null) hider.teleportTo(run.level(), spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), run.level().getRandom().nextFloat() * 360F, 0F, true);
		for (ServerPlayer player : players) {
			if (player != hider) player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, (COUNT + 1) * 20, 0, false, false));
		}
		run.tell("Round " + state.round + ": " + hider.getPlainTextName() + " hides in the crowd. Seekers, count to " + COUNT + ".");
		hider.sendSystemMessage(Component.literal("You're hiding. Walk like the crowd: no running, jumping or crouching, and never stand still for long."));
		if (!state.warnedNames && !namesHidden(hider)) {
			state.warnedNames = true;
			run.tell("Names over heads are showing in this arena, which gives the hider away. Hide them in the preset to play it properly.");
		}
	}

	/** The hider's moves, once a second: anything the crowd never does rings a bell where they stand. */
	private void watch(State state, ServerPlayer hider) {
		Vec3 at = hider.position();
		state.still = state.lastSpot != null && at.distanceToSqr(state.lastSpot) < 0.25 ? state.still + 1 : 0;
		state.lastSpot = at;
		int jumps = jumps(hider);
		BlockPos center = state.run.center();
		double away = Math.max(Math.abs(at.x - center.getX() - 0.5), Math.abs(at.z - center.getZ() - 0.5));
		String gave = hider.isSprinting() ? "You ran"
			: jumps > state.jumps ? "You jumped"
			: hider.isShiftKeyDown() ? "You crouched"
			: state.still >= STILL ? "You stood still too long"
			: away > Crowd.radius(state.run.width()) + 4 ? "You strayed from the crowd"
			: null;
		state.jumps = jumps;
		if (state.bellWait > 0) state.bellWait--;
		if (gave == null || state.bellWait > 0) return;
		state.bellWait = BELL_EVERY;
		state.bells++;
		state.still = 0;
		hider.level().playSound(null, at.x, at.y + 1, at.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 3F, 1F);
		hider.sendOverlayMessage(Component.literal(gave + ", and a bell rang where you are"));
	}

	/** A seeker's hit on the crowd or the hider, heard before it lands: nobody is ever hurt by it. */
	InteractionResult hit(Player attacker, Entity target) {
		if (!(attacker instanceof ServerPlayer seeker)) return InteractionResult.PASS;
		State state = playing(seeker);
		if (state == null) return InteractionResult.PASS;
		boolean crowd = target instanceof Npc npc && state.crowd.holds(npc);
		boolean found = target instanceof ServerPlayer player && player.getUUID().equals(state.hider);
		if (!crowd && !found) return InteractionResult.PASS;
		if (seeker.getUUID().equals(state.hider) || state.phase != Phase.SEEKING) return InteractionResult.FAIL;
		int max = state.run.number(STRIKES);
		int strikes = state.strikes.getOrDefault(seeker.getUUID(), 0);
		if (strikes >= max) {
			seeker.sendOverlayMessage(Component.literal("You're out till the next round"));
			return InteractionResult.FAIL;
		}
		if (found) {
			roundWon(state, seeker, seeker.getPlainTextName() + " found " + nameOf(state) + "!");
			return InteractionResult.FAIL;
		}
		state.strikes.put(seeker.getUUID(), ++strikes);
		target.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1F, 1F);
		if (strikes < max) {
			seeker.sendOverlayMessage(Component.literal("Not them: strike " + strikes + " of " + max));
			return InteractionResult.FAIL;
		}
		state.run.tell(seeker.getPlainTextName() + " struck out and sits this round out.");
		boolean anyLeft = state.run.players().stream().anyMatch(player -> !player.getUUID().equals(state.hider)
			&& state.strikes.getOrDefault(player.getUUID(), 0) < max);
		ServerPlayer hider = hiderOf(state);
		if (!anyLeft && hider != null) roundWon(state, hider, "Every seeker struck out, so " + hider.getPlainTextName() + " takes the round.");
		return InteractionResult.FAIL;
	}

	private void roundWon(State state, ServerPlayer winner, String how) {
		GameRun run = state.run;
		int won = state.wins.merge(winner.getUUID(), 1, Integer::sum);
		CompoundTag wins = run.data().getCompoundOrEmpty(WINS);
		wins.putInt(winner.getUUID().toString(), won);
		run.data().put(WINS, wins);
		ServerPlayer hider = hiderOf(state);
		if (hider != null) {
			unslow(hider);
			hider.addEffect(new MobEffectInstance(MobEffects.GLOWING, BREAK * 20, 0, false, false));
			hider.level().playSound(null, hider.getX(), hider.getY(), hider.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1F, 1F);
		}
		run.tell(how);
		between(state);
	}

	/** The hider or every seeker gone: nobody takes it. */
	private void off(State state) {
		unslow(hiderOf(state));
		state.run.tell("Not enough players left for the round, so it is off.");
		between(state);
	}

	private void between(State state) {
		if (state.hider != null) {
			CompoundTag hidden = state.run.data().getCompoundOrEmpty(HIDDEN);
			hidden.putBoolean(state.hider.toString(), true);
			state.run.data().put(HIDDEN, hidden);
		}
		state.phase = Phase.BETWEEN;
		state.left = BREAK;
	}

	// --- Helpers ---

	private @Nullable State playing(ServerPlayer player) {
		for (State state : states.values()) {
			if (state.run.players().contains(player)) return state;
		}
		return null;
	}

	private static @Nullable ServerPlayer hiderOf(State state) {
		if (state.hider == null) return null;
		for (ServerPlayer player : state.run.players()) {
			if (player.getUUID().equals(state.hider)) return player;
		}
		return null;
	}

	private static String nameOf(State state) {
		ServerPlayer hider = hiderOf(state);
		return hider == null ? "the hider" : hider.getPlainTextName();
	}

	/** The one player inside with more rounds won than anyone else, or null on a shared lead or none. */
	private static @Nullable ServerPlayer leader(State state) {
		ServerPlayer best = null;
		int most = 0;
		boolean shared = false;
		for (ServerPlayer player : state.run.players()) {
			int won = state.wins.getOrDefault(player.getUUID(), 0);
			if (won > most) {
				best = player;
				most = won;
				shared = false;
			} else if (won == most && most > 0) {
				shared = true;
			}
		}
		return shared ? null : best;
	}

	private static void slow(ServerPlayer player) {
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.addOrUpdateTransientModifier(PACE);
	}

	private static void unslow(@Nullable ServerPlayer player) {
		if (player == null) return;
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(PACE.id());
	}

	private static boolean namesHidden(ServerPlayer player) {
		PlayerTeam team = player.level().getServer().getScoreboard().getPlayersTeam(player.getScoreboardName());
		return team != null && team.getNameTagVisibility() == Team.Visibility.NEVER;
	}

	private static int jumps(ServerPlayer player) {
		return player.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP));
	}

	private static String clock(int seconds) {
		return seconds / 60 + ":" + String.format("%02d", seconds % 60);
	}

	private static @Nullable UUID uuid(String text) {
		try {
			return UUID.fromString(text);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
