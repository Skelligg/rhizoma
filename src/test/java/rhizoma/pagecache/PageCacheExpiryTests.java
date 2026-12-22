package rhizoma.pagecache;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** A kept page is built again once its time is up, so a post set to appear later does appear. */
class PageCacheExpiryTests {

	Instant now = Instant.parse("2026-03-05T10:00:00Z");

	final Clock clock = new Clock() {
		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public java.time.ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}
	};

	final AtomicInteger builds = new AtomicInteger();

	final PageCache cache = new PageCache(Duration.ofSeconds(60), clock);

	@Test
	void keptPageIsBuiltAgainAfterItsTime() throws Exception {
		assertThat(get()).isEqualTo("build 1");
		now = now.plusSeconds(59);
		assertThat(get()).isEqualTo("build 1");
		now = now.plusSeconds(2);
		assertThat(get()).isEqualTo("build 2");
	}

	@Test
	void zeroSecondsKeepsNothing() throws Exception {
		var off = new PageCache(Duration.ZERO, clock);

		assertThat(get(off)).isEqualTo("build 1");
		assertThat(get(off)).isEqualTo("build 2");
	}

	private String get() throws Exception {
		return get(cache);
	}

	private String get(PageCache filter) throws Exception {
		var request = new MockHttpServletRequest("GET", "/");
		var response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain(new HttpServlet() {
			@Override
			protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
				resp.setContentType("text/html;charset=UTF-8");
				resp.getWriter().write("build " + builds.incrementAndGet());
			}
		}));
		return response.getContentAsString();
	}

}
