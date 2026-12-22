package rhizoma.posts;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MarkdownTests {

	Markdown markdown = new Markdown();

	@Test
	void rendersParagraphsAndEmphasis() {
		assertThat(markdown.toHtml("One *two* **three**.")).isEqualTo("<p>One <em>two</em> <strong>three</strong>.</p>\n");
	}

	@Test
	void linkToAnotherSiteShowsWhereItGoes() {
		// "nofollow" tells search engines not to count the link as an endorsement, which removes
		// the reward for posting links as spam. "noopener" stops the other site reaching back.
		assertThat(markdown.toHtml("See [the archive](https://example.org/a)."))
			.isEqualTo("<p>See <a href=\"https://example.org/a\" rel=\"nofollow noopener\">the archive</a>"
					+ " <span class=\"domain\">(example.org)</span>.</p>\n");
	}

	@Test
	void linkToAnotherSiteLeavesOutWww() {
		assertThat(markdown.toHtml("[the Met](https://www.metmuseum.org/)")).contains("(metmuseum.org)");
	}

	@Test
	void linkWithinTheSiteIsAPlainLink() {
		assertThat(markdown.toHtml("[a post](/posts/on-seams)"))
			.isEqualTo("<p><a href=\"/posts/on-seams\">a post</a></p>\n");
	}

	@Test
	void fullAddressOfThisSiteCountsAsWithinTheSite() {
		assertThat(markdown.toHtml("[a post](https://rhizoma.eu/posts/on-seams) [another](https://www.rhizoma.eu/)"))
			.doesNotContain("domain")
			.doesNotContain("nofollow")
			.contains("<a href=\"https://rhizoma.eu/posts/on-seams\">a post</a>");
	}

	@Test
	void imageFromThisSiteIsShown() {
		assertThat(markdown.toHtml("![A coat](/images/coat.jpg)"))
			.isEqualTo("<p><img src=\"/images/coat.jpg\" alt=\"A coat\" /></p>\n");
	}

	@Test
	void imageFromAnotherSiteBecomesALink() {
		// Embedding it would make every reader's browser contact the other site.
		assertThat(markdown.toHtml("![A coat](https://example.org/coat.jpg)"))
			.doesNotContain("<img")
			.contains("<a href=\"https://example.org/coat.jpg\" rel=\"nofollow noopener\">A coat</a>")
			.contains("(example.org)");
	}

	@ParameterizedTest
	@ValueSource(strings = { "//cdn.example.com/a.jpg", "https://my_bucket.example.com/a.jpg",
			"https://example.org/a|b.jpg", "HTTPS://example.org/a.jpg", "https:example.org/a.jpg",
			"https://rhizoma.eu@example.org/a.jpg", "https://rhizoma.eu.example.org/a.jpg",
			"/\\\\example.org/a.jpg", "\\\\\\\\example.org/a.jpg", "< //example.org/a.jpg>" })
	void imageFromAnotherSiteIsNeverEmbeddedHoweverItsAddressIsWritten(String address) {
		String post = "![A coat](" + address + ")";

		assertThat(markdown.toHtml(post)).doesNotContain("<img").contains("<a href=").contains("A coat</a>");
		assertThat(markdown.firstImage(post)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "/images/coat.jpg", "https://rhizoma.eu/images/coat.jpg",
			"https://www.rhizoma.eu/images/coat.jpg" })
	void imageFromThisSiteIsShownHoweverItsAddressIsWritten(String address) {
		assertThat(markdown.toHtml("![A coat](" + address + ")")).contains("<img src=\"" + address + "\"");
		assertThat(markdown.firstImage("![A coat](" + address + ")")).contains(address);
	}

	@Test
	void unusualLinkToAnotherSiteAlsoShowsWhereItGoes() {
		assertThat(markdown.toHtml("[a](//example.org/a) [b](https://my_shop.example.com/b)"))
			.contains("(example.org)")
			.contains("(my_shop.example.com)");
	}

	@Test
	void imageFromAnotherSiteWithoutDescriptionIsLinkedByItsAddress() {
		assertThat(markdown.toHtml("![](https://example.org/coat.jpg)"))
			.contains(">https://example.org/coat.jpg</a>");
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

	@Test
	void youTubeAddressOnItsOwnLineBecomesAVideoThatLoadsOnlyAfterAClick() {
		// Nothing from YouTube loads with the page. Without JavaScript the link opens YouTube.
		assertThat(markdown.toHtml("Before.\n\nhttps://www.youtube.com/watch?v=dQw4w9WgXcQ\n\nAfter."))
			.contains("<figure class=\"video\">")
			.contains("href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ\"")
			.contains("data-video=\"dQw4w9WgXcQ\"")
			.contains("Play the video on YouTube")
			.doesNotContain("<iframe");
	}

	@Test
	void otherFormsOfYouTubeAddressAreRecognised() {
		assertThat(markdown.toHtml("https://youtu.be/dQw4w9WgXcQ")).contains("data-video=\"dQw4w9WgXcQ\"");
		assertThat(markdown.toHtml("<https://youtube.com/shorts/dQw4w9WgXcQ>")).contains("data-video=\"dQw4w9WgXcQ\"");
		assertThat(markdown.toHtml("https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=30s"))
			.contains("data-video=\"dQw4w9WgXcQ\"");
	}

	@Test
	void youTubeLinkInsideASentenceStaysALink() {
		assertThat(markdown.toHtml("Watch [this](https://youtu.be/dQw4w9WgXcQ) first."))
			.doesNotContain("data-video")
			.contains("(youtu.be)");
	}

	@Test
	void otherAddressOnItsOwnLineStaysText() {
		assertThat(markdown.toHtml("https://example.org/page")).doesNotContain("data-video").doesNotContain("<figure");
	}

	@Test
	void summaryIsThePlainTextOfTheOpeningParagraphs() {
		assertThat(markdown.summary("# A heading\n\nA seam is a **decision**,\nnot an accident.\n\n![A coat](/images/coat.jpg)\n\nSee [the archive](https://example.org/a)."))
			.isEqualTo("A seam is a decision, not an accident. See the archive.");
	}

	@Test
	void longSummaryIsCutAtAWordAndEndsWithAnEllipsis() {
		String summary = markdown.summary("word ".repeat(100));

		assertThat(summary).endsWith("word…").hasSizeLessThanOrEqualTo(201);
	}

	@Test
	void summaryLeavesOutAVideo() {
		assertThat(markdown.summary("https://www.youtube.com/watch?v=dQw4w9WgXcQ\n\nAfter the video."))
			.isEqualTo("After the video.");
	}

	@Test
	void firstImageIsTheFirstPictureFromThisSite() {
		assertThat(markdown.firstImage("Text.\n\n![Out](https://example.org/a.jpg)\n\n![A coat](/images/coat.jpg)\n\n![B](/images/b.jpg)"))
			.contains("/images/coat.jpg");
	}

	@Test
	void postWithoutAPictureFromThisSiteHasNoFirstImage() {
		assertThat(markdown.firstImage("![Out](https://example.org/a.jpg) and text")).isEmpty();
	}

}
