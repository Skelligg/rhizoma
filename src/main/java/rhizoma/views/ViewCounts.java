package rhizoma.views;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.annotation.PreDestroy;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The numbers. Views are added up in memory and saved once a minute, so a crowd of readers does
 * not cost a database write each. If the application crashes, at most that minute is lost.
 */
@Component
class ViewCounts {

	/** A day starts and ends as it does in Belgium, where the site is run. */
	private static final ZoneId BELGIUM = ZoneId.of("Europe/Brussels");

	/** A page on a day. An empty slug is the front page. */
	private record Page(LocalDate day, String slug) {
	}

	/** One line of the owner's table. The front page has no slug. */
	record Row(String slug, String title, long today, long week, long month, long total) {
	}

	private final Map<Page, Long> waiting = new ConcurrentHashMap<>();

	private final JdbcClient jdbc;

	private final Clock clock;

	ViewCounts(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	void addFrontPage() {
		add("");
	}

	void addPost(String slug) {
		add(slug);
	}

	private void add(String slug) {
		waiting.merge(new Page(today(), slug), 1L, Long::sum);
	}

	/** Moves the views added up in memory to the database. */
	@PreDestroy
	synchronized void save() {
		for (Page page : waiting.keySet()) {
			Long views = waiting.remove(page);
			if (views == null) {
				continue;
			}
			try {
				save(page, views);
			}
			catch (RuntimeException ex) {
				// Kept for the next try.
				waiting.merge(page, views, Long::sum);
				throw ex;
			}
		}
	}

	private void save(Page page, long views) {
		String conflict = " on conflict (day, post_id) do update set views = page_view.views + excluded.views";
		if (page.slug().isEmpty()) {
			jdbc.sql("insert into page_view (day, post_id, views) values (?, null, ?)" + conflict)
				.params(page.day(), views)
				.update();
		}
		else {
			jdbc.sql("insert into page_view (day, post_id, views) select ?, id, ? from post where slug = ?" + conflict)
				.params(page.day(), views, page.slug())
				.update();
		}
	}

	/** The front page, then every post that is public or was once opened, newest first. */
	List<Row> table() {
		save();
		LocalDate today = today();
		return jdbc.sql("""
				select p.slug, coalesce(p.title, 'Front page') as title,
				       coalesce(sum(v.views) filter (where v.day = :today), 0) as today,
				       coalesce(sum(v.views) filter (where v.day > :weekAgo), 0) as week,
				       coalesce(sum(v.views) filter (where v.day > :monthAgo), 0) as month,
				       coalesce(sum(v.views), 0) as total
				from (select id, slug, title, published_at from post union all select null, null, null, null) p
				left join page_view v on v.post_id is not distinct from p.id
				where p.id is null or p.published_at is not null or v.views is not null
				group by p.id, p.slug, p.title, p.published_at
				order by p.id is not null, p.published_at desc nulls last, p.id desc
				""")
			.param("today", today)
			.param("weekAgo", today.minusDays(7))
			.param("monthAgo", today.minusDays(30))
			.query((rs, n) -> new Row(rs.getString("slug"), rs.getString("title"), rs.getLong("today"),
					rs.getLong("week"), rs.getLong("month"), rs.getLong("total")))
			.list();
	}

	private LocalDate today() {
		return LocalDate.ofInstant(clock.instant(), BELGIUM);
	}

	/** Saves once a minute. Switched off in tests, which save by hand. */
	@Component
	@EnableScheduling
	@ConditionalOnProperty(name = "rhizoma.views.scheduled", havingValue = "true", matchIfMissing = true)
	static class Timer {

		private final ViewCounts counts;

		Timer(ViewCounts counts) {
			this.counts = counts;
		}

		@Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
		void run() {
			counts.save();
		}

	}

}
