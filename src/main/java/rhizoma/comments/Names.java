package rhizoma.comments;

import java.security.SecureRandom;
import java.util.List;

/**
 * Two-word names for commenters, from cloth and garden words, for example "linen heron".
 * The lists give a few thousand names; if they ever run short, a number is added.
 */
final class Names {

	static final List<String> FIRST = List.of("linen", "wool", "silk", "cotton", "tweed", "felt", "denim", "velvet",
			"canvas", "muslin", "satin", "serge", "twill", "jersey", "gauze", "crepe", "flannel", "poplin", "damask",
			"lace", "raw", "bias", "pleated", "quilted", "waxed", "faded", "indigo", "madder", "ochre", "rust", "moss",
			"ash", "umber", "saffron", "slate", "chalk", "ink", "pale", "quiet", "late", "early", "worn", "mended",
			"dyed", "darned", "stitched", "folded", "loose", "hidden", "soft", "dusk", "dawn", "salt", "amber",
			"cedar", "copper", "tin", "bone", "smoke", "paper");

	static final List<String> SECOND = List.of("heron", "moth", "wren", "finch", "crow", "hare", "fox", "owl",
			"swift", "lark", "newt", "beetle", "fern", "thistle", "nettle", "clover", "bramble", "ivy", "sorrel",
			"yarrow", "tansy", "teasel", "burdock", "hawthorn", "rowan", "alder", "willow", "birch", "hazel", "lichen",
			"acorn", "seed", "root", "spool", "bobbin", "needle", "thimble", "button", "hem", "seam", "dart", "gusset",
			"cuff", "collar", "pocket", "lining", "selvedge", "warp", "weft", "loom", "shuttle", "skein", "thread",
			"toile", "pin", "awl", "notch", "yoke", "pleat", "tuck");

	private static final SecureRandom RANDOM = new SecureRandom();

	private Names() {
	}

	static String random() {
		return FIRST.get(RANDOM.nextInt(FIRST.size())) + " " + SECOND.get(RANDOM.nextInt(SECOND.size()));
	}

	static String withNumber(String name) {
		return name + " " + (2 + RANDOM.nextInt(98));
	}

}
