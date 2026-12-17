package com.example.dna.core.crispr;

import com.example.dna.core.crispr.CrisprSearch.Guide;
import com.example.dna.core.crispr.CrisprSearch.OffTarget;
import com.example.dna.core.index.FmIndex;
import com.example.dna.core.io.FastaReader;
import com.example.dna.core.io.PackedSequence;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Week 5 exit criterion: CRISPR mode (NGG, up to 4 mismatches, both strands)
 * returns exactly the sites a brute-force scan of E. coli finds, for the 30
 * guides in data/guides/ecoli-validation.tsv. Skipped unless the genome has
 * been fetched (scripts/fetch-genomes.sh).
 */
class EcoliCrisprValidationTest {

    static final Path DATA = Path.of(System.getProperty("genomescan.data", "data"));
    static final int K = 4;

    /** Independent oracle: PAM check, then count spacer mismatches, on each strand. */
    static List<String> bruteForce(String genome, String spacer) {
        String rc = PackedSequence.of(spacer).reverseComplement().toString();
        int len = spacer.length() + 3;
        List<String> hits = new ArrayList<>();
        for (int p = 0; p + len <= genome.length(); p++) {
            // + strand: spacer, then N G G
            if (genome.charAt(p + len - 2) == 'G' && genome.charAt(p + len - 1) == 'G') {
                int mm = mismatches(genome, p, spacer);
                if (mm <= K) hits.add(p + "+" + mm);
            }
            // - strand, as written on +: C C N, then the spacer's reverse complement
            if (genome.charAt(p) == 'C' && genome.charAt(p + 1) == 'C') {
                int mm = mismatches(genome, p + 3, rc);
                if (mm <= K) hits.add(p + "-" + mm);
            }
        }
        return hits;
    }

    static int mismatches(String genome, int from, String s) {
        int mm = 0;
        for (int i = 0; i < s.length() && mm <= K; i++) if (genome.charAt(from + i) != s.charAt(i)) mm++;
        return mm;
    }

    @Test
    void crisprModeMatchesBruteForce() throws IOException {
        Path fasta = DATA.resolve("genomes/NC_000913.3.fasta"), guideFile = DATA.resolve("guides/ecoli-validation.tsv");
        assumeTrue(Files.exists(fasta), "Run scripts/fetch-genomes.sh to enable");

        PackedSequence genome = FastaReader.read(fasta).get(0).sequence();
        FmIndex fm = FmIndex.build("NC_000913.3", genome);
        String text = genome.toString();

        long searchNs = 0;
        int sites = 0, guides = 0;
        for (String line : Files.readAllLines(guideFile)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] f = line.split("\t");
            long t0 = System.nanoTime();
            List<OffTarget> hits = CrisprSearch.find(fm, new Guide(f[0], f[1]), "NGG", K);
            searchNs += System.nanoTime() - t0;
            List<String> got = hits.stream().map(h -> h.start() + "" + h.strand() + h.mismatches()).toList();
            assertEquals(bruteForce(text, f[1]), got, f[0]);
            sites += hits.size();
            guides++;
        }
        assertEquals(30, guides);
        System.out.printf("E. coli CRISPR: %d guides, %d sites with <= %d mismatches, all identical to brute force; "
                + "FM-index search %.1f ms per guide (both strands)%n", guides, sites, K, searchNs / 1e6 / guides);
    }
}
