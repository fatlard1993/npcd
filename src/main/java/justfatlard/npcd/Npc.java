package justfatlard.npcd;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import justfatlard.npcd.mixin.MannequinAccess;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.program.Program;
import justfatlard.pandorical.program.Runner;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A non-player character: the game's mannequin, made to walk, turn, talk and answer a click, and
 * worn in any skin and, on Pandorical clients, any model.
 *
 * <p>It runs the mannequin's code and adds no synced data, so Pandorical clients run a mannequin in
 * its place and vanilla clients are sent a plain one; both draw it from its profile, which is how
 * its skin reaches them. It is not a mob: it never despawns, picks no fights, and moves only when
 * told to, by the {@link Task}s queued on it.
 *
 * <p>It shrugs off every hurt but the ones nothing shrugs off ({@code /kill}, the void), and cannot
 * be shoved: an NPC stays where its script puts it. Its queue of tasks lives in memory and is
 * empty again after a restart; its look, its name, its owner and what a click does are saved.
 */
public class Npc extends Mannequin {
	/** A player walking, in the movement speed attribute's terms. */
	public static final double WALK_SPEED = 0.1;
	public static final double RUN_SPEED = 0.13;

	private static final double SAY_RADIUS = 32.0;
	private static final double LOOK_RADIUS = 8.0;
	private static final int CLICK_COOLDOWN = 10;
	private static final int STUCK_CHECK = 20;
	private static final int STUCK_LIMIT = 3;
	private static final int REPATH_LIMIT = 3;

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

	private String handle = "";
	private @Nullable UUID owner;
	private Skin skin = Skin.DEFAULT;
	private @Nullable Identifier model;
	private @Nullable Identifier modelTexture;
	private float modelScale = 1F;
	private @Nullable EntityType<?> disguise;
	private boolean lookAtPlayers = true;
	private final List<Click> clicks = new ArrayList<>();
	private final List<Errand> errands = new ArrayList<>();

	private boolean loaded;
	private final Deque<Task> queue = new ArrayDeque<>();
	private @Nullable Task current;
	private final Map<UUID, Long> lastClick = new HashMap<>();

	private @Nullable String programText;
	private @Nullable Program program;
	private @Nullable Runner runner;
	private @Nullable BlockPos programHome;
	private @Nullable String programFailure;
	private boolean programPaused;

	private @Nullable List<BlockPos> route;
	private int routeIndex;
	private @Nullable BlockPos walkGoal;
	private double walkSpeed = WALK_SPEED;
	private Task.Status walkResult = Task.Status.DONE;
	private Vec3 lastCheckedAt = Vec3.ZERO;
	private int stuckChecks;
	private int repaths;

	public Npc(EntityType<Mannequin> type, Level level) {
		super(type, level);
		((MannequinAccess) this).npcd$setHideDescription(true);
	}

	// ---- Who it is ----

	/** The name scripts and commands know it by: lower case, unique on the server. */
	public String getHandle() {
		return handle;
	}

	void setHandle(String handle) {
		this.handle = handle;
	}

	/** The player who made it, or null for one made by a mod, the console or a function. */
	public @Nullable UUID getOwner() {
		return owner;
	}

	void setOwner(@Nullable UUID owner) {
		this.owner = owner;
	}

	/** The name shown over its head, which need not be its handle. */
	public void setShownName(Component name) {
		setCustomName(name);
		setCustomNameVisible(true);
	}

	// ---- How it looks ----

	public Skin getSkin() {
		return skin;
	}

	public void setSkin(Skin skin) {
		this.skin = skin;
		applyLook();
	}

	/**
	 * Draw it, on Pandorical clients, with a model any mod ships: see Pandorical's
	 * {@code EntityModelApi}. A model with the player's part names keeps the walk and the arm swing;
	 * one without is drawn standing still. Vanilla clients keep seeing the skin.
	 *
	 * @param texture a texture id, or null for the model's own; {@link Skin.Image#texture()} wears
	 *                the NPC's own skin image
	 * @param scale   multiplies the drawn size, not the hitbox
	 */
	public void setModel(Identifier model, @Nullable Identifier texture, float scale) {
		if (!(scale > 0F)) throw new IllegalArgumentException("scale must be above nought: " + scale);
		this.model = model;
		this.modelTexture = texture;
		this.modelScale = scale;
		applyLook();
	}

	public void clearModel() {
		this.model = null;
		this.modelTexture = null;
		this.modelScale = 1F;
		applyLook();
	}

	public @Nullable Identifier getModel() {
		return model;
	}

	/**
	 * Draw it, on Pandorical clients, as another kind of mob: a pillager, a villager, a skeleton, the
	 * game's own body walking and swinging as the NPC does, holding what it holds, at the mob's own
	 * size. Over a model, the disguise is drawn. Vanilla clients keep seeing the skin.
	 *
	 * @throws IllegalArgumentException for a kind that is not a mob (a boat, an arrow, a player)
	 */
	public void setDisguise(EntityType<?> as) {
		if (!disguisable(level(), as)) throw new IllegalArgumentException(EntityType.getKey(as) + " is not a mob an NPC can be drawn as");
		this.disguise = as;
		applyLook();
	}

	public void clearDisguise() {
		this.disguise = null;
		applyLook();
	}

	public @Nullable EntityType<?> getDisguise() {
		return disguise;
	}

	/** A living kind the game can make on its own: a player or a mannequin cannot stand in for another. */
	static boolean disguisable(net.minecraft.world.level.Level level, EntityType<?> as) {
		if (as == net.minecraft.world.entity.EntityTypes.PLAYER || as == net.minecraft.world.entity.EntityTypes.MANNEQUIN) return false;
		Entity made = as.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		if (made == null) return false;
		boolean living = made instanceof net.minecraft.world.entity.LivingEntity;
		made.discard();
		return living;
	}

	/** Pushes the look to clients. Pandorical forgets per-entity models on unload, so this runs on every load. */
	void applyLook() {
		if (!loaded || !(level() instanceof ServerLevel level)) return;
		// The image first: a client looks a profile's skin up once, when the profile arrives.
		if (skin instanceof Skin.Image image) Skins.send(level.getServer(), image);
		entityData.set(DATA_PROFILE, skin.profile());
		if (model != null) PandoricalApi.entityModels().set(this, model, modelTexture, modelScale);
		else PandoricalApi.entityModels().clear(this);
		if (disguise != null) PandoricalApi.disguises().set(this, disguise);
		else PandoricalApi.disguises().clear(this);
	}

	void setLoaded(boolean loaded) {
		this.loaded = loaded;
		if (loaded) applyLook();
	}

	/** Whether, with nothing to do, it turns to watch the nearest player. On by default. */
	public void setLookAtPlayers(boolean lookAtPlayers) {
		this.lookAtPlayers = lookAtPlayers;
	}

	public boolean looksAtPlayers() {
		return lookAtPlayers;
	}

	// ---- What a click does ----

	public List<Click> getClicks() {
		return List.copyOf(clicks);
	}

	public void addClick(Click click) {
		clicks.add(click);
	}

	public void clearClicks() {
		clicks.clear();
	}

	// ---- The errands it offers ----

	public List<Errand> getErrands() {
		return List.copyOf(errands);
	}

	public java.util.Optional<Errand> getErrand(String key) {
		return errands.stream().filter(errand -> errand.key().equals(key)).findFirst();
	}

	/** Adds it, or puts it in place of the one with its key, where that one was in the order. */
	public void putErrand(Errand errand) {
		for (int i = 0; i < errands.size(); i++) {
			if (errands.get(i).key().equals(errand.key())) {
				errands.set(i, errand);
				return;
			}
		}
		errands.add(errand);
	}

	public boolean removeErrand(String key) {
		return errands.removeIf(errand -> errand.key().equals(key));
	}

	public void clearErrands() {
		errands.clear();
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
		if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer clicker)) return InteractionResult.PASS;
		long now = level().getGameTime();
		Long last = lastClick.get(clicker.getUUID());
		if (last != null && now - last < CLICK_COOLDOWN) return InteractionResult.CONSUME;
		lastClick.put(clicker.getUUID(), now);

		InteractionResult answered = Npcd.INTERACT.invoker().interact(this, clicker);
		if (answered != InteractionResult.PASS) return answered;
		// An errand to offer, or one the player carries for or to it, before anything else it would say.
		if (justfatlard.npcd.quests.Quests.answer(this, clicker)) return InteractionResult.SUCCESS;
		// Its program's on click, when it has one for what the player holds, before the lines it was given to say.
		if (program != null && runner != null && runner.clicked(program, clicker)) return InteractionResult.SUCCESS;
		if (clicks.isEmpty()) return InteractionResult.PASS;
		for (Click click : clicks) {
			if (!click.command()) {
				clicker.sendSystemMessage(spoken(Component.literal(click.text())));
			} else {
				runCommand(click.text(), click.asOp() ? LevelBasedPermissionSet.GAMEMASTER : LevelBasedPermissionSet.ALL, clicker);
			}
		}
		return InteractionResult.SUCCESS;
	}

	// ---- What it does ----

	/** Drop everything queued and do this now. */
	public CompletableFuture<Boolean> now(Task task) {
		stop();
		return then(task);
	}

	/** Do this after everything already queued. */
	public CompletableFuture<Boolean> then(Task task) {
		queue.add(task);
		return task.done();
	}

	/** Drop the current task and everything queued, and stand still. */
	public void stop() {
		if (current != null) {
			current.stop(this);
			current.drop();
			current = null;
		}
		for (Task task : queue) task.drop();
		queue.clear();
		halt();
	}

	/** Whether it has nothing to do. */
	public boolean isIdle() {
		return current == null && queue.isEmpty();
	}

	public void say(Component message) {
		if (!(level() instanceof ServerLevel level)) return;
		Component line = spoken(message);
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(this) <= SAY_RADIUS * SAY_RADIUS) player.sendSystemMessage(line);
		}
	}

	private Component spoken(Component message) {
		return Component.translatable("chat.type.text", getDisplayName(), message);
	}

	/** Turns body and head to a point. */
	public void face(Vec3 at) {
		Vec3 eyes = getEyePosition();
		double dx = at.x - eyes.x, dy = at.y - eyes.y, dz = at.z - eyes.z;
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
		float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
		setYRot(yaw);
		setYHeadRot(yaw);
		setXRot(Math.clamp(pitch, -90F, 90F));
	}

	/** Runs a command from where the NPC stands, as {@code executor}, with {@code permissions}. */
	void runCommand(String command, PermissionSet permissions, Entity executor) {
		if (!(level() instanceof ServerLevel level)) return;
		CommandSourceStack source = level.getServer().createCommandSourceStack()
			.withEntity(executor)
			.withLevel(level)
			.withPosition(position())
			.withRotation(getRotationVector())
			.withPermission(permissions)
			.withSuppressedOutput();
		level.getServer().getCommands().performPrefixedCommand(source, command);
	}

	// ---- Programs ----

	/**
	 * Run a program, the same language copper golems run, round and round, or none. Tasks still come
	 * first: while any are queued the program waits, and picks up where it was when they are done.
	 * Where it was given the program is its home, where it goes back to after a failed run.
	 */
	public void runProgram(@Nullable Program program) {
		if (runner != null) runner.stop();
		halt();
		this.program = program;
		this.programText = program == null ? null : program.print();
		this.programHome = program == null ? null : blockPosition();
		this.programFailure = null;
		this.runner = program == null ? null : new Runner(new NpcWorker(this));
	}

	/** Parses and runs a program; the problems, and nothing run, if it does not parse. */
	public Program.Parsed runProgram(String text) {
		Program.Parsed parsed = Program.parse(text);
		if (parsed.ok()) runProgram(parsed.program());
		return parsed;
	}

	public @Nullable Program getProgram() {
		return program;
	}

	/** Why its last run failed, which step and what was wrong, or null if none has since it was given the program. */
	public @Nullable String getProgramFailure() {
		return programFailure;
	}

	BlockPos programHome() {
		return programHome != null ? programHome : blockPosition();
	}

	void programFailed(String why) {
		programFailure = why;
	}

	private void runProgramTick() {
		if (program == null || runner == null || !(level() instanceof ServerLevel level)) return;
		if (!isIdle()) {
			// A task took over: let go of any lid or half-broken block, and pick the program up after.
			if (!programPaused) runner.stop();
			programPaused = true;
			return;
		}
		programPaused = false;
		runner.tick(level, program);
	}

	// ---- Walking ----

	/** Sets off for a block. Walking tasks call this; {@link #walking()} says how it is going. */
	void walkTo(BlockPos goal, double speed) {
		this.walkGoal = goal;
		this.walkSpeed = speed;
		this.repaths = 0;
		plan();
	}

	/** Stops walking where it stands. */
	void halt() {
		route = null;
		walkGoal = null;
		zza = 0F;
		setJumping(false);
		setSpeed(0F);
	}

	Task.Status walking() {
		return route != null ? Task.Status.RUNNING : walkResult;
	}

	private void plan() {
		if (walkGoal == null) return;
		List<BlockPos> found = Pathing.find(level(), blockPosition(), walkGoal);
		stuckChecks = 0;
		lastCheckedAt = position();
		if (found == null) {
			arrive(Task.Status.FAILED);
			return;
		}
		route = found;
		routeIndex = Math.min(1, found.size() - 1);
		walkResult = Task.Status.RUNNING;
	}

	private void arrive(Task.Status result) {
		halt();
		walkResult = result;
	}

	private void steer() {
		if (route == null) return;
		BlockPos node = route.get(routeIndex);
		boolean last = routeIndex == route.size() - 1;
		double dx = node.getX() + 0.5 - getX();
		double dz = node.getZ() + 0.5 - getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		if (flat < (last ? 0.3 : 0.5) && Math.abs(node.getY() - getY()) < 1.0) {
			if (last) {
				arrive(Task.Status.DONE);
				return;
			}
			routeIndex++;
			steer();
			return;
		}

		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
		setYRot(Mth.approachDegrees(getYRot(), yaw, 40F));
		setYHeadRot(getYRot());
		setXRot(0F);
		setSpeed((float) walkSpeed);
		zza = 1F;
		setJumping(node.getY() > getY() + 0.5 && flat < 1.5);

		if (tickCount % STUCK_CHECK == 0) {
			if (position().distanceToSqr(lastCheckedAt) < 0.15 * 0.15) {
				if (++stuckChecks >= STUCK_LIMIT) {
					if (++repaths > REPATH_LIMIT) arrive(Task.Status.FAILED);
					else plan();
				}
			} else {
				stuckChecks = 0;
			}
			lastCheckedAt = position();
		}
	}

	// ---- Ticking ----

	@Override
	protected void serverAiStep() {
		super.serverAiStep();
		runTasks();
		runProgramTick();
		steer();
		if (lookAtPlayers && isIdle() && program == null && route == null && tickCount % 5 == 0) watchNearest();
	}

	private void runTasks() {
		if (current == null) {
			current = queue.poll();
			if (current == null) return;
			current.start(this);
		}
		Task.Status status;
		try {
			status = current.tick(this);
		} catch (RuntimeException e) {
			Main.LOGGER.error("[{}] A task on NPC {} threw", Main.MOD_ID, handle, e);
			status = Task.Status.FAILED;
		}
		if (status == Task.Status.RUNNING) return;
		Task finished = current;
		current = null;
		finished.finish(status == Task.Status.DONE);
	}

	private void watchNearest() {
		Player nearest = level().getNearestPlayer(this, LOOK_RADIUS);
		if (nearest != null && !nearest.isSpectator()) face(nearest.getEyePosition());
	}

	@Override
	protected boolean isImmobile() {
		return isDeadOrDying();
	}

	@Override
	public boolean isEffectiveAi() {
		return !level().isClientSide();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public void push(double x, double y, double z) {}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurtServer(level, source, amount);
	}

	// ---- Saving ----

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		ValueOutput npcd = output.child("npcd");
		npcd.putString("handle", handle);
		npcd.storeNullable("owner", UUIDUtil.CODEC, owner);
		npcd.putString("skin", skin.kind());
		npcd.putString("skin_value", skin.value());
		npcd.putBoolean("skin_slim", skin instanceof Skin.Image image && image.slim());
		npcd.storeNullable("model", Identifier.CODEC, model);
		npcd.storeNullable("model_texture", Identifier.CODEC, modelTexture);
		npcd.putFloat("model_scale", modelScale);
		npcd.storeNullable("disguise", Identifier.CODEC, disguise == null ? null : EntityType.getKey(disguise));
		npcd.putBoolean("look_at_players", lookAtPlayers);
		ValueOutput.TypedOutputList<Click> saved = npcd.list("clicks", Click.CODEC);
		for (Click click : clicks) saved.add(click);
		ValueOutput.TypedOutputList<Errand> savedErrands = npcd.list("errands", Errand.CODEC);
		for (Errand errand : errands) savedErrands.add(errand);
		npcd.storeNullable("program", Codec.STRING, programText);
		npcd.storeNullable("program_home", BlockPos.CODEC, programHome);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		// The mannequin reads its own flag back, which would put the line under the name back.
		((MannequinAccess) this).npcd$setHideDescription(true);
		ValueInput npcd = input.childOrEmpty("npcd");
		handle = npcd.getStringOr("handle", "");
		owner = npcd.read("owner", UUIDUtil.CODEC).orElse(null);
		skin = Skin.of(npcd.getStringOr("skin", "default"), npcd.getStringOr("skin_value", ""),
			npcd.getBooleanOr("skin_slim", false));
		model = npcd.read("model", Identifier.CODEC).orElse(null);
		modelTexture = npcd.read("model_texture", Identifier.CODEC).orElse(null);
		modelScale = npcd.getFloatOr("model_scale", 1F);
		if (!(modelScale > 0F)) modelScale = 1F;
		disguise = npcd.read("disguise", Identifier.CODEC).flatMap(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE::getOptional).orElse(null);
		lookAtPlayers = npcd.getBooleanOr("look_at_players", true);
		clicks.clear();
		npcd.listOrEmpty("clicks", Click.CODEC).forEach(clicks::add);
		errands.clear();
		npcd.listOrEmpty("errands", Errand.CODEC).forEach(errands::add);
		BlockPos home = npcd.read("program_home", BlockPos.CODEC).orElse(null);
		npcd.read("program", Codec.STRING).ifPresent(text -> {
			Program.Parsed parsed = Program.parse(text);
			if (parsed.ok()) runProgram(parsed.program());
			else Main.LOGGER.warn("[{}] NPC {} kept a program that no longer reads: {}", Main.MOD_ID, handle, parsed.problems());
		});
		if (home != null && program != null) programHome = home;
		applyLook();
	}
}
