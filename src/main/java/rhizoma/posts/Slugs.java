package rhizoma.posts;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** The address name of a post, as in {@code /posts/on-seams}. */
final class Slugs {

	static final Pattern VALID = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

	private Slugs() {
	}

	/** Small letters, digits and single hyphens, made from a title. Accents become plain letters. */
	static String fromTitle(String title) {
		String plain = Normalizer.normalize(title, Normalizer.Form.NFKD).replaceAll("\\p{M}", "");
		String slug = plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
		if (slug.length() > 80) {
			slug = slug.substring(0, 80).replaceAll("-+$", "");
		}
		return slug.isEmpty() ? "post" : slug;
	}

	static boolean isValid(String slug) {
		return slug.length() <= 120 && VALID.matcher(slug).matches();
	}

}
