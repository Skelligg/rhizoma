package rhizoma.images;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import rhizoma.images.ImageProcessor.Processed;
import rhizoma.images.ImageProcessor.Refused;

/** Storing, listing and deleting uploaded images. */
@Service
@EnableConfigurationProperties(ImageProperties.class)
class Images {

	/** File names are random, so they cannot be guessed and never collide. */
	static final Pattern FILE_NAME = Pattern.compile("[0-9a-f]{16}\\.(jpg|png)");

	/** An uploaded image as the owner's page lists it. */
	record StoredImage(String fileName, String originalName, int width, int height, Instant createdAt) {

		public String markdown() {
			return "![](/images/" + fileName + ")";
		}

	}

	private final JdbcClient jdbc;

	private final Path directory;

	private final SecureRandom random = new SecureRandom();

	Images(JdbcClient jdbc, ImageProperties properties) {
		this.jdbc = jdbc;
		this.directory = properties.directory();
	}

	/** A stored image, and whether this upload stored it or it was there already. */
	record Stored(StoredImage image, boolean created) {
	}

	@Transactional
	StoredImage store(String originalName, byte[] upload) throws Refused {
		return storeOnce(originalName, upload).image();
	}

	/** Stores an upload, or gives back the image stored earlier from the very same file. */
	@Transactional
	Stored storeOnce(String originalName, byte[] upload) throws Refused {
		String fingerprint = sha256(upload);
		Optional<StoredImage> earlier = jdbc
			.sql("select file_name, original_name, width, height, created_at from image where upload_sha256 = ?")
			.param(fingerprint)
			.query((rs, n) -> new StoredImage(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4),
					rs.getTimestamp(5).toInstant()))
			.optional();
		if (earlier.isPresent() && file(earlier.get().fileName()).isPresent()) {
			return new Stored(earlier.get(), false);
		}
		earlier.ifPresent(gone -> jdbc.sql("delete from image where file_name = ?").param(gone.fileName()).update());
		Processed image = ImageProcessor.process(upload);
		byte[] name = new byte[8];
		random.nextBytes(name);
		String fileName = HexFormat.of().formatHex(name) + "." + image.extension();
		try {
			Files.createDirectories(directory);
			Files.write(directory.resolve(fileName), image.bytes());
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not store an image", ex);
		}
		String original = originalName == null || originalName.isBlank() ? "image" : originalName;
		jdbc.sql("insert into image (file_name, original_name, width, height, upload_sha256) values (?, ?, ?, ?, ?)")
			.params(fileName, original, image.width(), image.height(), fingerprint)
			.update();
		return new Stored(new StoredImage(fileName, original, image.width(), image.height(), Instant.now()), true);
	}

	private static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	List<StoredImage> all() {
		return jdbc.sql("select file_name, original_name, width, height, created_at from image order by id desc")
			.query((rs, n) -> new StoredImage(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4),
					rs.getTimestamp(5).toInstant()))
			.list();
	}

	/** The file of a stored image, if there is one by that name. */
	Optional<Path> file(String fileName) {
		if (!FILE_NAME.matcher(fileName).matches()) {
			return Optional.empty();
		}
		boolean known = jdbc.sql("select count(*) from image where file_name = ?")
			.param(fileName)
			.query(Long.class)
			.single() > 0;
		Path file = directory.resolve(fileName);
		return known && Files.isRegularFile(file) ? Optional.of(file) : Optional.empty();
	}

	@Transactional
	boolean delete(String fileName) {
		if (!FILE_NAME.matcher(fileName).matches()) {
			return false;
		}
		int rows = jdbc.sql("delete from image where file_name = ?").param(fileName).update();
		try {
			Files.deleteIfExists(directory.resolve(fileName));
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not delete an image", ex);
		}
		return rows > 0;
	}

}
