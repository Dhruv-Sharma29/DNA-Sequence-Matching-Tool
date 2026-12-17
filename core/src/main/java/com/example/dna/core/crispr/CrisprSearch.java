package com.example.dna.core.crispr;

import com.example.dna.core.index.FmIndex;
import com.example.dna.core.index.MismatchSearch;
import com.example.dna.core.index.MismatchSearch.Hit;
import com.example.dna.core.index.MismatchSearch.Site;
import com.example.dna.core.io.PackedSequence;

import java.util.List;

/**
 * CRISPR off-target search: every genome site where a guide's spacer matches
 * with at most k mismatches and is followed directly by the PAM (3' PAM, as for
 * SpCas9's NGG). Mismatches are allowed only in the spacer; the PAM is an IUPAC
 * pattern that must match. Both strands are searched.
 *
 * <p>No off-target score (e.g. CFD) is computed: only mismatch counts.
 */
public final class CrisprSearch {

    public static final int MAX_MISMATCHES = 6;

    public record Guide(String id, String spacer) {}

    /**
     * @param start      0-based start on the + strand of the whole site (spacer + PAM)
     * @param end        exclusive end
     * @param target     the site 5'→3' on the strand the guide binds, spacer mismatches in lower case
     * @param pam        the genome's PAM bases on that strand
     */
    public record OffTarget(String guide, String chrom, int start, int end, char strand,
                            int mismatches, String target, String pam) {}

    private CrisprSearch() {}

    public static List<OffTarget> find(FmIndex fm, Guide guide, String pam, int maxMismatches) {
        String spacer = guide.spacer().toUpperCase();
        String p = pam.toUpperCase();
        if (!spacer.matches("[ACGT]{10,40}"))
            throw new IllegalArgumentException("Spacer must be 10-40 bases of A, C, G, T: " + guide.spacer());
        if (!p.matches("[ACGTRYSWKMBDHVN]{1,8}"))
            throw new IllegalArgumentException("PAM must be 1-8 IUPAC codes: " + pam);
        if (maxMismatches < 0 || maxMismatches > MAX_MISMATCHES)
            throw new IllegalArgumentException("Mismatches must be 0-" + MAX_MISMATCHES);

        Site[] sites = new Site[spacer.length() + p.length()];
        for (int i = 0; i < spacer.length(); i++) sites[i] = Site.base(spacer.charAt(i));
        for (int i = 0; i < p.length(); i++) sites[spacer.length() + i] = Site.required(p.charAt(i));

        return MismatchSearch.search(fm, sites, maxMismatches).stream()
                .map(h -> toOffTarget(fm.name(), guide.id(), spacer, h))
                .toList();
    }

    private static OffTarget toOffTarget(String chrom, String guideId, String spacer, Hit h) {
        String site = h.strand() == '+' ? h.target()
                : PackedSequence.of(h.target()).reverseComplement().toString();
        StringBuilder target = new StringBuilder(site);
        for (int i = 0; i < spacer.length(); i++)
            if (site.charAt(i) != spacer.charAt(i)) target.setCharAt(i, Character.toLowerCase(site.charAt(i)));
        return new OffTarget(guideId, chrom, h.position(), h.position() + site.length(), h.strand(),
                h.mismatches(), target.toString(), site.substring(spacer.length()));
    }
}
