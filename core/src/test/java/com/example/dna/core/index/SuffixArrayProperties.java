package com.example.dna.core.index;

import net.jqwik.api.*;
import net.jqwik.api.constraints.*;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class SuffixArrayProperties {

    /** Symbols 1..5 from the string, plus the $ = 0 sentinel. */
    static byte[] encode(String s) {
        byte[] b = new byte[s.length() + 1];
        for (int i = 0; i < s.length(); i++) b[i] = (byte) ("$ACGTN".indexOf(s.charAt(i)));
        return b;
    }

    /** Oracle: sort all suffixes by direct comparison. */
    static int[] naiveSuffixArray(byte[] s) {
        return IntStream.range(0, s.length).boxed()
                .sorted((a, b) -> Arrays.compare(s, a, s.length, s, b, s.length))
                .mapToInt(Integer::intValue).toArray();
    }

    @Property
    void matchesNaiveSort(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 300) String s) {
        byte[] text = encode(s);
        assertArrayEquals(naiveSuffixArray(text), SuffixArray.prefixDoubling(text, 6));
    }

    /** Long repeats force many doubling rounds. */
    @Property
    void periodicText(@ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 3) String unit,
                      @ForAll @IntRange(min = 1, max = 150) int repeats) {
        byte[] text = encode(unit.repeat(repeats));
        assertArrayEquals(naiveSuffixArray(text), SuffixArray.prefixDoubling(text, 6));
    }

    @Example
    void sentinelOnly() {
        assertArrayEquals(new int[]{0}, SuffixArray.prefixDoubling(new byte[]{0}, 6));
    }

    // ─── SA-IS ───────────────────────────────────────────────

    /** No sentinel: any byte string over a small alphabet, including single-letter runs like AAAA. */
    @Property
    void saisMatchesNaiveWithoutSentinel(@ForAll @Size(max = 400) List<@IntRange(min = 0, max = 3) Integer> symbols,
                                         @ForAll @IntRange(min = 1, max = 4) int alphabet) {
        byte[] s = new byte[symbols.size()];
        for (int i = 0; i < s.length; i++) s[i] = (byte) (symbols.get(i) % alphabet);
        assertArrayEquals(naiveSuffixArray(s), SuffixArray.sais(s, alphabet));
    }

    @Property
    void saisMatchesPrefixDoubling(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 2000) String s) {
        byte[] text = encode(s);
        assertArrayEquals(SuffixArray.prefixDoubling(text, 6), SuffixArray.sais(text, 6));
    }

    @Property
    void saisOnPeriodicText(@ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 5) String unit,
                            @ForAll @IntRange(min = 1, max = 300) int repeats) {
        byte[] text = encode(unit.repeat(repeats));
        assertArrayEquals(naiveSuffixArray(text), SuffixArray.sais(text, 6));
    }

    @Example
    void saisOnLargeRandomGenomeMatchesPrefixDoubling() {
        java.util.Random rnd = new java.util.Random(7);
        byte[] text = new byte[500_001];
        for (int i = 0; i < 500_000; i++) text[i] = (byte) (i % 50_000 < 300 ? 5 : 1 + rnd.nextInt(4));
        assertArrayEquals(SuffixArray.prefixDoubling(text, 6), SuffixArray.sais(text, 6));
    }
}
