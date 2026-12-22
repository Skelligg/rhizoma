package rhizoma.comments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class CommentLimitsTests {

	@Test
	void anAddressMayCommentAgainOnceTheWindowHasPassed() {
		Instant start = Instant.parse("2026-12-16T10:00:00Z");
		Clock clock = mock(Clock.class);
		when(clock.instant()).thenReturn(start);
		var limits = new CommentLimits(new CommentProperties(1, Duration.ofHours(1), 3), clock);

		assertThat(limits.tryRecord("10.0.0.1")).isTrue();
		assertThat(limits.tryRecord("10.0.0.1")).isFalse();
		when(clock.instant()).thenReturn(start.plus(Duration.ofMinutes(61)));
		assertThat(limits.tryRecord("10.0.0.1")).isTrue();
	}

}
