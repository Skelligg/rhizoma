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
 * The About page says what the site is, in the owner's words. Anyone can read it. It is linked
 * only from the front page.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AboutPageTests {

	private static final String LINK = "<a class=\"home-link\" href=\"/about\">About</a>";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void outsiderCanReadTheAboutPage() {
		assertThat(mvc.get().uri("/about")).hasStatusOk()
			.doesNotContainHeader("Set-Cookie")
			.bodyText()
			.contains("<h1>About</h1>")
			.contains("just a fashion blog for now 😏", "fashion forum later 😎", "fashion letterboxd one day 🤯");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerCanReadTheAboutPage() {
		assertThat(mvc.get().uri("/about")).hasStatusOk().bodyText().contains("<h1>About</h1>");
	}

	@Test
	void invitesReadersToLeaveTheirEmailAndGivesAContactAddress() {
		assertThat(mvc.get().uri("/about")).bodyText()
			.contains("interested in contributing? Add your email (bottom right) to find out when the forum is live.")
			.contains("Contact: <a href=\"mailto:privacy@rhizoma.test\">privacy@rhizoma.test</a>");
	}

	@Test
	void linksHomeAndOffersEmailSignUp() {
		assertThat(mvc.get().uri("/about")).bodyText()
			.contains("<a class=\"home-link\" href=\"/\">Home</a>")
			.contains("<details class=\"email\"><summary>Email</summary>");
	}

	@Test
	void onlyTheFrontPageLinksToIt() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-03-05T10:00:00Z"));

		assertThat(mvc.get().uri("/")).bodyText().contains(LINK);
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().doesNotContain("/about");
		assertThat(mvc.get().uri("/privacy")).bodyText().doesNotContain("/about");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerSeesTheLinkOnTheFrontPage() {
		assertThat(mvc.get().uri("/")).bodyText().contains(LINK);
	}

	@Test
	void describesItselfForLinkPreviews() {
		assertThat(mvc.get().uri("/about")).bodyText()
			.contains("<meta property=\"og:title\" content=\"About\">")
			.contains("<meta property=\"og:url\" content=\"https://rhizoma.test/about\">");
	}

}
