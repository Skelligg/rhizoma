package rhizoma.images;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;

/**
 * Prepares an uploaded image for the site: turns a sideways phone photo upright, makes a large
 * image smaller, and writes it out afresh. Writing it afresh leaves out all metadata, such as
 * where the photo was taken and on what device.
 */
final class ImageProcessor {

	/** The longest side of a stored image, in pixels. */
	static final int LONGEST_SIDE = 2000;

	/** Images with more pixels than this are refused before they are decoded. */
	static final long MOST_PIXELS = 60_000_000L;

	private static final Set<String> FORMATS = Set.of("jpeg", "png", "gif");

	/** An image ready to store. */
	record Processed(byte[] bytes, String extension, String contentType, int width, int height) {
	}

	/** Why an upload cannot be used, in words for the owner. */
	static final class Refused extends Exception {

		Refused(String message) {
			super(message);
		}

	}

	private ImageProcessor() {
	}

	static Processed process(byte[] upload) throws Refused {
		BufferedImage image = upright(decode(upload), orientation(upload));
		image = smaller(image);
		boolean transparent = image.getColorModel().hasAlpha();
		try {
			return transparent ? new Processed(png(image), "png", "image/png", image.getWidth(), image.getHeight())
					: new Processed(jpeg(image), "jpg", "image/jpeg", image.getWidth(), image.getHeight());
		}
		catch (IOException ex) {
			throw new IllegalStateException("Could not write an image", ex);
		}
	}

	private static BufferedImage decode(byte[] upload) throws Refused {
		Refused notAnImage = new Refused("That file is not an image the site can use. Upload a JPEG, PNG or GIF.");
		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(upload))) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (input == null || !readers.hasNext()) {
				throw notAnImage;
			}
			ImageReader reader = readers.next();
			try {
				if (!FORMATS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
					throw notAnImage;
				}
				reader.setInput(input, true, true);
				if ((long) reader.getWidth(0) * reader.getHeight(0) > MOST_PIXELS) {
					throw new Refused("That image is too large. Make it smaller than 60 megapixels and upload it again.");
				}
				return reader.read(0);
			}
			finally {
				reader.dispose();
			}
		}
		catch (IOException | RuntimeException ex) {
			throw notAnImage;
		}
	}

	/** The Exif orientation (1 to 8), or 1 when the image has none or it cannot be read. */
	private static int orientation(byte[] upload) {
		try {
			Metadata metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(upload));
			ExifIFD0Directory exif = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
			if (exif != null && exif.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
				return exif.getInt(ExifIFD0Directory.TAG_ORIENTATION);
			}
		}
		catch (Exception ex) {
			// Unreadable metadata is ignored: the image is shown as stored.
		}
		return 1;
	}

	private static BufferedImage upright(BufferedImage image, int orientation) {
		if (orientation < 2 || orientation > 8) {
			return image;
		}
		int w = image.getWidth();
		int h = image.getHeight();
		boolean turned = orientation >= 5;
		AffineTransform t = new AffineTransform();
		switch (orientation) {
			case 2 -> { t.translate(w, 0); t.scale(-1, 1); }
			case 3 -> { t.translate(w, h); t.rotate(Math.PI); }
			case 4 -> { t.translate(0, h); t.scale(1, -1); }
			case 5 -> { t.rotate(-Math.PI / 2); t.scale(-1, 1); }
			case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }
			case 7 -> { t.scale(-1, 1); t.translate(-h, 0); t.translate(0, w); t.rotate(3 * Math.PI / 2); }
			case 8 -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); }
			default -> {
			}
		}
		BufferedImage result = blank(image, turned ? h : w, turned ? w : h);
		Graphics2D g = result.createGraphics();
		g.drawImage(image, t, null);
		g.dispose();
		return result;
	}

	private static BufferedImage smaller(BufferedImage image) {
		int w = image.getWidth();
		int h = image.getHeight();
		int longest = Math.max(w, h);
		if (longest <= LONGEST_SIDE) {
			return image;
		}
		double scale = (double) LONGEST_SIDE / longest;
		int nw = Math.max(1, (int) Math.round(w * scale));
		int nh = Math.max(1, (int) Math.round(h * scale));
		BufferedImage result = blank(image, nw, nh);
		Graphics2D g = result.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(image, 0, 0, nw, nh, null);
		g.dispose();
		return result;
	}

	private static BufferedImage blank(BufferedImage like, int width, int height) {
		int type = like.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
		return new BufferedImage(width, height, type);
	}

	private static byte[] jpeg(BufferedImage image) throws IOException {
		BufferedImage rgb = image;
		if (image.getType() != BufferedImage.TYPE_INT_RGB) {
			rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
			Graphics2D g = rgb.createGraphics();
			g.drawImage(image, 0, 0, null);
			g.dispose();
		}
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ImageWriteParam param = writer.getDefaultWriteParam();
		param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
		param.setCompressionQuality(0.85f);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
			writer.setOutput(stream);
			writer.write(null, new IIOImage(rgb, null, null), param);
		}
		finally {
			writer.dispose();
		}
		return out.toByteArray();
	}

	private static byte[] png(BufferedImage image) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
	}

}
