package rhizoma.subscribers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import rhizoma.TestcontainersConfiguration;

/**
 * On the server the mail host is set but empty until an email service is chosen. Emails must
 * then wait in the outbox, not fail and use up their attempts.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "spring.mail.host=")
class NoMailServiceTests {

	@Autowired
	Subscribers subscribers;

	@Autowired
	Outbox outbox;

	@Autowired
	JdbcClient jdbc;

	@MockitoBean
	JavaMailSender mailSender;

	@AfterEach
	void empty() {
		jdbc.sql("delete from outbox").update();
		jdbc.sql("delete from subscriber").update();
	}

	@Test
	void emailsWaitWhileNoMailHostIsSet() {
		subscribers.signUp("reader@example.org");

		outbox.sendWaiting();

		verify(mailSender, never()).send(any(MimeMessage.class));
		assertThat(jdbc.sql("select attempts from outbox").query(Integer.class).single()).isZero();
	}

}
