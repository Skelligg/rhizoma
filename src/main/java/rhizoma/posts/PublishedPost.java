package rhizoma.posts;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * A post as readers see it.
 *
 * @param id the post's number in the database, for other sections that refer to a post
 * @param bodyHtml the body, already turned into safe HTML
 * @param summary the opening words as plain text, for link previews
 * @param image the address of the first picture on this site, or {@code null} when there is none
 */
public record PublishedPost(long id, String slug, String title, String bodyHtml, Instant publishedAt, String summary,
		String image) {

	/** Dates are the day in Belgium, where the site is run. */
	private static final ZoneId BELGIUM = ZoneId.of("Europe/Brussels");

	private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
		.withZone(BELGIUM);

	private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE.withZone(BELGIUM);

	/** The publish date as readers see it, for example "5 March 2026". */
	public String displayDate() {
		return DISPLAY_DATE.format(publishedAt);
	}

	/** The publish date for the {@code datetime} attribute, for example "2026-03-05". */
	public String isoDate() {
		return ISO_DATE.format(publishedAt);
	}

}
