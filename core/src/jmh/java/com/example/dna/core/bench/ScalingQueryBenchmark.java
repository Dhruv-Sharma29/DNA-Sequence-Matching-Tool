package com.example.dna.core.bench;

import com.example.dna.core.index.FmIndex;
import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.online.*;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.TimeUnit;

/** One exact 20-mer query (forward strand) as the genome grows: FM-index vs Boyer-Moore and KMP. */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
public class ScalingQueryBenchmark {

    @Param({"10000", "100000", "1000000", "4641652", "10000000", "46000000"})
    int size;

    String text;
    FmIndex fm;
    String[] patterns;
    int next;

    final StringMatchingStrategy kmp = new KmpStrategy();
    final StringMatchingStrategy boyerMoore = new BoyerMooreStrategy();

    @Setup(Level.Trial)
    public void setup() {
        PackedSequence genome = Synthetic.random(size, 42);
        text = genome.toString();
        fm = FmIndex.build(genome);
        patterns = Synthetic.substrings(text, 256, 20, 7);
    }

    private String nextPattern() {
        return patterns[next++ & 255];
    }

    @Benchmark public int fmCount()            { return fm.count(nextPattern()); }
    @Benchmark public int[] fmLocate()         { return fm.locate(nextPattern()); }
    @Benchmark public MatchResult boyerMoore() { return boyerMoore.search(text, nextPattern()); }
    @Benchmark public MatchResult kmp()        { return kmp.search(text, nextPattern()); }
}
