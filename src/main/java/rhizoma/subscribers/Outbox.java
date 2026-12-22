package rhizoma.subscribers;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import jakarta.mail.internet.MimeMessage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends the emails waiting in the outbox table. Until an email service is set up (spring.mail.*),
 * emails simply wait. A failed email is tried again later, up to ten times.
 */
@Component
class Outbox {

	private static final Logger log = LoggerFactory.getLogger(Outbox.class);

	static final int MOST_ATTEMPTS = 10;

	/** The most emails sent in one run. The rest follow in the next. */
	private static final int MOST_PER_RUN = 50;

	private void forgetOld() {
		jdbc.sql("delete from outbox where sent_at < ? or (sent_at is null and attempts >= ? and created_at < ?)")
			.params(Timestamp.from(clock.instant().minus(KEEP_SENT)), MOST_ATTEMPTS,
					Timestamp.from(clock.instant().minus(KEEP_FAILED)))
			.update();
	}

	private record Waiting(long id, String recipient, String subject, String body, String unsubscribeUrl,
			int attempts,
			Long postId) {
	}

	private final JdbcClient jdbc;

	private final ObjectProvider<JavaMailSender> mailSender;

	private final SubscriberProperties properties;

	private final Clock clock;

	private final boolean mailHostSet;

	private final TransactionTemplate transaction;

	private boolean warned;

	Outbox(JdbcClient jdbc, ObjectProvider<JavaMailSender> mailSender, SubscriberProperties properties, Clock clock,
			PlatformTransactionManager transactions, @Value("${spring.mail.host:}") String mailHost) {
		this.jdbc = jdbc;
		this.mailSender = mailSender;
		this.properties = properties;
		this.clock = clock;
		this.mailHostSet = !mailHost.isBlank();
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Sent emails are kept a week, and emails that kept failing a month, then deleted. */
	private static final Duration KEEP_SENT = Duration.ofDays(7);

	private static final Duration KEEP_FAILED = Duration.ofDays(30);

	/**
	 * Sends what is waiting. Each email is sent and marked in a transaction of its own, so if the
	 * application stops partway, at most the one email being sent can go out twice.
	 */
	void sendWaiting() {
		forgetOld();
		// On the server the host is present but empty until an email service is chosen.
		JavaMailSender sender = mailHostSet ? mailSender.getIfAvailable() : null;
		if (sender == null) {
			if (!warned) {
				log.info("No email service is set up (spring.mail.host), so emails wait in the outbox.");
				warned = true;
			}
			return;
		}
		for (int i = 0; i < MOST_PER_RUN; i++) {
			boolean foundOne = Boolean.TRUE.equals(transaction.execute(status -> sendNext(sender)));
			if (!foundOne) {
				return;
			}
		}
	}

	/** Sends the next waiting email, if there is one, and records how it went. */
	private boolean sendNext(JavaMailSender sender) {
		Optional<Waiting> next = jdbc.sql("""
				select id, recipient, subject, body, unsubscribe_url, attempts, post_id from outbox
				where sent_at is null and attempts < ? and next_attempt_at <= ?
				order by id limit 1 for update skip locked
				""")
			.params(MOST_ATTEMPTS, Timestamp.from(clock.instant()))
			.query((rs, n) -> new Waiting(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
					rs.getString(5), rs.getInt(6), rs.getObject(7, Long.class)))
			.optional();
		if (next.isEmpty()) {
			return false;
		}
		Waiting mail = next.get();
		try {
			sender.send(message(sender, mail));
		}
		catch (Exception ex) {
			Duration wait = Duration.ofMinutes((long) Math.pow(2, mail.attempts()));
			log.warn("Could not send email {}: {}", mail.id(), ex.getMessage());
			jdbc.sql("update outbox set attempts = attempts + 1, last_error = ?, next_attempt_at = ? where id = ?")
				.params(String.valueOf(ex.getMessage()), Timestamp.from(clock.instant().plus(wait)), mail.id())
				.update();
			return true;
		}
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("update outbox set sent_at = ?, attempts = attempts + 1, last_error = null where id = ?")
			.params(now, mail.id())
			.update();
		if (mail.postId() != null) {
			jdbc.sql("update announced_post set first_sent_at = ? where post_id = ? and first_sent_at is null")
				.params(now, mail.postId())
				.update();
		}
		return true;
	}

	private MimeMessage message(JavaMailSender sender, Waiting mail) throws Exception {
		MimeMessage message = sender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
		helper.setFrom(properties.mail().from());
		helper.setTo(mail.recipient());
		helper.setSubject(mail.subject());
		helper.setText(mail.body());
		if (mail.unsubscribeUrl() != null) {
			// Lets mail programs offer their own "unsubscribe" button (RFC 8058).
			message.setHeader("List-Unsubscribe", "<" + mail.unsubscribeUrl() + ">");
			message.setHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
		}
		return message;
	}

	/** Runs the sending every half minute. Switched off in tests, which send by hand. */
	@Component
	@EnableScheduling
	@ConditionalOnProperty(name = "rhizoma.mail.scheduled", havingValue = "true", matchIfMissing = true)
	static class Timer {

		private final Outbox outbox;

		Timer(Outbox outbox) {
			this.outbox = outbox;
		}

		@Scheduled(fixedDelayString = "PT30S", initialDelayString = "PT30S")
		void run() {
			outbox.sendWaiting();
		}

	}

}
