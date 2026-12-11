package justfatlard.npcd;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import justfatlard.pandorical.npc.NpcSkins;
import justfatlard.pandorical.npc.NpcSkins.SkinException;
import justfatlard.pandorical.npc.Skin;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;

/**
 * Where the skin images players and ops dress NPCs in come from: a file an op put in
 * {@code config/npcd/skins/<name>.png}, or a URL, fetched by {@link SkinFetch}. Either way the
 * bytes go to Pandorical's {@link NpcSkins}, which checks them and keeps them under the world.
 */
public final class SkinSources {
	private SkinSources() {}

	private static final Pattern FILE_NAME = Pattern.compile("[a-z0-9_.-]{1,64}");

	public static Path curated() {
		return FabricLoader.getInstance().getConfigDir().resolve("npcd").resolve("skins");
	}

	/** The names an op has put in {@link #curated()}, without {@code .png}. */
	public static java.util.List<String> curatedNames() {
		try (var files = Files.list(curated())) {
			return files.map(path -> path.getFileName().toString())
				.filter(name -> name.endsWith(".png"))
				.map(name -> name.substring(0, name.length() - 4))
				.filter(name -> FILE_NAME.matcher(name).matches())
				.sorted()
				.toList();
		} catch (IOException e) {
			return java.util.List.of();
		}
	}

	/** Reads a curated skin and keeps it under the world. Runs on the calling thread: it is a local file. */
	public static Skin.Image fromCurated(MinecraftServer server, String name, boolean slim) throws SkinException {
		if (!FILE_NAME.matcher(name).matches()) throw new SkinException("No skin is named " + name);
		Path file = curated().resolve(name + ".png");
		byte[] png;
		try {
			if (!Files.isRegularFile(file)) throw new SkinException("No skin " + name + ".png in config/npcd/skins");
			try (InputStream in = Files.newInputStream(file)) {
				png = in.readNBytes(NpcSkins.MAX_BYTES + 1);
			}
		} catch (IOException e) {
			throw new SkinException("Could not read " + name + ".png: " + e.getMessage());
		}
		return NpcSkins.fromBytes(server, png, slim);
	}

	/**
	 * Downloads a skin and keeps it under the world. Completes off the server thread; the caller
	 * hops back with {@code server.execute} before touching the world.
	 */
	public static CompletableFuture<Skin.Image> fromUrl(MinecraftServer server, String url, boolean slim) {
		URI uri;
		try {
			uri = URI.create(url);
		} catch (IllegalArgumentException e) {
			return CompletableFuture.failedFuture(new SkinException("That is not a URL"));
		}
		String scheme = uri.getScheme();
		if (scheme == null || !(scheme.equals("https") || scheme.equals("http"))) {
			return CompletableFuture.failedFuture(new SkinException("Only http and https skin URLs are fetched"));
		}
		if (uri.getHost() == null) return CompletableFuture.failedFuture(new SkinException("That URL names no host"));
		// Players who are not ops can name a URL: SkinFetch keeps it off the server's own machine and network.
		return CompletableFuture.supplyAsync(() -> NpcSkins.fromBytes(server, SkinFetch.get(uri, NpcSkins.MAX_BYTES), slim), Util.ioPool());
	}
}
