package justfatlard.npcd;

import justfatlard.pandorical.npc.Npc;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * Who may make and direct NPCs. Ops may, always, and direct anyone's. Anyone else may once an op
 * has granted it (kept on the player, through deaths), or a permissions mod says so of the node
 * {@code npcd-justfatlard:create}; they direct only the NPCs they made, and only so many of them.
 * The console, command blocks and functions count as ops.
 */
public final class Access {
	private Access() {}

	public static final AttachmentType<Boolean> GRANTED = AttachmentRegistry.<Boolean>builder()
		.persistent(Codec.BOOL)
		.copyOnDeath()
		.buildAndRegister(Main.id("granted"));

	/** Loads the class, which is what registers the attachment; it must happen at init. */
	static void init() {}

	public static boolean isOp(ServerPlayer player) {
		return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	public static boolean isOp(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		return player != null ? isOp(player) : source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	public static boolean mayCreate(ServerPlayer player) {
		return isOp(player) || granted(player) || player.checkPermission(Main.id("create"), false);
	}

	public static boolean mayCreate(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		return player != null ? mayCreate(player) : isOp(source);
	}

	/** Ops direct every NPC; anyone else, the ones they made. */
	public static boolean mayDirect(CommandSourceStack source, Npc npc) {
		if (isOp(source)) return true;
		ServerPlayer player = source.getPlayer();
		return player != null && mayCreate(player) && player.getUUID().equals(npc.getOwner());
	}

	public static boolean granted(ServerPlayer player) {
		return Boolean.TRUE.equals(player.getAttached(GRANTED));
	}

	public static void grant(ServerPlayer player, boolean granted) {
		if (granted) player.setAttached(GRANTED, true);
		else player.removeAttached(GRANTED);
	}
}
