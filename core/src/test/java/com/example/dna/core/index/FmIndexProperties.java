package com.example.dna.core.index;

import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.online.NaiveStrategy;
import com.example.dna.core.search.StrandedSearch;
import com.example.dna.core.search.StrandedSearch.Hit;
import net.jqwik.api.*;
import net.jqwik.api.constraints.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The FM-index must return exactly the hits of a String.indexOf oracle. Texts
 * run to ~1,000 bases, so they span many Occ checkpoints (every 128 rows) and
 * SA samples (every 32 positions).
 */
class FmIndexProperties {

    static int[] oracle(String text, String pattern) {
        List<Integer> hits = new ArrayList<>();
        for (int i = text.indexOf(pattern); i >= 0; i = text.indexOf(pattern, i + 1)) hits.add(i);
        return hits.stream().mapToInt(Integer::intValue).toArray();
    }

    static void assertExact(String text, String pattern) {
        FmIndex fm = FmIndex.build(PackedSequence.of(text));
        int[] expected = oracle(text, pattern);
        assertArrayEquals(expected, fm.locate(pattern));
        assertEquals(expected.length, fm.count(pattern));
    }

    @Property
    void randomTextWithNs(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 1000) String text,
                          @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 6) String pattern) {
        assertExact(text, pattern);
    }

    @Property
    void periodicTextHasManyHits(@ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 4) String unit,
                                 @ForAll @IntRange(min = 1, max = 300) int repeats,
                                 @ForAll @IntRange(min = 1, max = 30) int patternLength) {
        String text = unit.repeat(repeats);
        assertExact(text, text.substring(0, Math.min(patternLength, text.length())));
    }

    /** Patterns spanning an N run must not match, even though the bases either side do. */
    @Property
    void neverMatchesAcrossNRuns(@ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 50) String left,
                                 @ForAll @IntRange(min = 1, max = 40) int nRun,
                                 @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 50) String right) {
        String text = left + "N".repeat(nRun) + right;
        assertExact(text, left.substring(left.length() - 1) + right.charAt(0)); // last base + first base
        assertExact(text, left + right);
    }

    @Property
    void bothStrandsMatchOnlineSearch(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 600) String text,
                                      @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 5) String pattern) {
        PackedSequence seq = PackedSequence.of(text);
        List<Hit> expected = StrandedSearch.search(new NaiveStrategy(), seq, pattern);
        assertEquals(expected, FmIndex.build(seq).searchBothStrands(pattern));
    }

    @Example
    void largeRandomGenomeMatchesNaive() {
        Random rnd = new Random(42);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 200_000; i++) sb.append(rnd.nextInt(50) == 0 ? 'N' : "ACGT".charAt(rnd.nextInt(4)));
        String text = sb.toString();
        FmIndex fm = FmIndex.build(PackedSequence.of(text));
        for (int k = 0; k < 200; k++) {
            int start = rnd.nextInt(text.length() - 20);
            String pattern = text.substring(start, start + 1 + rnd.nextInt(12)).replace('N', 'A');
            assertArrayEquals(oracle(text, pattern), fm.locate(pattern), pattern);
        }
    }

    @Example
    void nonAcgtOrEmptyPatternHasNoHits() {
        FmIndex fm = FmIndex.build(PackedSequence.of("ACGTNNACGT"));
        assertEquals(0, fm.count("N"));
        assertEquals(0, fm.count("ACGTN"));
        assertEquals(0, fm.count(""));
        assertEquals(0, fm.locate("X").length);
    }

    @Example
    void emptyTextHasNoHits() {
        FmIndex fm = FmIndex.build(PackedSequence.of(""));
        assertEquals(0, fm.textLength());
        assertEquals(0, fm.count("A"));
    }

    /** Every sampling setting gives the same exact answers; only size and speed change. */
    @Property(tries = 300)
    void anySamplingRateIsExact(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 1500) String text,
                                @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 5) String pattern,
                                @ForAll @IntRange(min = 5, max = 10) int occLog2,
                                @ForAll @IntRange(min = 1, max = 100) int saStep) {
        FmIndex fm = FmIndex.build("t", PackedSequence.of(text), 1 << occLog2, saStep);
        int[] expected = oracle(text, pattern);
        assertArrayEquals(expected, fm.locate(pattern));
        assertEquals(expected.length, fm.count(pattern));
    }

    @Example
    void rejectsInvalidSamplingRates() {
        PackedSequence seq = PackedSequence.of("ACGT");
        assertThrows(IllegalArgumentException.class, () -> FmIndex.build("t", seq, 16, 32));  // below one word
        assertThrows(IllegalArgumentException.class, () -> FmIndex.build("t", seq, 96, 32));  // not a power of two
        assertThrows(IllegalArgumentException.class, () -> FmIndex.build("t", seq, 128, 0));
        assertEquals(1, FmIndex.build("t", seq, 32, 1).locate("CG")[0]); // full suffix array
    }
}
