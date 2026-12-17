package com.example.dna.core.index;

import java.util.Arrays;
import java.util.function.IntUnaryOperator;

/**
 * Suffix array construction, two independent ways that the tests check
 * against each other: SA-IS (linear time, used by the index) and prefix
 * doubling (simpler, kept as a reference).
 *
 * <p><b>Prefix doubling</b> (Manber–Myers) with radix sort.
 *
 * <p>Round k sorts suffixes by their first 2k symbols, using the ranks from
 * round k as (first half, second half) keys: two stable counting-sort passes,
 * O(n) per round. Rounds stop once every rank is unique, after about
 * log2(longest repeat) rounds, so O(n log n) overall.
 *
 * Memory: three int[n] arrays (12 bytes per symbol) plus the counting array.
 *
 * <p><b>SA-IS</b> (Nong, Zhang &amp; Chan, 2009): classify suffixes as S/L type,
 * sort the LMS substrings by induced sorting, recurse on their names if any
 * are equal, then induce the full order from the sorted LMS suffixes. O(n).
 * Structure follows the AtCoder Library's sa_is. Memory: the int[n] result,
 * an int[n] LMS map and a boolean[n] type array, plus at most half of that
 * again in the recursion.
 */
public final class SuffixArray {

    private SuffixArray() {}

    /**
     * @param s            symbols in [0, alphabetSize); must end with a unique smallest
     *                     sentinel (0) so that every suffix is distinct
     * @return sa where sa[r] is the start of the r-th smallest suffix
     */
    public static int[] prefixDoubling(byte[] s, int alphabetSize) {
        int n = s.length;
        int[] sa = new int[n], rank = new int[n], tmp = new int[n];
        int[] cnt = new int[Math.max(alphabetSize, n)];

        // Round 0: counting sort by the first symbol.
        for (byte b : s) cnt[b]++;
        for (int c = 1; c < alphabetSize; c++) cnt[c] += cnt[c - 1];
        for (int i = n - 1; i >= 0; i--) sa[--cnt[s[i]]] = i;
        for (int i = 0; i < n; i++) rank[i] = s[i];
        int classes = alphabetSize;

        for (int k = 1; ; k <<= 1) {
            // Order by second key rank[i + k]: suffixes with i + k past the end come first.
            int p = 0;
            for (int i = Math.max(0, n - k); i < n; i++) tmp[p++] = i;
            for (int j = 0; j < n; j++) if (sa[j] >= k) tmp[p++] = sa[j] - k;

            // Stable counting sort by first key rank[i].
            Arrays.fill(cnt, 0, classes, 0);
            for (int i = 0; i < n; i++) cnt[rank[i]]++;
            for (int c = 1; c < classes; c++) cnt[c] += cnt[c - 1];
            for (int j = n - 1; j >= 0; j--) sa[--cnt[rank[tmp[j]]]] = tmp[j];

            // New ranks: equal only if both halves are equal.
            tmp[sa[0]] = 0;
            int r = 0;
            for (int j = 1; j < n; j++) {
                int a = sa[j - 1], b = sa[j];
                if (rank[a] != rank[b] || secondKey(rank, a + k, n) != secondKey(rank, b + k, n)) r++;
                tmp[b] = r;
            }
            int[] t = rank; rank = tmp; tmp = t;
            classes = r + 1;
            if (classes == n) return sa;
        }
    }

    private static int secondKey(int[] rank, int i, int n) {
        return i < n ? rank[i] : -1;
    }

    /**
     * SA-IS. Unlike prefix doubling it needs no sentinel; FmIndex still adds $.
     *
     * @param s            symbols in [0, alphabetSize)
     * @return sa where sa[r] is the start of the r-th smallest suffix
     */
    public static int[] sais(byte[] s, int alphabetSize) {
        return sais(i -> s[i], s.length, alphabetSize - 1);
    }

    private static int[] sais(IntUnaryOperator s, int n, int upper) {
        if (n == 0) return new int[0];
        if (n == 1) return new int[]{0};
        if (n == 2) return s.applyAsInt(0) < s.applyAsInt(1) ? new int[]{0, 1} : new int[]{1, 0};
        if (n < 10) return naive(s, n);

        // ls[i]: suffix i is S-type (smaller than suffix i+1). The last suffix is L-type.
        boolean[] ls = new boolean[n];
        for (int i = n - 2; i >= 0; i--) {
            int a = s.applyAsInt(i), b = s.applyAsInt(i + 1);
            ls[i] = a == b ? ls[i + 1] : a < b;
        }
        // sumL[c]: start of bucket c; sumS[c]: start of the S part of bucket c.
        int[] sumL = new int[upper + 1], sumS = new int[upper + 1];
        for (int i = 0; i < n; i++) {
            if (!ls[i]) sumS[s.applyAsInt(i)]++;
            else sumL[s.applyAsInt(i) + 1]++;
        }
        for (int c = 0; c <= upper; c++) {
            sumS[c] += sumL[c];
            if (c < upper) sumL[c + 1] += sumS[c];
        }

        int[] lmsMap = new int[n];
        Arrays.fill(lmsMap, -1);
        int m = 0;
        for (int i = 1; i < n; i++) if (!ls[i - 1] && ls[i]) lmsMap[i] = m++;
        int[] lms = new int[m];
        for (int i = 1, k = 0; i < n; i++) if (!ls[i - 1] && ls[i]) lms[k++] = i;

        int[] sa = new int[n];
        induce(s, n, upper, ls, sumL, sumS, lms, sa);

        if (m > 0) {
            // Name the LMS substrings in sorted order; equal substrings share a name.
            int[] sortedLms = new int[m];
            for (int i = 0, k = 0; i < n; i++) if (sa[i] >= 0 && lmsMap[sa[i]] != -1) sortedLms[k++] = sa[i];
            int[] recS = new int[m];
            int recUpper = 0;
            recS[lmsMap[sortedLms[0]]] = 0;
            for (int i = 1; i < m; i++) {
                int l = sortedLms[i - 1], r = sortedLms[i];
                int endL = lmsMap[l] + 1 < m ? lms[lmsMap[l] + 1] : n;
                int endR = lmsMap[r] + 1 < m ? lms[lmsMap[r] + 1] : n;
                boolean same = endL - l == endR - r;
                if (same) {
                    while (l < endL && s.applyAsInt(l) == s.applyAsInt(r)) { l++; r++; }
                    if (l == n || r == n || s.applyAsInt(l) != s.applyAsInt(r)) same = false;
                }
                if (!same) recUpper++;
                recS[lmsMap[sortedLms[i]]] = recUpper;
            }
            lmsMap = null; // free before recursing

            int[] recSa = sais(i -> recS[i], m, recUpper);
            for (int i = 0; i < m; i++) sortedLms[i] = lms[recSa[i]];
            induce(s, n, upper, ls, sumL, sumS, sortedLms, sa);
        }
        return sa;
    }

    /** Place the given LMS suffixes, then induce L-type (left to right) and S-type (right to left). */
    private static void induce(IntUnaryOperator s, int n, int upper, boolean[] ls,
                               int[] sumL, int[] sumS, int[] lms, int[] sa) {
        Arrays.fill(sa, -1);
        int[] buf = Arrays.copyOf(sumS, upper + 1);
        for (int d : lms) if (d != n) sa[buf[s.applyAsInt(d)]++] = d;
        System.arraycopy(sumL, 0, buf, 0, upper + 1);
        sa[buf[s.applyAsInt(n - 1)]++] = n - 1;
        for (int i = 0; i < n; i++) {
            int v = sa[i];
            if (v >= 1 && !ls[v - 1]) sa[buf[s.applyAsInt(v - 1)]++] = v - 1;
        }
        System.arraycopy(sumL, 0, buf, 0, upper + 1);
        for (int i = n - 1; i >= 0; i--) {
            int v = sa[i];
            if (v >= 1 && ls[v - 1]) sa[--buf[s.applyAsInt(v - 1) + 1]] = v - 1;
        }
    }

    private static int[] naive(IntUnaryOperator s, int n) {
        return java.util.stream.IntStream.range(0, n).boxed().sorted((a, b) -> {
            while (a < n && b < n) {
                int d = Integer.compare(s.applyAsInt(a), s.applyAsInt(b));
                if (d != 0) return d;
                a++; b++;
            }
            return a == n ? -1 : 1; // the shorter suffix (a proper prefix) sorts first
        }).mapToInt(Integer::intValue).toArray();
    }
}
