package justfatlard.npcd.crowd;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pvp_dimensions.api.GameRun;
import justfatlard.pvp_dimensions.api.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hide in the crowd played through on a stone floor in the sky, by the test's player and a fake
 * one, on a stand-in for the arena: the crowd made, wandering and nameless, dressed as each round's
 * hider, the hider slowed and belled for straying. A hit on the crowd is a strike and lands on
 * nobody, a hit on the hider takes the round, a seeker out of strikes hands it to the hider, so
 * does the clock, a shared lead sends everyone round to hide again, and the most rounds won takes
 * the game. Its end takes the crowd away.
 */
public final class CrowdHides implements FabricClientGameTest {
	private static final int FLOOR = 32;
	private static final int CROWD = 8;
	private static final int STRIKES = 2;
	private static final long SEED = 20261219L;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "npcd-justfatlard", session -> {
			HideInTheCrowd game = new HideInTheCrowd();
			TestRun[] run = new TestRun[1];
			List<Vec3> started = new ArrayList<>();

			session.onServer(server -> {
				var source = server.createCommandSourceStack().withSuppressedOutput();
				server.getCommands().performPrefixedCommand(source, "gamerule spawn_mobs false");
				server.getCommands().performPrefixedCommand(source, "time set day");
				ServerPlayer player = session.player();
				ServerLevel level = (ServerLevel) player.level();
				BlockPos corner = player.blockPosition().offset(-FLOOR / 2, 40, -FLOOR / 2);
				for (int x = 0; x < FLOOR; x++) for (int z = 0; z < FLOOR; z++) {
					level.setBlockAndUpdate(corner.offset(x, 0, z), Blocks.STONE.defaultBlockState());
					for (int y = 1; y <= 4; y++) level.setBlockAndUpdate(corner.offset(x, y, z), Blocks.AIR.defaultBlockState());
				}
				BlockPos center = corner.offset(FLOOR / 2, 1, FLOOR / 2);
				player.teleportTo(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
				FakePlayer other = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Wanderer"));
				other.setPos(center.getX() + 2.5, center.getY(), center.getZ() + 0.5);
				run[0] = new TestRun(level, center, List.of(player, other));

				game.begin(run[0]);
				game.joined(run[0], player);
				game.joined(run[0], other);
				HideInTheCrowd.State state = game.state(run[0]);
				check(state.crowd.people().size() == CROWD, "the crowd is " + state.crowd.people().size() + ", not " + CROWD);
				for (Npc npc : state.crowd.people()) {
					check(!npc.isCustomNameVisible(), "one of the crowd shows a name");
					started.add(npc.position());
				}

				game.tick(run[0]);
				check(state.phase == HideInTheCrowd.Phase.COUNTING && state.hider != null, "two players and no round started: " + state.phase);
				ServerPlayer hider = byId(run[0], state.hider);
				ServerPlayer seeker = other(run[0], hider);
				dressedAs(state, hider);
				check(slowed(hider), "the hider is not slowed to the crowd's walk");
				check(seeker.hasEffect(MobEffects.BLINDNESS), "the seeker can see while the hider slips in");
				check(game.hit(run[0], seeker, state.crowd.people().getFirst()) == InteractionResult.FAIL && state.strikes.isEmpty(),
					"a hit while counting was a strike, or landed");
				for (int i = 0; i < HideInTheCrowd.COUNT; i++) game.tick(run[0]);
				check(state.phase == HideInTheCrowd.Phase.SEEKING, "the seeking did not start after the count: " + state.phase);
			});

			// Real ticks for the crowd to walk in.
			session.waitTicks(80);

			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			List<Integer> ids = new ArrayList<>();
			session.onServer(server -> {
				HideInTheCrowd.State state = game.state(run[0]);
				int moved = 0;
				for (int i = 0; i < state.crowd.people().size(); i++) {
					if (state.crowd.people().get(i).position().distanceTo(started.get(i)) > 1) moved++;
					ids.add(state.crowd.people().get(i).getId());
				}
				check(moved > 0, "nobody in the crowd moved");
			});
			String named = context.computeOnClient(client -> {
				for (int id : ids) {
					Entity entity = client.level.getEntity(id);
					if (entity == null) continue;
					var drawn = client.getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 0F);
					if (drawn.nameTag != null) return drawn.nameTag.getString();
				}
				return null;
			});
			check(named == null, "one of the crowd is drawn with a name over it: " + named);

			UUID[] firstHider = new UUID[1];
			session.onServer(server -> {
				HideInTheCrowd.State state = game.state(run[0]);
				ServerPlayer hider = byId(run[0], state.hider);
				ServerPlayer seeker = other(run[0], hider);
				firstHider[0] = hider.getUUID();

				// Straying from the crowd rings a bell.
				Vec3 was = hider.position();
				int bells = state.bells;
				state.bellWait = 0;
				hider.setPos(run[0].center().getX() + FLOOR, was.y, was.z);
				game.tick(run[0]);
				check(state.bells == bells + 1, "the hider strayed from the crowd and no bell rang");
				hider.setPos(was.x, was.y, was.z);

				// Round one: two wrong hits, and the seeker is out, which hands the hider the round.
				Npc wrong = state.crowd.people().getFirst();
				float health = wrong.getHealth();
				check(game.hit(run[0], seeker, wrong) == InteractionResult.FAIL, "a hit on the crowd was let land");
				check(state.strikes.getOrDefault(seeker.getUUID(), 0) == 1, "a hit on the crowd was not a strike");
				check(wrong.getHealth() == health && !wrong.isRemoved(), "a hit on the crowd hurt it");
				check(game.status(run[0], seeker).contains("strikes 1 of " + STRIKES), "the seeker's line is " + game.status(run[0], seeker));
				game.hit(run[0], seeker, state.crowd.people().get(1));
				check(state.wins.getOrDefault(hider.getUUID(), 0) == 1 && state.phase == HideInTheCrowd.Phase.BETWEEN,
					"the seeker struck out and the hider did not take the round: " + state.wins + " " + state.phase);
				check(!slowed(hider) && hider.hasEffect(MobEffects.GLOWING), "the last hider is still slowed, or not shown");

				// Round two: the other hides and runs out the clock.
				for (int i = 0; i < HideInTheCrowd.BREAK; i++) game.tick(run[0]);
				check(state.round == 2 && state.hider != null && !state.hider.equals(firstHider[0]), "the second round's hider is not the other player");
				hider = byId(run[0], state.hider);
				dressedAs(state, hider);
				for (int i = 0; i < HideInTheCrowd.COUNT + run[0].number(HideInTheCrowd.ROUND); i++) game.tick(run[0]);
				check(state.wins.getOrDefault(hider.getUUID(), 0) == 1 && state.phase == HideInTheCrowd.Phase.BETWEEN,
					"a hider unfound till the clock ran out did not take the round: " + state.wins + " " + state.phase);

				// One each: everyone hides again. Round three, the hider is found.
				for (int i = 0; i < HideInTheCrowd.BREAK; i++) game.tick(run[0]);
				check(run[0].said.stream().anyMatch(line -> line.contains("lead is shared")), "a shared lead was not played off");
				check(state.round == 3 && state.phase == HideInTheCrowd.Phase.COUNTING, "no third round after a shared lead");
				hider = byId(run[0], state.hider);
				seeker = other(run[0], hider);
				for (int i = 0; i < HideInTheCrowd.COUNT; i++) game.tick(run[0]);
				check(game.hit(run[0], seeker, hider) == InteractionResult.FAIL, "a hit on the hider was let land");
				check(state.wins.getOrDefault(seeker.getUUID(), 0) == 2 && state.phase == HideInTheCrowd.Phase.BETWEEN,
					"finding the hider did not win the seeker the round: " + state.wins + " " + state.phase);
				ServerPlayer leading = seeker;

				// Round four: the leader hides, and the seeker strikes out, which makes it three to one.
				for (int i = 0; i < HideInTheCrowd.BREAK; i++) game.tick(run[0]);
				check(leading.getUUID().equals(state.hider), "the same player hid twice in one go round");
				seeker = other(run[0], leading);
				for (int i = 0; i < HideInTheCrowd.COUNT; i++) game.tick(run[0]);
				for (int i = 0; i < STRIKES; i++) game.hit(run[0], seeker, state.crowd.people().get(i));
				for (int i = 0; i < HideInTheCrowd.BREAK; i++) game.tick(run[0]);
				check(run[0].winner == leading && state.phase == HideInTheCrowd.Phase.OVER,
					"the most rounds won did not take the game: " + (run[0].winner == null ? "nobody" : run[0].winner.getPlainTextName()) + " " + state.wins);

				List<Npc> crowd = List.copyOf(state.crowd.people());
				game.end(run[0]);
				check(crowd.stream().allMatch(Entity::isRemoved), "the crowd outlived its game");
				check(!slowed(session.player()), "the test's player is still slowed after the game");
			});
		});
		if (Pictures.wanted()) picture(context);
		System.out.println("[npcd test] PASSED CrowdHides");
	}

	/**
	 * The hide in the crowd page's picture: a round under way on open grass, the crowd at its
	 * default size all in the hider's face, seen as a seeker sees it once the count is done. The
	 * hider is a fake player, which no client draws, so somewhere in it is nobody to find; the
	 * crowd is the game's own, made, dressed and walked by it.
	 */
	private static void picture(ClientGameTestContext context) {
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);

			BlockPos spawn = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos plains = server.computeOnServer(s -> Pictures.flattest(s.overworld(), spawn, "minecraft:plains", 800, 48));
			check(plains != null, "no plains near spawn on seed " + SEED);
			server.runCommand("tp @a %d 200 %d".formatted(plains.getX(), plains.getZ()));
			Pictures.settle(context, connection);
			BlockPos ground = server.computeOnServer(s -> Pictures.dryGround(s.overworld(), plains.getX(), plains.getZ(), 24));
			check(ground != null, "no dry ground in the plains at " + plains);
			server.runOnServer(s -> Pictures.clearAround(s.overworld(), ground, 28, 16));
			int x = ground.getX(), y = ground.getY(), z = ground.getZ();
			// The arena's flat open ground, a little wider than the game's.
			server.runCommand("fill %d %d %d %d %d %d minecraft:grass_block".formatted(x - 22, y - 2, z - 22, x + 22, y - 1, z + 22));
			server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(x - 22, y, z - 22, x + 22, y + 6, z + 22));

			HideInTheCrowd game = new HideInTheCrowd();
			TestRun[] run = new TestRun[1];
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				FakePlayer hider = FakePlayer.get(level, new GameProfile(UUID.nameUUIDFromBytes("crowd-hider".getBytes()), "Juniper"));
				FakePlayer seeker = FakePlayer.get(level, new GameProfile(UUID.nameUUIDFromBytes("crowd-seeker".getBytes()), "Rowan"));
				hider.setPos(x + 0.5, y, z + 0.5);
				seeker.setPos(x + 0.5, y, z + 14.5);
				run[0] = new TestRun(level, new BlockPos(x, y, z), List.of(hider, seeker));
				run[0].numbers.put(HideInTheCrowd.CROWD.key(), HideInTheCrowd.CROWD.byDefault());
				run[0].numbers.put(HideInTheCrowd.ROUND.key(), HideInTheCrowd.ROUND.byDefault());
				game.begin(run[0]);
				game.joined(run[0], hider);
				game.joined(run[0], seeker);
				// The seeker has had a turn, so the hider is the one picked.
				game.state(run[0]).hidden.add(seeker.getUUID());
				game.tick(run[0]);
				for (int i = 0; i < HideInTheCrowd.COUNT; i++) game.tick(run[0]);
				check(game.state(run[0]).phase == HideInTheCrowd.Phase.SEEKING, "the round is not on for its picture");
			});
			try {
				// Some seconds of the game's own, for the crowd to spread out and walk.
				for (int second = 0; second < 8; second++) {
					context.waitTicks(20);
					server.runOnServer(s -> game.tick(run[0]));
				}
				// A seeker's eye at the edge of the ground, a little above the crowd, narrow so it fills the frame.
				Pictures.look(server, new Vec3(x + 0.5, y + 2.5, z + 21.5), new Vec3(x + 0.5, y + 0.6, z - 1.5));
				int fov = context.computeOnClient(client -> client.options.fov().get());
				context.runOnClient(client -> client.options.fov().set(50));
				Pictures.shoot(context, connection, "hide_in_the_crowd");
				context.runOnClient(client -> client.options.fov().set(fov));
			} finally {
				server.runOnServer(s -> game.end(run[0]));
			}
		}
	}

	private static void dressedAs(HideInTheCrowd.State state, ServerPlayer hider) {
		for (Npc npc : state.crowd.people()) {
			check(hider.getUUID().equals(npc.getProfile().partialProfile().id()), "one of the crowd is not dressed as the hider");
		}
	}

	private static boolean slowed(ServerPlayer player) {
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		return speed != null && speed.hasModifier(justfatlard.npcd.Main.id("crowd_pace"));
	}

	private static ServerPlayer byId(GameRun run, @Nullable UUID id) {
		return run.players().stream().filter(player -> player.getUUID().equals(id)).findFirst().orElseThrow();
	}

	private static ServerPlayer other(GameRun run, ServerPlayer one) {
		return run.players().stream().filter(player -> player != one).findFirst().orElseThrow();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}

	/** The arena as the game sees it, on the test's floor, with the round shortened and the crowd small. */
	private static final class TestRun implements GameRun {
		private final ServerLevel level;
		private final BlockPos center;
		private final List<ServerPlayer> players;
		private final CompoundTag data = new CompoundTag();
		final Map<String, Integer> numbers = new HashMap<>(Map.of(
			HideInTheCrowd.CROWD.key(), CROWD, HideInTheCrowd.ROUND.key(), 30, HideInTheCrowd.STRIKES.key(), STRIKES));
		final List<String> said = new ArrayList<>();
		@Nullable ServerPlayer winner;

		TestRun(ServerLevel level, BlockPos center, List<ServerPlayer> players) {
			this.level = level;
			this.center = center;
			this.players = players;
		}

		@Override public String id() { return "crowd-test"; }
		@Override public ServerLevel level() { return level; }
		@Override public List<ServerPlayer> players() { return players; }
		@Override public boolean alone() { return false; }
		@Override public int firstLevel() { return 0; }
		@Override public BlockPos center() { return center; }
		@Override public BlockPos at(int east, int y, int south) { return center.offset(east - FLOOR / 2, y, south - FLOOR / 2); }
		@Override public int width() { return FLOOR; }
		@Override public int team(ServerPlayer player) { return -1; }
		@Override public CompoundTag data() { return data; }
		@Override public void tell(String words) { said.add(words); }
		@Override public @Nullable BlockPos place(String name, int east, int south, int reach, int headroom, boolean guarded) { return null; }
		@Override public @Nullable BlockPos placed(String name) { return null; }
		@Override public void release(String name) {}
		@Override public int teams() { return 0; }
		@Override public String teamName(int team) { return "Team " + (team + 1); }
		@Override public BlockPos start(int team) { return center; }
		@Override public int secondsLeft() { return -1; }
		@Override public void title(ServerPlayer player, String title, @Nullable String subtitle) {}
		@Override public void keep(Entity mob) {}
		@Override public void watch(net.minecraft.server.level.ServerPlayer player) {}
		@Override public boolean toggle(Setting.Toggle setting) { return setting.byDefault(); }
		@Override public int number(Setting.Number setting) { return numbers.getOrDefault(setting.key(), setting.byDefault()); }
		@Override public String choice(Setting.Choice setting) { return setting.byDefault(); }
		@Override public void winPlayer(ServerPlayer player, String how) { winner = player; }
		@Override public void winTeam(int team, String how) {}
		@Override public void winTogether(String how) {}
		@Override public void end(String why) { said.add(why); }
		@Override public int solved(ServerPlayer player) { return 0; }
		@Override public void solve(ServerPlayer player, int level) {}
		@Override public Guide guide(String name, @Nullable String disguise, BlockPos at, float yaw, Consumer<ServerPlayer> clicked) {
			throw new UnsupportedOperationException("hide in the crowd stands no guide");
		}
	}
}
