package rhizoma.comments;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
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

	/**
	 * Counts a comment, unless the address has used up its number. Checking and counting are one
	 * step, so comments sent at the same moment cannot all pass.
	 *
	 * @return whether the address may send the comment
	 */
	boolean tryRecord(String address) {
		if (calls.incrementAndGet() % 200 == 0) {
			tidy();
		}
		var allowed = new AtomicBoolean();
		sent.compute(address, (a, known) -> {
			Deque<Instant> times = known == null ? new ArrayDeque<>() : known;
			dropOld(times);
			if (times.size() < properties.perAddress()) {
				times.addLast(clock.instant());
				allowed.set(true);
			}
			return times;
		});
		return allowed.get();
	}

	/** Takes back one count, for a comment that was refused after all. */
	void giveBack(String address) {
		sent.computeIfPresent(address, (a, times) -> {
			times.pollLast();
			return times.isEmpty() ? null : times;
		});
	}

	private void dropOld(Deque<Instant> times) {
		Instant cutoff = clock.instant().minus(properties.window());
		while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
			times.removeFirst();
		}
	}

	/** Drops addresses whose window has passed. Runs every so often, so the map stays small. */
	private void tidy() {
		for (String address : sent.keySet()) {
			sent.computeIfPresent(address, (a, times) -> {
				dropOld(times);
				return times.isEmpty() ? null : times;
			});
		}
	}

	void forgetAll() {
		sent.clear();
	}

}
