package rhizoma.posts;

/** A published post has just been taken off the site. Sent inside the transaction that does it. */
public record PostUnpublished(long id) {
}
