package justfatlard.npcd;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Skin images the server holds, each kept once under the world as {@code npcd/skins/<sha1>.png}
 * and handed to Pandorical the first time an NPC wearing it loads.
 *
 * <p>An image arrives from a URL or from {@code config/npcd/skins/<name>.png}, which is where an
 * op puts skins for players to choose from. Either way it must be a 64x64 PNG, the layout every
 * skin since 1.8 uses; nothing larger than {@link #MAX_BYTES} is read. A URL is fetched by
 * {@link SkinFetch}.
 */
public final class Skins {
	private Skins() {}

	static final int MAX_BYTES = 64 * 1024;
	private static final Pattern FILE_NAME = Pattern.compile("[a-z0-9_.-]{1,64}");

	/** The images handed to Pandorical in this server's life; it keeps them until it stops. */
	private static final Set<String> SENT = new HashSet<>();

	public static Path curated() {
		return FabricLoader.getInstance().getConfigDir().resolve("npcd").resolve("skins");
	}

	private static Path stored(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("npcd").resolve("skins");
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
			if (Files.size(file) > MAX_BYTES) throw new SkinException(name + ".png is over " + MAX_BYTES / 1024 + " KB");
			png = Files.readAllBytes(file);
		} catch (IOException e) {
			throw new SkinException("Could not read " + name + ".png: " + e.getMessage());
		}
		return keep(server, png, slim);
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
		return CompletableFuture.supplyAsync(() -> keep(server, SkinFetch.get(uri, MAX_BYTES), slim), Util.ioPool());
	}

	private static Skin.Image keep(MinecraftServer server, byte[] png, boolean slim) {
		check(png);
		String sha1 = sha1(png);
		Path file = stored(server).resolve(sha1 + ".png");
		try {
			Files.createDirectories(file.getParent());
			if (!Files.exists(file)) Files.write(file, png);
		} catch (IOException e) {
			throw new SkinException("Could not keep the skin: " + e.getMessage());
		}
		return new Skin.Image(sha1, slim);
	}

	private static void check(byte[] png) {
		BufferedImage image;
		try {
			image = ImageIO.read(new ByteArrayInputStream(png));
		} catch (IOException e) {
			image = null;
		}
		if (image == null) throw new SkinException("That is not a PNG image");
		if (image.getWidth() != 64 || image.getHeight() != 64) {
			throw new SkinException("A skin is 64x64; that image is " + image.getWidth() + "x" + image.getHeight());
		}
	}

	/** Hands the image to Pandorical's clients, once per server life. Quiet if the file has gone. */
	static void send(MinecraftServer server, Skin.Image skin) {
		if (SENT.contains(skin.sha1() + skin.slim())) return;
		Path file = stored(server).resolve(skin.sha1() + ".png");
		try {
			byte[] png = Files.readAllBytes(file);
			PandoricalApi.skins().set(server, skin.subject(), png, skin.slim());
			SENT.add(skin.sha1() + skin.slim());
		} catch (IOException e) {
			Main.LOGGER.warn("[{}] Skin {} is missing from the world's npcd/skins", Main.MOD_ID, skin.sha1());
		}
	}

	static void forgetAll() {
		SENT.clear();
	}

	private static String sha1(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public static final class SkinException extends RuntimeException {
		public SkinException(String message) {
			super(message, null, false, false);
		}
	}
}
