package com.example.dna.core.bench;

import com.example.dna.core.index.FmIndex;
import com.example.dna.core.io.PackedSequence;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.TimeUnit;

/** One-time FM-index build (SA-IS + BWT + Occ + SA samples) as the genome grows. Random genomes. */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.SingleShotTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3)   // SA-IS needs a few runs to be JIT-compiled; 1 warm-up left ±300% noise
@Measurement(iterations = 5)
@Fork(1)
public class ScalingBuildBenchmark {

    @Param({"10000", "100000", "1000000", "4641652", "10000000", "46000000"})
    int size;

    PackedSequence genome;

    @Setup(Level.Trial)
    public void setup() {
        genome = Synthetic.random(size, 42);
    }

    @Benchmark public FmIndex build() { return FmIndex.build(genome); }
}
