package rhizoma.images;

import org.springframework.stereotype.Service;

import rhizoma.images.ImageProcessor.Refused;

/** What other sections may do with images: store an upload, as the images page does. */
@Service
public class ImageStore {

	/** An upload that is not an image the site takes, with the reason in plain words. */
	public static final class NotAnImage extends Exception {

		NotAnImage(String message) {
			super(message);
		}

	}

	private final Images images;

	ImageStore(Images images) {
		this.images = images;
	}

	/**
	 * Resizes the upload, removes its metadata and stores it.
	 *
	 * @return the image's address on this site, such as {@code /images/3f2a9c0b1d4e5f60.jpg}
	 */
	public String store(String originalName, byte[] upload) throws NotAnImage {
		try {
			return "/images/" + images.store(originalName, upload).fileName();
		}
		catch (Refused refused) {
			throw new NotAnImage(refused.getMessage());
		}
	}

}
