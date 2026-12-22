package rhizoma.subscribers;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import rhizoma.posts.PostPublished;
import rhizoma.posts.PostUnpublished;

/** Signing up, confirming, stopping, and the email for each new post. */
@Service
@Transactional
@EnableConfigurationProperties(SubscriberProperties.class)
class Subscribers {

	private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

	private static final Duration RESEND_AFTER = Duration.ofDays(1);

	private static final SecureRandom RANDOM = new SecureRandom();

	private final JdbcClient jdbc;

	private final SubscriberProperties properties;

	private final Clock clock;

	Subscribers(JdbcClient jdbc, SubscriberProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.properties = properties;
		this.clock = clock;
	}

	/** The address in the form the site keeps, or empty if it does not look like an email address. */
	static Optional<String> normalise(String email) {
		String address = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
		return address.length() <= 254 && EMAIL.matcher(address).matches() ? Optional.of(address) : Optional.empty();
	}

	/**
	 * Asks for a confirmation email. Says nothing about whether the address was already known: a
	 * confirmed address gets nothing, and a waiting one gets at most one confirmation a day,
	 * and no second one while the first has not gone out.
	 */
	void signUp(String email) {
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("insert into subscriber (email, token) values (?, ?) on conflict (email) do nothing")
			.params(email, newToken())
			.update();
		Optional<String> token = jdbc.sql("""
				update subscriber set confirmation_sent_at = ?
				where email = ? and confirmed_at is null
				  and (confirmation_sent_at is null or confirmation_sent_at < ?)
				  and not exists (select 1 from outbox
				                  where recipient = subscriber.email and unsubscribe_url is null
				                    and sent_at is null and attempts < ?)
				returning token
				""")
			.params(now, email, Timestamp.from(clock.instant().minus(RESEND_AFTER)), Outbox.MOST_ATTEMPTS)
			.query(String.class)
			.optional();
		token.ifPresent(t -> queue(email, "Confirm your email for rhizoma", """
				Someone, hopefully you, asked rhizoma to send an email to this address when a new post is published.

				To confirm, open this link:
				%s

				If it was not you, ignore this email. Nothing more will be sent.
				""".formatted(properties.link("/subscribe/confirm?token=" + t)), null));
	}

	@Transactional(readOnly = true)
	boolean exists(String token) {
		return jdbc.sql("select count(*) from subscriber where token = ?").param(token).query(Long.class).single() > 0;
	}

	boolean confirm(String token) {
		return jdbc.sql("update subscriber set confirmed_at = coalesce(confirmed_at, ?) where token = ?")
			.params(Timestamp.from(clock.instant()), token)
			.update() > 0;
	}

	/** Deletes the address and every email to it, sent or waiting. */
	boolean unsubscribe(String token) {
		jdbc.sql("delete from outbox where recipient = (select email from subscriber where token = ?)")
			.param(token)
			.update();
		return jdbc.sql("delete from subscriber where token = ?").param(token).update() > 0;
	}

	/** One email per confirmed subscriber, the first time a post is published. */
	@EventListener
	void announce(PostPublished post) {
		int fresh = jdbc.sql("insert into announced_post (post_id) values (?) on conflict do nothing")
			.param(post.id())
			.update();
		if (fresh == 0) {
			return;
		}
		String unsubscribe = properties.link("/unsubscribe?token=");
		jdbc.sql("""
				insert into outbox (recipient, subject, body, unsubscribe_url, post_id)
				select email, :subject, :text || :unsubscribe || token || :after, :unsubscribe || token, :post
				from subscriber where confirmed_at is not null
				""")
			.param("post", post.id())
			.param("subject", "New on rhizoma: " + post.title())
			.param("text", """
					%s

					%s


					You get this email because you asked rhizoma for new posts. To stop, open this link:
					""".formatted(post.title(), properties.link("/posts/" + post.slug())))
			.param("unsubscribe", unsubscribe)
			.param("after", "\n")
			.update();
	}

	/**
	 * Stops the emails about a post that is no longer public. If none had gone out yet, nobody has
	 * heard of the post, so publishing it again announces it. (Deleting a post deletes its emails
	 * in the database.)
	 */
	@EventListener
	void stopAnnouncing(PostUnpublished post) {
		jdbc.sql("delete from outbox where post_id = ? and sent_at is null").param(post.id()).update();
		jdbc.sql("delete from announced_post where post_id = ? and first_sent_at is null").param(post.id()).update();
	}

	private void queue(String recipient, String subject, String body, String unsubscribeUrl) {
		jdbc.sql("insert into outbox (recipient, subject, body, unsubscribe_url) values (?, ?, ?, ?)")
			.params(recipient, subject, body, unsubscribeUrl)
			.update();
	}

	private static String newToken() {
		byte[] bytes = new byte[24];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

}
