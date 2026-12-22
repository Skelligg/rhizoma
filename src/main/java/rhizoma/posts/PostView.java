package rhizoma.posts;

/** A saved post as the owner's editor pages show it. */
record PostView(long id, String title, String slug, boolean draft) {

	static PostView of(Post post) {
		return post == null ? null : new PostView(post.id(), post.title(), post.slug(), post.isDraft());
	}

}
