package com.example.dna.core.index;

import com.example.dna.core.io.FastaReader;
import com.example.dna.core.io.FastaRecord;
import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.online.NaiveStrategy;
import com.example.dna.core.search.StrandedSearch;
import com.example.dna.core.search.StrandedSearch.Hit;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Week 3-4 exit criterion: on the real E. coli K-12 genome, the FM-index
 * returns exactly the hits of Naive, on both strands. Skipped unless
 * scripts/fetch-genomes.sh has downloaded the FASTA.
 */
class EcoliValidationTest {

    static final Path FASTA = Path.of(System.getProperty("genomescan.data", "data"), "genomes", "NC_000913.3.fasta");

    @Test
    void fmIndexMatchesNaiveOnBothStrands() throws IOException {
        assumeTrue(Files.exists(FASTA), "Run scripts/fetch-genomes.sh to enable");
        List<FastaRecord> records = FastaReader.read(FASTA);
        assertEquals(1, records.size());
        PackedSequence genome = records.get(0).sequence();
        assertEquals(4_641_652, genome.length()); // NCBI length for NC_000913.3

        long t0 = System.nanoTime();
        FmIndex fm = FmIndex.build(genome);
        long buildMs = (System.nanoTime() - t0) / 1_000_000;

        String text = genome.toString();
        Random rnd = new Random(2026);
        List<String> patterns = new ArrayList<>();
        for (int i = 0; i < 100; i++) { // genome substrings: guaranteed hits, half of them on the - strand
            int len = 8 + rnd.nextInt(33), start = rnd.nextInt(text.length() - len);
            String s = text.substring(start, start + len);
            patterns.add(i % 2 == 0 ? s : PackedSequence.of(s).reverseComplement().toString());
        }
        for (int i = 0; i < 100; i++) { // random patterns: many hits when short, usually none when long
            StringBuilder sb = new StringBuilder();
            for (int k = 6 + rnd.nextInt(7); k > 0; k--) sb.append("ACGT".charAt(rnd.nextInt(4)));
            patterns.add(sb.toString());
        }
        patterns.addAll(List.of("GATC", "GAATTC", "AAAAAAAAAA", "GCGC")); // palindromes and a homopolymer

        NaiveStrategy naive = new NaiveStrategy();
        long hits = 0;
        for (String p : patterns) {
            List<Hit> got = fm.searchBothStrands(p);
            assertEquals(StrandedSearch.search(naive, text, p), got, p);
            hits += got.size();
        }
        System.out.printf("E. coli: %,d bp, FM-index built in %,d ms, %.2f bytes/base; %d patterns, %,d hits identical to Naive%n",
                genome.length(), buildMs, fm.sizeInBytes() / (double) genome.length(), patterns.size(), hits);
    }
}
