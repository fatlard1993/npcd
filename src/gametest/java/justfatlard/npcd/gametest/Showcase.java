package justfatlard.npcd.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.pandorical.npc.Npc;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * The picture for the readme and the mod page: a market stall in the plains kept by NPCs, a
 * shopkeeper behind the counter, a guard beside it and a guide drawn as a villager, each made and
 * dressed with this mod's commands.
 */
public final class Showcase implements FabricClientGameTest {
	private static final long SEED = 20261005L;

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);

			BlockPos spawn = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos plains = server.computeOnServer(s -> Pictures.flattest(s.overworld(), spawn, "minecraft:plains", 800, 32));
			check(plains != null, "no plains near spawn on seed " + SEED);
			server.runCommand("tp @a %d 200 %d".formatted(plains.getX(), plains.getZ()));
			Pictures.settle(context, connection);
			BlockPos at = server.computeOnServer(s -> Pictures.dryGround(s.overworld(), plains.getX(), plains.getZ(), 24));
			check(at != null, "no dry ground in the plains at " + plains);
			server.runOnServer(s -> Pictures.clearAround(s.overworld(), at, 12, 12));

			// A stall: a counter of barrels under a striped awning, goods on top.
			int x = at.getX(), y = at.getY(), z = at.getZ();
			// Level grass round it, so the stall stands on the ground rather than on a step.
			server.runCommand("fill %d %d %d %d %d %d minecraft:grass_block".formatted(x - 9, y - 2, z - 5, x + 9, y - 1, z + 14));
			server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(x - 9, y, z - 5, x + 9, y + 5, z + 14));
			server.runCommand("fill %d %d %d %d %d %d minecraft:spruce_planks".formatted(x - 3, y - 1, z - 2, x + 3, y - 1, z + 2));
			server.runCommand("fill %d %d %d %d %d %d minecraft:barrel[facing=up]".formatted(x - 2, y, z, x + 2, y, z));
			for (int post : new int[] {-3, 3}) {
				server.runCommand("fill %d %d %d %d %d %d minecraft:spruce_fence".formatted(x + post, y, z - 1, x + post, y + 2, z - 1));
				server.runCommand("fill %d %d %d %d %d %d minecraft:spruce_fence".formatted(x + post, y, z + 1, x + post, y + 2, z + 1));
			}
			for (int dx = -3; dx <= 3; dx++) {
				String wool = (dx & 1) == 0 ? "red_wool" : "white_wool";
				server.runCommand("fill %d %d %d %d %d %d minecraft:%s".formatted(x + dx, y + 3, z - 1, x + dx, y + 3, z + 1, wool));
			}
			server.runCommand("setblock %d %d %d minecraft:flower_pot".formatted(x - 2, y + 1, z));
			server.runCommand("setblock %d %d %d minecraft:cake".formatted(x + 1, y + 1, z));
			server.runCommand("setblock %d %d %d minecraft:lantern".formatted(x + 2, y + 1, z));

			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				Npc keeper = PandoricalApi.npcs().create(level, new Vec3(x + 0.5, y, z - 0.9), 0F, "shopkeeper", null);
				keeper.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
				keeper.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.EMERALD));
				Npc guard = PandoricalApi.npcs().create(level, new Vec3(x + 3.6, y, z + 2.8), -15F, "guard", null);
				guard.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
				guard.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
				guard.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
				guard.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
				guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
				guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
				Npc guide = PandoricalApi.npcs().create(level, new Vec3(x - 2.6, y, z + 3.2), 20F, "guide", null);
				guide.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.MAP));
				run(s, "npc shopkeeper name Mabel the Grocer");
				run(s, "npc guard name Captain Brand");
				run(s, "npc guide name The Guide");
				run(s, "npc guide disguise minecraft:villager");
			});
			context.waitTicks(20);

			// Square on from the front, low, aimed at the awning: the crosshair a spectator gets over
			// an NPC or a barrel is not drawn over cloth.
			Pictures.look(server, new Vec3(x + 0.5, y - 0.2, z + 12.5), new Vec3(x + 0.5, y + 2.2, z + 0.5));
			// The HUD back for this one frame: an NPC's name over its head is drawn only with it.
			// And a narrow lens, so the stall fills the frame from far enough back to see it whole.
			int fov = context.computeOnClient(client -> client.options.fov().get());
			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
				client.options.fov().set(40);
			});
			Pictures.shoot(context, connection, "market");
			context.runOnClient(client -> client.options.fov().set(fov));
		}
	}

	private static void run(MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
