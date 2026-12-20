package justfatlard.npcd.crowd;

import java.util.List;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pvp_dimensions.api.GameRun;
import justfatlard.pvp_dimensions.arena.Arena;
import justfatlard.pvp_dimensions.arena.Arenas;
import justfatlard.pvp_dimensions.arena.Games;
import justfatlard.pvp_dimensions.arena.Goals;
import justfatlard.pvp_dimensions.preset.Preset;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Hide in the crowd in a real arena, from the preset it ships: the crowd standing on the arena's
 * own ground and staying there, a lone player told the round waits for a second, and the crowd
 * gone with the arena.
 */
public final class CrowdInArena implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runOnServer(s -> {
				Preset preset = Games.kind(game());
				check(preset.activeGoal() == Preset.Goal.GAME && preset.game.equals(HideInTheCrowd.ID), "a new preset is not played for hide in the crowd");
				preset.waitingRoom = false;
				Arenas.Pending pending = Arenas.start(s, connection.getServerPlayer(), "crowd-in-arena", preset,
					new Arenas.Start(Arenas.Invite.NOBODY, List.of(), false, true), complaint -> {
						throw new AssertionError("the arena would not start: " + complaint);
					});
				check(pending != null, "no arena");
			});
			server.waitFor(s -> {
				Arena arena = arena(s);
				return arena != null && arena.phase == Arena.Phase.LIVE && connection.getServerPlayer().level().dimension().equals(arena.dimension);
			}, 2400);
			// Long enough for the arena to have turned away anything it would, and the crowd to have walked.
			context.waitTicks(100);

			List<Npc> crowd = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				GameRun run = GameRun.of(player);
				Arena arena = arena(s);
				HideInTheCrowd.State state = game().state(run);
				check(state.crowd.people().size() == HideInTheCrowd.CROWD.byDefault(),
					"the crowd is " + state.crowd.people().size() + " in a real arena, not " + HideInTheCrowd.CROWD.byDefault());
				for (Npc npc : state.crowd.people()) {
					check(!npc.isRemoved() && npc.level() == player.level(), "one of the crowd was taken away: " + npc.getRemovalReason());
					check(arena.footprint().containsBlock(npc.getX(), npc.getZ()), "one of the crowd wandered off the ground: " + npc.blockPosition());
					check(npc.onGround() || npc.isInWater(), "one of the crowd is not standing on anything: " + npc.blockPosition());
					check(!npc.isInWall(), "one of the crowd stands inside a block: " + npc.blockPosition());
				}
				check("Waiting for a second player".equals(Goals.status(arena, player.getUUID())),
					"a lone player's line reads " + Goals.status(arena, player.getUUID()));
				check(state.phase == HideInTheCrowd.Phase.WAITING, "a round started with one player: " + state.phase);
				List<Npc> people = List.copyOf(state.crowd.people());
				Arenas.end(s, arena, "the test is done");
				return people;
			});
			server.waitFor(s -> arena(s) == null, 400);
			server.runOnServer(s -> check(crowd.stream().allMatch(Npc::isRemoved), "the crowd outlived its arena"));
		}
	}

	private static HideInTheCrowd game() {
		return (HideInTheCrowd) java.util.Objects.requireNonNull(Games.game(HideInTheCrowd.ID), "hide in the crowd is not among the games: " + Games.games());
	}

	private static Arena arena(MinecraftServer server) {
		List<Arena> running = Arenas.running(server);
		return running.isEmpty() ? null : running.getFirst();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
