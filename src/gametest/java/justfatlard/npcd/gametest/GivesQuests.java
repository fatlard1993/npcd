package justfatlard.npcd.gametest;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import justfatlard.npcd.Scripts;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import justfatlard.village_quests.api.QuestGivers;
import justfatlard.village_quests.manager.ActiveQuestManager;
import justfatlard.village_quests.quest.ErrandQuest;
import justfatlard.village_quests.quest.VillagerQuest;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Two NPCs an op set errands on by command, with Village Quests beside it: one offers a fetch on
 * the dialog screen, takes the wheat back and hands over its reward, then offers the next errand
 * in its list, a word to pass to the other NPC, which that one takes. Once both are done, the
 * first has nothing more to offer and leaves the click to anything else it would answer with.
 */
public final class GivesQuests implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		// Run beside other mods without Village Quests, there are no errands to give.
		if (!FabricLoader.getInstance().isModLoaded("village-quests-justfatlard")) {
			System.out.println("[npcd test] SKIPPED GivesQuests: Village Quests is not loaded");
			return;
		}
		Smoke.run(context, "npcd-justfatlard", session -> {
			Npc[] npcs = new Npc[2];

			session.onServer(server -> {
				ServerPlayer player = session.player();
				ServerLevel level = (ServerLevel) player.level();
				BlockPos floor = player.blockPosition().above(60);
				for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) {
					level.setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
					for (int y = 1; y <= 3; y++) level.setBlockAndUpdate(floor.offset(x, y, z), Blocks.AIR.defaultBlockState());
				}
				player.teleportTo(floor.getX() + 4.5, floor.getY() + 1, floor.getZ() + 4.5);
				for (VillagerQuest left : List.copyOf(ActiveQuestManager.getActiveQuests(player))) ActiveQuestManager.abandonByPlayer(player, left);
				player.getInventory().clearContent();

				npcs[0] = PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(floor.offset(2, 1, 4)), 0F, "grandma", null);
				npcs[1] = PandoricalApi.npcs().create(level, Vec3.atBottomCenterOf(floor.offset(6, 1, 4)), 0F, "grandpa", null);
				npcs[0].setShownName(net.minecraft.network.chat.Component.literal("Grandma"));
				npcs[1].setShownName(net.minecraft.network.chat.Component.literal("Grandpa"));
				// As an op writes them, from the server's own source: /npc wants someone allowed to make NPCs.
				run(server, "npc grandma quest fetch wheat minecraft:wheat 3 Three wheat, dear, and I'll bake.");
				run(server, "npc grandma quest wheat thanks Lovely. Take a loaf.");
				run(server, "npc grandma quest talk supper grandpa Tell your grandpa supper's on.");
				run(server, "npc grandma quest fetch bad minecraft:not_an_item 1 This one is refused.");
				// A reward is taken from the op's hand by command; the test has no op's hand to take it from.
				Scripts.putErrand(npcs[0], Scripts.errand(npcs[0], "wheat").orElseThrow().withReward(new ItemStack(Items.BREAD)));
				check(Scripts.errands(npcs[0]).size() == 2, "the errands set by command are " + Scripts.errands(npcs[0]));
				check("Lovely. Take a loaf.".equals(Scripts.errand(npcs[0], "wheat").orElseThrow().thanks()), "the thanks set by command did not stick");
			});

			// Offered: the first errand in its list, accepted on the dialog screen.
			click(session, npcs[0], InteractionResult.SUCCESS);
			answer(session, 0);
			waitFor(session, () -> errand(session, npcs[0]) != null, "accepting the fetch put nothing on the player's slate");
			session.onServer(server -> check(QuestGivers.involves(session.player(), npcs[0].getUUID()), "the giver is not involved in its own errand"));

			// Asked again with nothing in hand: told what is still wanted, and the errand stays.
			click(session, npcs[0], InteractionResult.SUCCESS);
			answer(session, 0);
			session.waitTicks(5);
			check(errand(session, npcs[0]) != null, "saying I'm on it dropped the errand");

			// Taken back: three of the five wheat go, the loaf comes, and it is remembered as done.
			session.onServer(server -> session.player().getInventory().add(new ItemStack(Items.WHEAT, 5)));
			click(session, npcs[0], InteractionResult.SUCCESS);
			answer(session, 0);
			waitFor(session, () -> errand(session, npcs[0]) == null, "handing the wheat over did not finish the errand");
			session.onServer(server -> {
				ServerPlayer player = session.player();
				check(player.getInventory().countItem(Items.WHEAT) == 2, "handing over took " + (5 - player.getInventory().countItem(Items.WHEAT)) + " wheat, not 3");
				check(player.getInventory().countItem(Items.BREAD) == 1, "the reward was not handed over");
				check(QuestGivers.hasDone(player, npcs[0].getUUID(), "wheat"), "a finished errand is not remembered as done");
			});
			check(dialogOpen(session), "the thanks were not said on the dialog screen");
			answer(session, 0);
			System.out.println("[npcd test] grandma's fetch offered, accepted, and handed in for its reward");

			// Next in the list: a word for the other NPC, which that one takes.
			click(session, npcs[0], InteractionResult.SUCCESS);
			answer(session, 0);
			waitFor(session, () -> errand(session, npcs[0]) != null, "the second errand was not offered after the first was done");
			session.onServer(server -> {
				ErrandQuest supper = (ErrandQuest) ActiveQuestManager.getQuestFrom(session.player(), npcs[0].getUUID());
				check(supper.errand().key().equals("supper"), "the errand offered second was " + supper.errand().key());
				check(supper.targetId().equals(npcs[1].getUUID()), "the word is meant for " + supper.targetId() + ", not grandpa");
				check(QuestGivers.involves(session.player(), npcs[1].getUUID()), "grandpa is not involved in the errand to him");
			});
			click(session, npcs[1], InteractionResult.SUCCESS);
			answer(session, 0);
			waitFor(session, () -> errand(session, npcs[0]) == null, "passing the word to grandpa did not finish the errand");
			System.out.println("[npcd test] grandma's word passed to grandpa, who took it");

			// Both told once: nothing left to offer, so the click is left to whatever else it answers.
			click(session, npcs[0], InteractionResult.PASS);
			session.onServer(server -> {
				PandoricalApi.npcs().remove(npcs[0]);
				PandoricalApi.npcs().remove(npcs[1]);
				session.player().getInventory().clearContent();
			});
		});
		System.out.println("[npcd test] PASSED GivesQuests");
	}

	private static void run(MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
	}

	/** A right-click, after the click cooldown, answered as expected. */
	private static void click(Smoke.Session session, Npc npc, InteractionResult expected) {
		session.waitTicks(12);
		session.onServer(server -> {
			InteractionResult result = npc.interact(session.player(), InteractionHand.MAIN_HAND, npc.position());
			check(result == expected, "clicking " + npc.getHandle() + " was answered " + result + ", not " + expected);
		});
	}

	private static void answer(Smoke.Session session, int index) {
		waitFor(session, () -> dialogOpen(session), "no dialog opened to answer");
		session.onServer(server -> {
			ServerPlayer player = session.player();
			String screen = PandoricalApi.screensImpl().openScreenId(player.getUUID());
			PandoricalApi.screensImpl().handleAction(player, new ScreenActionC2S(screen, "answer:" + index, "click", Map.of()));
		});
	}

	private static ErrandQuest errand(Smoke.Session session, Npc giver) {
		ErrandQuest[] found = new ErrandQuest[1];
		session.onServer(server -> found[0] = ActiveQuestManager.getQuestFrom(session.player(), giver.getUUID()) instanceof ErrandQuest quest ? quest : null);
		return found[0];
	}

	private static boolean dialogOpen(Smoke.Session session) {
		boolean[] open = new boolean[1];
		session.onServer(server -> {
			String screen = PandoricalApi.screensImpl().openScreenId(session.player().getUUID());
			open[0] = screen != null && screen.startsWith("pandorical_dialog:");
		});
		return open[0];
	}

	private static void waitFor(Smoke.Session session, BooleanSupplier condition, String otherwise) {
		for (int i = 0; i < 40 && !condition.getAsBoolean(); i++) session.waitTicks(5);
		check(condition.getAsBoolean(), otherwise);
	}

	private static void check(boolean condition, String failure) {
		if (!condition) throw new AssertionError(failure);
	}
}
