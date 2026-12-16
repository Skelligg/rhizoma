package rhizoma.images;

import java.nio.file.Path;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param directory where image files are kept on the server's disk */
@Validated
@ConfigurationProperties("rhizoma.images")
record ImageProperties(@NotNull Path directory) {
}
