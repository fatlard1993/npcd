package justfatlard.npcd;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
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
 * skin since 1.8 uses; nothing larger than {@link #MAX_BYTES} is read, and the image's size is read
 * from its header before any of it is decoded. A URL is fetched by {@link SkinFetch}.
 */
public final class Skins {
	private Skins() {}

	static final int MAX_BYTES = 64 * 1024;
	/** Every skin is this many pixels square. */
	public static final int SIZE = 64;
	private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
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
			try (InputStream in = Files.newInputStream(file)) {
				png = in.readNBytes(MAX_BYTES + 1);
			}
			if (png.length > MAX_BYTES) throw new SkinException(name + ".png is over " + MAX_BYTES / 1024 + " KB");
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

	/**
	 * A skin image a mod ships, kept under the world as any other: a guide in a mod's own clothes.
	 * Checked as an uploaded one is. Runs on the calling thread.
	 */
	public static Skin.Image fromBytes(MinecraftServer server, byte[] png, boolean slim) throws SkinException {
		if (png.length > MAX_BYTES) throw new SkinException("The skin is over " + MAX_BYTES / 1024 + " KB");
		return keep(server, png, slim);
	}

	private static Skin.Image keep(MinecraftServer server, byte[] png, boolean slim) {
		check(png);
		String sha1 = sha1(png);
		Path directory = stored(server);
		Path file = directory.resolve(sha1 + ".png");
		try {
			Files.createDirectories(directory);
			if (!Files.exists(file)) write(directory, file, png);
		} catch (IOException e) {
			throw new SkinException("Could not keep the skin: " + e.getMessage());
		}
		return new Skin.Image(sha1, slim);
	}

	/**
	 * Through a temporary file beside it, so a crash or a full disk mid-write never leaves a torn
	 * image under the name of its hash, which nothing would ever write again.
	 */
	private static void write(Path directory, Path file, byte[] png) throws IOException {
		Path temporary = Files.createTempFile(directory, file.getFileName().toString(), ".tmp");
		try {
			Files.write(temporary, png);
			try {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temporary);
		}
	}

	/**
	 * A PNG of {@link #SIZE} by {@link #SIZE}, its size read from the header before a pixel is
	 * decoded: a small file can claim to be tens of thousands of pixels a side, and decoding it
	 * first would ask for gigabytes.
	 */
	public static void check(byte[] png) {
		if (png.length < PNG_SIGNATURE.length || !Arrays.equals(png, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length)) {
			throw new SkinException("That is not a PNG image");
		}
		Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("png");
		if (!readers.hasNext()) throw new SkinException("This server cannot read PNG images");
		ImageReader reader = readers.next();
		// In memory, never ImageIO's file cache.
		try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
			reader.setInput(in, true, true);
			int width = reader.getWidth(0);
			int height = reader.getHeight(0);
			if (width != SIZE || height != SIZE) {
				throw new SkinException("A skin is " + SIZE + "x" + SIZE + "; that image is " + width + "x" + height);
			}
			reader.read(0);
		} catch (SkinException e) {
			throw e;
		} catch (IOException | RuntimeException e) {
			throw new SkinException("That is not a PNG image");
		} finally {
			reader.dispose();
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
