package rhizoma.subscribers;

import java.net.URI;
import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings for email to subscribers.
 *
 * @param siteUrl the address links in emails start with, for example https://rhizoma.eu
 * @param mailFrom the sender, for example {@code rhizoma <hello@rhizoma.eu>}
 * @param perAddress how many sign-ups one address may send within the window (anti-abuse, kept private)
 * @param window how long sign-ups from an address are counted (anti-abuse, kept private)
 */
@Validated
@ConfigurationProperties("rhizoma")
record SubscriberProperties(@NotNull URI siteUrl, @NotNull Mail mail, @NotNull Subscribers subscribers) {

	record Mail(@NotBlank String from) {
	}

	record Subscribers(@Positive int perAddress, @NotNull Duration window) {
	}

	String link(String path) {
		String base = siteUrl.toString();
		return (base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + path;
	}

}
