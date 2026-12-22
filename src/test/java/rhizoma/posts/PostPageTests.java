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
			.contains("<span>fl4</span> · <time")
			.contains("5 March 2026");
	}

	@Test
	void offersEmailSignUpLikeTheFrontPage() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", YESTERDAY);

		assertThat(mvc.get().uri("/posts/on-seams")).hasStatusOk()
			.bodyText()
			.contains("<details class=\"email\"><summary>Email</summary>")
			.contains("<div class=\"email-box\">")
			.contains("action=\"/subscribe\"")
			.doesNotContain("_csrf");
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
	void pageIsOnlyThePostAndItsComments() {
		PostFixtures.published(jdbc, "first", "First", "a", Instant.parse("2026-01-01T09:00:00Z"));
		PostFixtures.published(jdbc, "second", "Second", "b", Instant.parse("2026-01-02T09:00:00Z"));

		assertThat(mvc.get().uri("/posts/first")).hasStatusOk()
			.bodyText()
			.doesNotContain("Previous page")
			.doesNotContain("Next page")
			.doesNotContain("/random")
			.doesNotContain("All posts");
	}

	/**
	 * Apps that show a preview of a shared link (messages, chats, search results) read the
	 * description and Open Graph tags.
	 */
	@Test
	void describesItselfForLinkPreviews() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "A seam is a **decision**.\n\n![A coat](/images/coat.jpg)",
				YESTERDAY);

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText()
			.contains("<meta name=\"description\" content=\"A seam is a decision.\">")
			.contains("<meta property=\"og:title\" content=\"On seams\">")
			.contains("<meta property=\"og:description\" content=\"A seam is a decision.\">")
			.contains("<meta property=\"og:type\" content=\"article\">")
			.contains("<meta property=\"og:url\" content=\"https://rhizoma.test/posts/on-seams\">")
			.contains("<meta property=\"og:site_name\" content=\"rhizoma\">")
			.contains("<meta property=\"og:image\" content=\"https://rhizoma.test/images/coat.jpg\">");
	}

	@Test
	void postWithoutAPictureHasNoPreviewImage() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "Only words.", YESTERDAY);

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains("og:title").doesNotContain("og:image");
	}

	@Test
	void previewTextIsEscaped() {
		PostFixtures.published(jdbc, "quotes", "A \"quoted\" <title>", "She said \"no\" <b>loudly</b>.", YESTERDAY);

		assertThat(mvc.get().uri("/posts/quotes")).bodyText()
			.contains("<meta property=\"og:title\" content=\"A &quot;quoted&quot; &lt;title&gt;\">")
			// HTML written in the post is left out of the summary.
			.contains("<meta name=\"description\" content=\"She said &quot;no&quot; loudly.\">");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerSeesTheSamePreviewTags() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "Words.", YESTERDAY);

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains("<meta property=\"og:title\" content=\"On seams\">");
	}

}
