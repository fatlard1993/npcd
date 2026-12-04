package justfatlard.npcd;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Every NPC on the server by handle, loaded or not: what keeps handles unique, says where an
 * unloaded one was last seen, and counts what each player has made. Kept on the overworld.
 */
public final class NpcIndex extends SavedData {

	public record Entry(String handle, UUID id, String dimension, BlockPos pos, Optional<UUID> owner) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("handle").forGetter(Entry::handle),
			UUIDUtil.CODEC.fieldOf("id").forGetter(Entry::id),
			Codec.STRING.fieldOf("dimension").forGetter(Entry::dimension),
			BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
			UUIDUtil.CODEC.optionalFieldOf("owner").forGetter(Entry::owner)
		).apply(instance, Entry::new));

		static Entry of(Npc npc) {
			return new Entry(npc.getHandle(), npc.getUUID(), npc.level().dimension().identifier().toString(),
				npc.blockPosition(), Optional.ofNullable(npc.getOwner()));
		}
	}

	private static final Codec<NpcIndex> CODEC = Entry.CODEC.listOf().xmap(NpcIndex::new, index -> List.copyOf(index.entries.values()));

	private static final SavedDataType<NpcIndex> TYPE = new SavedDataType<>(
		Main.id("index"), NpcIndex::new, CODEC, DataFixTypes.LEVEL);

	private final Map<String, Entry> entries = new TreeMap<>();

	private NpcIndex() {}

	private NpcIndex(List<Entry> entries) {
		for (Entry entry : entries) this.entries.put(entry.handle(), entry);
	}

	public static NpcIndex of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	public Optional<Entry> get(String handle) {
		return Optional.ofNullable(entries.get(handle));
	}

	public Collection<Entry> all() {
		return entries.values();
	}

	public long ownedBy(UUID owner) {
		return entries.values().stream().filter(entry -> entry.owner().filter(owner::equals).isPresent()).count();
	}

	void put(Npc npc) {
		Entry entry = Entry.of(npc);
		if (!entry.equals(entries.put(entry.handle(), entry))) setDirty();
	}

	/** Only the entry still pointing at this NPC: a handle may already have passed to another. */
	void remove(Npc npc) {
		Entry entry = entries.get(npc.getHandle());
		if (entry != null && entry.id().equals(npc.getUUID())) {
			entries.remove(npc.getHandle());
			setDirty();
		}
	}
}
