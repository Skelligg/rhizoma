package rhizoma.subscribers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import rhizoma.TestcontainersConfiguration;

/**
 * Readers can ask for an email when a new post is published. They confirm by following a link
 * first, and can stop at any time. Emails wait in a table and are sent from there.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SubscriberTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	Outbox outbox;

	@Autowired
	SubscribeLimits limits;

	@MockitoBean
	JavaMailSender mailSender;

	@BeforeEach
	void clean() {
		empty();
		org.mockito.Mockito.when(mailSender.createMimeMessage()).thenAnswer(i -> new MimeMessage((Session) null));
	}

	@AfterEach
	void empty() {
		jdbc.sql("delete from outbox").update();
		jdbc.sql("delete from announced_post").update();
		jdbc.sql("delete from subscriber").update();
		jdbc.sql("delete from comment").update();
		jdbc.sql("delete from post").update();
		limits.forgetAll();
	}

	// Signing up

	@Test
	void signingUpSendsAConfirmationLinkAndNothingElse() {
		MvcTestResult result = subscribe("1.1.1.1", "Reader@Example.org");

		assertThat(result).hasStatusOk().bodyText().contains("Check your inbox");
		assertThat(jdbc.sql("select email from subscriber where confirmed_at is null").query(String.class).single())
			.isEqualTo("reader@example.org");
		List<Mail> mails = waiting();
		assertThat(mails).hasSize(1);
		assertThat(mails.getFirst().recipient()).isEqualTo("reader@example.org");
		assertThat(mails.getFirst().body()).contains("https://rhizoma.test/subscribe/confirm?token=" + token());
	}

	@Test
	void addressThatIsNotAnEmailIsRefused() {
		assertThat(subscribe("1.1.1.1", "not an address")).hasStatusOk().bodyText().contains("does not look like");
		assertThat(subscribers()).isZero();
	}

	@Test
	void signingUpTwiceSendsOnlyOneConfirmationADay() {
		subscribe("1.1.1.1", "reader@example.org");

		assertThat(subscribe("1.1.1.2", "reader@example.org")).hasStatusOk().bodyText().contains("Check your inbox");
		assertThat(waiting()).hasSize(1);
	}

	@Test
	void signingUpAgainAnotherDaySendsAnotherConfirmation() {
		subscribe("1.1.1.1", "reader@example.org");
		outbox.sendWaiting();
		jdbc.sql("update subscriber set confirmation_sent_at = now() - interval '2 days'").update();

		subscribe("1.1.1.1", "reader@example.org");

		assertThat(waiting()).hasSize(1);
	}

	@Test
	void signingUpWhenAlreadyConfirmedLooksTheSameAndSendsNothing() {
		subscribe("1.1.1.1", "reader@example.org");
		confirm();
		jdbc.sql("delete from outbox").update();

		assertThat(subscribe("1.1.1.2", "reader@example.org")).hasStatusOk().bodyText().contains("Check your inbox");
		assertThat(waiting()).isEmpty();
	}

	@Test
	void hiddenFieldFilledIsQuietlyIgnored() {
		assertThat(mvc.post().uri("/subscribe").param("email", "bot@example.org").param("website", "x")
			.with(from("1.1.1.1"))).hasStatusOk().bodyText().contains("Check your inbox");
		assertThat(subscribers()).isZero();
	}

	@Test
	void tooManySignUpsFromOneAddressAreRefused() {
		for (int i = 0; i < 3; i++) {
			subscribe("3.3.3.3", "reader" + i + "@example.org");
		}

		assertThat(subscribe("3.3.3.3", "more@example.org")).hasStatusOk().bodyText().contains("Please try again later");
		assertThat(subscribers()).isEqualTo(3);
	}

	@Test
	void signUpFromAnotherSiteIsRefused() {
		assertThat(mvc.post().uri("/subscribe").param("email", "reader@example.org").param("website", "")
			.header("Origin", "https://evil.example").with(from("1.1.1.1"))).hasStatus(403);
	}

	// Signing up inside the box, without leaving the page

	@Test
	void signingUpFromTheBoxAnswersWithOnlyTheMessage() {
		assertThat(subscribeInBox("1.1.1.1", "reader@example.org")).hasStatusOk()
			.bodyText()
			.contains("Check your inbox")
			.doesNotContain("<html", "<h1", "All posts");
		assertThat(subscribers()).isOne();
	}

	@Test
	void refusedAddressFromTheBoxAnswersWithTheMessageAndTheFormAgain() {
		assertThat(subscribeInBox("1.1.1.1", "not an address")).hasStatusOk()
			.bodyText()
			.contains("does not look like", "name=\"email\"", "value=\"not an address\"")
			.doesNotContain("<html", "<h1");
		assertThat(subscribers()).isZero();
	}

	@Test
	void tooManySignUpsFromTheBoxAnswerWithOnlyTheMessage() {
		for (int i = 0; i < 3; i++) {
			subscribe("3.3.3.3", "reader" + i + "@example.org");
		}

		assertThat(subscribeInBox("3.3.3.3", "more@example.org")).hasStatusOk()
			.bodyText()
			.contains("Please try again later")
			.doesNotContain("<html");
	}

	@Test
	void signUpFromTheBoxSentFromAnotherSiteIsRefused() {
		assertThat(mvc.post().uri("/subscribe").param("email", "reader@example.org").param("website", "")
			.header(IN_BOX, "fetch").header("Origin", "https://evil.example").with(from("1.1.1.1"))).hasStatus(403);
	}

	@Test
	void readerPagesLoadTheScriptThatKeepsSignUpInTheBox() {
		assertThat(mvc.get().uri("/")).hasStatusOk().bodyText().contains("/js/subscribe.js");
		assertThat(mvc.get().uri("/privacy")).hasStatusOk().bodyText().contains("/js/subscribe.js");
	}

	@Test
	void theScriptIsServedFromThisSite() {
		assertThat(mvc.get().uri("/js/subscribe.js")).hasStatusOk().bodyText().contains("fetch(");
	}

	// Confirming

	@Test
	void confirmationLinkShowsAButtonAndChangesNothing() {
		subscribe("1.1.1.1", "reader@example.org");

		assertThat(mvc.get().uri("/subscribe/confirm?token=" + token())).hasStatusOk().bodyText().contains("Confirm");
		assertThat(confirmed()).isZero();
	}

	@Test
	void confirmingStartsTheEmails() {
		subscribe("1.1.1.1", "reader@example.org");

		assertThat(confirm()).hasStatusOk().bodyText().contains("You will get an email");
		assertThat(confirmed()).isEqualTo(1);
	}

	@Test
	void unknownTokenIsNotFound() {
		assertThat(mvc.get().uri("/subscribe/confirm?token=nothing")).hasStatus(404);
		assertThat(mvc.post().uri("/subscribe/confirm").param("token", "nothing")).hasStatus(404);
	}

	// New posts

	@Test
	void publishingAPostEmailsConfirmedSubscribersOnly() {
		subscribe("1.1.1.1", "confirmed@example.org");
		confirm("confirmed@example.org");
		subscribe("1.1.1.2", "pending@example.org");
		jdbc.sql("delete from outbox").update();

		publishNewPost("Notes on wax");

		List<Mail> mails = waiting();
		assertThat(mails).extracting(Mail::recipient).containsExactly("confirmed@example.org");
		assertThat(mails.getFirst().subject()).isEqualTo("New on rhizoma: Notes on wax");
		assertThat(mails.getFirst().body()).contains("https://rhizoma.test/posts/notes-on-wax")
			.contains("https://rhizoma.test/unsubscribe?token=");
	}

	@Test
	void aPostIsAnnouncedOnlyOnce() {
		subscribe("1.1.1.1", "reader@example.org");
		confirm();
		jdbc.sql("delete from outbox").update();
		long id = publishNewPost("Notes on wax");

		mvc.post().uri("/write/posts/" + id).param("title", "Notes on wax").param("slug", "notes-on-wax")
			.param("body", "a").param("action", "unpublish").with(owner()).with(csrf()).exchange();
		mvc.post().uri("/write/posts/" + id).param("title", "Notes on wax").param("slug", "notes-on-wax")
			.param("body", "a").param("action", "publish").with(owner()).with(csrf()).exchange();

		assertThat(waiting()).hasSize(1);
	}

	@Test
	void aPostTakenOffTheSiteBeforeItsEmailsWentOutIsNotAnnounced() {
		confirmedReader();
		long id = publishNewPost("Notes on wax");

		change(id, "unpublish");

		assertThat(waiting()).isEmpty();
	}

	@Test
	void aPostTakenOffBeforeItsEmailsWentOutIsAnnouncedWhenItReturns() {
		confirmedReader();
		long id = publishNewPost("Notes on wax");

		change(id, "unpublish");
		change(id, "publish");

		assertThat(waiting()).hasSize(1);
	}

	@Test
	void aPostWhoseEmailsWentOutIsNotAnnouncedAgainEvenMuchLater() {
		confirmedReader();
		long id = publishNewPost("Notes on wax");
		outbox.sendWaiting();
		jdbc.sql("update outbox set sent_at = now() - interval '8 days'").update();
		outbox.sendWaiting();

		change(id, "unpublish");
		change(id, "publish");

		assertThat(waiting()).isEmpty();
	}

	@Test
	void aDeletedPostIsNotAnnounced() {
		confirmedReader();
		long id = publishNewPost("Notes on wax");

		mvc.post().uri("/write/posts/" + id + "/delete").with(owner()).with(csrf()).exchange();

		assertThat(jdbc.sql("select count(*) from post").query(Long.class).single()).isZero();
		assertThat(waiting()).isEmpty();
	}

	// Stopping

	@Test
	void unsubscribingRemovesTheAddress() {
		subscribe("1.1.1.1", "reader@example.org");
		confirm();
		String token = token();

		assertThat(mvc.get().uri("/unsubscribe?token=" + token)).hasStatusOk().bodyText().contains("Stop");
		assertThat(subscribers()).isEqualTo(1);
		assertThat(mvc.post().uri("/unsubscribe").param("token", token)).hasStatusOk()
			.bodyText()
			.contains("will get no more");
		assertThat(subscribers()).isZero();
	}

	@Test
	void unsubscribingDeletesEveryEmailToTheAddress() {
		subscribe("1.1.1.1", "reader@example.org");
		confirm();
		publishNewPost("A new post");
		assertThat(waiting()).isNotEmpty();

		mvc.post().uri("/unsubscribe").param("token", token()).exchange();

		assertThat(jdbc.sql("select count(*) from outbox where recipient = 'reader@example.org'").query(Long.class)
			.single()).isZero();
	}

	@Test
	void unsubscribeLinkOfAnAddressAlreadyGoneSaysItIsDone() {
		assertThat(mvc.get().uri("/unsubscribe?token=gone")).hasStatusOk().bodyText().contains("will get no more");
		assertThat(mvc.post().uri("/unsubscribe").param("token", "gone")).hasStatusOk()
			.bodyText()
			.contains("will get no more");
	}

	@Test
	void sentEmailsAreForgottenAfterAWeek() {
		jdbc.sql("insert into outbox (recipient, subject, body, sent_at) values ('old@example.org', 's', 'b', now() - interval '8 days')")
			.update();
		jdbc.sql("insert into outbox (recipient, subject, body, sent_at) values ('new@example.org', 's', 'b', now() - interval '1 day')")
			.update();

		outbox.sendWaiting();

		assertThat(jdbc.sql("select recipient from outbox").query(String.class).list()).containsExactly("new@example.org");
	}

	@Test
	void mailProgramsCanUnsubscribeWithOneClick() {
		subscribe("1.1.1.1", "reader@example.org");
		String token = token();

		assertThat(mvc.post().uri("/unsubscribe?token=" + token).param("List-Unsubscribe", "One-Click")).hasStatusOk();
		assertThat(subscribers()).isZero();
	}

	// Sending

	@Test
	void waitingEmailsAreSentWithAnUnsubscribeHeader() throws Exception {
		subscribe("1.1.1.1", "reader@example.org");
		confirm();
		jdbc.sql("delete from outbox").update();
		publishNewPost("Notes on wax");

		outbox.sendWaiting();

		ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
		verify(mailSender).send(sent.capture());
		assertThat(sent.getValue().getHeader("List-Unsubscribe")[0]).startsWith("<https://rhizoma.test/unsubscribe?token=");
		assertThat(sent.getValue().getHeader("List-Unsubscribe-Post")[0]).isEqualTo("List-Unsubscribe=One-Click");
		assertThat(jdbc.sql("select count(*) from outbox where sent_at is null").query(Long.class).single()).isZero();
	}

	@Test
	void emailsAlreadySentStayMarkedWhenSendingIsCutShort() {
		for (int i = 1; i <= 3; i++) {
			jdbc.sql("insert into outbox (recipient, subject, body) values (?, 's', 'b')")
				.param("reader" + i + "@example.org")
				.update();
		}
		// An Error stands in for the application being stopped partway through.
		doNothing().doThrow(new Error("stopped")).when(mailSender).send(any(MimeMessage.class));

		assertThatThrownBy(() -> outbox.sendWaiting()).hasMessage("stopped");

		assertThat(waiting()).extracting(Mail::recipient).containsExactly("reader2@example.org", "reader3@example.org");
	}

	@Test
	void failedEmailStaysWaitingAndIsTriedAgainLater() {
		subscribe("1.1.1.1", "reader@example.org");
		doThrow(new MailSendException("down")).when(mailSender).send(any(MimeMessage.class));

		outbox.sendWaiting();

		assertThat(jdbc.sql("select attempts from outbox").query(Integer.class).single()).isEqualTo(1);
		assertThat(jdbc.sql("select count(*) from outbox where sent_at is null").query(Long.class).single()).isEqualTo(1);
	}

	@Test
	void outsiderCannotPublishAndSoCannotSendEmails() {
		subscribe("1.1.1.1", "reader@example.org");
		confirm();
		jdbc.sql("delete from outbox").update();

		mvc.post().uri("/write/posts").param("title", "Spam").param("slug", "").param("body", "Spam")
			.param("action", "publish").with(csrf()).exchange();

		assertThat(waiting()).isEmpty();
		verify(mailSender, never()).send(any(MimeMessage.class));
	}

	record Mail(String recipient, String subject, String body) {
	}

	private void confirmedReader() {
		subscribe("1.1.1.1", "reader@example.org");
		confirm();
		jdbc.sql("delete from outbox").update();
	}

	/** Presses one of the editor's buttons for the post "Notes on wax". */
	private void change(long id, String action) {
		assertThat(mvc.post().uri("/write/posts/" + id).param("title", "Notes on wax").param("slug", "notes-on-wax")
			.param("body", "a").param("action", action).with(owner()).with(csrf())).hasStatus3xxRedirection();
	}

	private long publishNewPost(String title) {
		mvc.post().uri("/write/posts").param("title", title).param("slug", "").param("body", "a")
			.param("action", "publish").with(owner()).with(csrf()).exchange();
		return jdbc.sql("select id from post where title = ?").param(title).query(Long.class).single();
	}

	private MvcTestResult subscribe(String address, String email) {
		return mvc.post().uri("/subscribe").param("email", email).param("website", "").with(from(address)).exchange();
	}

	/** The header subscribe.js sends, asking for only the message instead of a whole page. */
	private static final String IN_BOX = "X-Requested-With";

	private MvcTestResult subscribeInBox(String address, String email) {
		return mvc.post().uri("/subscribe").param("email", email).param("website", "").header(IN_BOX, "fetch")
			.with(from(address)).exchange();
	}

	private MvcTestResult confirm() {
		return mvc.post().uri("/subscribe/confirm").param("token", token()).exchange();
	}

	private void confirm(String email) {
		String token = jdbc.sql("select token from subscriber where email = ?").param(email).query(String.class).single();
		mvc.post().uri("/subscribe/confirm").param("token", token).exchange();
	}

	private String token() {
		return jdbc.sql("select token from subscriber").query(String.class).single();
	}

	private List<Mail> waiting() {
		return jdbc.sql("select recipient, subject, body from outbox where sent_at is null order by id")
			.query((rs, n) -> new Mail(rs.getString(1), rs.getString(2), rs.getString(3)))
			.list();
	}

	private long subscribers() {
		return jdbc.sql("select count(*) from subscriber").query(Long.class).single();
	}

	private long confirmed() {
		return jdbc.sql("select count(*) from subscriber where confirmed_at is not null").query(Long.class).single();
	}

	private static RequestPostProcessor owner() {
		return user("owner").roles("OWNER");
	}

	private static RequestPostProcessor from(String address) {
		return request -> {
			request.setRemoteAddr(address);
			return request;
		};
	}


}
