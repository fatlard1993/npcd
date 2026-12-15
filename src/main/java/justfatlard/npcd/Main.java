package justfatlard.npcd;

import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Making and scripting Pandorical's NPCs in game: the /npc command, who may use it, and what a click says, runs or offers. */
public class Main implements ModInitializer {
	public static final String MOD_ID = "npcd-justfatlard";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/npc", "Make NPCs and direct them: their looks, where they walk, what they say, and quests they give");
		Access.init();
		Scripts.register();
		PandoricalApi.content().registerModAssets(MOD_ID);
		NpcCommands.settings(PandoricalApi.settings().serverGroup(MOD_ID, "NPCs"));
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> NpcCommands.register(dispatcher));
		LOGGER.info("[{}] NPCs", MOD_ID);
	}
}
