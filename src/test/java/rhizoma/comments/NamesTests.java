package rhizoma.comments;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/**
 * A commenter's name is two made-up words, and their colour, both grown from the random number in
 * their cookie. Each word starts with a hiss or a click and snaps shut on a hard ending.
 */
class NamesTests {

	@Test
	void sameSeedGivesTheSameNameAndColour() {
		assertThat(Names.forSeed("seed-1", 0)).isEqualTo(Names.forSeed("seed-1", 0));
	}

	@Test
	void anotherAttemptGivesAnotherName() {
		assertThat(Names.forSeed("seed-1", 1).name()).isNotEqualTo(Names.forSeed("seed-1", 0).name());
	}

	@Test
	void nameIsTwoLowercaseWordsAndADigit() {
		seeds(2000).forEach(seed -> assertThat(Names.forSeed(seed, 0).name()).matches("[a-z]{3,12} [a-z]{3,12} [0-9]"));
	}

	@Test
	void digitsVary() {
		Set<String> digits = new HashSet<>();
		seeds(200).forEach(seed -> digits.add(Names.forSeed(seed, 0).name().substring(Names.forSeed(seed, 0).name().length() - 1)));

		assertThat(digits).hasSize(10);
	}

	@Test
	void eachWordStartsSharpAndEndsHard() {
		seeds(2000).forEach(seed -> {
			String[] parts = Names.forSeed(seed, 0).name().split(" ");
			for (String word : new String[] { parts[0], parts[1] }) {
				assertThat(Names.ONSETS).anyMatch(word::startsWith);
				assertThat(Names.CODAS).anyMatch(word::endsWith);
			}
		});
	}

	@Test
	void namesRarelyRepeat() {
		Set<String> names = new HashSet<>();
		seeds(5000).forEach(seed -> names.add(Names.forSeed(seed, 0).name()));

		assertThat(names).hasSizeGreaterThan(4990);
	}

	@Test
	void namesNeverContainBlockedWords() {
		seeds(50_000).forEach(seed -> {
			String name = Names.forSeed(seed, 0).name().replaceAll("[ 0-9]", "");
			assertThat(Names.BLOCKED).noneMatch(name::contains);
		});
	}

	@Test
	void colourIsReadableOnWhite() {
		seeds(5000).forEach(seed -> {
			String colour = Names.forSeed(seed, 0).colour();
			assertThat(colour).matches("#[0-9a-f]{6}");
			assertThat(Names.contrastWithWhite(colour)).isGreaterThanOrEqualTo(4.5);
		});
	}

	@Test
	void coloursSpreadAcrossTheWheel() {
		Set<String> colours = new HashSet<>();
		seeds(1000).forEach(seed -> colours.add(Names.forSeed(seed, 0).colour()));

		assertThat(colours).hasSizeGreaterThan(300);
	}

	private static Iterable<String> seeds(int howMany) {
		return IntStream.range(0, howMany).mapToObj(i -> "seed-" + i)::iterator;
	}

}
