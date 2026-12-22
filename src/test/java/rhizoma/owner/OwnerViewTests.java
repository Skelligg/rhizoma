package rhizoma.owner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import rhizoma.TestcontainersConfiguration;
import rhizoma.posts.PostFixtures;

/**
 * When signed in, the owner sees a small bar on the site's pages: a way back to the desk, a
 * link to edit the post being read, and a switch to see the page exactly as a reader does.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OwnerViewTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void aPostWithAHeldComment() {
		empty();
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-01-01T09:00:00Z"));
		jdbc.sql("insert into comment (post_id, body, held) select id, 'Waiting comment', true from post").update();
	}

	@AfterEach
	void empty() {
		jdbc.sql("delete from comment").update();
		jdbc.sql("delete from post").update();
	}

	@Test
	void outsiderSeesNoOwnerBar() {
		assertThat(mvc.get().uri("/")).bodyText().doesNotContain("owner-bar").doesNotContain("/write");
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().doesNotContain("owner-bar").doesNotContain("/write");
	}

	@Test
	void ownerSeesAWayBackToTheDesk() {
		assertThat(mvc.get().uri("/").with(owner())).bodyText()
			.contains("owner-bar")
			.contains("href=\"/write\"");
	}

	@Test
	void ownerCanEditThePostBeingRead() {
		assertThat(mvc.get().uri("/posts/on-seams").with(owner())).bodyText()
			.contains("href=\"/write/posts/" + postId() + "/edit\"")
			.contains("See as a reader");
	}

	@Test
	void readerViewShowsThePageAsReadersSeeIt() {
		Cookie session = switchTo("reader", null);

		assertThat(mvc.get().uri("/posts/on-seams").cookie(session).with(owner())).bodyText()
			.doesNotContain("Waiting comment")
			.doesNotContain("Approve")
			.doesNotContain("Edit this post")
			.contains("Back to owner view");
	}

	@Test
	void ownerViewComesBack() {
		Cookie session = switchTo("reader", null);
		switchTo("owner", session);

		assertThat(mvc.get().uri("/posts/on-seams").cookie(session).with(owner())).bodyText()
			.contains("Waiting comment")
			.contains("Approve");
	}

	@Test
	void switchingReturnsToThePageItWasPressedOn() {
		assertThat(mvc.post().uri("/write/view").param("as", "reader").param("back", "/posts/on-seams").with(owner())
			.with(csrf())).hasRedirectedUrl("/posts/on-seams");
	}

	@Test
	void switchingNeverSendsToAnotherSite() {
		assertThat(mvc.post().uri("/write/view").param("as", "reader").param("back", "//evil.example").with(owner())
			.with(csrf())).hasRedirectedUrl("/");
	}

	@Test
	void outsiderCannotSwitchViews() {
		assertThat(mvc.post().uri("/write/view").param("as", "reader").with(csrf())).hasStatus3xxRedirection()
			.redirectedUrl()
			.endsWith("/login");
	}

	/** Switches view. Sessions are kept by Spring Session, so the session travels as its cookie. */
	private Cookie switchTo(String view, Cookie session) {
		var request = mvc.post().uri("/write/view").param("as", view).with(owner()).with(csrf());
		if (session != null) {
			request = request.cookie(session);
		}
		Cookie set = request.exchange().getResponse().getCookie("SESSION");
		return set != null ? set : session;
	}

	private long postId() {
		return jdbc.sql("select id from post").query(Long.class).single();
	}

	private static RequestPostProcessor owner() {
		return user("owner").roles("OWNER");
	}

}
