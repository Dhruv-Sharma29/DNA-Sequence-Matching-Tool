package com.example.dna.core.bench;

import com.example.dna.core.index.FmIndex;
import com.example.dna.core.index.SuffixArray;
import com.example.dna.core.io.PackedSequence;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.TimeUnit;

/** One-time index cost on the E. coli genome: suffix array builders and the full FM-index build. */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.SingleShotTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 2)
@Measurement(iterations = 5)
@Fork(2)
public class IndexBuildBenchmark {

    PackedSequence genome;
    byte[] symbols; // $=0, A..T=1..4 (E. coli has no N)

    @Setup(Level.Trial)
    public void setup() {
        genome = Ecoli.load();
        symbols = new byte[genome.length() + 1];
        for (int i = 0; i < genome.length(); i++) symbols[i] = (byte) (genome.code(i) + 1);
    }

    @Benchmark public int[] suffixArraySais()           { return SuffixArray.sais(symbols, 6); }
    @Benchmark public int[] suffixArrayPrefixDoubling() { return SuffixArray.prefixDoubling(symbols, 6); }
    @Benchmark public FmIndex fmIndexBuild()             { return FmIndex.build(genome); }
}
