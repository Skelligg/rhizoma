package rhizoma.subscribers;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Component;

/**
 * Counts sign-ups per address, in memory only, so no one can use the form to send
 * confirmation emails to many strangers. Addresses are forgotten as their window passes.
 */
@Component
class SubscribeLimits {

	private final Map<String, Deque<Instant>> sent = new ConcurrentHashMap<>();

	private final AtomicInteger calls = new AtomicInteger();

	private final SubscriberProperties properties;

	private final Clock clock;

	SubscribeLimits(SubscriberProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
	}

	boolean tryRecord(String address) {
		Instant cutoff = clock.instant().minus(properties.subscribers().window());
		if (calls.incrementAndGet() % 200 == 0) {
			sent.entrySet().removeIf(entry -> {
				synchronized (entry.getValue()) {
					return entry.getValue().isEmpty() || entry.getValue().peekLast().isBefore(cutoff);
				}
			});
		}
		Deque<Instant> times = sent.computeIfAbsent(address, a -> new ArrayDeque<>());
		synchronized (times) {
			while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
				times.removeFirst();
			}
			if (times.size() >= properties.subscribers().perAddress()) {
				return false;
			}
			times.addLast(clock.instant());
			return true;
		}
	}

	void forgetAll() {
		sent.clear();
	}

}
