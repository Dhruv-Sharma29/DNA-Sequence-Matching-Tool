package com.example.dna.core.index;

import net.jqwik.api.*;
import net.jqwik.api.constraints.*;

import java.util.Arrays;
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
}
