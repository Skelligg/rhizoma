package rhizoma.comments;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Component;

/**
 * Counts comments per address, in memory only, so one address cannot send dozens an hour.
 * Addresses are never stored: they are forgotten as their window passes, and on restart.
 */
@Component
class CommentLimits {

	private final Map<String, Deque<Instant>> sent = new ConcurrentHashMap<>();

	private final AtomicInteger calls = new AtomicInteger();

	private final CommentProperties properties;

	private final Clock clock;

	CommentLimits(CommentProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
	}

	/** Records a comment from the address, or returns false if it has sent too many. */
	boolean tryRecord(String address) {
		if (calls.incrementAndGet() % 200 == 0) {
			tidy();
		}
		Deque<Instant> times = sent.computeIfAbsent(address, a -> new ArrayDeque<>());
		synchronized (times) {
			Instant cutoff = clock.instant().minus(properties.window());
			while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
				times.removeFirst();
			}
			if (times.size() >= properties.perAddress()) {
				return false;
			}
			times.addLast(clock.instant());
			return true;
		}
	}

	/** Drops addresses whose window has passed. Runs every so often, so the map stays small. */
	void tidy() {
		Instant cutoff = clock.instant().minus(properties.window());
		sent.entrySet().removeIf(entry -> {
			synchronized (entry.getValue()) {
				return entry.getValue().isEmpty() || entry.getValue().peekLast().isBefore(cutoff);
			}
		});
	}

	void forgetAll() {
		sent.clear();
	}

}
