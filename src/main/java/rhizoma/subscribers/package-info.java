/**
 * Email for new posts: readers sign up and confirm, get one email per new post, and can stop at
 * any time. Emails wait in the outbox table and a job sends them.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Subscribers")
package rhizoma.subscribers;
