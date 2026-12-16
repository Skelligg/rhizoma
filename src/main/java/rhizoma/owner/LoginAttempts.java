package rhizoma.owner;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

/**
 * Counts wrong passwords per address, in memory only. An address that sends too many within the
 * window cannot sign in until the window has passed, which makes guessing the password slow.
 * Addresses are forgotten as their window passes, and on restart.
 */
@Component
class LoginAttempts {

	private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

	private final AtomicInteger calls = new AtomicInteger();

	private final OwnerProperties properties;

	private final Clock clock;

	LoginAttempts(OwnerProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
	}

	boolean isBlocked(String address) {
		Deque<Instant> times = failures.get(address);
		if (times == null) {
			return false;
		}
		synchronized (times) {
			dropOld(times);
			if (times.isEmpty()) {
				failures.remove(address, times);
			}
			return times.size() >= properties.loginAttempts();
		}
	}

	@EventListener
	void onFailure(AbstractAuthenticationFailureEvent event) {
		String address = addressOf(event.getAuthentication().getDetails());
		if (address == null) {
			return;
		}
		if (calls.incrementAndGet() % 100 == 0) {
			tidy();
		}
		Deque<Instant> times = failures.computeIfAbsent(address, a -> new ArrayDeque<>());
		synchronized (times) {
			dropOld(times);
			times.addLast(clock.instant());
		}
	}

	@EventListener
	void onSuccess(AuthenticationSuccessEvent event) {
		String address = addressOf(event.getAuthentication().getDetails());
		if (address != null) {
			failures.remove(address);
		}
	}

	/** Drops addresses whose window has passed. Runs every so often, so the map stays small. */
	void tidy() {
		failures.entrySet().removeIf(entry -> {
			synchronized (entry.getValue()) {
				dropOld(entry.getValue());
				return entry.getValue().isEmpty();
			}
		});
	}

	/** How many addresses are being counted. */
	int tracked() {
		return failures.size();
	}

	private void dropOld(Deque<Instant> times) {
		Instant cutoff = clock.instant().minus(properties.loginWindow());
		while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
			times.removeFirst();
		}
	}

	private static String addressOf(Object details) {
		return details instanceof WebAuthenticationDetails web ? web.getRemoteAddress() : null;
	}

}
