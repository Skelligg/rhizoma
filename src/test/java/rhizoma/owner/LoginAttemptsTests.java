package rhizoma.owner;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

/** Wrong passwords are counted per address in memory, and forgotten once their window passes. */
class LoginAttemptsTests {

	private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-16T10:00:00Z"));

	private final Clock clock = new Clock() {

		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now.get();
		}

	};

	private final LoginAttempts attempts = new LoginAttempts(
			new OwnerProperties("owner", "a-long-test-password", 3, Duration.ofMinutes(15)), clock);

	@Test
	void addressesThatNeverComeBackAreForgotten() {
		for (int i = 0; i < 50; i++) {
			fail("10.0.0." + i);
		}
		assertThat(attempts.tracked()).isEqualTo(50);

		now.set(now.get().plus(Duration.ofMinutes(16)));
		attempts.tidy();

		assertThat(attempts.tracked()).isZero();
	}

	@Test
	void manyFailuresTidyOnTheirOwn() {
		for (int i = 0; i < 50; i++) {
			fail("10.0.0." + i);
		}
		now.set(now.get().plus(Duration.ofMinutes(16)));

		for (int i = 0; i < 200; i++) {
			fail("10.1.0.1");
		}

		assertThat(attempts.tracked()).isOne();
	}

	private void fail(String address) {
		var request = new org.springframework.mock.web.MockHttpServletRequest();
		request.setRemoteAddr(address);
		var authentication = new UsernamePasswordAuthenticationToken("owner", "wrong");
		authentication.setDetails(new WebAuthenticationDetails(request));
		attempts.onFailure(new AuthenticationFailureBadCredentialsEvent(authentication, new BadCredentialsException("wrong")));
	}

}
