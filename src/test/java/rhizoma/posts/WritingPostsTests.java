package rhizoma.posts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import rhizoma.TestcontainersConfiguration;

/**
 * The owner writes, previews, publishes, edits and deletes posts. Outsiders can do none of it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WritingPostsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	// Saving commits for real here, as it does on the site, so each test starts and ends with an
	// empty table and leaves nothing behind for other tests.
	@BeforeEach
	@AfterEach
	void noPosts() {
		jdbc.sql("delete from post").update();
	}

	// Outsiders

	@Test
	void outsiderCannotSeeTheListOfPosts() {
		assertThat(mvc.get().uri("/write/posts")).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
	}

	@Test
	void outsiderCannotOpenTheEditor() {
		assertThat(mvc.get().uri("/write/posts/new")).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
	}

	@Test
	void outsiderCannotCreateAPost() {
		assertThat(mvc.post().uri("/write/posts").param("title", "Spam").param("body", "Spam").param("action", "publish")
			.with(csrf())).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
		assertThat(count()).isZero();
	}

	@Test
	void outsiderCannotEditAPost() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "Original.", Instant.parse("2026-01-01T09:00:00Z"));

		assertThat(mvc.post().uri("/write/posts/" + id("on-seams")).param("title", "Changed").param("slug", "on-seams")
			.param("body", "Changed.").param("action", "save").with(csrf())).hasStatus3xxRedirection();
		assertThat(title("on-seams")).isEqualTo("On seams");
	}

	@Test
	void outsiderCannotDeleteAPost() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-01-01T09:00:00Z"));

		assertThat(mvc.post().uri("/write/posts/" + id("on-seams") + "/delete").with(csrf())).hasStatus3xxRedirection();
		assertThat(count()).isEqualTo(1);
	}

	// The owner

	@Test
	@WithMockUser(roles = "OWNER")
	void listShowsDraftsAndPublishedPosts() {
		PostFixtures.draft(jdbc, "unfinished", "An unfinished post", "a");
		PostFixtures.published(jdbc, "on-seams", "On seams", "b", Instant.parse("2026-01-01T09:00:00Z"));

		assertThat(mvc.get().uri("/write/posts")).hasStatusOk()
			.bodyText()
			.containsSubsequence("<details class=\"fold\" open", "Published (1)</summary>",
					"/write/posts/" + id("on-seams") + "/edit", "On seams", "1 January 2026", "</details>",
					"<details class=\"fold\" open", "Drafts (1)</summary>", "An unfinished post", "</details>");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void listLeavesOutAGroupWithNothingInIt() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "b", Instant.parse("2026-01-01T09:00:00Z"));

		assertThat(mvc.get().uri("/write/posts")).bodyText().contains("Published (1)").doesNotContain("Drafts (");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void savingADraftKeepsItPrivate() {
		assertThat(mvc.post().uri("/write/posts").param("title", "Notes on wax").param("slug", "")
			.param("body", "First notes.").param("action", "draft").with(csrf())).hasStatus3xxRedirection();

		assertThat(publishedAt("notes-on-wax")).isNull();
		assertThat(mvc.get().uri("/posts/notes-on-wax")).hasStatus(404);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void publishingPutsThePostOnTheSite() {
		mvc.post().uri("/write/posts").param("title", "Notes on wax").param("slug", "").param("body", "First *notes*.")
			.param("action", "publish").with(csrf()).exchange();

		assertThat(publishedAt("notes-on-wax")).isNotNull();
		assertThat(mvc.get().uri("/posts/notes-on-wax")).hasStatusOk().bodyText().contains("First <em>notes</em>.");
		assertThat(mvc.get().uri("/")).bodyText().contains("Notes on wax");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void addressIsMadeFromTheTitle() {
		mvc.post().uri("/write/posts").param("title", "Margiela’s Artisanal line, 1989–2009").param("slug", "")
			.param("body", "a").param("action", "draft").with(csrf()).exchange();

		assertThat(count("margiela-s-artisanal-line-1989-2009")).isEqualTo(1);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void accentsAreKeptAsPlainLetters() {
		mvc.post().uri("/write/posts").param("title", "Café Crème").param("slug", "").param("body", "a")
			.param("action", "draft").with(csrf()).exchange();

		assertThat(count("cafe-creme")).isEqualTo(1);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void sameTitleTwiceGetsANumberedAddress() {
		PostFixtures.draft(jdbc, "notes", "Notes", "a");

		mvc.post().uri("/write/posts").param("title", "Notes").param("slug", "").param("body", "b")
			.param("action", "draft").with(csrf()).exchange();

		assertThat(count("notes-2")).isEqualTo(1);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void chosenAddressThatIsTakenIsRefused() {
		PostFixtures.draft(jdbc, "notes", "Notes", "a");

		assertThat(mvc.post().uri("/write/posts").param("title", "Other").param("slug", "notes").param("body", "b")
			.param("action", "draft").with(csrf())).hasStatusOk().bodyText().contains("already used");
		assertThat(count()).isEqualTo(1);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void chosenAddressWithOtherCharactersIsRefused() {
		assertThat(mvc.post().uri("/write/posts").param("title", "Other").param("slug", "Not OK!").param("body", "b")
			.param("action", "draft").with(csrf())).hasStatusOk().bodyText().contains("small letters");
		assertThat(count()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void titleAndBodyAreRequired() {
		assertThat(mvc.post().uri("/write/posts").param("title", " ").param("slug", "").param("body", "")
			.param("action", "draft").with(csrf())).hasStatusOk()
			.bodyText()
			.contains("needs a title")
			.contains("needs some writing");
		assertThat(count()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void previewShowsThePostWithoutSavingIt() {
		assertThat(mvc.post().uri("/write/posts").param("title", "Notes").param("slug", "")
			.param("body", "Some **bold** <script>x</script>").param("action", "preview").with(csrf())).hasStatusOk()
			.bodyText()
			.contains("Some <strong>bold</strong>")
			.doesNotContain("<script>x")
			.contains("Some **bold**");
		assertThat(count()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void editorOffersAnImageButton() {
		assertThat(mvc.get().uri("/write/posts/new")).hasStatusOk()
			.bodyText()
			.contains("Add an image")
			.contains("data-upload=\"/write/images/add\"")
			.contains("/js/editor.js");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void editorShowsTheSavedPost() {
		PostFixtures.draft(jdbc, "notes", "Notes", "The *body*.");

		assertThat(mvc.get().uri("/write/posts/" + id("notes") + "/edit")).hasStatusOk()
			.bodyText()
			.contains("value=\"Notes\"")
			.contains("The *body*.");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void editingChangesThePostAndKeepsItsPublishDate() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "Old.", Instant.parse("2026-01-01T09:00:00Z"));

		mvc.post().uri("/write/posts/" + id("on-seams")).param("title", "On seams, again").param("slug", "on-seams")
			.param("body", "New.").param("action", "save").with(csrf()).exchange();

		assertThat(title("on-seams")).isEqualTo("On seams, again");
		assertThat(publishedAt("on-seams")).isEqualTo(Instant.parse("2026-01-01T09:00:00Z"));
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void unpublishingTakesThePostOffTheSite() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-01-01T09:00:00Z"));

		mvc.post().uri("/write/posts/" + id("on-seams")).param("title", "On seams").param("slug", "on-seams")
			.param("body", "a").param("action", "unpublish").with(csrf()).exchange();

		assertThat(publishedAt("on-seams")).isNull();
		assertThat(mvc.get().uri("/posts/on-seams")).hasStatus(404);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void deleteAsksFirst() {
		PostFixtures.draft(jdbc, "notes", "Notes", "a");

		assertThat(mvc.get().uri("/write/posts/" + id("notes") + "/delete")).hasStatusOk()
			.bodyText()
			.contains("Delete “Notes”?");
		assertThat(count()).isEqualTo(1);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void deletingRemovesThePost() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-01-01T09:00:00Z"));

		assertThat(mvc.post().uri("/write/posts/" + id("on-seams") + "/delete").with(csrf()))
			.hasRedirectedUrl("/write/posts");
		assertThat(count()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void unknownPostIsNotFound() {
		assertThat(mvc.get().uri("/write/posts/999999/edit")).hasStatus(404);
	}

	private long id(String slug) {
		return jdbc.sql("select id from post where slug = ?").param(slug).query(Long.class).single();
	}

	private String title(String slug) {
		return jdbc.sql("select title from post where slug = ?").param(slug).query(String.class).single();
	}

	private Instant publishedAt(String slug) {
		return jdbc.sql("select published_at from post where slug = ?")
			.param(slug)
			.query((rs, n) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant())
			.list()
			.getFirst();
	}

	private long count() {
		return jdbc.sql("select count(*) from post").query(Long.class).single();
	}

	private long count(String slug) {
		return jdbc.sql("select count(*) from post where slug = ?").param(slug).query(Long.class).single();
	}

}
