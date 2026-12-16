package rhizoma.posts;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MarkdownTests {

	Markdown markdown = new Markdown();

	@Test
	void rendersParagraphsEmphasisAndLinks() {
		// Links are marked "nofollow", which tells search engines not to count them as
		// endorsements. That removes the reward for posting links as spam.
		assertThat(markdown.toHtml("One *two* [three](https://example.org/a)."))
			.isEqualTo("<p>One <em>two</em> <a rel=\"nofollow\" href=\"https://example.org/a\">three</a>.</p>\n");
	}

	@Test
	void rendersHeadingsListsAndQuotes() {
		assertThat(markdown.toHtml("## Cut\n\n- one\n- two\n\n> said"))
			.contains("<h2>Cut</h2>")
			.contains("<li>one</li>")
			.contains("<blockquote>");
	}

	@Test
	void escapesHtmlBlocksAndInlineHtml() {
		assertThat(markdown.toHtml("<div onclick=\"x()\">a</div>\n\nb <b>c</b>"))
			.doesNotContain("<div")
			.doesNotContain("<b>")
			.contains("&lt;div");
	}

	@Test
	void removesLinkAddressesThatRunCode() {
		assertThat(markdown.toHtml("[click](javascript:alert(1))")).doesNotContain("javascript:");
	}

	@Test
	void removesImageAddressesThatRunCode() {
		assertThat(markdown.toHtml("![x](javascript:alert(1))")).doesNotContain("javascript:");
	}

}
