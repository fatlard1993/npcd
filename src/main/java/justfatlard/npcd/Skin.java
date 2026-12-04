package justfatlard.npcd;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;

/**
 * What an NPC wears.
 *
 * <ul>
 * <li>{@link Default}: the mannequin's own.</li>
 * <li>{@link OfPlayer}: a Minecraft account's skin, looked up by name by each client, so vanilla
 * clients see it too.</li>
 * <li>{@link Image}: a skin image the server holds, by its SHA-1 (see {@link Skins}). Pandorical
 * clients see the image; vanilla clients see the default skin the NPC's profile picks.</li>
 * </ul>
 */
public sealed interface Skin {

	Default DEFAULT = new Default();

	/** The profile the mannequin carries, which is what every client draws it from. */
	ResolvableProfile profile();

	record Default() implements Skin {
		@Override
		public ResolvableProfile profile() {
			return Mannequin.DEFAULT_PROFILE;
		}
	}

	record OfPlayer(String name) implements Skin {
		@Override
		public ResolvableProfile profile() {
			return ResolvableProfile.createUnresolved(name);
		}
	}

	record Image(String sha1, boolean slim) implements Skin {
		/** One subject per image, not per NPC: two NPCs in the same skin share it. */
		public UUID subject() {
			return UUID.nameUUIDFromBytes(("npcd-justfatlard:" + sha1).getBytes(StandardCharsets.UTF_8));
		}

		/** What Pandorical registers the image as on its clients, for use as a model's texture. */
		public Identifier texture() {
			return Identifier.fromNamespaceAndPath("pandorical", "skin/" + subject().toString().replace("-", ""));
		}

		@Override
		public ResolvableProfile profile() {
			return ResolvableProfile.createResolved(new GameProfile(subject(), "npc"));
		}
	}

	default String kind() {
		return switch (this) {
			case Default d -> "default";
			case OfPlayer p -> "player";
			case Image i -> "image";
		};
	}

	default String value() {
		return switch (this) {
			case Default d -> "";
			case OfPlayer p -> p.name();
			case Image i -> i.sha1();
		};
	}

	static Skin of(String kind, String value, boolean slim) {
		return switch (kind) {
			case "player" -> value.isEmpty() ? DEFAULT : new OfPlayer(value);
			case "image" -> value.isEmpty() ? DEFAULT : new Image(value, slim);
			default -> DEFAULT;
		};
	}
}
