package rhizoma.pagecache;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class PageCacheConfiguration {

	/** How long a page is kept, in seconds: rhizoma.page-cache.seconds, 60 unless set. 0 keeps nothing. */
	@Bean
	PageCache pageCache(@Value("${rhizoma.page-cache.seconds:60}") long seconds, Clock clock) {
		return new PageCache(Duration.ofSeconds(seconds), clock);
	}

}
