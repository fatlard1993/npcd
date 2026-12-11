package justfatlard.npcd.quests;

import justfatlard.npcd.Main;
import justfatlard.pandorical.npc.Npc;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * NPCs as quest givers, when Village Quests is installed, and nothing at all when it is not.
 *
 * <p>This class names none of Village Quests' types; {@link VillageQuestsLink} does, and is made
 * only once the mod is known to be loaded. A Village Quests too old to have quest givers is found
 * out at the first call, warned about once, and left alone after.
 */
public final class Quests {
	private Quests() {}

	/** Village Quests' mod id, which is not its folder's name. */
	public static final String VILLAGE_QUESTS = "village-quests-justfatlard";

	private static @Nullable Link link;
	private static boolean looked;

	/** What the NPC side needs from a quest mod. */
	interface Link {
		boolean answer(Npc npc, ServerPlayer player);

		void gone(Npc npc);
	}

	public static boolean available() {
		return link() != null;
	}

	/** A click: true when Village Quests had something to say, and has opened the conversation. */
	public static boolean answer(Npc npc, ServerPlayer player) {
		Link found = link();
		if (found == null) return false;
		try {
			return found.answer(npc, player);
		} catch (LinkageError e) {
			broken(e);
			return false;
		}
	}

	/** The NPC is gone for good: errands from it, or to it, are called off. */
	public static void gone(Npc npc) {
		Link found = link();
		if (found == null) return;
		try {
			found.gone(npc);
		} catch (LinkageError e) {
			broken(e);
		} catch (RuntimeException e) {
			// Heard while the NPC unloads, where a throw would skip every listener after this one.
			Main.LOGGER.error("[{}] Calling off NPC {}'s errands threw", Main.MOD_ID, npc.getHandle(), e);
		}
	}

	private static @Nullable Link link() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded(VILLAGE_QUESTS)) link = new VillageQuestsLink();
		}
		return link;
	}

	private static void broken(LinkageError e) {
		link = null;
		Main.LOGGER.warn("[{}] Village Quests is installed but has no quest givers; NPCs will offer no errands until it is updated: {}",
			Main.MOD_ID, e.toString());
	}
}
