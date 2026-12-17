package com.example.dna.core.index;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Approximate search on an {@link FmIndex}: every window of the text that
 * matches a pattern with at most k mismatches, on both strands.
 *
 * <p>Each pattern position is a {@link Site}: the bases that match for free and
 * the bases that cost one mismatch. A plain DNA base allows any other base as a
 * mismatch; an IUPAC PAM base (e.g. the G's of NGG) allows no mismatch at all.
 * N in the genome never matches any site, even as a mismatch, so a window that
 * overlaps an N is never reported.
 *
 * <p>Algorithm: depth-first backward search from the right end of the pattern,
 * trying each base at each position and spending one mismatch when it differs.
 * A branch is cut as soon as its SA range is empty, or when the mismatches left
 * cannot cover the rest of the pattern. That lower bound (BWA's D array) comes
 * from cutting the pattern, from the left, into pieces that occur nowhere in the
 * genome: each such piece needs at least one mismatch.
 */
public final class MismatchSearch {

    private static final char[] BASES = {'A', 'C', 'G', 'T'};

    /**
     * One pattern position. Masks use one bit per base: A=1, C=2, G=4, T=8.
     *
     * @param exact    bases that match at no cost
     * @param mismatch bases that match at the cost of one mismatch
     */
    public record Site(int exact, int mismatch) {
        /** A plain base: matches itself, any other base is a mismatch. */
        public static Site base(char b) {
            int bit = mask(b);
            if (Integer.bitCount(bit) != 1) throw new IllegalArgumentException("Not a base: " + b);
            return new Site(bit, 15 & ~bit);
        }

        /** An IUPAC code that must match: no mismatch allowed (used for PAMs). */
        public static Site required(char code) {
            int m = mask(code);
            if (m == 0) throw new IllegalArgumentException("Not an IUPAC code: " + code);
            return new Site(m, 0);
        }

        Site complement() {
            return new Site(complementMask(exact), complementMask(mismatch));
        }

        static int complementMask(int m) { // A<->T (1<->8), C<->G (2<->4)
            return (m & 1) << 3 | (m & 2) << 1 | (m & 4) >> 1 | (m & 8) >> 3;
        }
    }

    /**
     * @param position 0-based start of the window on the + strand
     * @param strand   '+' if the pattern reads 5'→3' along the + strand, '-' if along the - strand
     * @param target   the genome window as written on the + strand
     */
    public record Hit(int position, char strand, int mismatches, String target) {}

    private MismatchSearch() {}

    /** A DNA pattern with up to k mismatches anywhere in it. */
    public static List<Hit> search(FmIndex fm, String pattern, int k) {
        Site[] sites = new Site[pattern.length()];
        for (int i = 0; i < sites.length; i++) sites[i] = Site.base(Character.toUpperCase(pattern.charAt(i)));
        return search(fm, sites, k);
    }

    /** Both strands; hits sorted by position, then strand. */
    public static List<Hit> search(FmIndex fm, Site[] sites, int k) {
        if (k < 0) throw new IllegalArgumentException("k must be >= 0");
        if (sites.length == 0) return List.of();
        List<Hit> hits = new ArrayList<>();
        new Walk(fm, sites, k, '+', hits).run();
        new Walk(fm, reverseComplement(sites), k, '-', hits).run();
        hits.sort(Comparator.comparingInt(Hit::position).thenComparing(Hit::strand));
        return hits;
    }

    static Site[] reverseComplement(Site[] sites) {
        Site[] rc = new Site[sites.length];
        for (int i = 0; i < sites.length; i++) rc[sites.length - 1 - i] = sites[i].complement();
        return rc;
    }

    static int mask(char code) {
        return switch (code) {
            case 'A' -> 1; case 'C' -> 2; case 'G' -> 4; case 'T' -> 8;
            case 'R' -> 1 | 4; case 'Y' -> 2 | 8; case 'S' -> 2 | 4; case 'W' -> 1 | 8;
            case 'K' -> 4 | 8; case 'M' -> 1 | 2; case 'B' -> 2 | 4 | 8; case 'D' -> 1 | 4 | 8;
            case 'H' -> 1 | 2 | 8; case 'V' -> 1 | 2 | 4; case 'N' -> 15;
            default -> 0;
        };
    }

    /** One strand's search: the forward text against sites (already reverse-complemented for '-'). */
    private static final class Walk {
        final FmIndex fm;
        final Site[] sites;
        final int k;
        final char strand;
        final List<Hit> hits;
        final int[] minMismatches; // minMismatches[i]: lower bound on mismatches needed in sites[0..i]
        final char[] window;

        Walk(FmIndex fm, Site[] sites, int k, char strand, List<Hit> hits) {
            this.fm = fm;
            this.sites = sites;
            this.k = k;
            this.strand = strand;
            this.hits = hits;
            this.minMismatches = lowerBounds(fm, sites);
            this.window = new char[sites.length];
        }

        void run() {
            extend(sites.length - 1, 0, fm.rows(), 0);
        }

        private void extend(int i, int lo, int hi, int used) {
            if (i < 0) {
                String target = new String(window);
                for (int pos : fm.locateRows(lo, hi)) hits.add(new Hit(pos, strand, used, target));
                return;
            }
            Site site = sites[i];
            for (int code = 0; code < 4; code++) {
                int bit = 1 << code, spent;
                if ((site.exact() & bit) != 0) spent = used;
                else if ((site.mismatch() & bit) != 0) spent = used + 1;
                else continue;
                if (spent > k || (i > 0 && spent + minMismatches[i - 1] > k)) continue;
                long range = fm.extend(code, lo, hi);
                if (range == 0) continue;
                window[i] = BASES[code];
                extend(i - 1, (int) (range >>> 32), (int) (range & 0xffffffffL), spent);
            }
        }

        /**
         * Greedy left-to-right cut into maximal pieces of single-base sites that occur
         * somewhere in the genome; a piece that occurs nowhere forces a mismatch.
         * Sites matching several bases for free (IUPAC) end a piece.
         */
        private static int[] lowerBounds(FmIndex fm, Site[] sites) {
            int[] d = new int[sites.length];
            StringBuilder piece = new StringBuilder();
            int z = 0;
            for (int i = 0; i < sites.length; i++) {
                int exact = sites[i].exact();
                if (Integer.bitCount(exact) != 1) {
                    piece.setLength(0);
                } else {
                    piece.append(BASES[Integer.numberOfTrailingZeros(exact)]);
                    if (fm.count(piece) == 0) {
                        z++;
                        piece.setLength(0);
                    }
                }
                d[i] = z;
            }
            return d;
        }
    }
}
