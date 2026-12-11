package justfatlard.npcd.quests;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import justfatlard.npcd.Main;
import justfatlard.npcd.Scripts;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pandorical.npc.NpcIndex;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.village_quests.api.QuestGivers;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * The only class that names Village Quests' types, through its public {@code api} package: an
 * NPC's saved errands handed to {@link QuestGivers} as it asks, with each other NPC an errand
 * goes to found by its handle.
 */
final class VillageQuestsLink implements Quests.Link {

	@Override
	public boolean answer(Npc npc, ServerPlayer player) {
		if (!(npc.level() instanceof ServerLevel level)) return false;
		List<QuestGivers.Errand> errands = new ArrayList<>();
		for (Scripts.Errand errand : Scripts.errands(npc)) {
			QuestGivers.Errand made = made(level.getServer(), npc, errand);
			if (made != null) errands.add(made);
		}
		if (errands.isEmpty() && !QuestGivers.involves(player, npc.getUUID())) return false;
		boolean talked = QuestGivers.talk(player, npc, errands);
		if (talked) npc.face(player.getEyePosition());
		return talked;
	}

	@Override
	public void gone(Npc npc) {
		if (npc.level() instanceof ServerLevel level) QuestGivers.gone(level.getServer(), npc.getUUID(), npc.getDisplayName().getString());
	}

	/** Its errand as Village Quests takes it, or null for one whose target is not an NPC any more. */
	private static QuestGivers.@Nullable Errand made(MinecraftServer server, Npc npc, Scripts.Errand errand) {
		QuestGivers.Kind kind = switch (errand.kind()) {
			case "fetch" -> QuestGivers.Kind.FETCH;
			case "deliver" -> QuestGivers.Kind.DELIVER;
			case "talk" -> QuestGivers.Kind.TALK;
			default -> null;
		};
		if (kind == null) return null;
		QuestGivers.Target target = null;
		if (kind != QuestGivers.Kind.FETCH) {
			Optional<NpcIndex.Entry> entry = PandoricalApi.npcs().where(server, errand.target());
			if (entry.isEmpty()) return null;
			String name = PandoricalApi.npcs().find(server, errand.target()).map(other -> other.getDisplayName().getString()).orElse(errand.target());
			target = new QuestGivers.Target(entry.get().id(), name);
		}
		try {
			return new QuestGivers.Errand(errand.key(), kind, errand.items(), target, errand.ask(),
				errand.thanks().isBlank() ? null : errand.thanks(), errand.reward(), errand.repeatable());
		} catch (IllegalArgumentException e) {
			Main.LOGGER.warn("[{}] NPC {} has an errand Village Quests will not take: {}", Main.MOD_ID, npc.getHandle(), e.getMessage());
			return null;
		}
	}
}
