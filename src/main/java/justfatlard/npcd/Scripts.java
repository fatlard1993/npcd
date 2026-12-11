package justfatlard.npcd;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import justfatlard.npcd.quests.Quests;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.npc.Npc;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;

/**
 * What an op scripts on an NPC beyond what Pandorical's NPCs do themselves: what a click says or
 * runs, and the errands it offers through Village Quests. Kept on the NPC, saved with it, and
 * answered when it is clicked: an errand first, then the NPC's program, then its clicks.
 */
public final class Scripts {
	private Scripts() {}

	/**
	 * What a click does. A command runs as the player who clicked: at op level if an op set it,
	 * and otherwise with only what every player may do, so an op clicking a trap runs nothing an
	 * op could not be tricked into.
	 */
	public record Click(boolean command, String text, boolean asOp) {
		static final Codec<Click> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.BOOL.fieldOf("command").forGetter(Click::command),
			Codec.STRING.fieldOf("text").forGetter(Click::text),
			Codec.BOOL.optionalFieldOf("as_op", false).forGetter(Click::asOp)
		).apply(instance, Click::new));
	}

	/**
	 * An errand it offers the player who clicks it, with Village Quests installed: bring it
	 * something ({@code fetch}), carry something it hands over to another NPC ({@code deliver}), or
	 * go and tell another NPC something ({@code talk}). Plain data, so it is kept, and saved, with
	 * or without that mod; {@code target} is the other NPC's handle, empty for a fetch, and an empty
	 * {@code thanks} means a plain thank you.
	 */
	public record Errand(String key, String kind, ItemStack items, String target, String ask, String thanks,
		ItemStack reward, boolean repeatable) {
		public static final List<String> KINDS = List.of("fetch", "deliver", "talk");

		static final Codec<Errand> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("key").forGetter(Errand::key),
			Codec.STRING.fieldOf("kind").forGetter(Errand::kind),
			ItemStack.OPTIONAL_CODEC.optionalFieldOf("items", ItemStack.EMPTY).forGetter(Errand::items),
			Codec.STRING.optionalFieldOf("target", "").forGetter(Errand::target),
			Codec.STRING.fieldOf("ask").forGetter(Errand::ask),
			Codec.STRING.optionalFieldOf("thanks", "").forGetter(Errand::thanks),
			ItemStack.OPTIONAL_CODEC.optionalFieldOf("reward", ItemStack.EMPTY).forGetter(Errand::reward),
			Codec.BOOL.optionalFieldOf("repeatable", false).forGetter(Errand::repeatable)
		).apply(instance, Errand::new));

		public Errand {
			items = items.copy();
			reward = reward.copy();
		}

		public Errand withThanks(String thanks) {
			return new Errand(key, kind, items, target, ask, thanks, reward, repeatable);
		}

		public Errand withReward(ItemStack reward) {
			return new Errand(key, kind, items, target, ask, thanks, reward, repeatable);
		}

		public Errand withRepeatable(boolean repeatable) {
			return new Errand(key, kind, items, target, ask, thanks, reward, repeatable);
		}
	}

	private static final AttachmentType<List<Click>> CLICKS = AttachmentRegistry.<List<Click>>builder()
		.persistent(Click.CODEC.listOf())
		.buildAndRegister(Main.id("clicks"));

	private static final AttachmentType<List<Errand>> ERRANDS = AttachmentRegistry.<List<Errand>>builder()
		.persistent(Errand.CODEC.listOf())
		.buildAndRegister(Main.id("errands"));

	static void register() {
		PandoricalApi.npcs().load().register(Scripts::carryOver);
		PandoricalApi.npcs().interact().register((npc, player) -> {
			// An errand to offer, or one the player carries for or to it, before anything else it would say.
			if (Quests.answer(npc, player)) return InteractionResult.SUCCESS;
			// Its program's on click, when it has one for what the player holds, before the lines it was given to say.
			if (npc.answerWithProgram(player)) return InteractionResult.SUCCESS;
			List<Click> clicks = clicks(npc);
			if (clicks.isEmpty()) return InteractionResult.PASS;
			for (Click click : clicks) {
				if (!click.command()) npc.tell(player, Component.literal(click.text()));
				else npc.runCommand(click.text(), click.asOp() ? LevelBasedPermissionSet.GAMEMASTER : LevelBasedPermissionSet.ALL, player);
			}
			return InteractionResult.SUCCESS;
		});
		PandoricalApi.npcs().removed().register(Quests::gone);
	}

	// ---- What a click does ----

	public static List<Click> clicks(Npc npc) {
		return npc.getAttachedOrElse(CLICKS, List.of());
	}

	public static void addClick(Npc npc, Click click) {
		List<Click> clicks = new ArrayList<>(clicks(npc));
		clicks.add(click);
		npc.setAttached(CLICKS, List.copyOf(clicks));
	}

	public static void clearClicks(Npc npc) {
		npc.removeAttached(CLICKS);
	}

	// ---- The errands it offers ----

	public static List<Errand> errands(Npc npc) {
		return npc.getAttachedOrElse(ERRANDS, List.of());
	}

	public static Optional<Errand> errand(Npc npc, String key) {
		return errands(npc).stream().filter(errand -> errand.key().equals(key)).findFirst();
	}

	/** Adds it, or puts it in place of the one with its key, where that one was in the order. */
	public static void putErrand(Npc npc, Errand errand) {
		List<Errand> errands = new ArrayList<>(errands(npc));
		int at = -1;
		for (int i = 0; i < errands.size(); i++) {
			if (errands.get(i).key().equals(errand.key())) at = i;
		}
		if (at >= 0) errands.set(at, errand);
		else errands.add(errand);
		npc.setAttached(ERRANDS, List.copyOf(errands));
	}

	public static boolean removeErrand(Npc npc, String key) {
		List<Errand> errands = new ArrayList<>(errands(npc));
		boolean removed = errands.removeIf(errand -> errand.key().equals(key));
		if (removed) npc.setAttached(ERRANDS, List.copyOf(errands));
		return removed;
	}

	public static void clearErrands(Npc npc) {
		npc.removeAttached(ERRANDS);
	}

	/**
	 * Takes back what an NPC saved before its NPCs were Pandorical's kept in npcd's own part of the
	 * save, which Pandorical has held for this since: its clicks and its errands.
	 */
	private static void carryOver(Npc npc) {
		RegistryOps<net.minecraft.nbt.Tag> ops = npc.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		List<Click> clicks = new ArrayList<>(clicks(npc));
		for (CompoundTag tag : npc.takeLegacy("clicks")) {
			Click.CODEC.parse(ops, tag).resultOrPartial(problem -> warn(npc, "click", problem)).ifPresent(clicks::add);
		}
		if (!clicks.isEmpty()) npc.setAttached(CLICKS, List.copyOf(clicks));
		for (CompoundTag tag : npc.takeLegacy("errands")) {
			Errand.CODEC.parse(ops, tag).resultOrPartial(problem -> warn(npc, "errand", problem)).ifPresent(errand -> putErrand(npc, errand));
		}
	}

	private static void warn(Npc npc, String what, String problem) {
		Main.LOGGER.warn("[{}] NPC {} kept a {} that no longer reads: {}", Main.MOD_ID, npc.getHandle(), what, problem);
	}
}
