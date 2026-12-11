package justfatlard.npcd.gametest;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import justfatlard.npcd.SkinFetch;
import justfatlard.pandorical.npc.NpcSkins;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/**
 * What a player's skin URL can reach and what image the server will decode, held to the readme:
 * no address on the server's own machine or network, carrier-grade NAT included, however it is
 * written, and no image that is not a 64x64 PNG, judged by its header before a pixel is decoded.
 * Nothing here goes out on the network: every address is a literal.
 */
public final class SkinSafety implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;

		for (String refused : new String[] {
			"127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1", "169.254.169.254",
			"100.64.0.1", "100.100.100.100", "100.127.255.255", "0.0.0.0", "224.0.0.1", "255.255.255.255",
			"::", "::1", "fe80::1", "fc00::1", "fd7a:115c:a1e0::1", "ff02::1", "64:ff9b::7f00:1", "2002:7f00:1::",
			"2001:db8::1",
		}) {
			check(!SkinFetch.isPublic(literal(refused)), refused + " is let through as a public address");
		}
		for (String allowed : new String[] {"1.1.1.1", "100.63.255.255", "100.128.0.1", "172.32.0.1", "2606:4700:4700::1111", "64:ff9b::101:101"}) {
			check(SkinFetch.isPublic(literal(allowed)), allowed + " is refused as a private address");
		}
		// Java folds a v4-mapped literal to IPv4 on its own; an Inet6Address built directly is not folded.
		check(!SkinFetch.isPublic(mapped(127, 0, 0, 1)), "a v4-mapped loopback address is let through");
		check(!SkinFetch.isPublic(mapped(100, 64, 0, 1)), "a v4-mapped carrier-grade NAT address is let through");
		check(SkinFetch.isPublic(mapped(1, 1, 1, 1)), "a v4-mapped public address is refused");

		byte[] skin = png(NpcSkins.SIZE, NpcSkins.SIZE);
		NpcSkins.check(skin);
		refuses(png(32, 32), "64x64", "a 32x32 image was taken for a skin");
		// A file of a few hundred bytes whose header claims 60000 pixels a side: refused by its size, never decoded.
		refuses(claiming(skin, 60_000, 60_000), "60000x60000", "an image claiming 60000x60000 was not refused by its header");
		refuses(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0}, "not a PNG", "a JPEG header was taken for a PNG");
	}

	private static void refuses(byte[] image, String saying, String failure) {
		try {
			NpcSkins.check(image);
		} catch (NpcSkins.SkinException e) {
			check(e.getMessage().contains(saying), failure + " (refused instead with: " + e.getMessage() + ")");
			return;
		}
		throw new AssertionError(failure);
	}

	private static InetAddress literal(String address) {
		try {
			return InetAddress.getByName(address);
		} catch (UnknownHostException e) {
			throw new AssertionError(address + " is not an address literal", e);
		}
	}

	private static InetAddress mapped(int a, int b, int c, int d) {
		byte[] bytes = new byte[16];
		bytes[10] = (byte) 0xFF;
		bytes[11] = (byte) 0xFF;
		bytes[12] = (byte) a;
		bytes[13] = (byte) b;
		bytes[14] = (byte) c;
		bytes[15] = (byte) d;
		try {
			return Inet6Address.getByAddress(null, bytes, -1);
		} catch (UnknownHostException e) {
			throw new AssertionError(e);
		}
	}

	private static byte[] png(int width, int height) {
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	/** The same PNG with its IHDR rewritten to claim another size, its CRC made good so only the size is wrong. */
	private static byte[] claiming(byte[] png, int width, int height) {
		byte[] copy = png.clone();
		ByteBuffer buffer = ByteBuffer.wrap(copy);
		// Signature (8), IHDR length (4), "IHDR" (4), then width and height.
		buffer.putInt(16, width);
		buffer.putInt(20, height);
		CRC32 crc = new CRC32();
		crc.update(copy, 12, 4 + 13);
		buffer.putInt(12 + 4 + 13, (int) crc.getValue());
		return copy;
	}

	private static void check(boolean condition, String failure) {
		if (!condition) throw new AssertionError(failure);
	}
}
