package justfatlard.npcd.gametest;

import java.util.List;
import justfatlard.npcd.Pathing;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * An NPC's route goes round what an ice cave sets in its way: across a floor in the sky, a band of
 * brittle ice it would crack by walking on, and a row of icicles standing up from the floor, each
 * with one stone gap at the far end. An icicle is too tall to walk through, but its point is ground
 * a jump can reach, and the short way over the row. The route is the one a walk would follow, so a
 * step on the brittle ice or onto an icicle is a step an NPC would take.
 */
public final class KeepsOffIce implements FabricClientGameTest {

	private static final int FLOOR = 12;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "npcd-justfatlard", session -> session.onServer(server -> {
			ServerLevel level = (ServerLevel) session.player().level();
			BlockPos corner = session.player().blockPosition().above(60);
			for (int x = 0; x < FLOOR; x++) for (int z = 0; z < FLOOR; z++) {
				level.setBlockAndUpdate(corner.offset(x, 0, z), Blocks.STONE.defaultBlockState());
				for (int y = 1; y <= 4; y++) level.setBlockAndUpdate(corner.offset(x, y, z), Blocks.AIR.defaultBlockState());
			}
			// Two bands across the floor, the gap in each at the far side from the walk's straight line.
			for (int x = 0; x < FLOOR - 1; x++) {
				level.setBlock(corner.offset(x, 0, 4), Blocks.BRITTLE_ICE.defaultBlockState(), Block.UPDATE_CLIENTS);
				level.setBlock(corner.offset(x, 1, 8), Blocks.ICICLE.defaultBlockState(), Block.UPDATE_CLIENTS);
			}

			List<BlockPos> route = Pathing.find(level, corner.offset(1, 1, 1), corner.offset(1, 1, FLOOR - 2));
			if (route == null) throw new AssertionError("no route round brittle ice and icicles, though there is a gap in each");
			for (BlockPos feet : route) {
				if (level.getBlockState(feet.below()).is(Blocks.BRITTLE_ICE)) {
					throw new AssertionError("the route walks across brittle ice at " + feet + ": " + route);
				}
				if (level.getBlockState(feet.below()).is(Blocks.ICICLE)) {
					throw new AssertionError("the route climbs over the icicles at " + feet + ": " + route);
				}
			}
		}));
	}
}
