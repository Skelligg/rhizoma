package rhizoma.views;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import rhizoma.TestcontainersConfiguration;
import rhizoma.posts.PostFixtures;

/**
 * The site counts how often the front page and each post are opened, per day, and nothing about
 * who opened them. Only the owner sees the numbers. The page cache is on, as on the server, so
 * these tests also show that pages answered from memory are counted.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "rhizoma.page-cache.seconds=60")
class ViewCountTests {

	private static final String BROWSER = "Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ViewCounts counts;

	@BeforeEach
	void aPost() {
		empty();
		PostFixtures.published(jdbc, "on-seams", "On seams", "a", Instant.parse("2026-03-05T10:00:00Z"));
	}

	@AfterEach
	void empty() {
		counts.save();
		jdbc.sql("delete from page_view").update();
		jdbc.sql("delete from post").update();
	}

	// Counting

	@Test
	void everyOpeningOfAPostIsCountedAlsoFromTheCache() {
		open("/posts/on-seams");
		open("/posts/on-seams");
		open("/posts/on-seams");

		assertThat(views("on-seams")).isEqualTo(3);
	}

	@Test
	void theFrontPageIsCountedOnItsOwn() {
		open("/");
		open("/");
		open("/posts/on-seams");

		counts.save();
		assertThat(jdbc.sql("select views from page_view where post_id is null").query(Long.class).single()).isEqualTo(2);
		assertThat(views("on-seams")).isEqualTo(1);
	}

	@Test
	void savingTwiceAddsToTheSameDay() {
		open("/posts/on-seams");
		counts.save();
		open("/posts/on-seams");
		counts.save();

		assertThat(jdbc.sql("select count(*) from page_view").query(Long.class).single()).isOne();
		assertThat(views("on-seams")).isEqualTo(2);
	}

	@Test
	void nothingAboutTheReaderIsStored() {
		assertThat(jdbc.sql("select column_name from information_schema.columns where table_name = 'page_view'")
			.query(String.class)
			.list()).containsExactlyInAnyOrder("day", "post_id", "views");
	}

	@Test
	void readingStillSetsNoCookie() {
		assertThat(mvc.get().uri("/posts/on-seams").header("User-Agent", BROWSER)).hasStatusOk()
			.doesNotContainHeader("Set-Cookie");
	}

	// What is left out

	@Test
	void theOwnersOwnVisitsAreNotCounted() {
		assertThat(mvc.get().uri("/posts/on-seams").header("User-Agent", BROWSER).cookie(new Cookie("SESSION", "x"))
			.with(owner())).hasStatusOk();

		assertThat(all()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
			"Mozilla/5.0 (compatible; bingbot/2.0)", "facebookexternalhit/1.1", "WhatsApp/2.23", "curl/8.7.1",
			"Mozilla/5.0 (X11; Linux x86_64) HeadlessChrome/140.0", "" })
	void botsAreNotCounted(String program) {
		mvc.get().uri("/posts/on-seams").header("User-Agent", program).exchange();

		assertThat(all()).isZero();
	}

	@Test
	void programsThatDoNotSayWhatTheyAreAreNotCounted() {
		mvc.get().uri("/posts/on-seams").exchange();

		assertThat(all()).isZero();
	}

	@Test
	void pagesABrowserFetchesAheadAreNotCounted() {
		mvc.get().uri("/posts/on-seams").header("User-Agent", BROWSER).header("Sec-Purpose", "prefetch").exchange();

		assertThat(all()).isZero();
	}

	@Test
	void thePageTheCommentScriptFetchesBeforeOpeningItIsNotCounted() {
		mvc.get().uri("/posts/on-seams").header("User-Agent", BROWSER).header("X-Requested-With", "fetch").exchange();

		assertThat(all()).isZero();
	}

	@Test
	void pagesThatDoNotExistAndOtherPagesAreNotCounted() {
		PostFixtures.draft(jdbc, "unfinished", "Unfinished", "a");
		open("/posts/nothing");
		open("/posts/unfinished");
		open("/privacy");
		open("/feed.xml");

		assertThat(all()).isZero();
	}

	// Showing

	@Test
	void outsiderCannotSeeTheNumbers() {
		assertThat(mvc.get().uri("/write/views")).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
	}

	@Test
	void outsiderDoesNotSeeNumbersOnThePost() {
		open("/posts/on-seams");
		counts.save();

		assertThat(mvc.get().uri("/posts/on-seams")).bodyText().doesNotContain("views");
	}

	@Test
	void ownerSeesTheNumbersIncludingTheLatest() {
		LocalDate today = LocalDate.now(ZoneId.of("Europe/Brussels"));
		stored(today.minusDays(6), 10);
		stored(today.minusDays(7), 100);
		stored(today.minusDays(29), 1000);
		stored(today.minusDays(30), 10000);
		open("/posts/on-seams");

		assertThat(counts.table()).filteredOn(row -> "on-seams".equals(row.slug()))
			.containsExactly(new ViewCounts.Row("on-seams", "On seams", 1, 11, 1111, 11111));
		assertThat(mvc.get().uri("/write/views").with(owner())).hasStatusOk()
			.bodyText()
			.contains("Front page", "On seams", "<td>11111</td>");
	}

	@Test
	void aPostNobodyOpenedIsListedWithZero() {
		assertThat(counts.table()).containsExactly(new ViewCounts.Row(null, "Front page", 0, 0, 0, 0),
				new ViewCounts.Row("on-seams", "On seams", 0, 0, 0, 0));
	}

	@Test
	void theDeskLinksToTheNumbers() {
		assertThat(mvc.get().uri("/write").with(owner())).bodyText().contains("href=\"/write/views\"");
	}

	@Test
	void deletingAPostDeletesItsNumbers() {
		open("/posts/on-seams");
		counts.save();

		jdbc.sql("delete from post").update();

		assertThat(all()).isZero();
	}

	private void open(String uri) {
		mvc.get().uri(uri).header("User-Agent", BROWSER).exchange();
	}

	private void stored(LocalDate day, long views) {
		jdbc.sql("insert into page_view (day, post_id, views) select ?, id, ? from post where slug = 'on-seams'")
			.params(day, views)
			.update();
	}

	private long views(String slug) {
		counts.save();
		return jdbc.sql("select coalesce(sum(views), 0) from page_view join post on post.id = post_id where slug = ?")
			.param(slug)
			.query(Long.class)
			.single();
	}

	private long all() {
		counts.save();
		return jdbc.sql("select coalesce(sum(views), 0) from page_view").query(Long.class).single();
	}

	private static RequestPostProcessor owner() {
		return user("owner").roles("OWNER");
	}

}
