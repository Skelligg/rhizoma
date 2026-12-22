package rhizoma.images;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

/** Small images made in memory for tests, some with metadata a phone would add. */
final class TestImages {

	private TestImages() {
	}

	static byte[] jpeg(int width, int height) {
		return encode(width, height, "jpg", BufferedImage.TYPE_INT_RGB);
	}

	static byte[] png(int width, int height) {
		return encode(width, height, "png", BufferedImage.TYPE_INT_ARGB);
	}

	/**
	 * A JPEG with an Exif block holding an orientation and a line of text standing in for a
	 * location. Orientation 6 means "turn 90 degrees clockwise to show it upright".
	 */
	static byte[] jpegWithExif(int width, int height, int orientation, String secret) {
		byte[] plain = jpeg(width, height);
		byte[] text = secret.getBytes(StandardCharsets.US_ASCII);
		ByteArrayOutputStream tiff = new ByteArrayOutputStream();
		// Big-endian TIFF header, then one directory with two entries: orientation and a description.
		write(tiff, 'M', 'M', 0, 42, 0, 0, 0, 8);
		write(tiff, 0, 2);
		write(tiff, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation, 0, 0);
		int textOffset = 8 + 2 + 12 * 2 + 4;
		write(tiff, 0x01, 0x0E, 0, 2, 0, 0, (text.length + 1) >> 8, (text.length + 1) & 0xFF, 0, 0, textOffset >> 8,
				textOffset & 0xFF);
		write(tiff, 0, 0, 0, 0);
		tiff.writeBytes(text);
		tiff.write(0);
		byte[] exif = tiff.toByteArray();
		int length = 2 + 6 + exif.length;
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(plain, 0, 2);
		write(out, 0xFF, 0xE1, length >> 8, length & 0xFF);
		out.writeBytes("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
		out.writeBytes(exif);
		out.write(plain, 2, plain.length - 2);
		return out.toByteArray();
	}

	private static void write(ByteArrayOutputStream out, int... bytes) {
		for (int b : bytes) {
			out.write(b);
		}
	}

	private static byte[] encode(int width, int height, String format, int type) {
		BufferedImage image = new BufferedImage(width, height, type);
		Graphics2D g = image.createGraphics();
		g.setColor(Color.DARK_GRAY);
		g.fillRect(0, 0, width, height);
		g.setColor(Color.ORANGE);
		g.fillRect(0, 0, width / 2, height / 2);
		g.dispose();
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, format, out);
			return out.toByteArray();
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
