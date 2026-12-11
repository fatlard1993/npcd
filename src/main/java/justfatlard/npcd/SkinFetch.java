package justfatlard.npcd;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import justfatlard.pandorical.npc.NpcSkins.SkinException;

/**
 * One GET for a skin URL a player named, which must never reach the server's own machine or
 * network.
 *
 * <p>The host is resolved once, every address it resolves to is held to {@link #isPublic}, and the
 * socket connects to a checked address itself. A client that resolved the name again to connect
 * would let a name that answers a public address for the check and a private one for the connect
 * (DNS rebinding) through. TLS still verifies the certificate against the name in the URL, and
 * sends it as SNI. A redirect is refused rather than followed, since its target was never checked.
 *
 * <p>Plain HTTP/1.1 with {@code Connection: close}: one request, a status line, headers, and a
 * body by length, by chunks, or to the end, none of it read past the cap the caller names.
 */
public final class SkinFetch {
	private SkinFetch() {}

	private static final int TIMEOUT_MS = (int) Duration.ofSeconds(8).toMillis();
	/** The whole fetch, however slowly the far end dribbles bytes. */
	private static final long DEADLINE_NANOS = Duration.ofSeconds(20).toNanos();
	private static final int MAX_LINE = 8 * 1024;
	private static final int MAX_HEADERS = 32 * 1024;

	/** Fetches {@code uri}, an http or https URL with a host, reading at most {@code maxBytes} of body. */
	static byte[] get(URI uri, int maxBytes) {
		boolean https = "https".equals(uri.getScheme());
		if (uri.getRawUserInfo() != null) throw new SkinException("A skin URL carries no user name or password");
		String host = uri.getHost();
		String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
		int port = uri.getPort() == -1 ? (https ? 443 : 80) : uri.getPort();

		String target = (uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath())
			+ (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
		for (int i = 0; i < target.length(); i++) {
			char c = target.charAt(i);
			if (c <= 0x20 || c >= 0x7F) throw new SkinException("That URL has characters a request cannot carry");
		}
		String hostHeader = host + (uri.getPort() == -1 ? "" : ":" + port);

		InetAddress[] addresses;
		try {
			addresses = InetAddress.getAllByName(bare);
		} catch (UnknownHostException e) {
			throw new SkinException("No such host: " + bare);
		}
		for (InetAddress address : addresses) {
			if (!isPublic(address)) throw new SkinException("Skins are not fetched from private addresses");
		}

		long deadline = System.nanoTime() + DEADLINE_NANOS;
		try (Socket socket = connect(addresses, port)) {
			socket.setSoTimeout(TIMEOUT_MS);
			Socket stream = socket;
			if (https) {
				// The name from the URL, not the address: the certificate is checked against it, and it goes out as SNI.
				SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(socket, bare, port, true);
				SSLParameters parameters = ssl.getSSLParameters();
				parameters.setEndpointIdentificationAlgorithm("HTTPS");
				ssl.setSSLParameters(parameters);
				ssl.startHandshake();
				stream = ssl;
			}
			OutputStream out = stream.getOutputStream();
			out.write(("GET " + target + " HTTP/1.1\r\n"
				+ "Host: " + hostHeader + "\r\n"
				+ "User-Agent: npcd\r\n"
				+ "Accept: image/png\r\n"
				+ "Accept-Encoding: identity\r\n"
				+ "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
			out.flush();
			return read(new Deadline(new BufferedInputStream(stream.getInputStream()), deadline), maxBytes);
		} catch (IOException e) {
			throw new SkinException("Could not fetch the skin: " + e.getMessage());
		}
	}

	/** The first checked address that answers, by the address itself so nothing resolves the name again. */
	private static Socket connect(InetAddress[] addresses, int port) throws IOException {
		IOException last = null;
		for (InetAddress address : addresses) {
			Socket socket = new Socket(Proxy.NO_PROXY);
			try {
				socket.connect(new InetSocketAddress(address, port), TIMEOUT_MS);
				return socket;
			} catch (IOException e) {
				socket.close();
				last = e;
			}
		}
		throw last != null ? last : new IOException("the host has no address");
	}

	private static byte[] read(InputStream in, int maxBytes) throws IOException {
		String status = line(in);
		String[] parts = status.split(" ", 3);
		if (parts.length < 2 || !parts[0].startsWith("HTTP/1.")) throw new SkinException("The URL did not answer in HTTP");
		int code;
		try {
			code = Integer.parseInt(parts[1]);
		} catch (NumberFormatException e) {
			throw new SkinException("The URL did not answer in HTTP");
		}

		long length = -1;
		boolean chunked = false;
		int headerBytes = 0;
		for (String header = line(in); !header.isEmpty(); header = line(in)) {
			headerBytes += header.length() + 2;
			if (headerBytes > MAX_HEADERS) throw new SkinException("The URL answered with too many headers");
			int colon = header.indexOf(':');
			if (colon <= 0) continue;
			String name = header.substring(0, colon).trim().toLowerCase(Locale.ROOT);
			String value = header.substring(colon + 1).trim();
			if (name.equals("content-length")) {
				try {
					length = Long.parseLong(value);
				} catch (NumberFormatException e) {
					throw new SkinException("The URL answered a length that is not a number");
				}
			} else if (name.equals("transfer-encoding")) {
				chunked = value.toLowerCase(Locale.ROOT).contains("chunked");
			}
		}

		if (code >= 300 && code < 400) throw new SkinException("The URL redirects elsewhere, and skins are not fetched through redirects");
		if (code != 200) throw new SkinException("The URL answered " + code);

		if (chunked) return chunks(in, maxBytes);
		if (length >= 0) {
			if (length > maxBytes) throw tooLarge(maxBytes);
			byte[] body = in.readNBytes((int) length);
			if (body.length < length) throw new SkinException("The image was cut off");
			return body;
		}
		byte[] body = in.readNBytes(maxBytes + 1);
		if (body.length > maxBytes) throw tooLarge(maxBytes);
		return body;
	}

	private static byte[] chunks(InputStream in, int maxBytes) throws IOException {
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		while (true) {
			String sizeLine = line(in);
			int semicolon = sizeLine.indexOf(';');
			String hex = (semicolon < 0 ? sizeLine : sizeLine.substring(0, semicolon)).trim();
			long size;
			try {
				size = Long.parseLong(hex, 16);
			} catch (NumberFormatException e) {
				throw new SkinException("The URL answered a chunk that is not a size");
			}
			if (size < 0) throw new SkinException("The URL answered a chunk that is not a size");
			if (size == 0) return body.toByteArray(); // Trailers are not read: the connection closes.
			if (body.size() + size > maxBytes) throw tooLarge(maxBytes);
			byte[] chunk = in.readNBytes((int) size);
			if (chunk.length < size) throw new SkinException("The image was cut off");
			body.write(chunk);
			if (!line(in).isEmpty()) throw new SkinException("The URL answered a chunk of the wrong size");
		}
	}

	/** A line up to CRLF (or a bare LF), without it. */
	private static String line(InputStream in) throws IOException {
		StringBuilder line = new StringBuilder();
		while (true) {
			int b = in.read();
			if (b == -1) throw new SkinException("The URL closed the connection early");
			if (b == '\n') break;
			if (line.length() >= MAX_LINE) throw new SkinException("The URL answered a line too long to read");
			line.append((char) b);
		}
		int end = line.length();
		if (end > 0 && line.charAt(end - 1) == '\r') line.setLength(end - 1);
		return line.toString();
	}

	private static SkinException tooLarge(int maxBytes) {
		return new SkinException("The image is over " + maxBytes / 1024 + " KB");
	}

	/**
	 * Whether an address is out on the open internet, and not the server's own machine or a
	 * network it sits on: loopback, private (RFC 1918 and IPv6 unique local), carrier-grade NAT
	 * (100.64.0.0/10, which Tailscale uses), link-local, multicast, unspecified, and the reserved,
	 * documentation and benchmarking ranges are all refused. An IPv6 address carrying an IPv4 one
	 * (v4-mapped, NAT64, 6to4) is judged by the IPv4 address inside it, and outside those IPv6 is
	 * public only in global unicast (2000::/3), less Teredo and the documentation prefix.
	 */
	public static boolean isPublic(InetAddress address) {
		byte[] b = address.getAddress();
		if (b.length == 4) return isPublicV4(b, 0);
		if (b.length != 16) return false;

		if (zero(b, 0, 10) && (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF) return isPublicV4(b, 12); // ::ffff:a.b.c.d
		if (zero(b, 0, 12)) return false; // ::, ::1, and the retired v4-compatible ::a.b.c.d
		if (u16(b, 0) == 0x0064 && u16(b, 2) == 0xFF9B) {
			if (zero(b, 4, 12)) return isPublicV4(b, 12); // 64:ff9b::/96, well-known NAT64
			return false; // 64:ff9b:1::/48 and the rest: local NAT64
		}
		if ((b[0] & 0xE0) != 0x20) return false; // outside 2000::/3: ULA, link-local, site-local, multicast, discard, reserved
		if (u16(b, 0) == 0x2002) return isPublicV4(b, 2); // 6to4
		if (u16(b, 0) == 0x2001 && u16(b, 2) == 0x0000) return false; // Teredo
		if (u16(b, 0) == 0x2001 && u16(b, 2) == 0x0DB8) return false; // documentation
		return true;
	}

	private static boolean isPublicV4(byte[] b, int at) {
		int a = b[at] & 0xFF, c = b[at + 1] & 0xFF, d = b[at + 2] & 0xFF;
		if (a == 0) return false; // 0.0.0.0/8, "this network", unspecified among it
		if (a == 10) return false; // private
		if (a == 100 && (c & 0xC0) == 64) return false; // 100.64.0.0/10, carrier-grade NAT
		if (a == 127) return false; // loopback
		if (a == 169 && c == 254) return false; // link-local
		if (a == 172 && (c & 0xF0) == 16) return false; // private
		if (a == 192 && c == 168) return false; // private
		if (a == 192 && c == 0 && (d == 0 || d == 2)) return false; // protocol assignments, documentation
		if (a == 198 && (c & 0xFE) == 18) return false; // benchmarking
		if (a == 198 && c == 51 && d == 100) return false; // documentation
		if (a == 203 && c == 0 && d == 113) return false; // documentation
		return a < 224; // 224.0.0.0/4 multicast, 240.0.0.0/4 reserved, broadcast
	}

	private static boolean zero(byte[] b, int from, int to) {
		for (int i = from; i < to; i++) if (b[i] != 0) return false;
		return true;
	}

	private static int u16(byte[] b, int at) {
		return (b[at] & 0xFF) << 8 | (b[at + 1] & 0xFF);
	}

	/** Refuses to read on once the whole fetch has run past its deadline. */
	private static final class Deadline extends InputStream {
		private final InputStream in;
		private final long deadline;

		Deadline(InputStream in, long deadline) {
			this.in = in;
			this.deadline = deadline;
		}

		private void check() {
			if (System.nanoTime() - deadline > 0) throw new SkinException("The URL took too long to answer");
		}

		@Override
		public int read() throws IOException {
			check();
			return in.read();
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			check();
			return in.read(buffer, offset, length);
		}
	}
}
