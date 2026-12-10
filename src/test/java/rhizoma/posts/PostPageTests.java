package rhizoma.posts;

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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class PostPageTests {

	static final Instant YESTERDAY = Instant.now().minus(1, ChronoUnit.DAYS);

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void readingSetsNoCookie() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", YESTERDAY);

		assertThat(mvc.get().uri("/posts/on-seams")).hasStatusOk().doesNotContainHeader("Set-Cookie");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerCanReadAPublishedPost() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", YESTERDAY);

		assertThat(mvc.get().uri("/posts/on-seams")).hasStatusOk().bodyText().contains("On seams");
	}

	@Test
	void outsiderCanReadAPublishedPost() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "A seam is a **decision**.",
				Instant.parse("2026-03-05T10:00:00Z"));

		assertThat(mvc.get().uri("/posts/on-seams")).hasStatusOk()
			.bodyText()
			.contains("<h1>On seams</h1>")
			.contains("A seam is a <strong>decision</strong>.")
			.contains("5 March 2026");
	}

	@Test
	void outsiderCannotReadADraft() {
		PostFixtures.draft(jdbc, "unfinished", "Unfinished", "Not ready.");

		assertThat(mvc.get().uri("/posts/unfinished")).hasStatus(404);
	}

	@Test
	void outsiderCannotReadAPostBeforeItsPublishTime() {
		PostFixtures.published(jdbc, "tomorrow", "Tomorrow", "Not yet.", Instant.now().plus(1, ChronoUnit.DAYS));

		assertThat(mvc.get().uri("/posts/tomorrow")).hasStatus(404);
	}

	@Test
	void unknownPostIsNotFound() {
		assertThat(mvc.get().uri("/posts/no-such-post")).hasStatus(404);
	}

	@Test
	void htmlWrittenInAPostIsShownAsTextAndNeverRuns() {
		PostFixtures.published(jdbc, "script", "Script", "Hello <script>alert('x')</script> there.", YESTERDAY);

		assertThat(mvc.get().uri("/posts/script")).hasStatusOk()
			.bodyText()
			.doesNotContain("<script>")
			.contains("&lt;script&gt;");
	}

	@Test
	void titleIsShownAsTextAndNeverRuns() {
		PostFixtures.published(jdbc, "title", "<img src=x onerror=alert(1)>", "Body.", YESTERDAY);

		assertThat(mvc.get().uri("/posts/title")).hasStatusOk().bodyText().doesNotContain("<img src=x");
	}

	@Test
	void linksToThePreviousAndNextPublishedPost() {
		PostFixtures.published(jdbc, "first", "First", "a", Instant.parse("2026-01-01T09:00:00Z"));
		PostFixtures.draft(jdbc, "draft", "Draft", "b");
		PostFixtures.published(jdbc, "second", "Second", "c", Instant.parse("2026-01-02T09:00:00Z"));
		PostFixtures.published(jdbc, "future", "Future", "d", Instant.now().plus(1, ChronoUnit.DAYS));
		PostFixtures.published(jdbc, "third", "Third", "e", Instant.parse("2026-01-03T09:00:00Z"));

		assertThat(mvc.get().uri("/posts/second")).hasStatusOk()
			.bodyText()
			.contains("<a href=\"/posts/first\" rel=\"prev\">")
			.contains("<a href=\"/posts/third\" rel=\"next\">");
	}

	@Test
	void firstAndNewestPostSaySo() {
		PostFixtures.published(jdbc, "first", "First", "a", Instant.parse("2026-01-01T09:00:00Z"));
		PostFixtures.published(jdbc, "second", "Second", "b", Instant.parse("2026-01-02T09:00:00Z"));

		assertThat(mvc.get().uri("/posts/first")).bodyText().contains("This is the first page.").doesNotContain("rel=\"prev\"");
		assertThat(mvc.get().uri("/posts/second")).bodyText().contains("This is the newest page.").doesNotContain("rel=\"next\"");
	}

	@Test
	void linksBackToAllPosts() {
		PostFixtures.published(jdbc, "first", "First", "a", YESTERDAY);

		assertThat(mvc.get().uri("/posts/first")).bodyText().contains("<a href=\"/\">All posts</a>");
	}

	@Test
	void randomPageOpensAPublishedPost() {
		PostFixtures.published(jdbc, "only", "Only", "a", YESTERDAY);
		PostFixtures.draft(jdbc, "draft", "Draft", "b");

		assertThat(mvc.get().uri("/random")).hasStatus3xxRedirection().hasRedirectedUrl("/posts/only");
	}

	@Test
	void randomPageWithNothingPublishedGoesToTheFrontPage() {
		assertThat(mvc.get().uri("/random")).hasStatus3xxRedirection().hasRedirectedUrl("/");
	}

}
