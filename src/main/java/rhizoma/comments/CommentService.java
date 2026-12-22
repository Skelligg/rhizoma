package rhizoma.comments;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saving, showing, approving and deleting comments. */
import rhizoma.owner.OwnerView;

@Service
@Transactional
@EnableConfigurationProperties(CommentProperties.class)
class CommentService {

	/** The most characters a comment may have. */
	static final int LONGEST = 5000;

	/** A comment needs a few words, so a bare "nice" or "+1" does not go up. */
	static final int FEWEST_WORDS = 3;

	/**
	 * Characters nobody sees: zero-width spaces and joiners, word joiners, byte order marks and the
	 * controls that turn text direction around. They are used to slip links past checks and to
	 * scramble how a comment reads, so they are removed.
	 */
	private static final Pattern INVISIBLE = Pattern.compile("[\\u180E\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\uFEFF]");

	/** More accent marks stacked on one letter than any language needs. Kept to the first three. */
	private static final Pattern STACKED_MARKS = Pattern.compile("(\\p{M}{3})\\p{M}+");

	/** The same text may not be posted again within this time, on any post. */
	private static final String REPEAT_WINDOW = "30 days";

	/** A word is anything between spaces with at least one letter or digit in it. */
	private static final Pattern WORD = Pattern.compile("\\S*[\\p{L}\\p{N}]\\S*");

	/** The name the owner's comments appear under. */
	static final String OWNER_NAME = OwnerView.HANDLE;

	/**
	 * Anything that looks like a web address. Most spam exists to post one. In order: an address
	 * that starts with http or www; any name with a dot that is followed by a path; a name with one
	 * of the most common endings; and, in small letters only, a name with another common ending or
	 * any two-letter one (a country's, such as .be). Small letters only, so that a missing space
	 * between two sentences ("a seam.It holds") does not count.
	 */
	private static final Pattern LINK = Pattern.compile("(?i:https?://|www\\.)"
			+ "|(?<![\\p{L}\\p{N}-])[\\p{L}\\p{N}-]++\\.(?:\\p{L}{2,}/\\S"
			+ "|(?i:com|net|org|info|biz|io|co|ru|cn|xyz|top|shop|site|online|store|app|link|click|eu|de|uk)\\b"
			+ "|(?:edu|gov|name|mobi|pro|dev|club|vip|live|life|world|today|space|website|page|blog|news|art|studio"
			+ "|design|fashion|style|boutique|clothing|shoes|sale|deals|market|agency|digital|media|social|network"
			+ "|community|group|team|cloud|host|tech|work|fun|icu|buzz|bid|win|loan|casino|bet|porn|sex|adult|asia"
			+ "|africa|paris|london|brussels|gent|vlaanderen|amsterdam|berlin|nyc|tokyo|[a-z]{2})\\b)");

	/** Dates are the day in Belgium, where the site is run. */
	private static final ZoneId BELGIUM = ZoneId.of("Europe/Brussels");

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
		.withZone(BELGIUM);

	/** A comment as a page shows it. */
	record Shown(long id, String name, String colour, boolean byOwner, String body, String date, boolean held,
			String postSlug, String postTitle) {
	}

	/** What happened to a comment that was sent. */
	sealed interface Outcome {

		/** Saved. {@code newToken} is set when this browser needs its cookie. */
		record Saved(long id, boolean held, String newToken) implements Outcome {
		}

		record Refused(String message) implements Outcome {
		}

	}

	private static final String SELECT = """
			select c.id, coalesce(m.name, '%s') as name, m.colour, c.commenter_id is null as by_owner, c.body, c.created_at,
			       c.held, p.slug, p.title
			from comment c
			join post p on p.id = c.post_id
			left join commenter m on m.id = c.commenter_id
			""".formatted(OWNER_NAME);

	private static final RowMapper<Shown> SHOWN = (rs, n) -> new Shown(rs.getLong("id"), rs.getString("name"),
			rs.getString("colour"), rs.getBoolean("by_owner"), rs.getString("body"), DATE.format(rs.getTimestamp("created_at").toInstant()),
			rs.getBoolean("held"), rs.getString("slug"), rs.getString("title"));

	private final JdbcClient jdbc;

	CommentService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Saves a comment. A comment with a link is held for the owner unless the owner wrote it.
	 *
	 * @param token the browser's commenter token, if it has one; ignored for the owner
	 */
	Outcome comment(long postId, Optional<String> token, String body, boolean byOwner) {
		String text = clean(body);
		if (text.isEmpty()) {
			return new Outcome.Refused("The comment is empty.");
		}
		if (text.length() > LONGEST) {
			return new Outcome.Refused("The comment is too long. Keep it under 5,000 characters.");
		}
		if (words(text) < FEWEST_WORDS) {
			return new Outcome.Refused("Please write at least three words.");
		}
		if (postedRecently(text)) {
			return new Outcome.Refused("This comment has already been posted.");
		}
		boolean held = !byOwner && LINK.matcher(text).find();
		Long commenterId = null;
		String newToken = null;
		if (!byOwner) {
			Optional<Long> known = token.flatMap(this::commenterId);
			if (known.isPresent()) {
				commenterId = known.get();
			}
			else {
				newToken = CommenterCookie.newToken();
				commenterId = newCommenter(CommenterCookie.hash(newToken));
			}
		}
		long id = jdbc.sql("insert into comment (post_id, commenter_id, body, held) values (?, ?, ?, ?) returning id")
			.params(postId, commenterId, text, held)
			.query(Long.class)
			.single();
		return new Outcome.Saved(id, held, newToken);
	}

	@Transactional(readOnly = true)
	List<Shown> forPost(long postId, boolean includeHeld) {
		return jdbc.sql(SELECT + " where c.post_id = ? and (? or not c.held) order by c.created_at, c.id")
			.params(postId, includeHeld)
			.query(SHOWN)
			.list();
	}

	@Transactional(readOnly = true)
	List<Shown> held() {
		return jdbc.sql(SELECT + " where c.held order by c.created_at, c.id").query(SHOWN).list();
	}

	@Transactional(readOnly = true)
	List<Shown> recent(int howMany) {
		return jdbc.sql(SELECT + " where not c.held order by c.created_at desc, c.id desc limit ?")
			.param(howMany)
			.query(SHOWN)
			.list();
	}

	@Transactional(readOnly = true)
	Optional<Names.Given> nameFor(String token) {
		return jdbc.sql("select name, colour from commenter where token_hash = ?")
			.param(CommenterCookie.hash(token))
			.query((rs, n) -> new Names.Given(rs.getString("name"), rs.getString("colour")))
			.optional();
	}

	boolean approve(long id) {
		return jdbc.sql("update comment set held = false where id = ?").param(id).update() > 0;
	}

	boolean delete(long id) {
		return jdbc.sql("delete from comment where id = ?").param(id).update() > 0;
	}

	private Optional<Long> commenterId(String token) {
		return jdbc.sql("select id from commenter where token_hash = ?")
			.param(CommenterCookie.hash(token))
			.query(Long.class)
			.optional();
	}

	/**
	 * A new commenter, with a name and colour grown from their token. If the name is taken, the
	 * next attempt grows another from the same token.
	 */
	private long newCommenter(String tokenHash) {
		for (int attempt = 0;; attempt++) {
			Names.Given given = Names.forSeed(tokenHash, attempt);
			Optional<Long> id = jdbc
				.sql("insert into commenter (token_hash, name, colour) values (?, ?, ?) on conflict do nothing returning id")
				.params(tokenHash, given.name(), given.colour())
				.query(Long.class)
				.optional();
			if (id.isPresent()) {
				return id.get();
			}
		}
	}


	private static long words(String text) {
		return WORD.matcher(text).results().count();
	}

	private static String clean(String body) {
		if (body == null) {
			return "";
		}
		String visible = INVISIBLE.matcher(body).replaceAll("");
		return STACKED_MARKS.matcher(visible).replaceAll("$1").strip();
	}

	/** The same words, ignoring case and spacing, already posted recently on any post. */
	private boolean postedRecently(String text) {
		return jdbc.sql("""
				select exists (select 1 from comment
				               where lower(regexp_replace(body, '\\s+', ' ', 'g')) = ?
				                 and created_at > now() - interval '%s')
				""".formatted(REPEAT_WINDOW))
			.param(text.replaceAll("\\s+", " ").toLowerCase(Locale.ROOT))
			.query(Boolean.class)
			.single();
	}

}
