package justfatlard.npcd.gametest;

import java.util.concurrent.CompletableFuture;
import justfatlard.npcd.Scripts;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pandorical.npc.Skin;
import justfatlard.pandorical.npc.Task;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * On a stone floor in the sky: an NPC made through the API walks around a wall to the far side,
 * a dropped walk is told apart from a failed one, a click says its line, a handle cannot be had
 * twice, a player's blow does not hurt it, and its skin is its profile. It runs the golems' programs, and a
 * program's on click asks the player who clicked on the dialog screen and hands over what it holds.
 */
public final class NpcBehaviour implements FabricClientGameTest {

	private static final int FLOOR = 16;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "npcd-justfatlard", session -> {
			BlockPos[] floor = new BlockPos[1];
			Npc[] npc = new Npc[1];
			@SuppressWarnings("unchecked")
			CompletableFuture<Boolean>[] walk = new CompletableFuture[1];

			session.onServer(server -> {
				var source = server.createCommandSourceStack().withSuppressedOutput();
				server.getCommands().performPrefixedCommand(source, "gamerule spawn_mobs false");
				ServerPlayer player = session.player();
				ServerLevel level = (ServerLevel) player.level();
				floor[0] = player.blockPosition().above(40);
				lay(level, floor[0]);
				// A wall across the middle with one gap at the far end, so the way is not straight.
				for (int x = 0; x < FLOOR - 2; x++) {
					for (int y = 1; y <= 2; y++) level.setBlockAndUpdate(floor[0].offset(x, y, FLOOR / 2), Blocks.STONE.defaultBlockState());
				}
				player.teleportTo(floor[0].getX() + 1.5, floor[0].getY() + 1, floor[0].getZ() + 1.5);

				npc[0] = PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(floor[0].offset(2, 1, 2)), 0F, "tester", null);
				check(PandoricalApi.npcs().find(server, "tester").orElse(null) == npc[0], "a made NPC is not found by its handle");
				check(PandoricalApi.npcs().where(server, "tester").isPresent(), "a made NPC is not in the index");
				boolean refused = false;
				try {
					PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(floor[0].offset(4, 1, 2)), 0F, "tester", null);
				} catch (IllegalArgumentException e) {
					refused = true;
				}
				check(refused, "a handle was had twice");

				check(!npc[0].hurtServer(level, level.damageSources().playerAttack(player), 5F), "a player's blow hurt an NPC");
				check(npc[0].getHealth() == npc[0].getMaxHealth(), "an NPC lost health to a blow");

				npc[0].setSkin(new Skin.OfPlayer("Notch"));
				check("Notch".equals(npc[0].getProfile().name().orElse(null)), "a player's skin is not the NPC's profile");

				Scripts.addClick(npc[0], new Scripts.Click(false, "Hello", false));
				check(npc[0].interact(player, InteractionHand.MAIN_HAND, npc[0].position()) == InteractionResult.SUCCESS,
					"a click with a line to say was not answered");

				CompletableFuture<Boolean> dropped = npc[0].then(Task.pause(1000));
				npc[0].now(Task.say(Component.literal("Now")));
				check(dropped.isDone() && !dropped.join(), "a task dropped for another did not end");

				walk[0] = npc[0].then(Task.walk(floor[0].offset(2, 1, FLOOR - 2)));
			});

			// Around the wall: about twenty-five blocks at a walk, five seconds or so.
			int waited = 0;
			for (; waited < 40 && !walk[0].isDone(); waited++) session.waitTicks(10);
			System.out.println("[npcd test] walked round the wall in about " + waited * 10 + " ticks");

			session.onServer(server -> {
				check(walk[0].isDone(), "an NPC was still walking after twenty seconds, at " + npc[0].blockPosition());
				check(walk[0].join(), "an NPC found no way around a wall, from " + npc[0].blockPosition());
				check(npc[0].blockPosition().closerThan(floor[0].offset(2, 1, FLOOR - 2), 1.5),
					"an NPC said it arrived but stands at " + npc[0].blockPosition());

				PandoricalApi.npcs().remove(npc[0]);
			});
			session.waitTicks(2);
			session.onServer(server -> check(PandoricalApi.npcs().where(server, "tester").isEmpty(), "a removed NPC kept its handle"));

			// A program's look and say: the NPC turns to the player, and speaks, which a golem could not.
			Npc[] crier = new Npc[1];
			session.onServer(server -> {
				ServerLevel level = (ServerLevel) session.player().level();
				Vec3 player = session.player().position();
				// Behind the player's back as it faces, so turning to them is a half turn, not luck.
				crier[0] = PandoricalApi.npcs().create(level, player.add(3, 0, 0), -90F, "crier", null);
				var parsed = crier[0].runProgram("look at nearest player; say Fresh bread!; wait 200");
				check(parsed.ok(), "look and say did not parse: " + parsed.problems());
			});
			session.waitTicks(10);
			session.onServer(server -> {
				Vec3 toPlayer = session.player().position().subtract(crier[0].position());
				float facing = (float) (Math.toDegrees(Math.atan2(-toPlayer.x, toPlayer.z)));
				float off = Math.abs(net.minecraft.util.Mth.wrapDegrees(crier[0].getYHeadRot() - facing));
				check(off < 20F, "an NPC told to look at the nearest player is " + off + " degrees off them");
				check(crier[0].getProgramFailure() == null, "an NPC could not say its line: " + crier[0].getProgramFailure());
				PandoricalApi.npcs().remove(crier[0]);
			});

			// The copper golem's program language, run by an NPC: a stack carried from a barrel to a chest.
			Npc[] porter = new Npc[1];
			BlockPos[] chest = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = (ServerLevel) session.player().level();
				BlockPos barrel = floor[0].offset(3, 1, 3);
				chest[0] = floor[0].offset(7, 1, 3);
				level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
				level.setBlockAndUpdate(chest[0], Blocks.CHEST.defaultBlockState());
				((Container) level.getBlockEntity(barrel)).setItem(0, new ItemStack(Items.COBBLESTONE, 32));
				porter[0] = PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(floor[0].offset(5, 1, 5)), 0F, "porter", null);
				var parsed = porter[0].runProgram("take any from nearest barrel; put any into nearest chest");
				check(parsed.ok(), "a golem's program did not parse for an NPC: " + parsed.problems());
			});
			int carried = 0;
			for (; carried < 60 && !holds(session, chest[0]); carried++) session.waitTicks(10);
			System.out.println("[npcd test] carried a stack by program in about " + carried * 10 + " ticks");
			session.onServer(server -> {
				check(holds(session, chest[0]), "an NPC running a program did not carry the stack; its last run stopped at "
					+ porter[0].getProgramFailure());
				PandoricalApi.npcs().remove(porter[0]);
			});

			// A program's on click: the player is asked on the dialog screen, and Yes hands over the bread it holds.
			Npc[] baker = new Npc[1];
			session.onServer(server -> {
				ServerLevel level = (ServerLevel) session.player().level();
				ServerPlayer player = session.player();
				player.teleportTo(floor[0].getX() + 1.5, floor[0].getY() + 1, floor[0].getZ() + 1.5);
				player.getInventory().clearContent();
				baker[0] = PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(floor[0].offset(3, 1, 1)), 0F, "baker", null);
				baker[0].setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.BREAD));
				var parsed = baker[0].runProgram(String.join("\n", "on click", "ask Want some Bread?", "choice Yes", "say Here you go.",
					"put bread into clicker", "choice No", "say Suit yourself.", "end", "end"));
				check(parsed.ok(), "an on click did not parse for an NPC: " + parsed.problems());
			});
			// Drawn as a villager, by command: a boat is refused, and the villager stays.
			// From the server's own source: /npc wants a player allowed to make NPCs, and the test's is not.
			session.onServer(server -> {
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "npc baker disguise minecraft:villager");
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "npc baker disguise minecraft:oak_boat");
			});
			session.waitTicks(5);
			session.onServer(server -> check(justfatlard.pandorical.api.PandoricalApi.disguises().get(baker[0]) == net.minecraft.world.entity.EntityTypes.VILLAGER,
				"the baker is disguised as " + justfatlard.pandorical.api.PandoricalApi.disguises().get(baker[0])));
			int bakerId = baker[0].getId();
			String drawnAs = session.context().computeOnClient(client -> {
				var entity = client.level.getEntity(bakerId);
				return entity == null ? "nothing, not on the client"
					: net.minecraft.world.entity.EntityType.getKey(client.getEntityRenderDispatcher().extractEntity(entity, 1F).entityType).toString();
			});
			check(drawnAs.equals("minecraft:villager"), "the baker is drawn as " + drawnAs);
			System.out.println("[npcd test] the baker is drawn as a villager, and a boat was refused");
			session.onServer(server -> check(baker[0].interact(session.player(), InteractionHand.MAIN_HAND, baker[0].position()) == InteractionResult.SUCCESS,
				"an NPC with an on click did not take the click"));
			int asked = 0;
			for (; asked < 20 && !dialogOpen(session); asked++) session.waitTicks(5);
			check(dialogOpen(session), "an NPC's ask opened no dialog");
			session.onServer(server -> {
				ServerPlayer player = session.player();
				String screen = justfatlard.pandorical.api.PandoricalApi.screensImpl().openScreenId(player.getUUID());
				justfatlard.pandorical.api.PandoricalApi.screensImpl().handleAction(player,
					new justfatlard.pandorical.protocol.ScreenActionC2S(screen, "answer:0", "click", java.util.Map.of()));
			});
			int handed = 0;
			for (; handed < 40 && !hasBread(session); handed++) session.waitTicks(5);
			System.out.println("[npcd test] asked on click, and handed the bread over " + handed * 5 + " ticks after Yes");
			session.onServer(server -> {
				check(hasBread(session), "Yes did not get the player the bread; the NPC's last run stopped at " + baker[0].getProgramFailure());
				check(baker[0].getMainHandItem().isEmpty(), "the NPC still holds its bread");
				PandoricalApi.npcs().remove(baker[0]);
			});

			// Told to sail with no mod here that sails ships, or to a berth nobody named with one: it says which, and the fare goes back.
			Npc[] ferryman = new Npc[1];
			session.onServer(server -> {
				ServerPlayer player = session.player();
				player.getInventory().clearContent();
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 5));
				ferryman[0] = PandoricalApi.npcs().create((ServerLevel) player.level(), Vec3.atBottomCenterOf(floor[0].offset(3, 1, 1)), 0F, "ferryman", null);
				var parsed = ferryman[0].runProgram("on click; take 2 emerald from clicker; sail to Harbour Town; end");
				check(parsed.ok(), "a ferry's program did not parse for an NPC: " + parsed.problems());
			});
			session.waitTicks(5);
			session.onServer(server -> check(ferryman[0].answerWithProgram(session.player()), "the ferryman did not take the click"));
			session.waitTicks(100);
			session.onServer(server -> {
				String why = ferryman[0].getProgramFailure();
				boolean ships = PandoricalApi.sailing().available();
				check(why != null && why.contains(ships ? "no berth called Harbour Town" : "sails ships"),
					"sailing " + (ships ? "to a berth nobody named" : "with no ship mod") + " stopped at " + why);
				int emeralds = session.player().getInventory().countItem(Items.EMERALD);
				check(emeralds == 5 && ferryman[0].getMainHandItem().isEmpty(), "the player has " + emeralds + " emeralds of 5, the ferryman " + ferryman[0].getMainHandItem());
				PandoricalApi.npcs().remove(ferryman[0]);
			});

			gateOpensToAHorn(session, floor[0]);
		});
	}

	/** An NPC beside a gate opens it to a Ponder horn, and not to a Sing one, and gives whoever blew it its bread. */
	private static void gateOpensToAHorn(Smoke.Session session, BlockPos floor) {
		Npc[] keeper = new Npc[1];
		BlockPos gate = floor.offset(5, 1, 2);
		session.onServer(server -> {
			ServerPlayer player = session.player();
			ServerLevel level = (ServerLevel) player.level();
			player.getInventory().clearContent();
			level.setBlockAndUpdate(gate, Blocks.OAK_FENCE_GATE.defaultBlockState());
			keeper[0] = PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(floor.offset(4, 1, 1)), 0F, "gatekeeper", null);
			keeper[0].setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.BREAD));
			var parsed = keeper[0].runProgram("on horn ponder; use nearest #fence_gates; give bread to clicker; end; wait 20");
			check(parsed.ok(), "an on horn did not parse for an NPC: " + parsed.problems());
		});
		session.waitTicks(5);
		blow(session, "sing");
		session.waitTicks(60);
		check(!open(session, gate), "an NPC answered a Sing horn with its on horn ponder");
		blow(session, "ponder");
		int answered = 0;
		for (; answered < 40 && !hasBread(session); answered++) session.waitTicks(5);
		check(open(session, gate), "an NPC did not open its gate to a Ponder horn");
		check(hasBread(session), "clicker was not whoever blew the horn for an NPC");
		session.onServer(server -> {
			check(keeper[0].getProgramFailure() == null, "the gatekeeper stopped at " + keeper[0].getProgramFailure());
			PandoricalApi.npcs().remove(keeper[0]);
		});
	}

	/** Blows one of the game's horns as a player does, rested. */
	private static void blow(Smoke.Session session, String call) {
		session.onServer(server -> {
			ServerPlayer player = session.player();
			var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.INSTRUMENT,
				net.minecraft.resources.Identifier.withDefaultNamespace(call + "_goat_horn"));
			ItemStack horn = net.minecraft.world.item.InstrumentItem.create(Items.GOAT_HORN,
				server.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.INSTRUMENT).getOrThrow(key));
			player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(horn));
			player.setItemInHand(InteractionHand.OFF_HAND, horn);
			check(player.gameMode.useItem(player, player.level(), horn, InteractionHand.OFF_HAND).consumesAction(), "the horn did not sound");
		});
	}

	private static boolean open(Smoke.Session session, BlockPos gate) {
		boolean[] open = new boolean[1];
		session.onServer(server -> open[0] = session.player().level().getBlockState(gate).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN));
		return open[0];
	}

	private static boolean dialogOpen(Smoke.Session session) {
		boolean[] open = new boolean[1];
		session.onServer(server -> {
			String screen = justfatlard.pandorical.api.PandoricalApi.screensImpl().openScreenId(session.player().getUUID());
			open[0] = screen != null && screen.startsWith("pandorical_dialog:");
		});
		return open[0];
	}

	private static boolean hasBread(Smoke.Session session) {
		boolean[] has = new boolean[1];
		session.onServer(server -> has[0] = session.player().getInventory().countItem(Items.BREAD) == 1);
		return has[0];
	}

	private static boolean holds(Smoke.Session session, BlockPos chest) {
		boolean[] found = new boolean[1];
		session.onServer(server -> found[0] = ((ServerLevel) session.player().level()).getBlockEntity(chest) instanceof Container container
			&& !container.isEmpty());
		return found[0];
	}

	private static void lay(ServerLevel level, BlockPos corner) {
		for (int x = 0; x < FLOOR; x++) for (int z = 0; z < FLOOR; z++) {
			level.setBlockAndUpdate(corner.offset(x, 0, z), Blocks.STONE.defaultBlockState());
			for (int y = 1; y <= 4; y++) level.setBlockAndUpdate(corner.offset(x, y, z), Blocks.AIR.defaultBlockState());
		}
	}

	private static void check(boolean condition, String failure) {
		if (!condition) throw new AssertionError(failure);
	}
}
