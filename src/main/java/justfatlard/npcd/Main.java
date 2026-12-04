package justfatlard.npcd;

import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** NPCs: characters in any skin or model that walk, talk and answer a click, scripted by commands or other mods. */
public class Main implements ModInitializer {
	public static final String MOD_ID = "npcd-justfatlard";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		Access.init();
		Npcd.register();
		PandoricalApi.content().registerModAssets(MOD_ID);
		NpcCommands.settings(PandoricalApi.settings().serverGroup(MOD_ID, "NPCs"));
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> NpcCommands.register(dispatcher));
		LOGGER.info("[{}] NPCs", MOD_ID);
	}
}
