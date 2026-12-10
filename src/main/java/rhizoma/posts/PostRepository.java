package rhizoma.posts;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.repository.Repository;

interface PostRepository extends Repository<Post, Long> {

	List<Post> findByPublishedAtLessThanEqualOrderByPublishedAtDesc(Instant moment);

	Optional<Post> findBySlugAndPublishedAtLessThanEqual(String slug, Instant moment);

}
