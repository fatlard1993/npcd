package justfatlard.npcd;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import justfatlard.pandorical.api.EntityRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * NPCs, for other mods: make one, find one by its handle, and hear when one is clicked or loads.
 * What an NPC can then be told to do is on {@link Npc} and {@link Task}.
 *
 * <pre>{@code
 * Npc guide = Npcd.create(level, pos, 0F, "guide", null);
 * guide.setShownName(Component.literal("The Guide"));
 * guide.setSkin(new Skin.OfPlayer("Notch"));
 * guide.then(Task.walk(door));
 * guide.then(Task.say(Component.literal("This way.")));
 *
 * Npcd.INTERACT.register((npc, player) -> {
 *     if (!npc.getHandle().equals("guide")) return InteractionResult.PASS;
 *     npc.now(Task.lookAt(player));
 *     return InteractionResult.SUCCESS;
 * });
 * }</pre>
 *
 * <p>A mod that keeps NPCs of its own across restarts finds them again by handle, or listens to
 * {@link #LOAD}, since an NPC's queued tasks are not saved.
 */
public final class Npcd {
	private Npcd() {}

	private static final Pattern HANDLE = Pattern.compile("[a-z0-9_-]{1,32}");

	/**
	 * A mannequin's type, not an NPC's: on a client the game draws mannequins by their client class,
	 * so the factory builds the game's own client mannequin there, and an {@link Npc} on the server.
	 */
	@SuppressWarnings("unchecked")
	public static final EntityType<Mannequin> NPC = FabricEntityType.Builder.<Mannequin>createLiving((type, level) -> level.isClientSide()
				? Mannequin.create(type, level)
				: new Npc(type, level), MobCategory.MISC,
			living -> living.defaultAttributes(LivingEntity::createLivingAttributes))
		.sized(EntityTypes.MANNEQUIN.getWidth(), EntityTypes.MANNEQUIN.getHeight())
		.eyeHeight(EntityTypes.MANNEQUIN.getDimensions().eyeHeight())
		.clientTrackingRange(EntityTypes.MANNEQUIN.clientTrackingRange())
		.build(ResourceKey.create(Registries.ENTITY_TYPE, Main.id("npc")));

	@FunctionalInterface
	public interface Interact {
		/** PASS lets the next listener, then the NPC's own clicks, answer. */
		InteractionResult interact(Npc npc, ServerPlayer player);
	}

	@FunctionalInterface
	public interface Load {
		void loaded(Npc npc);
	}

	/** A player right-clicked an NPC. Listeners run before the clicks set on the NPC. */
	public static final Event<Interact> INTERACT = EventFactory.createArrayBacked(Interact.class,
		listeners -> (npc, player) -> {
			for (Interact listener : listeners) {
				InteractionResult result = listener.interact(npc, player);
				if (result != InteractionResult.PASS) return result;
			}
			return InteractionResult.PASS;
		});

	/** An NPC came into the world: made, or loaded with its chunk. Its queue is empty. */
	public static final Event<Load> LOAD = EventFactory.createArrayBacked(Load.class,
		listeners -> npc -> {
			for (Load listener : listeners) listener.loaded(npc);
		});

	private static final Map<String, Npc> LOADED = new HashMap<>();

	public static boolean isValidHandle(String handle) {
		return HANDLE.matcher(handle).matches();
	}

	/**
	 * Makes an NPC and puts it in the world.
	 *
	 * @param handle lower case letters, digits, {@code _} and {@code -}; unique on the server
	 * @param owner  the player directing it, or null for one only ops and mods direct
	 * @throws IllegalArgumentException if the handle is malformed or taken
	 */
	public static Npc create(ServerLevel level, Vec3 pos, float yaw, String handle, @Nullable UUID owner) {
		if (!isValidHandle(handle)) throw new IllegalArgumentException("Not a handle: " + handle);
		if (where(level.getServer(), handle).isPresent()) throw new IllegalArgumentException("Taken: " + handle);
		if (!(NPC.create(level, EntitySpawnReason.COMMAND) instanceof Npc npc)) throw new IllegalStateException("The NPC type made no NPC");
		npc.snapTo(pos.x, pos.y, pos.z, yaw, 0F);
		npc.setYHeadRot(yaw);
		npc.setYBodyRot(yaw);
		npc.setHandle(handle);
		npc.setOwner(owner);
		npc.setShownName(Component.literal(handle));
		level.addFreshEntity(npc);
		return npc;
	}

	/** The NPC by handle, if it is loaded. */
	public static Optional<Npc> find(MinecraftServer server, String handle) {
		return Optional.ofNullable(LOADED.get(handle));
	}

	/** Where the NPC by this handle is, or was when its chunk last unloaded. */
	public static Optional<NpcIndex.Entry> where(MinecraftServer server, String handle) {
		return NpcIndex.of(server).get(handle);
	}

	public static Collection<Npc> loaded() {
		return List.copyOf(LOADED.values());
	}

	/** Takes the NPC out of the world for good, and frees its handle. */
	public static void remove(Npc npc) {
		npc.stop();
		npc.discard();
	}

	static void register() {
		Registry.register(BuiltInRegistries.ENTITY_TYPE, Main.id("npc"), NPC);
		PandoricalApi.content().registerEntity(NPC, new EntityRegistration()
			.base(EntityTypes.MANNEQUIN)
			.vanillaFallback());

		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Npc npc) loaded(level, npc);
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Npc npc) unloaded(level, npc);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			Skins.forgetAll();
		});
	}

	private static void loaded(ServerLevel level, Npc npc) {
		NpcIndex index = NpcIndex.of(level.getServer());
		Optional<NpcIndex.Entry> known = index.get(npc.getHandle());
		// Summoned without a handle, or a copy of one whose handle is already someone else's.
		if (!isValidHandle(npc.getHandle()) || known.isPresent() && !known.get().id().equals(npc.getUUID())) {
			String was = npc.getHandle();
			npc.setHandle(freeHandle(index, isValidHandle(was) ? was : "npc"));
			if (!npc.hasCustomName()) npc.setShownName(Component.literal(npc.getHandle()));
			if (!was.isEmpty()) {
				Main.LOGGER.warn("[{}] Handle {} was taken; this NPC is now {}", Main.MOD_ID, was, npc.getHandle());
			}
		}
		index.put(npc);
		LOADED.put(npc.getHandle(), npc);
		npc.setLoaded(true);
		LOAD.invoker().loaded(npc);
	}

	private static void unloaded(ServerLevel level, Npc npc) {
		npc.setLoaded(false);
		LOADED.remove(npc.getHandle(), npc);
		NpcIndex index = NpcIndex.of(level.getServer());
		Entity.RemovalReason reason = npc.getRemovalReason();
		if (reason != null && reason.shouldDestroy()) {
			index.remove(npc);
			justfatlard.npcd.quests.Quests.gone(npc);
		}
		else if (index.get(npc.getHandle()).map(entry -> entry.id().equals(npc.getUUID())).orElse(true)) index.put(npc);
	}

	private static String freeHandle(NpcIndex index, String base) {
		String stem = base.length() > 28 ? base.substring(0, 28) : base;
		for (int n = 2; ; n++) {
			String candidate = stem + "-" + n;
			if (index.get(candidate).isEmpty()) return candidate;
		}
	}
}
