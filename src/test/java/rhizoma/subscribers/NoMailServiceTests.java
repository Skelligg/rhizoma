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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import rhizoma.TestcontainersConfiguration;

/**
 * On the server the mail host is set but empty until an email service is chosen. Emails must
 * then wait in the outbox, not fail and use up their attempts.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "spring.mail.host=")
class NoMailServiceTests {

	@Autowired
	Subscribers subscribers;

	@Autowired
	Outbox outbox;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	MockMvcTester mvc;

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

	@Test
	void signingUpOnSeveralDaysLeavesOneConfirmationWaiting() {
		subscribers.signUp("reader@example.org");
		jdbc.sql("update subscriber set confirmation_sent_at = now() - interval '2 days'").update();

		subscribers.signUp("reader@example.org");

		assertThat(jdbc.sql("select count(*) from outbox").query(Long.class).single()).isOne();
	}

	@Test
	void signingUpSaysTheEmailsStartLaterWhileNoMailHostIsSet() {
		assertThat(mvc.post().uri("/subscribe").param("email", "reader@example.org").param("website", ""))
			.hasStatusOk()
			.bodyText()
			.contains("when the emails start")
			.doesNotContain("Check your inbox");
		assertThat(jdbc.sql("select email from subscriber").query(String.class).single()).isEqualTo("reader@example.org");
	}

	@Test
	void frontPageSaysTheEmailsStartLaterWhileNoMailHostIsSet() {
		assertThat(mvc.get().uri("/")).hasStatusOk()
			.bodyText()
			.contains("you will hear from rhizoma when the emails start")
			.doesNotContain("Get an email when there is a new post.");
	}

}
