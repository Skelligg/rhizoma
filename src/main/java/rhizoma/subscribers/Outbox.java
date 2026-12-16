package rhizoma.subscribers;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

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
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends the emails waiting in the outbox table. Until an email service is set up (spring.mail.*),
 * emails simply wait. A failed email is tried again later, up to ten times.
 */
@Component
class Outbox {

	private static final Logger log = LoggerFactory.getLogger(Outbox.class);

	private static final int MOST_ATTEMPTS = 10;

	private void forgetOld() {
		jdbc.sql("delete from outbox where sent_at < ? or (sent_at is null and attempts >= ? and created_at < ?)")
			.params(Timestamp.from(clock.instant().minus(KEEP_SENT)), MOST_ATTEMPTS,
					Timestamp.from(clock.instant().minus(KEEP_FAILED)))
			.update();
	}

	private record Waiting(long id, String recipient, String subject, String body, String unsubscribeUrl,
			int attempts) {
	}

	private final JdbcClient jdbc;

	private final ObjectProvider<JavaMailSender> mailSender;

	private final SubscriberProperties properties;

	private final Clock clock;

	private final boolean mailHostSet;

	private boolean warned;

	Outbox(JdbcClient jdbc, ObjectProvider<JavaMailSender> mailSender, SubscriberProperties properties, Clock clock,
			@Value("${spring.mail.host:}") String mailHost) {
		this.jdbc = jdbc;
		this.mailSender = mailSender;
		this.properties = properties;
		this.clock = clock;
		this.mailHostSet = !mailHost.isBlank();
	}

	/** Sent emails are kept a week, and emails that kept failing a month, then deleted. */
	private static final Duration KEEP_SENT = Duration.ofDays(7);

	private static final Duration KEEP_FAILED = Duration.ofDays(30);

	@Transactional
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
		List<Waiting> waiting = jdbc.sql("""
				select id, recipient, subject, body, unsubscribe_url, attempts from outbox
				where sent_at is null and attempts < ? and next_attempt_at <= ?
				order by id limit 50 for update skip locked
				""")
			.params(MOST_ATTEMPTS, Timestamp.from(clock.instant()))
			.query((rs, n) -> new Waiting(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
					rs.getString(5), rs.getInt(6)))
			.list();
		for (Waiting mail : waiting) {
			try {
				sender.send(message(sender, mail));
				jdbc.sql("update outbox set sent_at = ?, attempts = attempts + 1, last_error = null where id = ?")
					.params(Timestamp.from(clock.instant()), mail.id())
					.update();
			}
			catch (Exception ex) {
				Duration wait = Duration.ofMinutes((long) Math.pow(2, mail.attempts()));
				log.warn("Could not send email {}: {}", mail.id(), ex.getMessage());
				jdbc.sql("update outbox set attempts = attempts + 1, last_error = ?, next_attempt_at = ? where id = ?")
					.params(String.valueOf(ex.getMessage()), Timestamp.from(clock.instant().plus(wait)), mail.id())
					.update();
			}
		}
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
