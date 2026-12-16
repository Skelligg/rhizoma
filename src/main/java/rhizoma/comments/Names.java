package rhizoma.comments;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

/**
 * Names and colours for commenters, grown from the random number in their cookie.
 * <p>
 * A name is two made-up words and a digit, for example "zvarok pselyx 7". Each word opens on a hiss or a click
 * (s, z, x, k, q, p, t, v, or a dense cluster like dn, ps, skr), moves through a resonant middle,
 * and snaps shut on a hard ending. The colour is a hue from the whole wheel, darkened until it
 * reads clearly on white.
 */
final class Names {

	/** A name and a colour, as {@code #rrggbb}. */
	record Given(String name, String colour) {
	}

	/** The first eight are single letters; the rest are dense clusters. */
	static final List<String> ONSETS = List.of("s", "z", "x", "k", "q", "p", "t", "v", "sk", "st", "str", "skr", "sv",
			"zv", "zd", "zr", "ks", "kr", "kv", "ps", "pr", "dn", "dr", "tv", "vr");

	/** The first six are plain vowels; the rest are glides. */
	static final List<String> VOWELS = List.of("a", "o", "e", "y", "u", "i", "ya", "yo", "eu");

	/** The first eight are single letters; the rest are dense. */
	static final List<String> MIDDLES = List.of("n", "m", "l", "r", "v", "z", "s", "d", "dn", "sk", "st", "rz", "ln",
			"vn");

	/** The first seven are single letters. */
	static final List<String> CODAS = List.of("k", "q", "x", "t", "p", "z", "v", "kt", "st", "sk");

	/** Pieces that would read as a slur or an insult. A word containing one is grown again. */
	static final List<String> BLOCKED = List.of("nig", "nazi", "fag", "kike", "rape", "slut", "pizd", "suk", "kurv",
			"pidor", "jew", "spic");

	private static final double READABLE = 4.5;

	private Names() {
	}

	/**
	 * The name and colour for a seed. The same seed and attempt always give the same result; a
	 * later attempt gives another, for when a name is already taken.
	 */
	static Given forSeed(String seed, int attempt) {
		SplittableRandom random = new SplittableRandom(seedNumber(seed + ":" + attempt));
		String words = word(random) + " " + word(random);
		String colour = colour(random);
		return new Given(words + " " + random.nextInt(10), colour);
	}

	/**
	 * One word. To keep it sayable, a dense opening is followed by a light middle, a dense middle
	 * by a single hard ending, and the glides (ya, yo, eu) appear only in the first syllable.
	 */
	private static String word(SplittableRandom random) {
		while (true) {
			String onset = random.nextInt(3) == 0 ? pick(random, ONSETS.subList(0, 8)) : pick(random, ONSETS);
			StringBuilder word = new StringBuilder(onset).append(pick(random, VOWELS));
			boolean denseMiddle = false;
			if (random.nextInt(4) > 0) {
				String middle = pick(random, onset.length() > 1 ? MIDDLES.subList(0, 8) : MIDDLES);
				denseMiddle = middle.length() > 1;
				word.append(middle).append(pick(random, VOWELS.subList(0, 6)));
			}
			word.append(pick(random, denseMiddle ? CODAS.subList(0, 7) : CODAS));
			String made = word.toString();
			if (made.length() <= 12 && BLOCKED.stream().noneMatch(made::contains)) {
				return made;
			}
		}
	}

	/** A hue from anywhere on the wheel, at a strong saturation, darkened until readable on white. */
	private static String colour(SplittableRandom random) {
		double hue = random.nextInt(360);
		double saturation = 0.55 + random.nextInt(31) / 100.0;
		for (double lightness = 0.48;; lightness -= 0.01) {
			String colour = hsl(hue, saturation, lightness);
			if (contrastWithWhite(colour) >= READABLE) {
				return colour;
			}
		}
	}

	/** The contrast ratio of a {@code #rrggbb} colour against white, as WCAG defines it. */
	static double contrastWithWhite(String colour) {
		int rgb = Integer.parseInt(colour.substring(1), 16);
		double luminance = 0.2126 * channel(rgb >> 16) + 0.7152 * channel(rgb >> 8) + 0.0722 * channel(rgb);
		return 1.05 / (luminance + 0.05);
	}

	private static double channel(int value) {
		double c = (value & 0xff) / 255.0;
		return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
	}

	private static String hsl(double hue, double saturation, double lightness) {
		double chroma = (1 - Math.abs(2 * lightness - 1)) * saturation;
		double x = chroma * (1 - Math.abs((hue / 60) % 2 - 1));
		double m = lightness - chroma / 2;
		double[] rgb = switch ((int) (hue / 60)) {
			case 0 -> new double[] { chroma, x, 0 };
			case 1 -> new double[] { x, chroma, 0 };
			case 2 -> new double[] { 0, chroma, x };
			case 3 -> new double[] { 0, x, chroma };
			case 4 -> new double[] { x, 0, chroma };
			default -> new double[] { chroma, 0, x };
		};
		return String.format(Locale.ROOT, "#%02x%02x%02x", round(rgb[0] + m), round(rgb[1] + m), round(rgb[2] + m));
	}

	private static int round(double value) {
		return (int) Math.round(Math.max(0, Math.min(1, value)) * 255);
	}

	private static String pick(SplittableRandom random, List<String> from) {
		return from.get(random.nextInt(from.size()));
	}

	private static long seedNumber(String seed) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
			return ByteBuffer.wrap(digest).getLong();
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
