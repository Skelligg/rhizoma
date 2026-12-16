package rhizoma.posts;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface PostRepository extends Repository<Post, Long> {

	List<Post> findByPublishedAtLessThanEqualOrderByPublishedAtDesc(Instant moment);

	Optional<Post> findBySlugAndPublishedAtLessThanEqual(String slug, Instant moment);

	/** The post published just before the given moment. */
	Optional<Post> findFirstByPublishedAtLessThanOrderByPublishedAtDesc(Instant moment);

	/** The post published just after {@code after}, if it is already public at {@code now}. */
	Optional<Post> findFirstByPublishedAtGreaterThanAndPublishedAtLessThanEqualOrderByPublishedAtAsc(Instant after,
			Instant now);

	Post save(Post post);

	void delete(Post post);

	Optional<Post> findById(Long id);

	boolean existsBySlug(String slug);

	boolean existsBySlugAndIdNot(String slug, Long id);

	/** Every post for the owner's list: drafts first, then the newest. */
	@Query("select p from Post p order by p.publishedAt desc nulls first, p.id desc")
	List<Post> findAllForOwner();

	@Query(value = "select slug from post where published_at <= :now order by random() limit 1", nativeQuery = true)
	Optional<String> findRandomPublishedSlug(Instant now);

}
