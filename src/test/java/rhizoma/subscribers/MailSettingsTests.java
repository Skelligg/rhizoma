package rhizoma.subscribers;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import rhizoma.TestcontainersConfiguration;

/** How the site talks to the email service: always encrypted, and never waiting forever. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MailSettingsTests {

	@Autowired
	JavaMailSenderImpl mailSender;

	@Test
	void emailIsNeverSentUnencrypted() {
		// "enable" alone carries on in plain text when the server does not offer encryption.
		assertThat(mailSender.getJavaMailProperties()).containsEntry("mail.smtp.starttls.enable", "true")
			.containsEntry("mail.smtp.starttls.required", "true");
	}

	@Test
	void aSilentEmailServiceIsGivenUpOn() {
		assertThat(mailSender.getJavaMailProperties()).containsKeys("mail.smtp.connectiontimeout", "mail.smtp.timeout",
				"mail.smtp.writetimeout");
	}

}
