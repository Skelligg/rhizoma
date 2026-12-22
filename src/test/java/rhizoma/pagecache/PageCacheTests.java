package rhizoma.pagecache;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import rhizoma.TestcontainersConfiguration;
import rhizoma.posts.PostFixtures;

/**
 * Readers without cookies get the front page, posts and the feed from memory, so a crowd sent by
 * a video costs one page build per minute and not one per visit. Anything sent to the site clears
 * the memory, so a new comment or post shows straight away.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "rhizoma.page-cache.seconds=60")
class PageCacheTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	PageCache cache;

	@BeforeEach
	void aPost() {
		cache.clear();
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-03-05T10:00:00Z"));
	}

	/**
	 * Not one transaction per test: within one, the posts section would keep showing the post it
	 * read first, and a fresh page could not be told from a kept one.
	 */
	@AfterEach
	void empty() {
		jdbc.sql("delete from outbox").update();
		jdbc.sql("delete from subscriber").update();
		jdbc.sql("delete from post").update();
	}

	@Test
	void outsiderGetsTheSamePostUntilSomethingChanges() {
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains("On seams");
		retitle("On wax");

		assertThat(mvc.get().uri("/posts/on-seams")).hasStatusOk()
			.hasContentTypeCompatibleWith("text/html")
			.doesNotContainHeader("Set-Cookie")
			.bodyText()
			.contains("On seams");
	}

	@Test
	void frontPageAndFeedAreKeptToo() {
		assertThat(mvc.get().uri("/")).bodyText().contains("On seams");
		assertThat(mvc.get().uri("/feed.xml")).bodyText().contains("On seams");
		retitle("On wax");

		assertThat(mvc.get().uri("/")).bodyText().contains("On seams");
		assertThat(mvc.get().uri("/feed.xml")).hasContentTypeCompatibleWith("application/rss+xml")
			.bodyText()
			.contains("On seams");
	}

	@Test
	void sendingAnythingToTheSiteClearsWhatIsKept() {
		mvc.get().uri("/posts/on-seams").exchange();
		retitle("On wax");

		mvc.post().uri("/subscribe").param("email", "reader@example.org").param("website", "").exchange();

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains("On wax");
	}

	@Test
	void readerWithACookieAlwaysGetsAFreshPage() {
		mvc.get().uri("/posts/on-seams").exchange();
		retitle("On wax");

		assertThat(mvc.get().uri("/posts/on-seams").cookie(new Cookie("commenter", "abc"))).bodyText()
			.contains("On wax");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerAlwaysGetsAFreshPage() {
		mvc.get().uri("/posts/on-seams").exchange();
		retitle("On wax");

		assertThat(mvc.get().uri("/posts/on-seams").cookie(new Cookie("JSESSIONID", "abc"))).bodyText()
			.contains("On wax")
			.contains("Edit this post");
	}

	@Test
	void addressWithAQueryIsNotKept() {
		mvc.get().uri("/posts/on-seams?held=1").exchange();
		retitle("On wax");

		assertThat(mvc.get().uri("/posts/on-seams?held=1")).bodyText().contains("On wax");
	}

	@Test
	void missingPageIsNotKept() {
		assertThat(mvc.get().uri("/posts/on-wax")).hasStatus(404);
		PostFixtures.published(jdbc, "on-wax", "On wax", "a", Instant.parse("2026-03-06T10:00:00Z"));

		assertThat(mvc.get().uri("/posts/on-wax")).hasStatusOk();
	}

	@Test
	void otherPagesAreNotKept() {
		mvc.get().uri("/privacy").exchange();

		assertThat(cache.size()).isZero();
	}

	private void retitle(String title) {
		jdbc.sql("update post set title = ? where slug = 'on-seams'").param(title).update();
	}

}
