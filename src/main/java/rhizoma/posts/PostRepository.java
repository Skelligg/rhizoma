package rhizoma.posts;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface PostRepository extends Repository<Post, Long> {

	List<Post> findByPublishedAtLessThanEqualOrderByPublishedAtDesc(Instant moment);

	Optional<Post> findBySlugAndPublishedAtLessThanEqual(String slug, Instant moment);

	Post save(Post post);

	void delete(Post post);

	Optional<Post> findById(Long id);

	boolean existsBySlug(String slug);

	Optional<Post> findFirstByTitleIgnoreCaseOrderByIdAsc(String title);

	Optional<Post> findFirstByTitleIgnoreCaseAndPublishedAtLessThanEqualOrderByPublishedAtDesc(String title,
			Instant moment);

	boolean existsBySlugAndIdNot(String slug, Long id);

	/** Every post for the owner's list: drafts first, then the newest. */
	@Query("select p from Post p order by p.publishedAt desc nulls first, p.id desc")
	List<Post> findAllForOwner();

}
