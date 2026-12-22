package rhizoma.posts;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A note written in Obsidian, read so that it can become a post. Its title is the note's name, or
 * its {@code title} property. Obsidian's own syntax is turned into Markdown the site understands, and Obsidian comments
 * ({@code %%...%%}), which are private, are left out. Code blocks are left exactly as written.
 */
final class ObsidianNote {

	private static final Pattern IMAGE_FILE = Pattern.compile("(?i).+\\.(png|jpe?g|gif|webp|heic|avif|bmp|tiff?|svg)");

	/** {@code ![[file]]}, {@code ![[folder/file.png|300]]}, {@code ![[Note#Heading]]}. */
	private static final Pattern EMBED = Pattern.compile("!\\[\\[([^\\]|#]+)(?:#[^\\]|]*)?(?:\\|[^\\]]*)?\\]\\]");

	/** {@code ![alt](address)} or {@code ![alt](<address with spaces>)}, with an optional title. */
	private static final Pattern MARKDOWN_IMAGE = Pattern
		.compile("!\\[([^\\]]*)\\]\\((<[^>]+>|[^)\\s]+)(\\s+\"[^\"]*\")?\\)");

	/** {@code [text](Other%20note.md)}: Obsidian's link to a note, written as Markdown. */
	private static final Pattern MARKDOWN_NOTE_LINK = Pattern.compile("(?<!!)\\[([^\\]]+)\\]\\((<[^>]+\\.md>|[^)\\s]+\\.md)\\)");

	/** {@code [[Note]]}, {@code [[Note#Heading]]}, {@code [[Note|shown text]]}. */
	private static final Pattern WIKILINK = Pattern.compile("\\[\\[([^\\]|#]+)(?:#[^\\]|]*)?(?:\\|([^\\]]+))?\\]\\]");

	/** {@code > [!note] Title} opening a callout. */
	private static final Pattern CALLOUT = Pattern.compile("^((?:>[ \\t]*)+)\\[![\\w-]+\\][+-]?[ \\t]*(.*)(\\n|$)",
			Pattern.MULTILINE);

	private static final Pattern HIGHLIGHT = Pattern.compile("==(?=\\S)(.+?)(?<=\\S)==");

	/** {@code ^a1b2c3} at the end of a line: a marker other notes can link to. */
	private static final Pattern BLOCK_MARKER = Pattern.compile("[ \\t]+\\^[A-Za-z0-9-]+[ \\t]*$", Pattern.MULTILINE);

	private static final Pattern FENCED_CODE = Pattern.compile("^(```|~~~).*?^\\1[ \\t]*$\\n?",
			Pattern.MULTILINE | Pattern.DOTALL);

	/**
	 * Code, or a comment, whichever opens first: {@code %%} inside code opens no comment, and code
	 * inside a comment belongs to it. A comment that is never closed runs to the end of the note.
	 */
	private static final Pattern CODE_OR_COMMENT = Pattern.compile(
			"(?<code>^(```|~~~).*?^\\2[ \\t]*$\\n?|(?<!`)(`+)(?!`)[^\\n]*?(?<!`)\\3(?!`))|%%.*?(?:%%|\\z)",
			Pattern.MULTILINE | Pattern.DOTALL);

	private static final Pattern TITLE_PROPERTY = Pattern.compile("^title:[ \\t]*(.*?)[ \\t]*$");

	private final String title;

	private final String body;

	private ObsidianNote(String title, String body) {
		this.title = title;
		this.body = body;
	}

	/**
	 * Reads a note.
	 *
	 * @param fileName the note's file name, such as {@code On seams.md}
	 * @param text the whole file
	 */
	static ObsidianNote read(String fileName, String text) {
		String rest = text.replace("﻿", "").replace("\r\n", "\n").replace('\r', '\n');
		String title = baseName(fileName).replaceFirst("(?i)\\.md$", "").strip();
		// Properties sit between a first line of --- and the next line of ---.
		if (rest.startsWith("---\n")) {
			String[] lines = rest.split("\n", -1);
			int close = -1;
			for (int i = 1; i < lines.length && close < 0; i++) {
				if (lines[i].strip().equals("---")) {
					close = i;
				}
			}
			if (close > 0) {
				for (int i = 1; i < close; i++) {
					Matcher property = TITLE_PROPERTY.matcher(lines[i]);
					if (property.matches() && !unquote(property.group(1)).isEmpty()) {
						title = unquote(property.group(1));
					}
				}
				rest = String.join("\n", java.util.Arrays.copyOfRange(lines, close + 1, lines.length));
			}
		}
		return new ObsidianNote(title, withoutTitleHeading(withoutComments(rest), title));
	}

	String title() {
		return title;
	}

	/** The file names of the pictures the note shows, without folders, in order. */
	Set<String> images() {
		Set<String> names = new LinkedHashSet<>();
		for (String prose : prose(body)) {
			Matcher embed = EMBED.matcher(prose);
			while (embed.find()) {
				String name = target(embed.group(1));
				if (IMAGE_FILE.matcher(name).matches()) {
					names.add(name);
				}
			}
			Matcher image = MARKDOWN_IMAGE.matcher(prose);
			while (image.find()) {
				localFile(image.group(2)).ifPresent(names::add);
			}
		}
		return names;
	}

	/**
	 * The note as Markdown for the site.
	 *
	 * @param images the address on this site of each picture, by file name
	 * @param posts the address of the published post with a note's name, if there is one
	 */
	String markdown(Map<String, String> images, Function<String, Optional<String>> posts) {
		StringBuilder out = new StringBuilder();
		Matcher code = FENCED_CODE.matcher(body);
		int from = 0;
		while (code.find()) {
			out.append(convert(body.substring(from, code.start()), images, posts)).append(code.group());
			from = code.end();
		}
		return out.append(convert(body.substring(from), images, posts)).toString();
	}

	private static String convert(String text, Map<String, String> images, Function<String, Optional<String>> posts) {
		String result = replace(EMBED, text, embed -> {
			String name = target(embed.group(1));
			if (IMAGE_FILE.matcher(name).matches()) {
				return "![](" + images.getOrDefault(name, name) + ")";
			}
			return name.replaceFirst("(?i)\\.md$", "");
		});
		result = replace(MARKDOWN_IMAGE, result, image -> localFile(image.group(2))
			.map(name -> "![" + image.group(1) + "](" + images.getOrDefault(name, name) + ")")
			.orElse(image.group()));
		result = replace(MARKDOWN_NOTE_LINK, result, link -> {
			String name = localFile(link.group(2)).orElse("").replaceFirst("(?i)\\.md$", "");
			return posts.apply(name).map(address -> "[" + link.group(1) + "](" + address + ")").orElse(link.group(1));
		});
		result = replace(WIKILINK, result, link -> {
			String name = target(link.group(1)).replaceFirst("(?i)\\.md$", "");
			String shown = link.group(2) == null ? name : link.group(2).strip();
			return posts.apply(name).map(address -> "[" + shown + "](" + address + ")").orElse(shown);
		});
		result = replace(CALLOUT, result, callout -> {
			String heading = callout.group(2).strip();
			return heading.isEmpty() ? "" : callout.group(1) + "**" + heading + "**" + callout.group(3);
		});
		result = HIGHLIGHT.matcher(result).replaceAll("$1");
		return BLOCK_MARKER.matcher(result).replaceAll("");
	}

	private static String replace(Pattern pattern, String text, Function<java.util.regex.MatchResult, String> replacement) {
		return pattern.matcher(text).replaceAll(match -> Matcher.quoteReplacement(replacement.apply(match)));
	}

	/** The parts of a note outside fenced code blocks. */
	private static Iterable<String> prose(String text) {
		return java.util.Arrays.asList(FENCED_CODE.split(text, -1));
	}

	/** The file name in an address that points into the vault, not to another site or this one. */
	private static Optional<String> localFile(String address) {
		String plain = address.startsWith("<") && address.endsWith(">") ? address.substring(1, address.length() - 1)
				: address;
		if (plain.isEmpty() || plain.startsWith("/") || plain.startsWith("#")
				|| plain.matches("(?i)[a-z][a-z0-9+.-]*:.*")) {
			return Optional.empty();
		}
		try {
			return Optional.of(baseName(URLDecoder.decode(plain.replace("+", "%2B"), StandardCharsets.UTF_8)));
		}
		catch (IllegalArgumentException ex) {
			return Optional.of(baseName(plain));
		}
	}

	/**
	 * The file a link or embed points to, without folders. Inside a table Obsidian escapes the bar
	 * before a size or shown text, as in {@code ![[look.jpg\\|200]]}, which leaves a backslash.
	 */
	private static String target(String raw) {
		String name = raw.strip();
		if (name.endsWith("\\")) {
			name = name.substring(0, name.length() - 1).strip();
		}
		return baseName(name);
	}

	private static String baseName(String path) {
		return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
	}

	private static String unquote(String value) {
		if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
				|| value.startsWith("'") && value.endsWith("'"))) {
			return value.substring(1, value.length() - 1).strip();
		}
		return value;
	}

	/** Comments are private, so they go before anything else reads the note. */
	private static String withoutComments(String text) {
		return replace(CODE_OR_COMMENT, text, found -> found.group("code") == null ? "" : found.group());
	}

	/** Leaves out a first heading that only repeats the title, since the post shows its title. */
	private static String withoutTitleHeading(String text, String title) {
		String trimmed = text.replaceFirst("^\\s+", "");
		int lineEnd = trimmed.indexOf('\n');
		String first = lineEnd < 0 ? trimmed : trimmed.substring(0, lineEnd);
		if (first.startsWith("# ") && first.substring(2).strip().equalsIgnoreCase(title)) {
			return lineEnd < 0 ? "" : trimmed.substring(lineEnd + 1).replaceFirst("^\\s+", "");
		}
		return text;
	}

}
