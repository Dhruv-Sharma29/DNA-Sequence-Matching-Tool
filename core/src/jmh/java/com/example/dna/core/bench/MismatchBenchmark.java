package com.example.dna.core.bench;

import com.example.dna.core.crispr.CrisprSearch;
import com.example.dna.core.crispr.CrisprSearch.Guide;
import com.example.dna.core.crispr.CrisprSearch.OffTarget;
import com.example.dna.core.index.FmIndex;
import com.example.dna.core.index.MismatchSearch;
import com.example.dna.core.io.PackedSequence;
import org.openjdk.jmh.annotations.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Approximate search on E. coli as the mismatch budget k grows, both strands:
 * a CRISPR guide (20 nt + NGG, the 30 validation guides in turn) and a plain
 * 20-mer with no PAM to constrain the search.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
public class MismatchBenchmark {

    @Param({"0", "1", "2", "3", "4"})
    int k;

    FmIndex fm;
    Guide[] guides;
    String[] patterns;
    int next;

    @Setup(Level.Trial)
    public void setup() {
        PackedSequence genome = Ecoli.load();
        fm = FmIndex.build("NC_000913.3", genome);
        patterns = Synthetic.substrings(genome.toString(), 256, 20, 7);
        Path file = Path.of(System.getProperty("genomescan.data", "data"), "guides", "ecoli-validation.tsv");
        try {
            guides = Files.readAllLines(file).stream()
                    .filter(l -> !l.isBlank() && !l.startsWith("#"))
                    .map(l -> l.split("\t")).map(f -> new Guide(f[0], f[1]))
                    .toArray(Guide[]::new);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Benchmark public List<OffTarget> crisprGuide() {
        return CrisprSearch.find(fm, guides[next++ % guides.length], "NGG", k);
    }

    @Benchmark public List<MismatchSearch.Hit> plain20mer() {
        return MismatchSearch.search(fm, patterns[next++ & 255], k);
    }
}
