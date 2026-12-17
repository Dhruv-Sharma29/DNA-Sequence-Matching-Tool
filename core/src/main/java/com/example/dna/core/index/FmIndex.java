package com.example.dna.core.index;

import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.search.StrandedSearch;
import com.example.dna.core.search.StrandedSearch.Hit;

import java.util.Arrays;
import java.util.List;

/**
 * FM-index over one sequence: BWT, C table, checkpointed occurrence counts and
 * a sampled suffix array. Built once; each query then costs O(m) rank queries
 * to count hits, independent of genome size, plus at most
 * {@link #SA_STEP} - 1 LF steps to locate each hit.
 *
 * <p>Symbols: $=0, A=1, C=2, G=3, T=4, N=5. N is a real symbol of the index,
 * not replaced by a base, so a pattern of A/C/G/T can never match across an
 * N run: counts and positions are exact with no post-filtering.
 *
 * <p>ponytail: the BWT is a byte[] (1 byte per base) and everything lives on
 * the heap. Week 4 packs the BWT to 2 bits with an exception list for $/N and
 * memory-maps the index file.
 */
public final class FmIndex {

    /** Occurrence counts are stored every OCC_STEP BWT rows. */
    static final int OCC_STEP = 128;
    /** Suffix array values are kept for text positions that are multiples of SA_STEP. */
    static final int SA_STEP = 32;

    private static final int SYMBOLS = 6; // $ A C G T N

    private final int rows;        // text length + 1 (the $ row)
    private final byte[] bwt;
    private final int[] c;         // c[s] = number of symbols < s in the text
    private final int[] occ;       // occ[block * 5 + s - 1] = count of s in bwt[0, block * OCC_STEP), s in 1..5
    private final long[] sampled;  // bit r set if sa[r] % SA_STEP == 0
    private final int[] sampledBefore; // set bits in sampled[0, w)
    private final int[] samples;   // sa[r] for sampled rows, in row order

    private FmIndex(int rows, byte[] bwt, int[] c, int[] occ, long[] sampled, int[] sampledBefore, int[] samples) {
        this.rows = rows;
        this.bwt = bwt;
        this.c = c;
        this.occ = occ;
        this.sampled = sampled;
        this.sampledBefore = sampledBefore;
        this.samples = samples;
    }

    public static FmIndex build(PackedSequence seq) {
        int n = seq.length() + 1;
        byte[] text = new byte[n];
        for (int i = 0; i < seq.length(); i++)
            text[i] = (byte) (seq.isN(i) ? 5 : seq.code(i) + 1);
        text[n - 1] = 0; // $

        int[] sa = SuffixArray.prefixDoubling(text, SYMBOLS);

        byte[] bwt = new byte[n];
        for (int r = 0; r < n; r++) bwt[r] = sa[r] == 0 ? 0 : text[sa[r] - 1];

        int[] count = new int[SYMBOLS];
        for (byte b : text) count[b]++;
        int[] c = new int[SYMBOLS];
        for (int s = 1; s < SYMBOLS; s++) c[s] = c[s - 1] + count[s - 1];

        int[] occ = new int[(n / OCC_STEP + 1) * 5];
        int[] running = new int[SYMBOLS];
        for (int r = 0; r <= n; r++) {
            if (r % OCC_STEP == 0) System.arraycopy(running, 1, occ, (r / OCC_STEP) * 5, 5);
            if (r < n) running[bwt[r]]++;
        }

        long[] sampled = new long[(n + 63) >>> 6];
        int sampleCount = 0;
        for (int r = 0; r < n; r++)
            if (sa[r] % SA_STEP == 0) { sampled[r >>> 6] |= 1L << r; sampleCount++; }
        int[] sampledBefore = new int[sampled.length];
        for (int w = 1; w < sampled.length; w++)
            sampledBefore[w] = sampledBefore[w - 1] + Long.bitCount(sampled[w - 1]);
        int[] samples = new int[sampleCount];
        for (int r = 0, k = 0; r < n; r++) if (sa[r] % SA_STEP == 0) samples[k++] = sa[r];

        return new FmIndex(n, bwt, c, occ, sampled, sampledBefore, samples);
    }

    /** Length of the indexed sequence (excluding the $ sentinel). */
    public int textLength() {
        return rows - 1;
    }

    /** Number of occurrences of the pattern on the forward strand. */
    public int count(CharSequence pattern) {
        long range = range(pattern);
        return (int) (range & 0xffffffffL) - (int) (range >>> 32);
    }

    /** Sorted 0-based start positions of the pattern on the forward strand. */
    public int[] locate(CharSequence pattern) {
        long range = range(pattern);
        int lo = (int) (range >>> 32), hi = (int) (range & 0xffffffffL);
        int[] hits = new int[hi - lo];
        for (int r = lo; r < hi; r++) {
            int row = r, steps = 0;
            while (!isSampled(row)) { // walk back through the text until a sampled position
                row = lf(row);
                steps++;
            }
            hits[r - lo] = samples[sampledRank(row)] + steps;
        }
        Arrays.sort(hits);
        return hits;
    }

    /** Hits on both strands, in forward-strand coordinates (see {@link StrandedSearch}). */
    public List<Hit> searchBothStrands(String pattern) {
        return StrandedSearch.search(this::locate, pattern);
    }

    /** Approximate heap bytes of the index structures. */
    public long sizeInBytes() {
        return bwt.length + occ.length * 4L + sampled.length * 8L + sampledBefore.length * 4L + samples.length * 4L;
    }

    /** Backward search: the SA row range [lo, hi) of suffixes starting with the pattern, packed as lo << 32 | hi. */
    private long range(CharSequence pattern) {
        if (pattern.isEmpty()) return 0;
        int lo = 0, hi = rows;
        for (int i = pattern.length() - 1; i >= 0 && lo < hi; i--) {
            int s = switch (pattern.charAt(i)) {
                case 'A' -> 1; case 'C' -> 2; case 'G' -> 3; case 'T' -> 4;
                default -> -1; // anything else can never match
            };
            if (s < 0) return 0;
            lo = c[s] + occ(s, lo);
            hi = c[s] + occ(s, hi);
        }
        return lo < hi ? (long) lo << 32 | hi : 0;
    }

    /** Occurrences of symbol s (1..5) in bwt[0, row). */
    private int occ(int s, int row) {
        int block = row / OCC_STEP;
        int count = occ[block * 5 + s - 1];
        for (int r = block * OCC_STEP; r < row; r++) if (bwt[r] == s) count++;
        return count;
    }

    /** LF mapping: the row of the suffix one position earlier in the text. */
    private int lf(int row) {
        int s = bwt[row]; // never $: text position 0 is always sampled, so the walk stops first
        return c[s] + occ(s, row);
    }

    private boolean isSampled(int row) {
        return (sampled[row >>> 6] & 1L << row) != 0;
    }

    private int sampledRank(int row) {
        return sampledBefore[row >>> 6] + Long.bitCount(sampled[row >>> 6] & ((1L << row) - 1));
    }
}
