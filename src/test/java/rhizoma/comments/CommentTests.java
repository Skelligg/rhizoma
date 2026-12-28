package rhizoma.comments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import rhizoma.TestcontainersConfiguration;
import rhizoma.posts.PostFixtures;

/**
 * Anonymous comments, as stage 0 of DECISIONS.md describes them: anyone may comment, the site
 * gives each browser a name, comments with links wait for the owner, and bots are turned away.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CommentTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	CommentForms forms;

	@Autowired
	CommentLimits limits;

	@BeforeEach
	void aPost() {
		empty();
		PostFixtures.published(jdbc, "on-seams", "On seams", "A seam is a decision.",
				Instant.now().minus(1, ChronoUnit.DAYS));
	}

	@AfterEach
	void empty() {
		jdbc.sql("delete from comment").update();
		jdbc.sql("delete from commenter").update();
		jdbc.sql("delete from post").update();
		limits.forgetAll();
	}

	// Reading

	@Test
	void commentFormOpensFromALeaveACommentButton() {
		// A details element opens without JavaScript.
		assertThat(mvc.get().uri("/posts/on-seams")).hasStatusOk()
			.bodyText()
			.contains("<summary>Leave a comment</summary>")
			.contains("action=\"/posts/on-seams/comments\"")
			.contains("name=\"body\"")
			.doesNotContain("Commenting saves a cookie")
			.doesNotContain("wait for approval");
	}

	@Test
	void postWithoutCommentsShowsNoCommentsHeading() {
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().doesNotContain("<h2>Comments</h2>");
	}

	@Test
	void readingAPostWithCommentsSetsNoCookie() {
		comment("1.1.1.1", null, "A first comment.");

		assertThat(mvc.get().uri("/posts/on-seams")).hasStatusOk().doesNotContainHeader("Set-Cookie");
	}

	// Commenting

	@Test
	void commentAppearsUnderAGivenName() {
		MvcTestResult result = comment("1.1.1.1", null, "Seams are where a garment is decided.");

		assertThat(result).hasStatus3xxRedirection();
		assertThat(result.getResponse().getRedirectedUrl()).startsWith("/posts/on-seams#comment-");
		String name = onlyCommenterName();
		assertThat(name).matches("[a-z]+ [a-z]+ [0-9]");
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText()
			.contains("Seams are where a garment is decided.")
			.contains(name);
	}

	@Test
	void firstCommentSetsAPrivateCookie() {
		Cookie cookie = comment("1.1.1.1", null, "Hello there, everyone.").getResponse().getCookie(CommenterCookie.NAME);

		assertThat(cookie).isNotNull();
		assertThat(cookie.isHttpOnly()).isTrue();
		assertThat(cookie.getMaxAge()).isGreaterThan(30 * 24 * 3600);
		assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
	}

	@Test
	void cookieFromASecurePageIsOnlySentOverSecureConnections() {
		Cookie cookie = mvc.post().uri("/posts/on-seams/comments").secure(true).param("body", "Hello there, everyone.")
			.param("started", forms.started(Instant.now().minusSeconds(60))).param("website", "")
			.with(from("1.1.1.1")).exchange().getResponse().getCookie(CommenterCookie.NAME);

		assertThat(cookie.getSecure()).isTrue();
	}

	@Test
	void sameBrowserKeepsTheSameName() {
		Cookie cookie = comment("1.1.1.1", null, "The first one.").getResponse().getCookie(CommenterCookie.NAME);
		comment("1.1.1.2", cookie, "The second one.");

		assertThat(jdbc.sql("select count(*) from commenter").query(Long.class).single()).isEqualTo(1);
		assertThat(jdbc.sql("select count(distinct commenter_id) from comment").query(Long.class).single())
			.isEqualTo(1);
	}

	@Test
	void anotherBrowserGetsAnotherName() {
		comment("1.1.1.1", null, "The first one.");
		comment("1.1.1.2", null, "The second one.");

		assertThat(jdbc.sql("select count(distinct name) from commenter").query(Long.class).single()).isEqualTo(2);
	}

	@Test
	void nameAndColourGrowFromTheCookie() {
		Cookie cookie = comment("1.1.1.1", null, "The first one.").getResponse().getCookie(CommenterCookie.NAME);

		Names.Given expected = Names.forSeed(CommenterCookie.hash(cookie.getValue()), 0);
		assertThat(onlyCommenterName()).isEqualTo(expected.name());
		assertThat(onlyCommenterColour()).isEqualTo(expected.colour());
	}

	@Test
	void pageSaysWhichNameYouCommentAs() {
		Cookie cookie = comment("1.1.1.1", null, "The first one.").getResponse().getCookie(CommenterCookie.NAME);

		assertThat(mvc.get().uri("/posts/on-seams").cookie(cookie)).bodyText()
			.contains("You comment as <b style=\"color: " + onlyCommenterColour() + "\">" + onlyCommenterName() + "</b>");
	}

	@Test
	void commentShowsItsAuthorInTheirColour() {
		comment("1.1.1.1", null, "The first one.");

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText()
			.contains("<b style=\"color: " + onlyCommenterColour() + "\">" + onlyCommenterName() + "</b>");
	}

	@Test
	void htmlInACommentIsShownAsText() {
		comment("1.1.1.1", null, "Look at this: <script>alert(1)</script>");

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText()
			.doesNotContain("<script>alert")
			.contains("&lt;script&gt;");
	}

	@Test
	void commentWithALinkWaitsForTheOwner() {
		MvcTestResult result = comment("1.1.1.1", null, "Cheap bags at https://example.org now");

		assertThat(result).hasRedirectedUrl("/posts/on-seams?held=1#comments");
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().doesNotContain("Cheap bags");
		assertThat(mvc.get().uri("/posts/on-seams?held=1")).bodyText().contains("waits for approval");
	}

	@Test
	void addressWithoutHttpAlsoCountsAsALink() {
		comment("1.1.1.1", null, "Go visit www.example.org");
		comment("1.1.1.2", null, "Visit example.com today");

		assertThat(jdbc.sql("select count(*) from comment where held").query(Long.class).single()).isEqualTo(2);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Best cheap bags t.me/bagdeals", "See bit.ly/abc for bags", "Look at mode.be today",
			"Look at bags.fashion today", "Look at SHOP.EXAMPLE/bags today", "Look at EXAMPLE.COM today" })
	void shortAndUnusualAddressesAlsoCountAsLinks(String body) {
		comment("1.1.1.1", null, body);

		assertThat(jdbc.sql("select held from comment").query(Boolean.class).single()).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "A lovely seam.It holds well.", "Wool, silk, etc. and/or linen.",
			"About 2.5cm wide, i.e. narrow.", "Made in the U.S.A. in 1998..." })
	void ordinaryWritingIsNotTakenForALink(String body) {
		comment("1.1.1.1", null, body);

		assertThat(jdbc.sql("select held from comment").query(Boolean.class).single()).isFalse();
	}

	@Test
	void emptyCommentIsRefused() {
		assertThat(comment("1.1.1.1", null, "   ")).hasStatusOk().bodyText().contains("The comment is empty.");
		assertThat(count()).isZero();
	}

	@Test
	void commentOfFewerThanThreeWordsIsRefusedAndKept() {
		assertThat(comment("1.1.1.1", null, "Nice post!")).hasStatusOk()
			.bodyText()
			.contains("Please write at least three words.")
			.contains("Nice post!");
		assertThat(jdbc.sql("select count(*) from comment").query(Long.class).single()).isZero();
	}

	@Test
	void marksWithoutLettersAreNotWords() {
		assertThat(comment("1.1.1.1", null, "!! ... ??? :)")).hasStatusOk()
			.bodyText()
			.contains("Please write at least three words.");
	}

	@Test
	void threeWordsAreEnough() {
		assertThat(comment("1.1.1.1", null, "Beautiful seam work.")).hasStatus3xxRedirection();
	}

	@Test
	void sameCommentTwiceIsRefused() {
		comment("1.1.1.1", null, "Seams are where a garment is decided.");

		assertThat(comment("1.1.1.2", null, "  seams are where a   garment is DECIDED. ")).hasStatusOk()
			.bodyText()
			.contains("This comment has already been posted.");
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void sameCommentOnAnotherPostIsRefused() {
		PostFixtures.published(jdbc, "on-wax", "On wax", "a", Instant.parse("2026-03-06T10:00:00Z"));
		comment("1.1.1.1", null, "Great writing, thank you.");

		assertThat(post("/posts/on-wax/comments", "1.1.1.2", null, "Great writing, thank you.",
				forms.started(Instant.now().minusSeconds(60)), ""))
			.hasStatusOk()
			.bodyText()
			.contains("This comment has already been posted.");
	}

	@Test
	void sameCommentIsAllowedAgainAfterAMonth() {
		comment("1.1.1.1", null, "Great writing, thank you.");
		jdbc.sql("update comment set created_at = now() - interval '31 days'").update();

		assertThat(comment("1.1.1.2", null, "Great writing, thank you.")).hasStatus3xxRedirection();
		assertThat(count()).isEqualTo(2);
	}

	@Test
	void commentDateIsTheDayInBelgium() {
		comment("1.1.1.1", null, "Great writing, thank you.");
		// 23:30 UTC on 4 March is 00:30 on 5 March in Brussels.
		jdbc.sql("update comment set created_at = '2026-03-04T23:30:00Z'").update();

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains("5 March 2026").doesNotContain("4 March 2026");
	}

	@Test
	void invisibleCharactersAreRemoved() {
		comment("1.1.1.1", null, "Lovely\u200B seam\u2060 work\uFEFF here\u202E.");

		assertThat(jdbc.sql("select body from comment").query(String.class).single()).isEqualTo("Lovely seam work here.");
	}

	@Test
	void linkHiddenWithInvisibleCharactersIsStillHeld() {
		comment("1.1.1.1", null, "Cheap bags at exam\u200Bple.\u200Bcom now");

		assertThat(jdbc.sql("select held from comment").query(Boolean.class).single()).isTrue();
	}

	@Test
	void stackedAccentsAreCut() {
		comment("1.1.1.1", null, "Z" + "\u0301".repeat(30) + " is far too tall.");

		assertThat(jdbc.sql("select body from comment").query(String.class).single())
			.isEqualTo("Z" + "\u0301".repeat(3) + " is far too tall.");
	}

	@Test
	void ordinaryAccentsStay() {
		comment("1.1.1.1", null, "Ce\u0301line et Mugler, quelle e\u0301poque.");

		assertThat(jdbc.sql("select body from comment").query(String.class).single())
			.isEqualTo("Ce\u0301line et Mugler, quelle e\u0301poque.");
	}

	@Test
	void overlongCommentIsRefusedAndKept() {
		String text = "a".repeat(CommentService.LONGEST + 1);

		assertThat(comment("1.1.1.1", null, text)).hasStatusOk().bodyText().contains("too long").contains(text);
		assertThat(count()).isZero();
	}

	@Test
	void commentOnADraftIsNotPossible() {
		PostFixtures.draft(jdbc, "unfinished", "Unfinished", "a");

		assertThat(post("/posts/unfinished/comments", "1.1.1.1", null, "Hi.", forms.started(Instant.now().minusSeconds(60)), ""))
			.hasStatus(404);
	}

	@Test
	void unknownPostCannotBeCommentedOn() {
		assertThat(post("/posts/nothing/comments", "1.1.1.1", null, "Hi.", forms.started(Instant.now().minusSeconds(60)), ""))
			.hasStatus(404);
	}

	// Bots

	@Test
	void filledHiddenFieldIsQuietlyDropped() {
		MvcTestResult result = post("/posts/on-seams/comments", "1.1.1.1", null, "Buy now.",
				forms.started(Instant.now().minusSeconds(60)), "https://spam.example");

		assertThat(result).hasStatus3xxRedirection();
		assertThat(count()).isZero();
		assertThat(result.getResponse().getCookie(CommenterCookie.NAME)).isNull();
	}

	@Test
	void formSentTooQuicklyIsQuietlyDropped() {
		MvcTestResult result = post("/posts/on-seams/comments", "1.1.1.1", null, "Fast.", forms.started(Instant.now()),
				"");

		assertThat(result).hasStatus3xxRedirection();
		assertThat(count()).isZero();
	}

	@Test
	void formWithoutAValidStartIsSentBackWithTheText() {
		assertThat(post("/posts/on-seams/comments", "1.1.1.1", null, "My careful words.", "12345.forged", ""))
			.hasStatusOk()
			.bodyText()
			.contains("send it again")
			.contains("My careful words.");
		assertThat(count()).isZero();
	}

	@Test
	void refusedCommentsDoNotCountAgainstTheLimit() {
		comment("4.4.4.4", null, "Too short");
		comment("4.4.4.4", null, "Too short");
		comment("4.4.4.4", null, "");

		for (int i = 0; i < 3; i++) {
			assertThat(comment("4.4.4.4", null, "Comment number " + i + " here.")).hasStatus3xxRedirection();
		}
		assertThat(count()).isEqualTo(3);
	}

	@Test
	void tooManyCommentsFromOneAddressAreRefused() {
		for (int i = 0; i < 3; i++) {
			comment("2.2.2.2", null, "Comment number " + i + " here.");
		}

		assertThat(comment("2.2.2.2", null, "One more comment.")).hasStatusOk()
			.bodyText()
			.contains("several comments in a short time")
			.contains("One more comment.");
		assertThat(count()).isEqualTo(3);
		assertThat(comment("2.2.2.3", null, "From somewhere else.")).hasStatus3xxRedirection();
	}

	@Test
	void commentsSentAtTheSameMomentCannotPassTheLimit() throws Exception {
		var start = new CountDownLatch(1);
		try (var threads = Executors.newFixedThreadPool(20)) {
			for (int i = 0; i < 20; i++) {
				String body = "Parallel comment number " + i;
				threads.submit(() -> {
					start.await();
					return comment("5.5.5.5", null, body);
				});
			}
			start.countDown();
		}

		assertThat(count()).isEqualTo(3);
	}

	@Test
	void correctedCommentCanBeSentAtOnceAfterARefusal() {
		MvcTestResult refused = commentInPlace("Nice post!", forms.started(Instant.now().minusSeconds(60)));
		commentInPlace("Nice post, thank you!", refused.getResponse().getHeader(FRESH_START));

		assertThat(count()).isOne();
	}

	@Test
	void commentFromAnOldFormCanBeSentAgainAtOnce() {
		MvcTestResult refused = commentInPlace("My careful words.", forms.started(Instant.now().minus(2, ChronoUnit.DAYS)));
		assertThat(refused).hasStatusOk().bodyText().contains("send it again");
		assertThat(count()).isZero();

		commentInPlace("My careful words.", refused.getResponse().getHeader(FRESH_START));

		assertThat(count()).isOne();
	}

	@Test
	void commentSentFromAnotherSiteIsRefused() {
		assertThat(mvc.post().uri("/posts/on-seams/comments").param("body", "Hi.")
			.param("started", forms.started(Instant.now().minusSeconds(60))).param("website", "")
			.header("Origin", "https://evil.example").with(from("1.1.1.1"))).hasStatus(403);
		assertThat(count()).isZero();
	}

	// The cookie

	@Test
	void formHasNoForgetMeButton() {
		Cookie cookie = comment("1.1.1.1", null, "The first one.").getResponse().getCookie(CommenterCookie.NAME);

		assertThat(mvc.get().uri("/posts/on-seams").cookie(cookie)).bodyText()
			.contains("You comment as")
			.doesNotContain("Forget me", "/comments/forget");
	}

	// Sending the form without leaving the page

	@Test
	void refusedCommentFromTheScriptAnswersWithOnlyTheMessage() {
		assertThat(commentInPlace("Nice post!", forms.started(Instant.now().minusSeconds(60)))).hasStatusOk()
			.bodyText()
			.contains("Please write at least three words.")
			.doesNotContain("<html", "<textarea", "<h1");
		assertThat(count()).isZero();
	}

	@Test
	void refusedCommentFromTheScriptCarriesAFreshFormStart() {
		MvcTestResult result = commentInPlace("My careful words.", "12345.forged");

		assertThat(result).hasStatusOk().bodyText().contains("send it again");
		String fresh = result.getResponse().getHeader(FRESH_START);
		assertThat(fresh).isNotBlank();
		assertThat(forms.check(fresh)).isNotEqualTo(CommentForms.Check.INVALID);
	}

	@Test
	void acceptedCommentFromTheScriptStillGoesBackToThePost() {
		assertThat(commentInPlace("A comment of several words.", forms.started(Instant.now().minusSeconds(60))))
			.hasStatus3xxRedirection()
			.redirectedUrl()
			.startsWith("/posts/on-seams");
		assertThat(count()).isOne();
	}

	@Test
	void postPageLoadsTheCommentScript() {
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains("/js/comments.js");
	}

	@Test
	void theCommentScriptIsServedFromThisSite() {
		assertThat(mvc.get().uri("/js/comments.js")).hasStatusOk().bodyText().contains("fetch(");
	}

	// The owner and outsiders

	@Test
	void outsiderCannotSeeTheCommentsDesk() {
		assertThat(mvc.get().uri("/write/comments")).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
	}

	@Test
	void outsiderCannotDeleteOrApprove() {
		comment("1.1.1.1", null, "See this: https://example.org");
		long id = onlyCommentId();

		assertThat(mvc.post().uri("/write/comments/" + id + "/approve").with(csrf())).hasStatus3xxRedirection();
		assertThat(mvc.post().uri("/write/comments/" + id + "/delete").with(csrf())).hasStatus3xxRedirection();
		assertThat(jdbc.sql("select held from comment").query(Boolean.class).single()).isTrue();
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void ownerSeesHeldCommentsOnTheDesk() {
		comment("1.1.1.1", null, "See this: https://example.org");

		assertThat(mvc.get().uri("/write/comments").with(owner())).hasStatusOk()
			.bodyText()
			.contains("See this: https://example.org")
			.contains("On seams");
	}

	@Test
	void theCommentsDeskSeparatesWaitingCommentsAndKeepsNameColours() {
		comment("1.1.1.1", null, "See this: https://example.org");
		comment("2.2.2.2", null, "A plain comment here.");

		assertThat(mvc.get().uri("/write/comments").with(owner())).bodyText()
			.containsSubsequence("Waiting for approval (1)</summary>", "See this: https://example.org", "Approve",
					"</details>", "Published</summary>", "A plain comment here.", "Delete", "</details>")
			.contains("<span style=\"color: ");
	}

	@Test
	void theCommentsDeskShowsNoWaitingListWhenNothingWaits() {
		comment("1.1.1.1", null, "A plain comment here.");

		assertThat(mvc.get().uri("/write/comments").with(owner())).bodyText()
			.contains("A plain comment here.")
			.doesNotContain("Waiting for approval");
	}

	@Test
	void ownerSeesHeldCommentsOnThePostPage() {
		comment("1.1.1.1", null, "See this: https://example.org");

		assertThat(mvc.get().uri("/posts/on-seams").with(owner())).bodyText()
			.contains("See this: https://example.org")
			.contains("Approve");
	}

	@Test
	void approvedCommentAppearsForEveryone() {
		comment("1.1.1.1", null, "See this: https://example.org");

		mvc.post().uri("/write/comments/" + onlyCommentId() + "/approve").with(owner()).with(csrf()).exchange();

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().contains("See this: https://example.org");
	}

	@Test
	void ownerDeletesAComment() {
		comment("1.1.1.1", null, "Some rude words.");

		assertThat(mvc.post().uri("/write/comments/" + onlyCommentId() + "/delete").with(owner()).with(csrf()))
			.hasStatus3xxRedirection();
		assertThat(count()).isZero();
	}

	@Test
	void ownerCommentsUnderTheirHandleAndIsNeverHeld() {
		MvcTestResult result = mvc.post().uri("/posts/on-seams/comments").param("body", "Thanks, see https://example.org")
			.param("started", forms.started(Instant.now())).param("website", "").with(owner()).with(from("9.9.9.9"))
			.exchange();

		assertThat(result).hasStatus3xxRedirection();
		assertThat(result.getResponse().getCookie(CommenterCookie.NAME)).isNull();
		assertThat(mvc.get().uri("/posts/on-seams")).bodyText()
			.contains("Thanks, see https://example.org")
			.contains("<b class=\"by-owner\">fl4</b>");
	}

	private MvcTestResult comment(String address, Cookie cookie, String body) {
		return post("/posts/on-seams/comments", address, cookie, body, forms.started(Instant.now().minusSeconds(60)), "");
	}

	/** The header comments.js reads to give the form a new start after a refusal. */
	private static final String FRESH_START = "X-Comment-Started";

	private MvcTestResult commentInPlace(String body, String started) {
		return mvc.post().uri("/posts/on-seams/comments").param("body", body).param("started", started)
			.param("website", "").header("X-Requested-With", "fetch").with(from("1.1.1.1")).exchange();
	}

	private MvcTestResult post(String uri, String address, Cookie cookie, String body, String started, String website) {
		var request = mvc.post().uri(uri).param("body", body).param("started", started).param("website", website)
			.with(from(address));
		if (cookie != null) {
			request = request.cookie(cookie);
		}
		return request.exchange();
	}

	private String onlyCommenterName() {
		return jdbc.sql("select name from commenter").query(String.class).single();
	}

	private String onlyCommenterColour() {
		return jdbc.sql("select colour from commenter").query(String.class).single();
	}

	private long onlyCommentId() {
		return jdbc.sql("select id from comment").query(Long.class).single();
	}

	private long count() {
		return jdbc.sql("select count(*) from comment").query(Long.class).single();
	}

	private static RequestPostProcessor owner() {
		return user("owner").roles("OWNER");
	}

	private static RequestPostProcessor from(String address) {
		return request -> {
			request.setRemoteAddr(address);
			return request;
		};
	}

}
