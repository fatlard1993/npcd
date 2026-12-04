package justfatlard.npcd;

import java.util.List;
import java.util.UUID;
import justfatlard.pandorical.api.Worker;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An NPC as Pandorical's program runner drives it: the same programs a copper golem runs, walked by
 * {@link Pathing}, with its owner's rights. An NPC an op made has no owner, so it opens only what is
 * open to everyone and breaks nothing anyone has locked: an op's NPC is not a key to the server.
 */
final class NpcWorker implements Worker {
	/** The runner asks every tick; a route is worked out again only this often, or when the goal moves. */
	private static final int REPLAN_TICKS = 20;

	private final Npc npc;
	private @Nullable BlockPos goal;
	private long plannedAt = Long.MIN_VALUE;

	NpcWorker(Npc npc) {
		this.npc = npc;
	}

	@Override
	public LivingEntity body() {
		return npc;
	}

	@Override
	public @Nullable UUID owner() {
		return npc.getOwner();
	}

	@Override
	public BlockPos home() {
		return npc.programHome();
	}

	@Override
	public void walkToward(BlockPos pos) {
		long now = npc.level().getGameTime();
		boolean moved = !pos.equals(goal);
		boolean stale = npc.walking() != justfatlard.npcd.Task.Status.RUNNING && now - plannedAt >= REPLAN_TICKS;
		if (!moved && !stale) return;
		goal = pos.immutable();
		plannedAt = now;
		npc.walkTo(goal, Npc.WALK_SPEED);
	}

	@Override
	public void walkToward(Entity target) {
		BlockPos at = target.blockPosition();
		// Something that moves is chased where it is now, but not re-planned for every step it takes.
		if (goal != null && goal.closerThan(at, 2) && npc.walking() == justfatlard.npcd.Task.Status.RUNNING) return;
		walkToward(at);
	}

	@Override
	public void lookAt(BlockPos pos) {
		npc.face(Vec3.atCenterOf(pos));
	}

	@Override
	public void lookAt(Entity target) {
		npc.face(target.getEyePosition());
	}

	@Override
	public boolean say(String text) {
		npc.say(Component.literal(text));
		return true;
	}

	@Override
	public void stand() {
		goal = null;
		npc.halt();
	}

	@Override
	public @Nullable BlockPos pathEnd(BlockPos pos) {
		List<BlockPos> route = Pathing.find(npc.level(), npc.blockPosition(), pos);
		return route == null ? null : route.getLast();
	}

	@Override
	public void failed(String why) {
		npc.programFailed(why);
	}
}
