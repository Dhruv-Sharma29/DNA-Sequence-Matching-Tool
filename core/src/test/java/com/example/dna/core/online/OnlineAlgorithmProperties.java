package com.example.dna.core.online;

import com.example.dna.core.io.PackedSequence;
import net.jqwik.api.*;
import net.jqwik.api.constraints.*;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Differential tests: every online algorithm must return exactly the hit set
 * of a String.indexOf oracle, on random, low-entropy and periodic text.
 */
class OnlineAlgorithmProperties {

    static final List<StringMatchingStrategy> ALL = List.of(
            new NaiveStrategy(), new KmpStrategy(), new RabinKarpStrategy(),
            new BoyerMooreStrategy(), new ZAlgorithmStrategy(), new AhoCorasickStrategy());

    static List<Integer> oracle(String text, String pattern) {
        List<Integer> hits = new ArrayList<>();
        for (int i = text.indexOf(pattern); i >= 0; i = text.indexOf(pattern, i + 1)) hits.add(i);
        return hits;
    }

    static void assertAllAgree(String text, String pattern) {
        List<Integer> expected = oracle(text, pattern);
        for (StringMatchingStrategy s : ALL)
            assertEquals(expected, s.search(text, pattern).getPositions(), s.getName());
    }

    @Property
    void randomTextWithNs(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 300) String text,
                          @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 6) String pattern) {
        assertAllAgree(text, pattern);
    }

    @Property
    void binaryAlphabetHasManyOverlappingHits(@ForAll @Chars({'A', 'T'}) @StringLength(max = 200) String text,
                                              @ForAll @Chars({'A', 'T'}) @StringLength(min = 1, max = 6) String pattern) {
        assertAllAgree(text, pattern);
    }

    /** ATATAT…, AAAA…: worst cases for Naive and Boyer-Moore; the pattern always occurs. */
    @Property
    void periodicText(@ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 4) String unit,
                      @ForAll @IntRange(min = 1, max = 80) int repeats,
                      @ForAll @IntRange(min = 1, max = 20) int patternLength) {
        String text = unit.repeat(repeats);
        assertAllAgree(text, text.substring(0, Math.min(patternLength, text.length())));
    }

    @Property
    void packedTextGivesSameResultAsString(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 300) String text,
                                           @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 4) String pattern) {
        PackedSequence packed = PackedSequence.of(text);
        for (StringMatchingStrategy s : ALL) {
            MatchResult fromString = s.search(text, pattern);
            MatchResult fromPacked = s.search(packed, pattern);
            assertEquals(fromString.getPositions(), fromPacked.getPositions(), s.getName());
            assertEquals(fromString.getComparisons(), fromPacked.getComparisons(), s.getName());
        }
    }

    @Property
    void ahoCorasickMultiPatternIsUnionOfSinglePatterns(
            @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(max = 300) String text,
            @ForAll @Size(min = 1, max = 5) List<@Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 5) String> patterns) {
        TreeSet<Integer> expected = new TreeSet<>();
        patterns.forEach(p -> expected.addAll(oracle(text, p)));
        assertEquals(new ArrayList<>(expected),
                new AhoCorasickStrategy().searchMultiple(text, patterns.toArray(String[]::new)).getPositions());
    }
}
