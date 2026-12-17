package com.example.dna.core.bench;

import com.example.dna.core.online.*;
import org.openjdk.jmh.annotations.*;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The six online algorithms on 1 Mb of text, including inputs that hit their
 * worst cases. Comparison counts for the same cases come from BenchStats.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
public class OnlineAdversarialBenchmark {

    @Param({"random", "ecoli", "ATAT", "AAAA_naiveWorst", "AAAA_boyerMooreWorst"})
    String textCase;

    @Param({"Naive", "KMP", "Rabin-Karp", "Boyer-Moore", "Z-Algorithm", "Aho-Corasick"})
    String algorithm;

    String text, pattern;
    StringMatchingStrategy strategy;

    static final int N = 1_000_000;

    static final Map<String, StringMatchingStrategy> STRATEGIES = Map.of(
            "Naive", new NaiveStrategy(), "KMP", new KmpStrategy(), "Rabin-Karp", new RabinKarpStrategy(),
            "Boyer-Moore", new BoyerMooreStrategy(), "Z-Algorithm", new ZAlgorithmStrategy(),
            "Aho-Corasick", new AhoCorasickStrategy());

    /** Text and 20-nt pattern for each case. The three adversarial cases have no full match. */
    static String[] textAndPattern(String textCase) {
        return switch (textCase) {
            case "random" -> { String t = Synthetic.random(N, 42).toString(); yield new String[]{t, Synthetic.substrings(t, 1, 20, 7)[0]}; }
            case "ecoli" -> { String t = Ecoli.load().toString().substring(0, N); yield new String[]{t, Synthetic.substrings(t, 1, 20, 7)[0]}; }
            case "ATAT" -> new String[]{"AT".repeat(N / 2), "AT".repeat(9) + "AC"};          // long partial matches every 2 bases
            case "AAAA_naiveWorst" -> new String[]{"A".repeat(N), "A".repeat(19) + "C"};    // Naive: 20 comparisons per position
            case "AAAA_boyerMooreWorst" -> new String[]{"A".repeat(N), "C" + "A".repeat(19)}; // bad-character rule shifts by 1
            default -> throw new IllegalArgumentException(textCase);
        };
    }

    @Setup(Level.Trial)
    public void setup() {
        String[] tp = textAndPattern(textCase);
        text = tp[0];
        pattern = tp[1];
        strategy = STRATEGIES.get(algorithm);
    }

    @Benchmark public MatchResult search() { return strategy.search(text, pattern); }
}
