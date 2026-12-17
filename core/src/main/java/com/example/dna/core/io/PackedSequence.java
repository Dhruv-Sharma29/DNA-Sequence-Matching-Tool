package com.example.dna.core.io;

import java.util.Arrays;

/**
 * A DNA sequence stored at 2 bits per base (32 bases per {@code long}), with
 * every non-ACGT position (N, IUPAC codes, gaps) kept as an interval in a
 * separate N mask. Nothing is ever deleted, so coordinates are exactly those
 * of the input. Lower-case (soft-masked) bases are read as upper-case.
 *
 * <p>Implements {@link CharSequence}, so the online algorithms search it
 * directly without building a {@code String}. Masked positions read as 'N'.
 *
 * <p>Coordinates are 0-based; N runs are half-open {@code [start, end)}.
 */
public final class PackedSequence implements CharSequence {

    private static final char[] BASES = {'A', 'C', 'G', 'T'};

    // ponytail: int length caps one record at ~2.1 G bases. Every human
    // chromosome fits; whole-genome concatenation would need long coordinates.
    private final long[] words;
    private final int length;
    private final int[] nStarts;
    private final int[] nEnds;

    private PackedSequence(long[] words, int length, int[] nStarts, int[] nEnds) {
        this.words = words;
        this.length = length;
        this.nStarts = nStarts;
        this.nEnds = nEnds;
    }

    public static PackedSequence of(CharSequence s) {
        return new Builder().append(s).build();
    }

    @Override
    public int length() {
        return length;
    }

    @Override
    public char charAt(int i) {
        return isN(i) ? 'N' : BASES[code(i)];
    }

    /** 2-bit code of position i: A=0, C=1, G=2, T=3. Masked positions return 0; check {@link #isN}. */
    public int code(int i) {
        if (i < 0 || i >= length) throw new IndexOutOfBoundsException(i);
        return (int) (words[i >>> 5] >>> ((i & 31) << 1)) & 3;
    }

    /** True if position i is masked (was not A, C, G or T in the input). */
    public boolean isN(int i) {
        if (i < 0 || i >= length) throw new IndexOutOfBoundsException(i);
        if (nStarts.length == 0) return false;
        int k = Arrays.binarySearch(nStarts, i);
        if (k >= 0) return true;
        int run = -k - 2; // last run starting before i
        return run >= 0 && i < nEnds[run];
    }

    /** Number of masked intervals. */
    public int nRunCount() {
        return nStarts.length;
    }

    /** Approximate heap bytes of the packed data (excluding object headers). */
    public long sizeInBytes() {
        return words.length * 8L + nStarts.length * 8L;
    }

    /** Reverse complement; masked positions stay masked. */
    public PackedSequence reverseComplement() {
        Builder b = new Builder();
        for (int i = length - 1; i >= 0; i--)
            b.append(isN(i) ? 'N' : BASES[3 - code(i)]); // A<->T is 0<->3, C<->G is 1<->2
        return b.build();
    }

    @Override
    public PackedSequence subSequence(int start, int end) {
        if (start < 0 || end > length || start > end) throw new IndexOutOfBoundsException();
        Builder b = new Builder();
        for (int i = start; i < end; i++) b.append(charAt(i));
        return b.build();
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) sb.append(charAt(i));
        return sb.toString();
    }

    /** Appends bases one at a time, so large inputs never need to exist as a String. */
    public static final class Builder {
        private long[] words = new long[16];
        private int length;
        private int[] nStarts = new int[4];
        private int[] nEnds = new int[4];
        private int nRuns;

        public Builder append(char c) {
            int code = switch (c) {
                case 'A', 'a' -> 0;
                case 'C', 'c' -> 1;
                case 'G', 'g' -> 2;
                case 'T', 't' -> 3;
                default -> -1;
            };
            if (length == Integer.MAX_VALUE) throw new IllegalStateException("Sequence longer than 2^31-1 bases");
            int w = length >>> 5;
            if (w == words.length) words = Arrays.copyOf(words, words.length * 2);
            if (code < 0) {
                markN(length);
            } else {
                words[w] |= (long) code << ((length & 31) << 1);
            }
            length++;
            return this;
        }

        public Builder append(CharSequence s) {
            for (int i = 0; i < s.length(); i++) append(s.charAt(i));
            return this;
        }

        public int length() {
            return length;
        }

        private void markN(int pos) {
            if (nRuns > 0 && nEnds[nRuns - 1] == pos) {
                nEnds[nRuns - 1]++;
                return;
            }
            if (nRuns == nStarts.length) {
                nStarts = Arrays.copyOf(nStarts, nRuns * 2);
                nEnds = Arrays.copyOf(nEnds, nRuns * 2);
            }
            nStarts[nRuns] = pos;
            nEnds[nRuns] = pos + 1;
            nRuns++;
        }

        public PackedSequence build() {
            return new PackedSequence(
                    Arrays.copyOf(words, (length + 31) >>> 5), length,
                    Arrays.copyOf(nStarts, nRuns), Arrays.copyOf(nEnds, nRuns));
        }
    }
}
