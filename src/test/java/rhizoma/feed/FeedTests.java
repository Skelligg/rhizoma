package rhizoma.feed;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;
import org.xml.sax.InputSource;

import rhizoma.TestcontainersConfiguration;
import rhizoma.posts.PostFixtures;

/**
 * The RSS feed: the newest posts, whole, for feed reader apps. Anyone can read it, and reading it
 * sets no cookie.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class FeedTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Test
	void outsiderCanReadTheFeed() {
		assertThat(mvc.get().uri("/feed.xml")).hasStatusOk()
			.hasContentTypeCompatibleWith("application/rss+xml")
			.doesNotContainHeader("Set-Cookie")
			.bodyText()
			.contains("<rss version=\"2.0\"")
			.contains("<title>rhizoma</title>")
			.contains("<link>https://rhizoma.test/</link>");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerCanReadTheFeed() {
		assertThat(mvc.get().uri("/feed.xml")).hasStatusOk().bodyText().contains("<rss version=\"2.0\"");
	}

	@Test
	void listsPublishedPostsNewestFirst() {
		PostFixtures.published(jdbc, "older", "The older post", "a", Instant.parse("2026-03-05T10:00:00Z"));
		PostFixtures.published(jdbc, "newer", "The newer post", "b", Instant.parse("2026-04-01T09:30:00Z"));

		String feed = body();

		assertThat(feed).contains("<link>https://rhizoma.test/posts/older</link>")
			.contains("<guid isPermaLink=\"true\">https://rhizoma.test/posts/older</guid>")
			.contains("<pubDate>Thu, 5 Mar 2026 10:00:00 GMT</pubDate>");
		assertThat(feed.indexOf("The newer post")).isLessThan(feed.indexOf("The older post"));
	}

	@Test
	void leavesOutDraftsAndPostsWhoseTimeHasNotCome() {
		PostFixtures.draft(jdbc, "unfinished", "An unfinished post", "a");
		PostFixtures.published(jdbc, "tomorrow", "A post for tomorrow", "a", Instant.now().plus(1, ChronoUnit.DAYS));

		assertThat(body()).doesNotContain("An unfinished post").doesNotContain("A post for tomorrow");
	}

	@Test
	void carriesTheWholePostWithFullAddresses() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "A seam is a **decision**.\n\n![A seam](/images/seam.jpg)\n\nSee [wax](/posts/on-wax).",
				Instant.parse("2026-03-05T10:00:00Z"));

		assertThat(body()).contains("<description>")
			.contains("&lt;strong&gt;decision&lt;/strong&gt;")
			.contains("src=\"https://rhizoma.test/images/seam.jpg\"")
			.contains("href=\"https://rhizoma.test/posts/on-wax\"")
			.doesNotContain("<strong>");
	}

	@Test
	void titleIsEscaped() {
		PostFixtures.published(jdbc, "cut", "Cut & sew <now>", "a", Instant.parse("2026-03-05T10:00:00Z"));

		assertThat(body()).contains("<title>Cut &amp; sew &lt;now&gt;</title>");
	}

	@Test
	void charactersThatXmlForbidsAreLeftOut() throws Exception {
		PostFixtures.published(jdbc, "pasted", "Pasted\u000B title", "From a\u000B PDF\u0001 file\uFFFE. \uD83E\uDDF5",
				Instant.parse("2026-03-05T10:00:00Z"));

		String feed = body();

		DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(feed)));
		assertThat(feed).contains("<title>Pasted title</title>").contains("From a PDF file. \uD83E\uDDF5");
	}

	@Test
	void holdsAtMostTwentyPosts() {
		for (int i = 1; i <= 25; i++) {
			PostFixtures.published(jdbc, "post-" + i, "Post " + i, "a", Instant.parse("2026-01-01T00:00:00Z").plus(i, ChronoUnit.DAYS));
		}

		String feed = body();

		assertThat(feed.split("<item>", -1)).hasSize(21);
		assertThat(feed).contains("posts/post-25").doesNotContain("posts/post-5<");
	}

	@Test
	void readersPagesPointFeedReadersToTheFeed() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-03-05T10:00:00Z"));
		String link = "<link rel=\"alternate\" type=\"application/rss+xml\" title=\"rhizoma\" href=\"/feed.xml\">";

		assertThat(mvc.get().uri("/")).bodyText().contains(link);
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains(link);
		assertThat(mvc.get().uri("/privacy")).bodyText().contains(link);
	}

	private String body() {
		var result = mvc.get().uri("/feed.xml").exchange();
		assertThat(result).hasStatusOk();
		try {
			return result.getResponse().getContentAsString();
		}
		catch (UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
