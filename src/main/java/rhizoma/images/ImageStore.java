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
	 * A stored image.
	 *
	 * @param address its address on this site, such as {@code /images/3f2a9c0b1d4e5f60.jpg}
	 * @param created whether this call stored it, rather than finding the same file stored before
	 */
	public record Stored(String address, boolean created) {
	}

	/**
	 * Resizes the upload, removes its metadata and stores it. The very same file uploaded again
	 * gives back the image stored the first time.
	 */
	public Stored store(String originalName, byte[] upload) throws NotAnImage {
		try {
			Images.Stored stored = images.storeOnce(originalName, upload);
			return new Stored("/images/" + stored.image().fileName(), stored.created());
		}
		catch (Refused refused) {
			throw new NotAnImage(refused.getMessage());
		}
	}

	/** Deletes an image this section stored, by its address. */
	public void delete(String address) {
		if (address.startsWith("/images/")) {
			images.delete(address.substring("/images/".length()));
		}
	}

}
