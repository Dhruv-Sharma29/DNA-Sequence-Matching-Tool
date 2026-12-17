package com.example.dna.core.search;

import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.online.*;
import com.example.dna.core.search.StrandedSearch.Hit;
import net.jqwik.api.*;
import net.jqwik.api.constraints.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StrandedSearchProperties {

    static final List<StringMatchingStrategy> ALL = List.of(
            new NaiveStrategy(), new KmpStrategy(), new RabinKarpStrategy(),
            new BoyerMooreStrategy(), new ZAlgorithmStrategy(), new AhoCorasickStrategy());

    static String reverseComplement(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = s.length() - 1; i >= 0; i--)
            sb.append(switch (s.charAt(i)) {
                case 'A' -> 'T'; case 'C' -> 'G'; case 'G' -> 'C'; case 'T' -> 'A'; default -> 'N';
            });
        return sb.toString();
    }

    /** Brute force: a window is a + hit if it equals the pattern, a - hit if its reverse complement does. */
    @Property
    void matchesBruteForceOnBothStrands(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 200) String text,
                                        @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 4) String pattern) {
        Set<Hit> expected = new HashSet<>();
        for (int i = 0; i + pattern.length() <= text.length(); i++) {
            String window = text.substring(i, i + pattern.length());
            if (window.equals(pattern)) expected.add(new Hit(i, '+'));
            if (reverseComplement(window).equals(pattern)) expected.add(new Hit(i, '-'));
        }
        PackedSequence packed = PackedSequence.of(text);
        for (StringMatchingStrategy s : ALL) {
            List<Hit> got = StrandedSearch.search(s, packed, pattern);
            assertEquals(expected.size(), got.size(), s.getName() + " duplicates");
            assertEquals(expected, new HashSet<>(got), s.getName());
        }
    }

    @Example
    void reverseStrandHitUsesForwardCoordinates() {
        // ACG on the - strand is CGT on the +, at 4..7
        assertEquals(List.of(new Hit(4, '-')), StrandedSearch.search(new KmpStrategy(), "AAACCGTT", "ACG"));
    }

    @Example
    void palindromeIsReportedOnBothStrands() {
        assertEquals(List.of(new Hit(2, '+'), new Hit(2, '-')),
                StrandedSearch.search(new KmpStrategy(), "TTGAATTCTT", "GAATTC"));
    }
}
