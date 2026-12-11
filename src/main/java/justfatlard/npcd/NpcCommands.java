package justfatlard.npcd;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.npc.Npc;
import justfatlard.pandorical.npc.NpcIndex;
import justfatlard.pandorical.npc.Skin;
import justfatlard.pandorical.npc.Task;
import justfatlard.pandorical.npc.NpcSkins;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import justfatlard.pandorical.api.SettingsApi;
import justfatlard.pandorical.program.Program;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.commands.CommandPermissionLevels;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.CommandNode;
/**
 * {@code /npc}: make NPCs, dress them, and tell them what to do, now or after what they are doing.
 * Functions and command blocks drive NPCs through the same commands, which is how a datapack
 * scripts one.
 *
 * <p>Seen only by those who may make NPCs ({@link Access}). Ops direct every NPC; anyone else
 * directs the ones they made, and makes no more than the server setting allows. Commands that run
 * other commands at op level, a click's or a task's, are for ops alone.
 */
public final class NpcCommands {
	private NpcCommands() {}

	/** Words {@code /npc} takes before a handle, which no handle may be. */
	private static final Set<String> RESERVED = Set.of("create", "list", "grant", "revoke", "skins");

	private static final Map<String, Pose> POSES = Map.of(
		"stand", Pose.STANDING,
		"crouch", Pose.CROUCHING,
		"swim", Pose.SWIMMING,
		"glide", Pose.FALL_FLYING,
		"sleep", Pose.SLEEPING);

	private static final List<String> SLOTS = List.of("head", "chest", "legs", "feet", "mainhand", "offhand");

	private static SettingsApi.Setting<Integer> perPlayer;

	static void settings(SettingsApi.Group server) {
		perPlayer = server.number("perPlayer", "NPCs each player may make", 0, 100, 1, 5)
			.describe("For players granted NPCs who are not ops; ops make as many as they like");
	}

	private static final SuggestionProvider<CommandSourceStack> HANDLES = SuggestionProviders.serverOnly((server, context, builder) -> {
		ServerPlayer player = context.getSource().entity() instanceof ServerPlayer p ? p : null;
		boolean op = player != null ? Access.isOp(player) : context.getSource().permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
		return SuggestionContext.suggest(PandoricalApi.npcs().all(server).stream()
			.filter(entry -> op || player != null && entry.owner().filter(player.getUUID()::equals).isPresent())
			.map(NpcIndex.Entry::handle)
			.toList(), builder);
	});

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("npc");

		root.then(Commands.literal("create")
			.then(Commands.argument("handle", StringArgument.word()).executes(NpcCommands::create)));
		root.then(Commands.literal("list").executes(NpcCommands::list));
		root.then(Commands.literal("skins").executes(NpcCommands::skins));
		root.then(Commands.literal("grant").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
			.then(Commands.argument("player", EntityArgument.player()).executes(context -> grant(context, true))));
		root.then(Commands.literal("revoke").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
			.then(Commands.argument("player", EntityArgument.player()).executes(context -> grant(context, false))));

		RequiredArgumentBuilder<CommandSourceStack, String> npc = Commands.argument("npc", StringArgument.word()).suggests(HANDLES);
		npc.then(Commands.literal("info").executes(NpcCommands::info));
		npc.then(Commands.literal("remove").executes(NpcCommands::remove));
		npc.then(Commands.literal("name")
			.then(Commands.argument("name", StringArgument.greedyString()).executes(NpcCommands::rename)));
		npc.then(Commands.literal("tp")
			.then(Commands.argument("pos", Vec3Argument.vec3()).executes(NpcCommands::teleport)));
		npc.then(skin());
		npc.then(Commands.literal("arms")
			.then(Commands.literal("slim").executes(context -> arms(context, true)))
			.then(Commands.literal("wide").executes(context -> arms(context, false))));
		npc.then(model());
		npc.then(disguise());
		npc.then(Commands.literal("equip")
			.then(Commands.argument("slot", StringArgument.word())
				.suggests(SuggestionProviders.serverOnly((server, context, builder) -> SuggestionContext.suggest(SLOTS, builder)))
				.executes(NpcCommands::equip)));
		npc.then(Commands.literal("watch")
			.then(Commands.literal("on").executes(context -> watch(context, true)))
			.then(Commands.literal("off").executes(context -> watch(context, false))));
		npc.then(click());
		npc.then(quest());
		npc.then(program());
		npc.then(Commands.literal("stop").executes(context -> {
			npc(context).stop();
			return 1;
		}));

		actions(npc, false);
		LiteralArgumentBuilder<CommandSourceStack> then = Commands.literal("then");
		actions(then, true);
		npc.then(then);

		root.then(npc);
		// Who may make NPCs is npcd's own rule (ops, grants, the npcd.create permission), and 26.4's
		// requires takes nothing but a permission level, so every command under /npc checks it itself.
		dispatcher.register((LiteralArgumentBuilder<CommandSourceStack>) gated(root.build()));
	}

	/** This node and everything under it, with each command refusing a source that may not make NPCs. */
	private static ArgumentBuilder<CommandSourceStack, ?> gated(CommandNode<CommandSourceStack> node) {
		ArgumentBuilder<CommandSourceStack, ?> builder = node.createBuilder();
		Command<CommandSourceStack> command = node.getCommand();
		if (command != null) {
			builder.executes(context -> {
				if (!Access.mayCreate(context.getSource())) {
					return fail(context.getSource(), "You may not make NPCs; an operator can /npc grant you");
				}
				return command.run(context);
			});
		}
		for (CommandNode<CommandSourceStack> child : node.getChildren()) builder.then(gated(child));
		return builder;
	}

	// ---- Making and finding ----

	private static int create(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		String handle = StringArgument.getString(context, "handle");
		if (!PandoricalApi.npcs().isValidHandle(handle) || RESERVED.contains(handle)) {
			return fail(source, "A handle is up to 32 lower case letters, digits, _ and -, and not one of " + String.join(", ", RESERVED));
		}
		if (PandoricalApi.npcs().where(source.getServer(), handle).isPresent()) return fail(source, "There is already an NPC called " + handle);

		ServerPlayer player = source.getPlayer();
		if (player != null && !Access.isOp(player)) {
			int cap = perPlayer.get(player);
			if (PandoricalApi.npcs().ownedBy(source.getServer(), player.getUUID()) >= cap) {
				return fail(source, "You have made the " + cap + " NPCs this server allows each player");
			}
		}
		Npc npc = PandoricalApi.npcs().create(source.getLevel(), source.getPosition(), source.getRotation().y, handle,
			player != null && !Access.isOp(player) ? player.getUUID() : null);
		if (player != null) npc.face(player.getEyePosition());
		source.sendSuccess(() -> Component.literal("Made " + handle), true);
		return 1;
	}

	private static int list(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		boolean op = Access.isOp(source);
		ServerPlayer player = source.getPlayer();
		List<NpcIndex.Entry> shown = PandoricalApi.npcs().all(source.getServer()).stream()
			.filter(entry -> op || player != null && entry.owner().filter(player.getUUID()::equals).isPresent())
			.toList();
		if (shown.isEmpty()) {
			source.sendSuccess(() -> Component.literal("No NPCs"), false);
			return 0;
		}
		for (NpcIndex.Entry entry : shown) {
			boolean loaded = PandoricalApi.npcs().find(source.getServer(), entry.handle()).isPresent();
			source.sendSuccess(() -> Component.literal(entry.handle()).withStyle(loaded ? ChatFormatting.WHITE : ChatFormatting.GRAY)
				.append(Component.literal("  " + where(entry)).withStyle(ChatFormatting.GRAY)), false);
		}
		return shown.size();
	}

	private static int skins(CommandContext<CommandSourceStack> context) {
		List<String> names = SkinSources.curatedNames();
		context.getSource().sendSuccess(() -> Component.literal(names.isEmpty()
			? "No skins in config/npcd/skins yet"
			: "Skins: " + String.join(", ", names)), false);
		return names.size();
	}

	private static int grant(CommandContext<CommandSourceStack> context, boolean granted) throws CommandSyntaxException {
		ServerPlayer target = EntityArgument.getPlayer(context, "player");
		Access.grant(target, granted);
		context.getSource().getServer().getCommands().sendCommands(target);
		String name = target.getName().getString();
		context.getSource().sendSuccess(() -> Component.literal(granted ? name + " may now make NPCs" : name + " may no longer make NPCs"), true);
		return 1;
	}

	/** The NPC named in the command, loaded, and one the source may direct. */
	private static Npc npc(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		String handle = StringArgument.getString(context, "npc");
		Optional<Npc> found = PandoricalApi.npcs().find(source.getServer(), handle);
		if (found.isEmpty()) {
			Optional<NpcIndex.Entry> entry = PandoricalApi.npcs().where(source.getServer(), handle);
			throw failure(entry.isPresent()
				? handle + " is not loaded: last seen " + where(entry.get())
				: "No NPC called " + handle);
		}
		if (!Access.mayDirect(source, found.get())) throw failure(handle + " is not yours to direct");
		return found.get();
	}

	private static String where(NpcIndex.Entry entry) {
		return entry.pos().getX() + " " + entry.pos().getY() + " " + entry.pos().getZ() + " in " + entry.dimension();
	}

	// ---- Dressing ----

	private static int info(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Npc npc = npc(context);
		MinecraftServer server = context.getSource().getServer();
		ServerPlayer ownerOnline = npc.getOwner() == null ? null : server.getPlayerList().getPlayer(npc.getOwner());
		String owner = npc.getOwner() == null ? "ops"
			: ownerOnline != null ? ownerOnline.getName().getString() : npc.getOwner().toString();
		String model = npc.getModel() == null ? "none" : npc.getModel().toString();
		List<String> lines = List.of(
			npc.getHandle() + " (" + npc.getDisplayName().getString() + "), directed by " + owner,
			"At " + npc.blockPosition().toShortString() + (npc.isIdle() ? ", idle" : ", busy"),
			"Skin: " + npc.getSkin().kind() + (npc.getSkin().value().isEmpty() ? "" : " " + npc.getSkin().value()) + "; model: " + model,
			"Clicks: " + Scripts.clicks(npc).size() + "; errands: " + Scripts.errands(npc).size() + "; watches players: " + (npc.looksAtPlayers() ? "yes" : "no"));
		for (String line : lines) context.getSource().sendSuccess(() -> Component.literal(line), false);
		return 1;
	}

	private static int remove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Npc npc = npc(context);
		PandoricalApi.npcs().remove(npc);
		context.getSource().sendSuccess(() -> Component.literal("Removed " + npc.getHandle()), true);
		return 1;
	}

	private static int rename(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Npc npc = npc(context);
		npc.setShownName(Component.literal(StringArgument.getString(context, "name")));
		return 1;
	}

	private static int teleport(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Npc npc = npc(context);
		Vec3 to = Vec3Argument.getVec3(context, "pos");
		npc.stop();
		if (npc.level() != context.getSource().getLevel()) return fail(context.getSource(), "An NPC is moved within its own dimension");
		npc.teleportTo(to.x, to.y, to.z);
		return 1;
	}

	private static ArgumentBuilder<CommandSourceStack, ?> skin() {
		return Commands.literal("skin")
			.then(Commands.literal("player").then(Commands.argument("name", StringArgument.word())
				.executes(context -> {
					npc(context).setSkin(new Skin.OfPlayer(StringArgument.getString(context, "name")));
					return 1;
				})))
			.then(Commands.literal("file").then(Commands.argument("name", StringArgument.word())
				.suggests(SuggestionProviders.serverOnly((server, context, builder) -> SuggestionContext.suggest(SkinSources.curatedNames(), builder)))
				.executes(context -> {
					Npc npc = npc(context);
					try {
						npc.setSkin(SkinSources.fromCurated(context.getSource().getServer(), StringArgument.getString(context, "name"), slim(npc)));
					} catch (NpcSkins.SkinException e) {
						return fail(context.getSource(), e.getMessage());
					}
					return 1;
				})))
			.then(Commands.literal("url").then(Commands.argument("url", StringArgument.greedyString())
				.executes(NpcCommands::skinFromUrl)))
			.then(Commands.literal("reset").executes(context -> {
				npc(context).setSkin(Skin.DEFAULT);
				return 1;
			}));
	}

	private static boolean slim(Npc npc) {
		return npc.getSkin() instanceof Skin.Image image && image.slim();
	}

	private static int skinFromUrl(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Npc npc = npc(context);
		CommandSourceStack source = context.getSource();
		MinecraftServer server = source.getServer();
		source.sendSuccess(() -> Component.literal("Fetching the skin for " + npc.getHandle() + "..."), false);
		SkinSources.fromUrl(server, StringArgument.getString(context, "url"), slim(npc)).whenComplete((skin, error) -> server.execute(() -> {
			if (error != null) {
				Throwable cause = error instanceof java.util.concurrent.CompletionException && error.getCause() != null ? error.getCause() : error;
				source.sendFailure(Component.literal(cause instanceof NpcSkins.SkinException ? cause.getMessage() : "Could not fetch the skin: " + cause.getMessage()));
			} else if (!npc.isRemoved()) {
				npc.setSkin(skin);
				source.sendSuccess(() -> Component.literal(npc.getHandle() + " is wearing it"), false);
			}
		}));
		return 1;
	}

	private static int arms(CommandContext<CommandSourceStack> context, boolean slim) throws CommandSyntaxException {
		Npc npc = npc(context);
		if (!(npc.getSkin() instanceof Skin.Image image)) {
			return fail(context.getSource(), "A player's skin brings its own arms; only an image skin is told which");
		}
		npc.setSkin(new Skin.Image(image.sha1(), slim));
		return 1;
	}

	private static ArgumentBuilder<CommandSourceStack, ?> model() {
		return Commands.literal("model")
			.then(Commands.literal("reset").executes(context -> {
				npc(context).clearModel();
				return 1;
			}))
			.then(Commands.argument("model", IdentifierArgument.id())
				.executes(context -> model(context, Texture.OWN, 1F))
				.then(Commands.argument("scale", FloatArgument.floatArg(0.05F, 16F))
					.executes(context -> model(context, Texture.OWN, FloatArgument.getFloat(context, "scale"))))
				.then(Commands.literal("wearing")
					.then(Commands.literal("skin")
						.executes(context -> model(context, Texture.SKIN, 1F))
						.then(Commands.argument("scale", FloatArgument.floatArg(0.05F, 16F))
							.executes(context -> model(context, Texture.SKIN, FloatArgument.getFloat(context, "scale")))))
					.then(Commands.argument("texture", IdentifierArgument.id())
						.executes(context -> model(context, Texture.NAMED, 1F))
						.then(Commands.argument("scale", FloatArgument.floatArg(0.05F, 16F))
							.executes(context -> model(context, Texture.NAMED, FloatArgument.getFloat(context, "scale")))))));
	}

	private enum Texture { OWN, SKIN, NAMED }

	private static ArgumentBuilder<CommandSourceStack, ?> disguise() {
		return Commands.literal("disguise")
			.then(Commands.literal("reset").executes(context -> {
				npc(context).clearDisguise();
				return 1;
			}))
			.then(Commands.argument("mob", IdentifierArgument.id())
				.suggests(SuggestionProviders.serverOnly((server, context, builder) -> SuggestionContext.suggestResource(
					net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.keySet(), builder)))
				.executes(context -> {
					Npc npc = npc(context);
					Identifier id = IdentifierArgument.getId(context, "mob");
					var as = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(id);
					if (as.isEmpty() || !Npc.disguisable(npc.level(), as.get())) throw failure(id + " is not a mob an NPC can be drawn as");
					npc.setDisguise(as.get());
					return 1;
				}));
	}

	private static int model(CommandContext<CommandSourceStack> context, Texture which, float scale) throws CommandSyntaxException {
		Npc npc = npc(context);
		Identifier texture = switch (which) {
			case OWN -> null;
			case NAMED -> IdentifierArgument.getId(context, "texture");
			case SKIN -> {
				if (!(npc.getSkin() instanceof Skin.Image image)) throw failure("Only an image skin can be worn on a model; give " + npc.getHandle() + " one with skin url or skin file");
				yield image.texture();
			}
		};
		npc.setModel(IdentifierArgument.getId(context, "model"), texture, scale);
		return 1;
	}

	private static int equip(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Npc npc = npc(context);
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		String name = StringArgument.getString(context, "slot");
		if (!SLOTS.contains(name)) return fail(source, "A slot is one of " + String.join(", ", SLOTS));
		EquipmentSlot slot = EquipmentSlot.byName(name);
		// Moved, not copied: a player who is not in creative would otherwise be minting items.
		ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
		ItemStack given = player.hasInfiniteMaterials() ? held.copy() : held.split(held.getCount());
		ItemStack old = npc.getItemBySlot(slot);
		npc.setItemSlot(slot, given);
		if (!old.isEmpty() && !player.hasInfiniteMaterials()) player.getInventory().placeItemBackInInventory(old, net.minecraft.util.Prediction.SERVER_ONLY);
		return 1;
	}

	private static int watch(CommandContext<CommandSourceStack> context, boolean on) throws CommandSyntaxException {
		npc(context).setLookAtPlayers(on);
		return 1;
	}

	private static ArgumentBuilder<CommandSourceStack, ?> click() {
		return Commands.literal("click")
			.then(Commands.literal("say").then(Commands.argument("text", StringArgument.greedyString())
				.executes(context -> {
					Scripts.addClick(npc(context), new Scripts.Click(false, StringArgument.getString(context, "text"), false));
					return 1;
				})))
			.then(Commands.literal("run").then(Commands.argument("command", StringArgument.greedyString())
				.executes(context -> {
					boolean op = Access.isOp(context.getSource());
					Scripts.addClick(npc(context), new Scripts.Click(true, strip(StringArgument.getString(context, "command")), op));
					context.getSource().sendSuccess(() -> Component.literal(op
						? "A click runs it at op level, as the player who clicked"
						: "A click runs it as the player who clicked, with no more permission than any player has"), false);
					return 1;
				})))
			.then(Commands.literal("list").executes(context -> {
				List<Scripts.Click> clicks = Scripts.clicks(npc(context));
				if (clicks.isEmpty()) context.getSource().sendSuccess(() -> Component.literal("A click does nothing"), false);
				for (Scripts.Click click : clicks) {
					String line = click.command() ? "runs /" + click.text() + (click.asOp() ? " (op level)" : "") : "says " + click.text();
					context.getSource().sendSuccess(() -> Component.literal(line), false);
				}
				return clicks.size();
			}))
			.then(Commands.literal("clear").executes(context -> {
				Scripts.clearClicks(npc(context));
				return 1;
			}));
	}

	/** Words {@code quest} takes before an errand's key, which no key may be. */
	private static final Set<String> QUEST_WORDS = Set.of("fetch", "deliver", "talk", "list", "clear");

	private static final SuggestionProvider<CommandSourceStack> ERRAND_KEYS = SuggestionProviders.serverOnly((server, context, builder) -> {
		Optional<Npc> npc = PandoricalApi.npcs().find(server, StringArgument.getString(context, "npc"));
		return SuggestionContext.suggest(npc.map(found -> Scripts.errands(found).stream().map(Scripts.Errand::key).toList()).orElse(List.of()), builder);
	});

	private static final SuggestionProvider<CommandSourceStack> ITEMS = SuggestionProviders.serverOnly((server, context, builder) ->
		SuggestionContext.suggestResource(net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet(), builder));

	/**
	 * Errands, offered through Village Quests: for ops alone, since finishing one earns standing
	 * with the village and can hand over a reward.
	 */
	private static ArgumentBuilder<CommandSourceStack, ?> quest() {
		return Commands.literal("quest").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
			.executes(NpcCommands::listErrands)
			.then(Commands.literal("list").executes(NpcCommands::listErrands))
			.then(Commands.literal("clear").executes(context -> {
				Scripts.clearErrands(npc(context));
				context.getSource().sendSuccess(() -> Component.literal("It offers no errands now"), false);
				return 1;
			}))
			.then(Commands.literal("fetch").then(Commands.argument("key", StringArgument.word())
				.then(Commands.argument("item", IdentifierArgument.id()).suggests(ITEMS)
					.then(Commands.argument("count", IntegerArgument.integer(1, 64 * 9))
						.then(Commands.argument("ask", StringArgument.greedyString()).executes(context -> {
							Identifier id = IdentifierArgument.getId(context, "item");
							var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id)
								.filter(found -> found != net.minecraft.world.item.Items.AIR);
							if (item.isEmpty()) throw failure(id + " is not an item");
							return putErrand(context, "fetch", new ItemStack(item.get(), IntegerArgument.getInteger(context, "count")), "");
						}))))))
			.then(Commands.literal("deliver").then(Commands.argument("key", StringArgument.word())
				.then(Commands.argument("target", StringArgument.word()).suggests(HANDLES)
					.then(Commands.argument("ask", StringArgument.greedyString()).executes(context -> {
						ItemStack held = context.getSource().getPlayerOrException().getMainHandItem();
						if (held.isEmpty()) throw failure("Hold what it hands over to carry: a copy of it is what the player is given");
						return putErrand(context, "deliver", held.copy(), StringArgument.getString(context, "target"));
					})))))
			.then(Commands.literal("talk").then(Commands.argument("key", StringArgument.word())
				.then(Commands.argument("target", StringArgument.word()).suggests(HANDLES)
					.then(Commands.argument("ask", StringArgument.greedyString()).executes(context ->
						putErrand(context, "talk", ItemStack.EMPTY, StringArgument.getString(context, "target")))))))
			.then(Commands.argument("key", StringArgument.word()).suggests(ERRAND_KEYS)
				.then(Commands.literal("thanks").then(Commands.argument("text", StringArgument.greedyString()).executes(context -> {
					Npc npc = npc(context);
					Scripts.putErrand(npc, errand(context, npc).withThanks(StringArgument.getString(context, "text")));
					return 1;
				})))
				.then(Commands.literal("reward").executes(context -> {
					Npc npc = npc(context);
					Scripts.Errand errand = errand(context, npc);
					ItemStack held = context.getSource().getPlayerOrException().getMainHandItem().copy();
					Scripts.putErrand(npc, errand.withReward(held));
					context.getSource().sendSuccess(() -> Component.literal(held.isEmpty()
						? errand.key() + " hands over nothing at the end"
						: errand.key() + " hands over " + held.getCount() + " " + held.getHoverName().getString() + " at the end"), false);
					return 1;
				}))
				.then(Commands.literal("repeatable")
					.then(Commands.literal("on").executes(context -> repeatable(context, true)))
					.then(Commands.literal("off").executes(context -> repeatable(context, false))))
				.then(Commands.literal("remove").executes(context -> {
					Npc npc = npc(context);
					String key = StringArgument.getString(context, "key");
					if (!Scripts.removeErrand(npc, key)) throw failure(npc.getHandle() + " has no errand called " + key);
					return 1;
				})));
	}

	private static int putErrand(CommandContext<CommandSourceStack> context, String kind, ItemStack items, String target) throws CommandSyntaxException {
		Npc npc = npc(context);
		CommandSourceStack source = context.getSource();
		String key = StringArgument.getString(context, "key");
		if (!PandoricalApi.npcs().isValidHandle(key) || QUEST_WORDS.contains(key)) {
			throw failure("An errand's key is up to 32 lower case letters, digits, _ and -, and not one of " + String.join(", ", QUEST_WORDS));
		}
		if (!target.isEmpty()) {
			if (target.equals(npc.getHandle())) throw failure("An errand goes to another NPC, not back to " + npc.getHandle());
			if (PandoricalApi.npcs().where(source.getServer(), target).isEmpty()) throw failure("No NPC called " + target);
		}
		// Asked again with the same key, it is rewritten in place and keeps what was said and given at the end.
		Optional<Scripts.Errand> was = Scripts.errand(npc, key);
		Scripts.putErrand(npc, new Scripts.Errand(key, kind, items, target, StringArgument.getString(context, "ask"),
			was.map(Scripts.Errand::thanks).orElse(""), was.map(Scripts.Errand::reward).orElse(ItemStack.EMPTY),
			was.map(Scripts.Errand::repeatable).orElse(false)));
		source.sendSuccess(() -> Component.literal(justfatlard.npcd.quests.Quests.available()
			? npc.getHandle() + " offers " + key + " to whoever clicks it"
			: npc.getHandle() + " keeps " + key + ", but offers it to nobody until Village Quests is installed"), false);
		return 1;
	}

	private static Scripts.Errand errand(CommandContext<CommandSourceStack> context, Npc npc) throws CommandSyntaxException {
		String key = StringArgument.getString(context, "key");
		return Scripts.errand(npc, key).orElseThrow(() -> failure(npc.getHandle() + " has no errand called " + key));
	}

	private static int repeatable(CommandContext<CommandSourceStack> context, boolean on) throws CommandSyntaxException {
		Npc npc = npc(context);
		Scripts.putErrand(npc, errand(context, npc).withRepeatable(on));
		return 1;
	}

	private static int listErrands(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Npc npc = npc(context);
		List<Scripts.Errand> errands = Scripts.errands(npc);
		CommandSourceStack source = context.getSource();
		if (errands.isEmpty()) source.sendSuccess(() -> Component.literal(npc.getHandle() + " offers no errands"), false);
		for (Scripts.Errand errand : errands) {
			String what = switch (errand.kind()) {
				case "fetch" -> "bring " + errand.items().getCount() + " " + errand.items().getHoverName().getString();
				case "deliver" -> "carry " + errand.items().getHoverName().getString() + " to " + errand.target();
				default -> "go and see " + errand.target();
			};
			String extras = (errand.reward().isEmpty() ? "" : ", for " + errand.reward().getCount() + " " + errand.reward().getHoverName().getString())
				+ (errand.repeatable() ? ", again and again" : "");
			source.sendSuccess(() -> Component.literal(errand.key() + ": " + what + extras)
				.append(Component.literal("  \"" + errand.ask() + "\"").withStyle(ChatFormatting.GRAY)), false);
		}
		return errands.size();
	}

	private static ArgumentBuilder<CommandSourceStack, ?> program() {
		return Commands.literal("program")
			.executes(context -> {
				Npc npc = npc(context);
				Program program = npc.getProgram();
				CommandSourceStack source = context.getSource();
				if (program == null) {
					source.sendSuccess(() -> Component.literal(npc.getHandle() + " runs no program"), false);
					return 0;
				}
				String oneLine = program.print().replace("\n", "; ");
				source.sendSuccess(() -> Component.literal(npc.getHandle() + " runs: " + oneLine), false);
				String failure = npc.getProgramFailure();
				if (failure != null) source.sendSuccess(() -> Component.literal("Its last run stopped at " + failure).withStyle(ChatFormatting.GRAY), false);
				return 1;
			})
			.then(Commands.literal("set").then(Commands.argument("steps", StringArgument.greedyString())
				.executes(context -> {
					Npc npc = npc(context);
					Program.Parsed parsed = Program.parse(StringArgument.getString(context, "steps"));
					if (!parsed.ok()) {
						for (Program.Problem problem : parsed.problems()) context.getSource().sendFailure(Component.literal(problem.toString()));
						return 0;
					}
					if (parsed.program().steps().isEmpty()) return fail(context.getSource(), "A program needs at least one step");
					npc.runProgram(parsed.program());
					context.getSource().sendSuccess(() -> Component.literal(npc.getHandle() + " is running it, from here"), false);
					return 1;
				})))
			.then(Commands.literal("clear").executes(context -> {
				npc(context).runProgram((Program) null);
				return 1;
			}));
	}

	// ---- Doing ----

	/**
	 * The things an NPC can be told to do, under {@code node}: done at once, dropping what it was
	 * doing, or queued after it with {@code then}.
	 */
	private static void actions(ArgumentBuilder<CommandSourceStack, ?> node, boolean queued) {
		node.then(Commands.literal("walk").then(Commands.argument("pos", BlockPosArgument.blockPos())
			.executes(context -> act(context, queued, c -> Task.walk(BlockPosArgument.getBlockPos(c, "pos")), "found no way there"))
			.then(Commands.literal("running")
				.executes(context -> act(context, queued, c -> Task.walk(BlockPosArgument.getBlockPos(c, "pos"), Npc.RUN_SPEED), "found no way there")))));
		node.then(Commands.literal("look")
			.then(Commands.literal("at").then(Commands.argument("target", EntityArgument.entity())
				.executes(context -> act(context, queued, c -> Task.lookAt(EntityArgument.getEntity(c, "target")), null))))
			.then(Commands.argument("pos", Vec3Argument.vec3())
				.executes(context -> act(context, queued, c -> Task.look(Vec3Argument.getVec3(c, "pos")), null))));
		node.then(Commands.literal("follow").then(Commands.argument("target", EntityArgument.entity())
			.executes(context -> act(context, queued, c -> Task.follow(EntityArgument.getEntity(c, "target"), 2.5), null))
			.then(Commands.argument("distance", DoubleArgument.doubleArg(1, 32))
				.executes(context -> act(context, queued, c -> Task.follow(EntityArgument.getEntity(c, "target"), DoubleArgument.getDouble(c, "distance")), null)))));
		node.then(Commands.literal("say").then(Commands.argument("text", StringArgument.greedyString())
			.executes(context -> act(context, queued, c -> Task.say(Component.literal(StringArgument.getString(c, "text"))), null))));
		node.then(Commands.literal("wait").then(Commands.argument("ticks", IntegerArgument.integer(1, 20 * 60 * 10))
			.executes(context -> act(context, queued, c -> Task.pause(IntegerArgument.getInteger(c, "ticks")), null))));
		node.then(Commands.literal("swing").executes(context -> act(context, queued, c -> Task.swing(), null)));
		node.then(Commands.literal("pose").then(Commands.argument("pose", StringArgument.word())
			.suggests(SuggestionProviders.serverOnly((server, context, builder) -> SuggestionContext.suggest(POSES.keySet(), builder)))
			.executes(context -> {
				Pose pose = POSES.get(StringArgument.getString(context, "pose").toLowerCase(Locale.ROOT));
				if (pose == null) return fail(context.getSource(), "A pose is one of " + String.join(", ", POSES.keySet()));
				return act(context, queued, c -> Task.pose(pose), null);
			})));
		node.then(Commands.literal("run").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
			.then(Commands.argument("command", StringArgument.greedyString())
				.executes(context -> act(context, queued, c -> Task.command(strip(StringArgument.getString(c, "command"))), null))));
	}

	@FunctionalInterface
	private interface TaskFrom {
		Task make(CommandContext<CommandSourceStack> context) throws CommandSyntaxException;
	}

	/** @param failed what to tell the source if the task fails, or null to say nothing */
	private static int act(CommandContext<CommandSourceStack> context, boolean queued, TaskFrom make, String failed) throws CommandSyntaxException {
		Npc npc = npc(context);
		Task task = make.make(context);
		CompletableFuture<Boolean> done = queued ? npc.then(task) : npc.now(task);
		if (failed != null) {
			CommandSourceStack source = context.getSource();
			done.thenAccept(ok -> {
				if (!ok && !task.wasDropped() && !npc.isRemoved()) source.sendFailure(Component.literal(npc.getHandle() + " " + failed));
			});
		}
		return 1;
	}

	private static String strip(String command) {
		return command.startsWith("/") ? command.substring(1) : command;
	}

	private static int fail(CommandSourceStack source, String message) {
		source.sendFailure(Component.literal(message));
		return 0;
	}

	private static CommandSyntaxException failure(String message) {
		return new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(Component.literal(message)).create();
	}
}
