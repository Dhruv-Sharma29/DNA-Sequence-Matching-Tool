package com.example.dna.core.bench;

import com.example.dna.core.index.FmIndex;
import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.online.*;
import org.openjdk.jmh.annotations.*;

import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * One exact query (forward strand) on the E. coli genome: FM-index vs online
 * algorithms. Patterns are substrings of the genome, so each has at least one
 * hit. Online algorithms search a String, their fastest input representation.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
public class ExactSearchBenchmark {

    @Param({"12", "20"})
    int patternLength;

    String text;
    FmIndex fm;
    String[] patterns;
    int next;

    final StringMatchingStrategy naive = new NaiveStrategy();
    final StringMatchingStrategy kmp = new KmpStrategy();
    final StringMatchingStrategy boyerMoore = new BoyerMooreStrategy();

    @Setup(Level.Trial)
    public void setup() {
        PackedSequence genome = Ecoli.load();
        text = genome.toString();
        fm = FmIndex.build(genome);
        Random rnd = new Random(2026);
        patterns = new String[256];
        for (int i = 0; i < patterns.length; i++) {
            int start = rnd.nextInt(text.length() - patternLength);
            patterns[i] = text.substring(start, start + patternLength);
        }
    }

    private String nextPattern() {
        return patterns[next++ & 255];
    }

    @Benchmark public int fmCount()      { return fm.count(nextPattern()); }
    @Benchmark public int[] fmLocate()   { return fm.locate(nextPattern()); }
    @Benchmark public MatchResult naive()      { return naive.search(text, nextPattern()); }
    @Benchmark public MatchResult kmp()        { return kmp.search(text, nextPattern()); }
    @Benchmark public MatchResult boyerMoore() { return boyerMoore.search(text, nextPattern()); }
}
