package com.example.dna.core.io;

import net.jqwik.api.*;
import net.jqwik.api.constraints.*;

import static org.junit.jupiter.api.Assertions.*;

class PackedSequenceProperties {

    static String expected(String s) {
        return s.toUpperCase().replaceAll("[^ACGT]", "N");
    }

    static String reverseComplement(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = s.length() - 1; i >= 0; i--)
            sb.append(switch (s.charAt(i)) {
                case 'A' -> 'T'; case 'C' -> 'G'; case 'G' -> 'C'; case 'T' -> 'A'; default -> 'N';
            });
        return sb.toString();
    }

    @Property
    void keepsEveryPositionAndMasksNonAcgt(
            @ForAll @Chars({'A', 'C', 'G', 'T', 'a', 'c', 'g', 't', 'N', 'n', 'R', 'Y', '-', '*'}) @StringLength(max = 500) String s) {
        PackedSequence p = PackedSequence.of(s);
        String want = expected(s);
        assertEquals(s.length(), p.length());
        assertEquals(want, p.toString());
        for (int i = 0; i < s.length(); i++)
            assertEquals(want.charAt(i) == 'N', p.isN(i), "isN(" + i + ")");
    }

    @Property
    void reverseComplementMatchesStringVersion(
            @ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 300) String s) {
        PackedSequence p = PackedSequence.of(s);
        assertEquals(reverseComplement(s), p.reverseComplement().toString());
        assertEquals(s, p.reverseComplement().reverseComplement().toString());
    }

    @Property
    void subSequenceMatchesString(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(min = 1, max = 200) String s,
                                  @ForAll @IntRange(max = 200) int a, @ForAll @IntRange(max = 200) int b) {
        int start = Math.min(a, b) % (s.length() + 1), end = Math.max(start, Math.max(a, b) % (s.length() + 1));
        assertEquals(s.substring(start, end), PackedSequence.of(s).subSequence(start, end).toString());
    }

    @Example
    void nRunAcrossAWordBoundaryIsOneInterval() {
        PackedSequence p = PackedSequence.of("A".repeat(31) + "NNN" + "C".repeat(40));
        assertEquals(1, p.nRunCount());
        assertFalse(p.isN(30));
        assertTrue(p.isN(31) && p.isN(32) && p.isN(33));
        assertFalse(p.isN(34));
        assertEquals('C', p.charAt(34));
    }

    @Example
    void storesTwoBitsPerBase() {
        assertEquals(1000, PackedSequence.of("ACGT".repeat(1000)).sizeInBytes()); // 4000 bases / 4 per byte
    }

    @Example
    void outOfRangeIndexThrows() {
        PackedSequence p = PackedSequence.of("ACGT");
        assertThrows(IndexOutOfBoundsException.class, () -> p.charAt(4));
        assertThrows(IndexOutOfBoundsException.class, () -> p.charAt(-1));
    }
}
