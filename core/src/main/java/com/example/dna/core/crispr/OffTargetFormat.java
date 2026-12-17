package com.example.dna.core.crispr;

import com.example.dna.core.crispr.CrisprSearch.OffTarget;

import java.io.IOException;
import java.util.List;

/**
 * Writes off-targets as BED6 or TSV.
 *
 * <p>BED keeps BED's own convention: 0-based start, exclusive end; the score
 * column holds the mismatch count. TSV uses 1-based inclusive coordinates, like
 * genome browsers display them.
 */
public final class OffTargetFormat {

    public static final String TSV_HEADER = "guide\tchrom\tstart\tend\tstrand\tmismatches\ttarget\tpam";

    private OffTargetFormat() {}

    public static void bed(List<OffTarget> hits, Appendable out) throws IOException {
        for (OffTarget h : hits)
            out.append(h.chrom()).append('\t').append(String.valueOf(h.start())).append('\t')
               .append(String.valueOf(h.end())).append('\t').append(h.guide()).append('\t')
               .append(String.valueOf(h.mismatches())).append('\t').append(h.strand()).append('\n');
    }

    /** Rows only; write {@link #TSV_HEADER} once before the first call. */
    public static void tsv(List<OffTarget> hits, Appendable out) throws IOException {
        for (OffTarget h : hits)
            out.append(h.guide()).append('\t').append(h.chrom()).append('\t')
               .append(String.valueOf(h.start() + 1)).append('\t').append(String.valueOf(h.end())).append('\t')
               .append(h.strand()).append('\t').append(String.valueOf(h.mismatches())).append('\t')
               .append(h.target()).append('\t').append(h.pam()).append('\n');
    }
}
