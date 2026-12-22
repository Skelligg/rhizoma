package rhizoma.posts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import rhizoma.TestcontainersConfiguration;

/**
 * The owner imports a note written in Obsidian, with its pictures, as a post. Importing the same
 * note again updates the post. Outsiders can do none of it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ImportTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	@AfterEach
	void empty() {
		jdbc.sql("delete from outbox").update();
		jdbc.sql("delete from announced_post").update();
		jdbc.sql("delete from comment").update();
		jdbc.sql("delete from post").update();
		jdbc.sql("delete from image").update();
	}

	// Outsiders

	@Test
	void outsiderCannotOpenTheImportPage() {
		assertThat(mvc.get().uri("/write/import")).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
	}

	@Test
	void outsiderCannotImport() {
		assertThat(importing(note("On seams.md", "Text."))).hasStatus3xxRedirection();
		assertThat(posts()).isZero();
	}

	// The owner

	@Test
	@WithMockUser(roles = "OWNER")
	void deskLinksToTheImportPage() {
		assertThat(mvc.get().uri("/write")).bodyText().contains("href=\"/write/import\"");
		assertThat(mvc.get().uri("/write/import")).hasStatusOk()
			.bodyText()
			.contains("enctype=\"multipart/form-data\"", "type=\"file\"", "multiple");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void noteWithItsPictureBecomesADraft() {
		MvcTestResult result = importing(note("On seams.md", "The seam.\n\n![[coat.png]]\n"), picture("coat.png"));

		long id = id("on-seams");
		assertThat(result).hasRedirectedUrl("/write/posts/" + id + "/edit");
		assertThat(body("on-seams")).matches("The seam\\.\n\n!\\[\\]\\(/images/[0-9a-f]{16}\\.(jpg|png)\\)\n");
		assertThat(publishedAt("on-seams")).isNull();
		assertThat(images()).isOne();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void missingPictureIsNamedAndNothingIsSaved() {
		assertThat(importing(note("On seams.md", "![[coat.png]] ![[hem.jpg]]"), picture("coat.png"))).hasStatusOk()
			.bodyText()
			.contains("hem.jpg")
			.doesNotContain("coat.png,");
		assertThat(posts()).isZero();
		assertThat(images()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void importNeedsExactlyOneNote() {
		assertThat(importing(picture("coat.png"))).hasStatusOk().bodyText().contains("Choose one note");
		assertThat(importing(note("a.md", "One."), note("b.md", "Two."))).hasStatusOk()
			.bodyText()
			.contains("Choose one note");
		assertThat(posts()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void picturesThatTheNoteDoesNotUseAreNotStored() {
		importing(note("On seams.md", "Text."), picture("unused.png"));

		assertThat(images()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void importingAgainUpdatesThePost() {
		importing(note("On seams.md", "First version."));
		long id = id("on-seams");

		assertThat(importing(note("On seams.md", "Second version."))).hasRedirectedUrl("/write/posts/" + id + "/edit");
		assertThat(posts()).isOne();
		assertThat(body("on-seams")).isEqualTo("Second version.");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void notesWithDifferentTitlesNeverReplaceEachOther() {
		importing(note("Шов.md", "The first note."));
		importing(note("Крой.md", "The second note."));

		assertThat(posts()).isEqualTo(2);
		assertThat(jdbc.sql("select title from post order by id").query(String.class).list()).containsExactly("Шов", "Крой");

		importing(note("Шов.md", "The first note, again."));

		assertThat(posts()).isEqualTo(2);
		assertThat(jdbc.sql("select body_markdown from post where title = 'Шов'").query(String.class).single())
			.isEqualTo("The first note, again.");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void aNoteDoesNotTakeOverAPostWrittenInTheEditorWithAnotherTitle() {
		PostFixtures.published(jdbc, "on-seams", "On Seams!", "Written in the editor.", Instant.parse("2026-01-01T09:00:00Z"));

		importing(note("On seams.md", "From Obsidian."));

		assertThat(posts()).isEqualTo(2);
		assertThat(body("on-seams")).isEqualTo("Written in the editor.");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void refusedPictureLeavesNoOtherPictureBehind() {
		var broken = new MockMultipartFile("files", "broken.png", "image/png", "not a picture".getBytes(StandardCharsets.UTF_8));

		assertThat(importing(note("On seams.md", "![[coat.png]] ![[broken.png]]"), picture("coat.png"), broken))
			.hasStatusOk()
			.bodyText()
			.contains("broken.png");
		assertThat(images()).isZero();
		assertThat(posts()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void noteWithOnlyPicturesAndCommentsIsRefusedAndStoresNothing() {
		assertThat(importing(note("On seams.md", "%%a private comment%%"), picture("coat.png"))).hasStatusOk()
			.bodyText()
			.contains("empty");
		assertThat(images()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void importingAgainReusesTheSamePictures() {
		importing(note("On seams.md", "First.\n\n![[coat.png]]\n"), picture("coat.png"));
		String first = body("on-seams");

		importing(note("On seams.md", "Second.\n\n![[coat.png]]\n"), picture("coat.png"));

		assertThat(images()).isOne();
		assertThat(body("on-seams")).isEqualTo(first.replace("First.", "Second."));
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void importingAgainKeepsAPublishedPostOnTheSite() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "Old.", Instant.parse("2026-01-01T09:00:00Z"));

		importing(note("On seams.md", "New."));

		assertThat(publishedAt("on-seams")).isEqualTo(Instant.parse("2026-01-01T09:00:00Z"));
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains("New.");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void linkToAPublishedPostBecomesALink() {
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-01-01T09:00:00Z"));
		PostFixtures.draft(jdbc, "unfinished", "Unfinished", "b");

		importing(note("Hems.md", "See [[On seams]] and [[Unfinished]]."));

		assertThat(body("hems")).isEqualTo("See [On seams](/posts/on-seams) and Unfinished.");
	}

	private MvcTestResult importing(MockMultipartFile... files) {
		var request = mvc.post().uri("/write/import").multipart();
		for (MockMultipartFile file : files) {
			request = request.file(file);
		}
		return request.with(csrf()).exchange();
	}

	private static MockMultipartFile note(String name, String text) {
		return new MockMultipartFile("files", name, "text/markdown", text.getBytes(StandardCharsets.UTF_8));
	}

	private static MockMultipartFile picture(String name) {
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", out);
			return new MockMultipartFile("files", name, "image/png", out.toByteArray());
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private long id(String slug) {
		return jdbc.sql("select id from post where slug = ?").param(slug).query(Long.class).single();
	}

	private String body(String slug) {
		return jdbc.sql("select body_markdown from post where slug = ?").param(slug).query(String.class).single();
	}

	private Instant publishedAt(String slug) {
		return jdbc.sql("select published_at from post where slug = ?")
			.param(slug)
			.query((rs, n) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant())
			.list()
			.getFirst();
	}

	private long posts() {
		return jdbc.sql("select count(*) from post").query(Long.class).single();
	}

	private long images() {
		return jdbc.sql("select count(*) from image").query(Long.class).single();
	}

}
