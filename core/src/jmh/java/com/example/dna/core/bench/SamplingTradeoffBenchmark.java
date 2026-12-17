package com.example.dna.core.bench;

import com.example.dna.core.index.FmIndex;
import com.example.dna.core.io.PackedSequence;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.TimeUnit;

/**
 * Memory/speed trade-off on E. coli: locate one 20-mer for every combination of
 * Occ checkpoint spacing and SA sampling. Index sizes come from BenchStats.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 1, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
public class SamplingTradeoffBenchmark {

    @Param({"32", "64", "128", "256", "512", "1024"})
    int occStep;

    @Param({"4", "8", "16", "32", "64", "128"})
    int saStep;

    FmIndex fm;
    String[] patterns;
    int next;

    @Setup(Level.Trial)
    public void setup() {
        PackedSequence genome = Ecoli.load();
        fm = FmIndex.build("ecoli", genome, occStep, saStep);
        patterns = Synthetic.substrings(genome.toString(), 256, 20, 7);
    }

    @Benchmark public int[] fmLocate() { return fm.locate(patterns[next++ & 255]); }
}
