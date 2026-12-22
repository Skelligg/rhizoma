package rhizoma.frontpage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class FrontPageTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void outsiderCanReadTheFrontPage() {
		assertThat(mvc.get().uri("/")).hasStatusOk().bodyText().contains("rhizoma");
	}

	@Test
	void listsPublishedPostsNewestFirstWithLinks() {
		PostFixtures.published(jdbc, "older", "The older post", "a", Instant.parse("2026-01-10T09:00:00Z"));
		PostFixtures.published(jdbc, "newer", "The newer post", "b", Instant.parse("2026-02-20T09:00:00Z"));

		String page = body("/");

		assertThat(page).contains("href=\"/posts/older\"").contains("href=\"/posts/newer\"");
		assertThat(page.indexOf("The newer post")).isLessThan(page.indexOf("The older post"));
	}

	@Test
	void isOnlyAListOfTitles() {
		PostFixtures.published(jdbc, "newer", "The newer post", "The body.", Instant.parse("2026-02-20T09:00:00Z"));

		assertThat(body("/")).doesNotContain("20 February 2026")
			.doesNotContain("The body.")
			.doesNotContain("<footer");
	}

	@Test
	void offersEmailSignUpInABoxBehindAQuietLink() {
		String page = body("/");

		assertThat(page).contains("<details class=\"email\"><summary>Email</summary>");
		String box = page.substring(page.indexOf("<div class=\"email-box\""));
		assertThat(box).contains("action=\"/subscribe\"")
			.contains("type=\"email\"")
			.contains("Get an email when there is a new post.")
			.doesNotContain("Close");
	}

	@Test
	void emailSignUpSetsNoCookie() {
		assertThat(mvc.get().uri("/")).hasStatusOk().doesNotContainHeader("Set-Cookie");
		assertThat(body("/")).doesNotContain("_csrf");
	}

	@Test
	void doesNotListDrafts() {
		PostFixtures.draft(jdbc, "unfinished", "An unfinished post", "a");

		assertThat(body("/")).doesNotContain("An unfinished post");
	}

	@Test
	void doesNotListPostsBeforeTheirPublishTime() {
		PostFixtures.published(jdbc, "tomorrow", "A post for tomorrow", "a", Instant.now().plus(1, ChronoUnit.DAYS));

		assertThat(body("/")).doesNotContain("A post for tomorrow");
	}

	@Test
	void saysSoWhenThereAreNoPosts() {
		assertThat(body("/")).contains("Nothing published yet.");
	}

	@Test
	void readingSetsNoCookie() {
		PostFixtures.published(jdbc, "newer", "The newer post", "b", Instant.parse("2026-02-20T09:00:00Z"));

		assertThat(mvc.get().uri("/")).hasStatusOk().doesNotContainHeader("Set-Cookie");
	}

	/**
	 * The front page names the site where other pages have "Home": the same quiet link, in the same
	 * place, leading to the front page itself.
	 */
	@Test
	void namesTheSiteWhereOtherPagesSayHome() {
		assertThat(body("/")).contains("<a class=\"home-link\" href=\"/\">rhizoma</a>").doesNotContain(">Home</a>");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerSeesTheSiteNameOnTheFrontPage() {
		assertThat(body("/")).contains("<a class=\"home-link\" href=\"/\">rhizoma</a>");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerCanReadTheFrontPage() {
		PostFixtures.published(jdbc, "newer", "The newer post", "b", Instant.parse("2026-02-20T09:00:00Z"));

		assertThat(mvc.get().uri("/")).hasStatusOk().bodyText().contains("The newer post");
	}

	@Test
	void describesTheSiteForLinkPreviews() {
		assertThat(body("/")).contains("<meta name=\"description\" content=\"")
			.contains("<meta property=\"og:title\" content=\"rhizoma\">")
			.contains("<meta property=\"og:type\" content=\"website\">")
			.contains("<meta property=\"og:url\" content=\"https://rhizoma.test/\">")
			.contains("<meta property=\"og:site_name\" content=\"rhizoma\">")
			.doesNotContain("og:image");
	}

	private String body(String uri) {
		var result = mvc.get().uri(uri).exchange();
		assertThat(result).hasStatusOk();
		try {
			return result.getResponse().getContentAsString();
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
