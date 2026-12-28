package rhizoma.pages;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

import rhizoma.TestcontainersConfiguration;
import rhizoma.posts.PostFixtures;

/**
 * The privacy page says what the site collects. Anyone can read it. It is linked only from the
 * comment form, where the site first collects anything.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class PrivacyPageTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void outsiderCanReadThePrivacyPage() {
		assertThat(mvc.get().uri("/privacy")).hasStatusOk()
			.doesNotContainHeader("Set-Cookie")
			.bodyText()
			.contains("<h1>Privacy</h1>")
			.contains("commenter");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerCanReadThePrivacyPage() {
		assertThat(mvc.get().uri("/privacy")).hasStatusOk().bodyText().contains("<h1>Privacy</h1>");
	}

	@Test
	void saysHowToReachTheOwner() {
		assertThat(mvc.get().uri("/privacy")).bodyText().contains("href=\"mailto:privacy@rhizoma.test\"");
	}

	@Test
	void commentFormLinksToThePrivacyPage() throws Exception {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-03-05T10:00:00Z"));

		String page = mvc.get().uri("/posts/on-seams").exchange().getResponse().getContentAsString();
		String form = page.substring(page.indexOf("<details class=\"leave-comment\""), page.indexOf("</details>"));

		assertThat(form).contains("href=\"/privacy\"").contains(">Privacy</a>");
	}

	@Test
	void frontPageLinksToThePrivacyPageOnlyInsideTheEmailBox() throws Exception {
		String page = mvc.get().uri("/").exchange().getResponse().getContentAsString();
		int box = page.indexOf("<div class=\"email-box\"");

		assertThat(page.substring(0, box)).doesNotContain("/privacy");
		assertThat(page.substring(box)).contains("href=\"/privacy\"");
	}

	@Test
	void offersEmailSignUpLikeTheFrontPage() {
		assertThat(mvc.get().uri("/privacy")).bodyText()
			.contains("<details class=\"email\"><summary>Email</summary>")
			.contains("action=\"/subscribe\"");
	}

	@Test
	void namesEveryCookieAndEveryCount() {
		assertThat(mvc.get().uri("/privacy")).bodyText()
			.contains("<code>commenter</code>", "<code>SESSION</code>")
			.contains("sign-ups", "sign-in attempts");
	}

	@Test
	void saysThatViewsAreCountedAndReadersAreNot() {
		assertThat(mvc.get().uri("/privacy")).bodyText()
			.contains("counts how many times", "nothing is kept about who opened")
			.doesNotContain("no record of visits", "no analytics");
	}

	@Test
	void saysUnsubscribingDeletesTheAddressAndItsEmails() {
		assertThat(mvc.get().uri("/privacy")).bodyText().contains("every email to it");
	}

	@Test
	void saysHowLongBackupsAreKept() {
		assertThat(mvc.get().uri("/privacy")).bodyText().contains("Backups", "copied", "after 30 days");
	}

	@Test
	void doesNotPromiseThatNoLogExists() {
		assertThat(mvc.get().uri("/privacy")).bodyText().doesNotContain("keeps no log").contains("error log");
	}

	@Test
	void privacyAndPostPagesLinkHome() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-03-05T10:00:00Z"));

		assertThat(mvc.get().uri("/privacy")).bodyText().contains("<a class=\"home-link\" href=\"/\">Home</a>");
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText()
			.contains("<a class=\"home-link\" href=\"/\">Home</a>");
	}

	@Test
	void explainsTheEmailList() {
		assertThat(mvc.get().uri("/privacy")).bodyText().contains("<h2>Email</h2>").contains("confirm");
	}

	@Test
	void saysEmailsAreForNewPostsAndTheForumOpening() {
		assertThat(mvc.get().uri("/privacy")).bodyText()
			.containsIgnoringWhitespaces("to send you new posts and to tell you when the forum opens");
	}

	@Test
	void namesTheHostingCompany() {
		assertThat(mvc.get().uri("/privacy")).bodyText()
			.containsIgnoringWhitespaces("a server in the European Union, rented from the hosting company netcup");
	}

	@Test
	void describesItselfForLinkPreviews() {
		assertThat(mvc.get().uri("/privacy")).bodyText()
			.contains("<meta name=\"description\" content=\"")
			.contains("<meta property=\"og:title\" content=\"Privacy\">")
			.contains("<meta property=\"og:url\" content=\"https://rhizoma.test/privacy\">");
	}

}
