package com.example.dna.core.index;

import com.example.dna.core.index.MismatchSearch.Hit;
import com.example.dna.core.index.MismatchSearch.Site;
import com.example.dna.core.io.PackedSequence;
import net.jqwik.api.*;
import net.jqwik.api.constraints.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** k-mismatch search must return exactly what checking every window does, on both strands. */
class MismatchSearchProperties {

    /** Oracle: score every window against the sites; N or a disallowed base rules it out. */
    static List<Hit> bruteForce(String text, Site[] sites, int k) {
        List<Hit> hits = new ArrayList<>();
        Site[] rc = MismatchSearch.reverseComplement(sites);
        for (int p = 0; p + sites.length <= text.length(); p++) {
            String window = text.substring(p, p + sites.length);
            int plus = score(window, sites), minus = score(window, rc);
            if (plus >= 0 && plus <= k) hits.add(new Hit(p, '+', plus, window));
            if (minus >= 0 && minus <= k) hits.add(new Hit(p, '-', minus, window));
        }
        return hits;
    }

    /** Mismatches of the window against the sites, or -1 if some position can't match at all. */
    static int score(String window, Site[] sites) {
        int mismatches = 0;
        for (int i = 0; i < sites.length; i++) {
            int bit = MismatchSearch.mask(window.charAt(i));
            if (Integer.bitCount(bit) != 1) return -1; // N
            if ((sites[i].exact() & bit) != 0) continue;
            if ((sites[i].mismatch() & bit) != 0) mismatches++;
            else return -1;
        }
        return mismatches;
    }

    static Site[] plain(String pattern) {
        Site[] s = new Site[pattern.length()];
        for (int i = 0; i < s.length; i++) s[i] = Site.base(pattern.charAt(i));
        return s;
    }

    @Property
    void plainPatternMatchesBruteForce(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 400) String text,
                                       @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 8) String pattern,
                                       @ForAll @IntRange(max = 3) int k) {
        FmIndex fm = FmIndex.build(PackedSequence.of(text));
        assertEquals(bruteForce(text, plain(pattern), k), MismatchSearch.search(fm, pattern, k));
    }

    /** Low-entropy text gives many near-matches: the pruning must not drop any. */
    @Property
    void periodicTextMatchesBruteForce(@ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 3) String unit,
                                       @ForAll @IntRange(min = 1, max = 150) int repeats,
                                       @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 10) String pattern,
                                       @ForAll @IntRange(max = 4) int k) {
        String text = unit.repeat(repeats);
        FmIndex fm = FmIndex.build(PackedSequence.of(text));
        assertEquals(bruteForce(text, plain(pattern), k), MismatchSearch.search(fm, pattern, k));
    }

    /** Spacer + IUPAC PAM: mismatches only in the spacer, the PAM must match. */
    @Property
    void spacerWithPamMatchesBruteForce(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 400) String text,
                                        @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 6) String spacer,
                                        @ForAll @Chars({'N', 'G', 'R', 'A', 'Y'}) @StringLength(min = 1, max = 3) String pam,
                                        @ForAll @IntRange(max = 3) int k) {
        Site[] sites = new Site[spacer.length() + pam.length()];
        for (int i = 0; i < spacer.length(); i++) sites[i] = Site.base(spacer.charAt(i));
        for (int i = 0; i < pam.length(); i++) sites[spacer.length() + i] = Site.required(pam.charAt(i));
        FmIndex fm = FmIndex.build(PackedSequence.of(text));
        assertEquals(bruteForce(text, sites, k), MismatchSearch.search(fm, sites, k));
    }

    @Property(tries = 200)
    void kZeroEqualsExactSearch(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 400) String text,
                                @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 6) String pattern) {
        FmIndex fm = FmIndex.build(PackedSequence.of(text));
        List<String> exact = fm.searchBothStrands(pattern).stream().map(h -> h.position() + "" + h.strand()).toList();
        List<String> approx = MismatchSearch.search(fm, pattern, 0).stream().map(h -> h.position() + "" + h.strand()).toList();
        assertEquals(exact, approx);
    }

    @Example
    void crisprSizedPatternOnLargerGenome() {
        Random rnd = new Random(11);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 60_000; i++) sb.append(i % 20_000 < 200 ? 'N' : "ACGT".charAt(rnd.nextInt(4)));
        String text = sb.toString();
        FmIndex fm = FmIndex.build(PackedSequence.of(text));
        for (int t = 0; t < 5; t++) {
            int s = 300 + rnd.nextInt(text.length() - 400);
            StringBuilder spacer = new StringBuilder(text.substring(s, s + 20));
            for (int m = 0; m < 2; m++) spacer.setCharAt(rnd.nextInt(20), "ACGT".charAt(rnd.nextInt(4)));
            Site[] sites = new Site[23];
            for (int i = 0; i < 20; i++) sites[i] = Site.base(spacer.charAt(i));
            for (int i = 0; i < 3; i++) sites[20 + i] = Site.required("NGG".charAt(i));
            assertEquals(bruteForce(text, sites, 4), MismatchSearch.search(fm, sites, 4), spacer.toString());
        }
    }

    @Example
    void rejectsBadInput() {
        FmIndex fm = FmIndex.build(PackedSequence.of("ACGT"));
        assertThrows(IllegalArgumentException.class, () -> MismatchSearch.search(fm, "ACG", -1));
        assertThrows(IllegalArgumentException.class, () -> MismatchSearch.search(fm, "ANG", 1));
        assertThrows(IllegalArgumentException.class, () -> Site.required('X'));
        assertTrue(MismatchSearch.search(fm, "", 2).isEmpty());
    }
}
