package rhizoma.images;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class ImageProcessorTests {

	@Test
	void imageWithTooManyPixelsIsRefused() throws Exception {
		// Black and white, so the file is small although it has just over 60 million pixels.
		var out = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(10_000, 6_001, BufferedImage.TYPE_BYTE_BINARY), "png", out);

		assertThatThrownBy(() -> ImageProcessor.process(out.toByteArray())).isInstanceOf(ImageProcessor.Refused.class)
			.hasMessageContaining("too large");
	}

}
