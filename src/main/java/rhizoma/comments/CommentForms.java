package rhizoma.comments;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * The time a comment form was opened, carried in the form and signed so it cannot be made up.
 * A form sent within a few seconds of opening is almost always a bot. The signing key is new
 * each time the application starts, so a form opened before a restart has to be sent again.
 */
@Component
class CommentForms {

	enum Check {

		/** Opened long enough ago. */
		FINE,
		/** Sent too soon after opening: treated as a bot. */
		TOO_FAST,
		/** Missing, altered, from before a restart, or older than a day. */
		INVALID

	}

	private static final Duration LONGEST_OPEN = Duration.ofDays(1);

	private final byte[] key = new byte[32];

	private final Clock clock;

	private final CommentProperties properties;

	CommentForms(Clock clock, CommentProperties properties) {
		this.clock = clock;
		this.properties = properties;
		new SecureRandom().nextBytes(key);
	}

	/** The value for a form opened now. */
	String started() {
		return started(clock.instant());
	}

	/** The value for a form that is shown again after a refusal, and may be sent at once. */
	String startedLongEnoughAgo() {
		return started(clock.instant().minusSeconds(properties.minSeconds()));
	}

	String started(Instant openedAt) {
		String millis = Long.toString(openedAt.toEpochMilli());
		return millis + "." + sign(millis);
	}

	Check check(String started) {
		if (started == null) {
			return Check.INVALID;
		}
		int dot = started.indexOf('.');
		if (dot < 1) {
			return Check.INVALID;
		}
		String millis = started.substring(0, dot);
		byte[] given = started.substring(dot + 1).getBytes(StandardCharsets.US_ASCII);
		if (!MessageDigest.isEqual(given, sign(millis).getBytes(StandardCharsets.US_ASCII))) {
			return Check.INVALID;
		}
		Instant openedAt;
		try {
			openedAt = Instant.ofEpochMilli(Long.parseLong(millis));
		}
		catch (NumberFormatException ex) {
			return Check.INVALID;
		}
		Duration open = Duration.between(openedAt, clock.instant());
		if (open.compareTo(LONGEST_OPEN) > 0) {
			return Check.INVALID;
		}
		return open.toSeconds() < properties.minSeconds() ? Check.TOO_FAST : Check.FINE;
	}

	private String sign(String value) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(key, "HmacSHA256"));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(value.getBytes(StandardCharsets.US_ASCII)));
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
