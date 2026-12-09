package justfatlard.npcd;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Walking routes for an NPC, which is a mannequin and not a mob, so the game's own navigation is
 * not open to it. A* over the blocks a two-high body can stand in: a step of one up (by a jump),
 * a drop of up to three, and corners cut only where both sides are open. It keeps out of lava,
 * fire, and what pricks or slows, keeps off brittle ice it would crack, wades shallow water at a
 * cost and never goes under. Closed doors are walls. Nothing in unloaded chunks is walked through.
 */
public final class Pathing {
	private Pathing() {}

	public static final int MAX_DROP = 3;
	/** How many blocks the search looks at before it gives up: enough for a hundred blocks of street. */
	private static final int BUDGET = 6000;

	private record Step(BlockPos pos, double cost) {}

	/** Clockwise, so each pair of neighbours in it brackets a diagonal. */
	private static final Direction[] AROUND = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

	/**
	 * A route from {@code start} to {@code goal}, both the block the feet are in, or null if none was
	 * found. A goal nobody can stand in (a chest, a lever on a wall) is reached by standing beside it:
	 * within a block across, from two below to one above.
	 */
	public static @Nullable List<BlockPos> find(Level level, BlockPos start, BlockPos goal) {
		BlockPos target = goal;
		Predicate<BlockPos> arrived;
		if (standable(level, goal)) {
			arrived = goal::equals;
		} else if (standable(level, goal.below())) {
			target = goal.below();
			arrived = goal.below()::equals;
		} else {
			arrived = at -> !at.equals(goal) && Math.abs(at.getX() - goal.getX()) <= 1 && Math.abs(at.getZ() - goal.getZ()) <= 1
				&& at.getY() - goal.getY() >= -2 && at.getY() - goal.getY() <= 1;
		}
		if (arrived.test(start)) return List.of(start);
		Map<BlockPos, BlockPos> from = new HashMap<>();
		Map<BlockPos, Double> spent = new HashMap<>();
		PriorityQueue<Step> open = new PriorityQueue<>((a, b) -> Double.compare(a.cost, b.cost));
		spent.put(start, 0.0);
		open.add(new Step(start, distance(start, target)));

		int looked = 0;
		while (!open.isEmpty() && looked++ < BUDGET) {
			BlockPos at = open.poll().pos;
			if (arrived.test(at)) return route(from, at);
			double here = spent.get(at);
			for (Step next : neighbours(level, at)) {
				double cost = here + next.cost;
				Double known = spent.get(next.pos);
				if (known != null && known <= cost) continue;
				spent.put(next.pos, cost);
				from.put(next.pos, at);
				open.add(new Step(next.pos, cost + distance(next.pos, target)));
			}
		}
		return null;
	}

	private static List<BlockPos> route(Map<BlockPos, BlockPos> from, BlockPos end) {
		List<BlockPos> route = new ArrayList<>();
		for (BlockPos at = end; at != null; at = from.get(at)) route.add(at);
		Collections.reverse(route);
		return route;
	}

	private static double distance(BlockPos a, BlockPos b) {
		return Math.sqrt(a.distSqr(b));
	}

	private static List<Step> neighbours(Level level, BlockPos at) {
		List<Step> steps = new ArrayList<>(8);
		boolean[] flat = new boolean[4];
		for (int i = 0; i < 4; i++) {
			BlockPos side = at.relative(AROUND[i]);
			if (standable(level, side)) {
				steps.add(new Step(side, cost(level, side, 1.0)));
				flat[i] = true;
			} else if (standable(level, side.above()) && open(level, at.above(2))) {
				steps.add(new Step(side.above(), cost(level, side.above(), 1.5)));
			} else if (open(level, side) && open(level, side.above())) {
				for (int drop = 1; drop <= MAX_DROP; drop++) {
					BlockPos down = side.below(drop);
					if (standable(level, down)) {
						steps.add(new Step(down, cost(level, down, 1.0 + 0.5 * drop)));
						break;
					}
					if (!open(level, down)) break;
				}
			}
		}
		// A diagonal needs both sides it passes between.
		for (int a = 0; a < 4; a++) {
			int b = (a + 1) % 4;
			if (!flat[a] || !flat[b]) continue;
			BlockPos corner = at.relative(AROUND[a]).relative(AROUND[b]);
			if (standable(level, corner)) steps.add(new Step(corner, cost(level, corner, Math.sqrt(2))));
		}
		return steps;
	}

	private static double cost(Level level, BlockPos feet, double base) {
		return level.getFluidState(feet).is(FluidTags.WATER) ? base * 4 : base;
	}

	/** Feet can be in this block: room for the body, and something to stand on. */
	public static boolean standable(Level level, BlockPos feet) {
		if (!level.isLoaded(feet)) return false;
		if (!open(level, feet) || !open(level, feet.above())) return false;
		if (level.getFluidState(feet.above()).is(FluidTags.WATER)) return false;
		BlockState below = level.getBlockState(feet.below());
		if (harmful(below) || below.is(Blocks.BRITTLE_ICE)) return false;
		return !below.getCollisionShape(level, feet.below()).isEmpty() || low(level, feet);
	}

	/** A body passes through: nothing solid above a carpet's or slab's height, and nothing that hurts. */
	private static boolean open(Level level, BlockPos pos) {
		if (!level.isLoaded(pos)) return false;
		BlockState state = level.getBlockState(pos);
		if (harmful(state) || level.getFluidState(pos).is(FluidTags.LAVA)) return false;
		VoxelShape shape = state.getCollisionShape(level, pos);
		return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.5;
	}

	/** A slab, carpet or snow layer under the feet, which is ground of its own. */
	private static boolean low(Level level, BlockPos feet) {
		VoxelShape shape = level.getBlockState(feet).getCollisionShape(level, feet);
		return !shape.isEmpty() && shape.max(Direction.Axis.Y) <= 0.5;
	}

	/**
	 * What the feet should never be in or on. The game's own pathfinding tags carry most of it, so a
	 * datapack that teaches mobs to avoid a block teaches NPCs too: what pricks (cactus, berry
	 * bushes), what hurts to brush past (wither roses, and the spikes of icicles, dripstone and
	 * sulfur), powder snow and honey.
	 */
	private static boolean harmful(BlockState state) {
		return state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.MAGMA_BLOCK)
			|| state.is(BlockTags.PATHFINDING_DAMAGING) || state.is(BlockTags.PATHFINDING_DAMAGE_CAUTIOUS)
			|| state.is(BlockTags.PATHFINDING_POWDER_SNOW) || state.is(BlockTags.PATHFINDING_STICKY)
			|| state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW)
			|| state.is(Blocks.WITHER_ROSE) || state.is(Blocks.COBWEB) || state.is(Blocks.LAVA);
	}
}
