package justfatlard.npcd.crowd;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;
import justfatlard.npcd.Main;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pandorical.npc.Task;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The look-alikes of one arena's hide in the crowd: Pandorical NPCs wandering the middle of the
 * ground, nameless, each wearing the profile of whoever hides this round. A profile rather than a
 * skin, so every client draws them as it draws the hider, whatever dressed the hider: an account's
 * own skin, or an image Offline Skins handed Pandorical for that player.
 */
final class Crowd {
	static final String TAG = Main.MOD_ID + ".crowd";

	private final String prefix;
	private final List<Npc> people = new ArrayList<>();
	private @Nullable ResolvableProfile wearing;

	Crowd(String runId) {
		this.prefix = "crowd-" + Integer.toHexString(runId.hashCode()).toLowerCase(Locale.ROOT) + "-";
	}

	List<Npc> people() {
		return people;
	}

	boolean holds(Npc npc) {
		return people.contains(npc);
	}

	/** How far from the middle the crowd walks: most of the ground, but never right up to its edge. */
	static int radius(int width) {
		return Math.clamp(width / 2 - 4, 4, 12);
	}

	/**
	 * Once a second: the gone ones made up, strays from a run that was not cleared away taken out,
	 * everyone dressed as the hider, and the idle given somewhere to go or a moment to stand.
	 */
	void keep(ServerLevel level, BlockPos center, int radius, int size, IntSupplier serial) {
		people.removeIf(npc -> npc.isRemoved() || npc.level() != level);
		for (Npc npc : List.copyOf(PandoricalApi.npcs().loaded())) {
			if (npc.getHandle().startsWith(prefix) && !people.contains(npc)) PandoricalApi.npcs().remove(npc);
		}
		while (people.size() > size) PandoricalApi.npcs().remove(people.removeLast());
		RandomSource random = level.getRandom();
		for (int tries = 0; people.size() < size && tries < size * 2; tries++) {
			BlockPos at = spot(level, center, radius, random);
			if (at == null) continue;
			Npc npc = make(level, at, random.nextFloat() * 360F, serial);
			if (npc != null) people.add(npc);
		}
		for (Npc npc : people) {
			if (wearing != null && !wearing.equals(npc.getProfile())) npc.setComponent(DataComponents.PROFILE, wearing);
			if (!npc.isIdle()) continue;
			BlockPos to = random.nextFloat() < 0.3F ? null : spot(level, center, radius, random);
			npc.then(to == null ? Task.pause(20 + random.nextInt(60)) : Task.walk(to));
		}
	}

	/** Everyone in the hider's profile, from now until another hides. */
	void dressAs(ServerPlayer hider) {
		wearing = ResolvableProfile.createResolved(hider.getGameProfile());
		for (Npc npc : people) npc.setComponent(DataComponents.PROFILE, wearing);
	}

	void clear() {
		for (Npc npc : people) {
			if (!npc.isRemoved()) PandoricalApi.npcs().remove(npc);
		}
		people.clear();
	}

	private @Nullable Npc make(ServerLevel level, BlockPos at, float yaw, IntSupplier serial) {
		for (int tries = 0; tries < 4; tries++) {
			String handle = prefix + serial.getAsInt();
			if (!PandoricalApi.npcs().isValidHandle(handle) || PandoricalApi.npcs().where(level.getServer(), handle).isPresent()) continue;
			Npc npc = PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(at), yaw, handle, null);
			npc.setCustomName(null);
			npc.setCustomNameVisible(false);
			npc.setLookAtPlayers(false);
			npc.addTag(TAG);
			if (wearing != null) npc.setComponent(DataComponents.PROFILE, wearing);
			return npc;
		}
		return null;
	}

	/** Somewhere to stand within {@code radius} of the middle, on ground already loaded, out of water. */
	static @Nullable BlockPos spot(ServerLevel level, BlockPos center, int radius, RandomSource random) {
		int x = center.getX() + random.nextInt(radius * 2 + 1) - radius;
		int z = center.getZ() + random.nextInt(radius * 2 + 1) - radius;
		if (!level.hasChunkAt(new BlockPos(x, center.getY(), z))) return null;
		BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
		if (Math.abs(at.getY() - center.getY()) > 8 || !level.getFluidState(at.below()).isEmpty()) return null;
		return at;
	}
}
