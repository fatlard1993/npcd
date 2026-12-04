package justfatlard.npcd;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * One thing an NPC does: the unit of its script. Hand one to {@link Npc#now} to do it at once,
 * dropping whatever it was doing, or to {@link Npc#then} to do it after everything already queued.
 * Both return {@link #done()}, which completes {@code true} when the task finished and
 * {@code false} when it failed or was dropped, so a mod can chain on it or simply queue a run of
 * tasks in order.
 *
 * <p>A task is used once. Make a fresh one for every queueing; the factories here are cheap.
 * Everything runs on the server thread, in the NPC's tick.
 *
 * <p>A mod with something these do not cover queues {@link #call} with its own code, or extends
 * this class: {@link #start} once, {@link #tick} until it says {@link Status#DONE} or
 * {@link Status#FAILED}, {@link #stop} if it is dropped first.
 */
public abstract class Task {

	public enum Status { RUNNING, DONE, FAILED }

	private final CompletableFuture<Boolean> done = new CompletableFuture<>();

	public final CompletableFuture<Boolean> done() {
		return done;
	}

	protected void start(Npc npc) {}

	protected abstract Status tick(Npc npc);

	/** Dropped before it finished: undo anything that should not outlast it. */
	protected void stop(Npc npc) {}

	private boolean dropped;

	/** Whether it ended because it was dropped, by {@link Npc#stop} or a {@link Npc#now}, rather than failing. */
	public final boolean wasDropped() {
		return dropped;
	}

	final void finish(boolean finished) {
		done.complete(finished);
	}

	final void drop() {
		dropped = true;
		done.complete(false);
	}

	/** Walk to the block, by a route around what is in the way. Fails if there is none, or it is stuck. */
	public static Task walk(BlockPos goal) {
		return walk(goal, Npc.WALK_SPEED);
	}

	/** @param speed blocks a tick, roughly: {@link Npc#WALK_SPEED} walks, {@link Npc#RUN_SPEED} runs */
	public static Task walk(BlockPos goal, double speed) {
		return new Task() {
			@Override
			protected void start(Npc npc) {
				npc.walkTo(goal, speed);
			}

			@Override
			protected Status tick(Npc npc) {
				return npc.walking();
			}

			@Override
			protected void stop(Npc npc) {
				npc.halt();
			}
		};
	}

	/** Keep within {@code distance} of the entity until dropped. Fails when the entity is gone. */
	public static Task follow(Entity target, double distance) {
		UUID id = target.getUUID();
		return new Task() {
			private int recheck;

			@Override
			protected Status tick(Npc npc) {
				Entity found = ((ServerLevel) npc.level()).getEntity(id);
				if (found == null || found.isRemoved()) {
					npc.halt();
					return Status.FAILED;
				}
				npc.face(found.getEyePosition());
				if (--recheck > 0) return Status.RUNNING;
				recheck = 10;
				if (npc.distanceTo(found) > distance + 1.5) {
					npc.walkTo(found.blockPosition(), Npc.RUN_SPEED);
				} else if (npc.distanceTo(found) <= distance) {
					npc.halt();
				}
				return Status.RUNNING;
			}

			@Override
			protected void stop(Npc npc) {
				npc.halt();
			}
		};
	}

	/** Turn to face a point. */
	public static Task look(Vec3 at) {
		return once(npc -> npc.face(at));
	}

	/** Turn to face an entity, where it is now. */
	public static Task lookAt(Entity at) {
		return once(npc -> npc.face(at.getEyePosition()));
	}

	/** Say something to everyone near, in chat, under the NPC's name. */
	public static Task say(Component message) {
		return once(npc -> npc.say(message));
	}

	/** Do nothing for a while. */
	public static Task pause(int ticks) {
		return new Task() {
			private int left = ticks;

			@Override
			protected Status tick(Npc npc) {
				return --left <= 0 ? Status.DONE : Status.RUNNING;
			}
		};
	}

	public static Task swing() {
		return once(npc -> npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true));
	}

	/** Stand, crouch, or any pose a mannequin takes. */
	public static Task pose(Pose pose) {
		return once(npc -> npc.setPose(pose));
	}

	/**
	 * Run a command as the NPC, at op level: {@code @s} is the NPC. Only for mods and ops: nothing
	 * reachable by a player who is not an op queues one.
	 */
	public static Task command(String command) {
		return once(npc -> npc.runCommand(command, LevelBasedPermissionSet.GAMEMASTER, npc));
	}

	/** A mod's own step, run once at its place in the queue. */
	public static Task call(Consumer<Npc> step) {
		return once(step);
	}

	private static Task once(Consumer<Npc> step) {
		return new Task() {
			@Override
			protected Status tick(Npc npc) {
				step.accept(npc);
				return Status.DONE;
			}
		};
	}
}
