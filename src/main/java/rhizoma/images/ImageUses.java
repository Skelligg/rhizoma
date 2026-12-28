package rhizoma.images;

import java.util.List;
import java.util.Map;

/**
 * Where images are used. The section that holds the writing answers this, so that images need to
 * know nothing about posts.
 */
public interface ImageUses {

	/**
	 * A post that shows an image.
	 *
	 * @param title the post's title
	 * @param editAddress the page where the owner edits it
	 * @param draft whether only the owner can see the post
	 */
	record Use(String title, String editAddress, boolean draft) {
	}

	/** The posts that show each image, by the image's file name. Images no post shows are left out. */
	Map<String, List<Use>> byFileName();

}
