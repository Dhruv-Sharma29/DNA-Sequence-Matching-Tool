package com.example.dna.core.search;

import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.online.StringMatchingStrategy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Searches both DNA strands. A motif on the reverse strand appears in the
 * forward text as the reverse complement of the pattern, so the forward text
 * is searched twice and never copied.
 *
 * <p>Every hit is reported in forward-strand coordinates: the 0-based start of
 * the matched region on the + strand (the BED convention), plus its strand.
 * A reverse-complement palindrome (e.g. GAATTC) is reported on both strands,
 * as BED-producing tools do.
 */
public final class StrandedSearch {

    public record Hit(int position, char strand) {}

    private StrandedSearch() {}

    public static List<Hit> search(StringMatchingStrategy strategy, CharSequence text, String pattern) {
        List<Hit> hits = new ArrayList<>();
        for (int p : strategy.search(text, pattern).getPositions()) hits.add(new Hit(p, '+'));
        String rc = PackedSequence.of(pattern).reverseComplement().toString();
        for (int p : strategy.search(text, rc).getPositions()) hits.add(new Hit(p, '-'));
        hits.sort(Comparator.comparingInt(Hit::position).thenComparing(Hit::strand));
        return hits;
    }
}
