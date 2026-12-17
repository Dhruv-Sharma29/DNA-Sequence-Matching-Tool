package com.example.dna.core.index;

import com.example.dna.core.crispr.CrisprSearch;
import com.example.dna.core.io.FastaReader;
import com.example.dna.core.io.PackedSequence;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * N handling on a real genome: human chr21 (GRCh38) has 6.6 M N in 49 runs.
 * Exact search (half the patterns right next to N-run edges) must equal
 * String.indexOf, and CRISPR mode (NGG, k <= 4) must equal a brute-force scan
 * that rejects any window containing a non-ACGT base. Skipped unless
 * scripts/fetch-genomes.sh has downloaded the FASTA; takes ~30 s.
 */
class Chr21ValidationTest {

    static final Path FASTA = Path.of(System.getProperty("genomescan.data", "data"), "genomes", "NC_000021.9.fasta");

    @Test
    void exactAndCrisprMatchBruteForceAroundNRuns() throws IOException {
        assumeTrue(Files.exists(FASTA), "Run scripts/fetch-genomes.sh to enable");
        PackedSequence genome = FastaReader.read(FASTA).get(0).sequence();
        assertEquals(46_709_983, genome.length());
        FmIndex fm = FmIndex.build("NC_000021.9", genome);
        String g = genome.toString();
        Random rnd = new Random(21);

        List<Integer> edges = new ArrayList<>();
        for (int i = 1; i < g.length(); i++) if ((g.charAt(i) == 'N') != (g.charAt(i - 1) == 'N')) edges.add(i);
        for (int checked = 0; checked < 200; ) {
            int len = 12 + rnd.nextInt(19);
            int s = checked % 2 == 0 ? edges.get(rnd.nextInt(edges.size())) + rnd.nextInt(40) - 20 : rnd.nextInt(g.length() - len);
            if (s < 0 || s + len > g.length()) continue;
            String p = g.substring(s, s + len).replace('N', 'A');
            List<Integer> want = new ArrayList<>();
            for (int i = g.indexOf(p); i >= 0; i = g.indexOf(p, i + 1)) want.add(i);
            assertArrayEquals(want.stream().mapToInt(Integer::intValue).toArray(), fm.locate(p), p);
            checked++;
        }

        for (int guides = 0; guides < 3; ) {
            int p = rnd.nextInt(g.length() - 30);
            String site = g.substring(p, p + 23);
            if (!site.matches("[ACGT]{21}GG")) continue;
            String spacer = site.substring(0, 20);
            String rc = PackedSequence.of(spacer).reverseComplement().toString();
            List<String> want = new ArrayList<>();
            for (int i = 0; i + 23 <= g.length(); i++) {
                if (g.charAt(i + 21) == 'G' && g.charAt(i + 22) == 'G' && isBase(g.charAt(i + 20))) {
                    int mm = mismatches(g, i, spacer);
                    if (mm <= 4) want.add(i + "+" + mm);
                }
                if (g.charAt(i) == 'C' && g.charAt(i + 1) == 'C' && isBase(g.charAt(i + 2))) {
                    int mm = mismatches(g, i + 3, rc);
                    if (mm <= 4) want.add(i + "-" + mm);
                }
            }
            List<String> got = CrisprSearch.find(fm, new CrisprSearch.Guide("g", spacer), "NGG", 4).stream()
                    .map(o -> o.start() + "" + o.strand() + o.mismatches()).toList();
            assertEquals(want, got, spacer);
            guides++;
        }
    }

    static boolean isBase(char c) {
        return c == 'A' || c == 'C' || c == 'G' || c == 'T';
    }

    /** Mismatches against s; any non-ACGT base rules the window out (99). */
    static int mismatches(String g, int from, String s) {
        int m = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = g.charAt(from + i);
            if (!isBase(c)) return 99;
            if (c != s.charAt(i)) m++;
        }
        return m;
    }
}
