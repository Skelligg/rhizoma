package rhizoma.posts;

/**
 * A post has just gone from draft to published. Sent inside the transaction that publishes it,
 * so what listeners do is saved together with the post, or not at all.
 */
public record PostPublished(long id, String slug, String title) {
}
