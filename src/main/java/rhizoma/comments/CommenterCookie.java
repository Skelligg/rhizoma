package rhizoma.comments;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The one cookie a commenter gets: a random token that lets the site give the same browser the
 * same name. It is set only when someone sends a comment, and is used for nothing else.
 */
final class CommenterCookie {

	static final String NAME = "commenter";

	private static final Duration LIFETIME = Duration.ofDays(365);

	private static final SecureRandom RANDOM = new SecureRandom();

	private CommenterCookie() {
	}

	static Optional<String> token(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return Optional.empty();
		}
		return Arrays.stream(cookies)
			.filter(cookie -> NAME.equals(cookie.getName()))
			.map(Cookie::getValue)
			.filter(value -> value != null && value.matches("[A-Za-z0-9_-]{43}"))
			.findFirst();
	}

	static String newToken() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/** What the database keeps instead of the token itself. */
	static String hash(String token) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	static void set(String token, HttpServletRequest request, HttpServletResponse response) {
		response.addCookie(cookie(token, (int) LIFETIME.toSeconds(), request));
	}

	static void clear(HttpServletRequest request, HttpServletResponse response) {
		response.addCookie(cookie("", 0, request));
	}

	private static Cookie cookie(String value, int maxAge, HttpServletRequest request) {
		Cookie cookie = new Cookie(NAME, value);
		cookie.setPath("/");
		cookie.setHttpOnly(true);
		cookie.setSecure(request.isSecure());
		cookie.setMaxAge(maxAge);
		cookie.setAttribute("SameSite", "Lax");
		return cookie;
	}

}
