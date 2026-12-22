package rhizoma.posts;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/** A post's date is the day in Belgium, where the site is run, not the day in UTC. */
class PublishedPostTests {

	@Test
	void postPublishedJustAfterMidnightInWinterShowsThatDay() {
		// 23:30 UTC on 4 March is 00:30 on 5 March in Brussels.
		PublishedPost post = post(Instant.parse("2026-03-04T23:30:00Z"));

		assertThat(post.displayDate()).isEqualTo("5 March 2026");
		assertThat(post.isoDate()).isEqualTo("2026-03-05");
	}

	@Test
	void postPublishedJustAfterMidnightInSummerShowsThatDay() {
		// 22:30 UTC on 4 July is 00:30 on 5 July in Brussels.
		assertThat(post(Instant.parse("2026-07-04T22:30:00Z")).displayDate()).isEqualTo("5 July 2026");
	}

	private static PublishedPost post(Instant publishedAt) {
		return new PublishedPost(1, "a", "A", "", publishedAt, "", null);
	}

}
