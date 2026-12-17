package com.example.dna.core.index;

import java.util.Arrays;

/**
 * Suffix array construction by prefix doubling (Manber–Myers) with radix sort.
 *
 * <p>Round k sorts suffixes by their first 2k symbols, using the ranks from
 * round k as (first half, second half) keys: two stable counting-sort passes,
 * O(n) per round. Rounds stop once every rank is unique, after about
 * log2(longest repeat) rounds, so O(n log n) overall.
 *
 * <p>Memory: three int[n] arrays (12 bytes per symbol) plus the counting array.
 * ponytail: fine up to ~10^7 symbols (E. coli, yeast); human chr21 wants SA-IS
 * (week 4), which needs far less working memory.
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
}
