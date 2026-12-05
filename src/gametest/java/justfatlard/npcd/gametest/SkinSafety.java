package justfatlard.npcd.gametest;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import justfatlard.npcd.SkinFetch;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/**
 * What a player's skin URL can reach, held to the readme: no address on the server's own machine
 * or network, carrier-grade NAT included, however it is written. Nothing here goes out on the
 * network: every address is a literal.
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

	private static void check(boolean condition, String failure) {
		if (!condition) throw new AssertionError(failure);
	}
}
