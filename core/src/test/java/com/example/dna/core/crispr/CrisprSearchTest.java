package com.example.dna.core.crispr;

import com.example.dna.core.crispr.CrisprSearch.Guide;
import com.example.dna.core.crispr.CrisprSearch.OffTarget;
import com.example.dna.core.index.FmIndex;
import com.example.dna.core.io.PackedSequence;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CrisprSearchTest {

    static final String SPACER = "GACGCATAAAGATGAGACGC";

    static String reverseComplement(String s) {
        return PackedSequence.of(s).reverseComplement().toString();
    }

    @Test
    void findsPlusAndMinusStrandSitesWithMismatchesMarked() throws IOException {
        String flank = "T".repeat(30);
        String onTarget = SPACER + "TGG";                                   // perfect site, + strand
        String twoMismatch = "GACGCATAAAGATGAGAgGa".toUpperCase() + "AGG";   // 2 mismatches at 17, 19
        String noPam = SPACER + "TCA";                                       // perfect spacer, no PAM
        String genome = flank + onTarget + flank + reverseComplement(twoMismatch) + flank + noPam + flank;
        FmIndex fm = FmIndex.build("chrTest", PackedSequence.of(genome));

        List<OffTarget> hits = CrisprSearch.find(fm, new Guide("g1", SPACER), "NGG", 3);

        assertEquals(2, hits.size());
        OffTarget plus = hits.get(0), minus = hits.get(1);
        assertEquals(new OffTarget("g1", "chrTest", 30, 53, '+', 0, SPACER + "TGG", "TGG"), plus);
        assertEquals("chrTest", minus.chrom());
        assertEquals(30 + 23 + 30, minus.start());
        assertEquals('-', minus.strand());
        assertEquals(2, minus.mismatches());
        assertEquals("GACGCATAAAGATGAGAgGaAGG", minus.target());
        assertEquals("AGG", minus.pam());

        StringBuilder bed = new StringBuilder();
        OffTargetFormat.bed(hits, bed);
        assertEquals("chrTest\t30\t53\tg1\t0\t+\nchrTest\t83\t106\tg1\t2\t-\n", bed.toString());
        StringBuilder tsv = new StringBuilder();
        OffTargetFormat.tsv(hits.subList(0, 1), tsv);
        assertEquals("g1\tchrTest\t31\t53\t+\t0\t" + SPACER + "TGG\tTGG\n", tsv.toString());
    }

    @Test
    void mismatchLimitIsRespected() {
        String genome = "A".repeat(20) + "GACGCATAAAGATGAGAgGa".toUpperCase() + "TGG" + "A".repeat(20);
        FmIndex fm = FmIndex.build(PackedSequence.of(genome));
        assertTrue(CrisprSearch.find(fm, new Guide("g", SPACER), "NGG", 1).isEmpty());
        assertEquals(1, CrisprSearch.find(fm, new Guide("g", SPACER), "NGG", 2).size());
    }

    @Test
    void rejectsBadInput() {
        FmIndex fm = FmIndex.build(PackedSequence.of("ACGT"));
        assertThrows(IllegalArgumentException.class, () -> CrisprSearch.find(fm, new Guide("g", "ACGN" + SPACER), "NGG", 2));
        assertThrows(IllegalArgumentException.class, () -> CrisprSearch.find(fm, new Guide("g", SPACER), "NXG", 2));
        assertThrows(IllegalArgumentException.class, () -> CrisprSearch.find(fm, new Guide("g", SPACER), "NGG", 7));
    }
}
