package rhizoma.posts;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

/**
 * Turning a note written in Obsidian into the Markdown the site understands: its title, its pictures, its links to other notes, and nothing private.
 */
class ObsidianNoteTests {

	private static final Function<String, Optional<String>> NO_POSTS = name -> Optional.empty();

	// Title

	@Test
	void titleIsTheFileName() {
		assertThat(ObsidianNote.read("On seams.md", "Text.").title()).isEqualTo("On seams");
	}

	@Test
	void titlePropertyWins() {
		ObsidianNote note = ObsidianNote.read("draft 3.md", """
				---
				title: "On seams"
				tags:
				  - fashion
				---
				Text.
				""");

		assertThat(note.title()).isEqualTo("On seams");
		assertThat(markdown(note)).isEqualTo("Text.\n");
	}

	@Test
	void emptyPropertiesAreLeftOut() {
		ObsidianNote note = ObsidianNote.read("On seams.md", "---\n---\nText.\n");

		assertThat(note.title()).isEqualTo("On seams");
		assertThat(markdown(note)).isEqualTo("Text.\n");
	}

	@Test
	void propertiesWithoutAnythingAfterThem() {
		ObsidianNote note = ObsidianNote.read("a.md", "---\ntitle: Only a title\n---");

		assertThat(note.title()).isEqualTo("Only a title");
		assertThat(markdown(note)).isEmpty();
	}

	@Test
	void linesOfDashesInsideTheTextAreNotProperties() {
		assertThat(markdown(ObsidianNote.read("a.md", "Text.\n\n---\n\nMore.\n"))).isEqualTo("Text.\n\n---\n\nMore.\n");
	}

	@Test
	void headingThatRepeatsTheTitleIsLeftOut() {
		assertThat(markdown(ObsidianNote.read("On seams.md", "# On seams\n\nText.\n"))).isEqualTo("Text.\n");
	}

	@Test
	void otherHeadingsStay() {
		assertThat(markdown(ObsidianNote.read("On seams.md", "# Hems\n\nText.\n"))).isEqualTo("# Hems\n\nText.\n");
	}

	// Pictures

	@Test
	void embeddedPictureBecomesTheUploadedImage() {
		ObsidianNote note = ObsidianNote.read("a.md", "Before.\n\n![[coat front.jpg]]\n\nAfter.\n");

		assertThat(note.images()).containsExactly("coat front.jpg");
		assertThat(note.markdown(Map.of("coat front.jpg", "/images/ab.jpg"), NO_POSTS))
			.isEqualTo("Before.\n\n![](/images/ab.jpg)\n\nAfter.\n");
	}

	@Test
	void embeddedPictureWithASizeOrAFolder() {
		ObsidianNote note = ObsidianNote.read("a.md", "![[attachments/coat.png|300]]\n");

		assertThat(note.images()).containsExactly("coat.png");
		assertThat(note.markdown(Map.of("coat.png", "/images/cd.png"), NO_POSTS)).isEqualTo("![](/images/cd.png)\n");
	}

	@Test
	void pictureAndLinkInsideATableKeepTheirEscapedBar() {
		ObsidianNote note = ObsidianNote.read("a.md", "| look | note |\n|---|---|\n| ![[look-01.jpg\\|200]] | [[Diary\\|my diary]] |\n");

		assertThat(note.images()).containsExactly("look-01.jpg");
		assertThat(note.markdown(Map.of("look-01.jpg", "/images/aa.jpg"), NO_POSTS))
			.isEqualTo("| look | note |\n|---|---|\n| ![](/images/aa.jpg) | my diary |\n");
	}

	@Test
	void markdownPictureWithALocalAddressBecomesTheUploadedImage() {
		ObsidianNote note = ObsidianNote.read("a.md", "![A coat](attachments/coat%20front.png)\n");

		assertThat(note.images()).containsExactly("coat front.png");
		assertThat(note.markdown(Map.of("coat front.png", "/images/ef.png"), NO_POSTS))
			.isEqualTo("![A coat](/images/ef.png)\n");
	}

	@Test
	void pictureOnAnotherSiteIsLeftAlone() {
		ObsidianNote note = ObsidianNote.read("a.md", "![x](https://example.org/a.jpg)\n");

		assertThat(note.images()).isEmpty();
		assertThat(markdown(note)).isEqualTo("![x](https://example.org/a.jpg)\n");
	}

	// Links to other notes

	@Test
	void linkToANoteThatIsAPostBecomesALink() {
		Function<String, Optional<String>> posts = name -> name.equals("On seams") ? Optional.of("/posts/on-seams")
				: Optional.empty();

		assertThat(ObsidianNote.read("a.md", "See [[On seams]] and [[On seams|this one]].\n").markdown(Map.of(), posts))
			.isEqualTo("See [On seams](/posts/on-seams) and [this one](/posts/on-seams).\n");
	}

	@Test
	void linkToAnyOtherNoteBecomesPlainText() {
		assertThat(markdown(ObsidianNote.read("a.md", "See [[Private thoughts#Part 2]] and [[Diary|my diary]].\n")))
			.isEqualTo("See Private thoughts and my diary.\n");
	}

	@Test
	void embeddedNoteBecomesPlainText() {
		assertThat(markdown(ObsidianNote.read("a.md", "![[Other note]]\n"))).isEqualTo("Other note\n");
	}

	// Things that only mean something in Obsidian

	@Test
	void commentsAreLeftOut() {
		assertThat(markdown(ObsidianNote.read("a.md", "Shown %%not shown%% here.\n\n%%\nprivate\nlines\n%%\nEnd.\n")))
			.isEqualTo("Shown  here.\n\n\nEnd.\n");
	}

	@Test
	void commentAroundACodeBlockIsLeftOutWhole() {
		ObsidianNote note = ObsidianNote.read("a.md",
				"Shown.\n\n%%\nprivate one\n\n```\nprivate code\n```\n\n![[private.jpg]]\n%%\nEnd.\n");

		assertThat(markdown(note)).isEqualTo("Shown.\n\n\nEnd.\n");
		assertThat(note.images()).isEmpty();
	}

	@Test
	void commentThatIsNeverClosedIsLeftOutToTheEnd() {
		ObsidianNote note = ObsidianNote.read("a.md", "Shown.\n\n%% private\n\n![[private.jpg]]\nmore private\n");

		assertThat(markdown(note)).isEqualTo("Shown.\n\n");
		assertThat(note.images()).isEmpty();
	}

	@Test
	void percentSignsInsideCodeDoNotOpenAComment() {
		String text = "```\n100%%\n```\nThen `50%%` and more.\n";

		assertThat(markdown(ObsidianNote.read("a.md", text))).isEqualTo(text);
	}

	@Test
	void calloutBecomesAQuotationWithItsTitleInBold() {
		assertThat(markdown(ObsidianNote.read("a.md", "> [!note] Mind this\n> The text.\n")))
			.isEqualTo("> **Mind this**\n> The text.\n");
	}

	@Test
	void calloutWithoutATitleLosesOnlyItsMarker() {
		assertThat(markdown(ObsidianNote.read("a.md", "> [!quote]-\n> The text.\n"))).isEqualTo("> The text.\n");
	}

	@Test
	void highlightsBecomePlainText() {
		assertThat(markdown(ObsidianNote.read("a.md", "A ==bright== word.\n"))).isEqualTo("A bright word.\n");
	}

	@Test
	void blockMarkersAreLeftOut() {
		assertThat(markdown(ObsidianNote.read("a.md", "A paragraph. ^a1b2c3\n"))).isEqualTo("A paragraph.\n");
	}

	@Test
	void codeIsLeftExactlyAsWritten() {
		String code = "```\n[[link]] %%comment%% ==mark==\n```\n";

		assertThat(markdown(ObsidianNote.read("a.md", code))).isEqualTo(code);
	}

	private static String markdown(ObsidianNote note) {
		return note.markdown(Map.of(), NO_POSTS);
	}

}
