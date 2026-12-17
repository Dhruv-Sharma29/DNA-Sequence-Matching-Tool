package com.example.dna.core.bench;

import com.example.dna.core.index.FmIndex;
import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.online.MatchResult;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic numbers that are not timings, written to results/stats.json:
 * index bytes per base and bytes allocated while building (scaling sizes),
 * index bytes per base for every sampling setting (E. coli), and comparison
 * counts of the online algorithms on the adversarial cases.
 * Run with ./gradlew :core:benchStats.
 */
public final class BenchStats {

    public static void main(String[] args) throws IOException {
        Path out = Path.of(args.length > 0 ? args[0] : "results/stats.json");
        List<String> scaling = new ArrayList<>(), sampling = new ArrayList<>(), comparisons = new ArrayList<>();
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

        for (int size : new int[]{10_000, 100_000, 1_000_000, 4_641_652, 10_000_000, 46_000_000}) {
            PackedSequence genome = Synthetic.random(size, 42);
            long before = threads.getCurrentThreadAllocatedBytes();
            FmIndex fm = FmIndex.build(genome);
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            scaling.add(String.format(Locale.ROOT,
                    "{\"size\": %d, \"indexBytes\": %d, \"indexBytesPerBase\": %.4f, \"buildAllocatedBytesPerBase\": %.2f}",
                    size, fm.sizeInBytes(), fm.sizeInBytes() / (double) size, allocated / (double) size));
            System.err.println("scaling " + size);
        }

        PackedSequence ecoli = Ecoli.load();
        for (int occ : new int[]{32, 64, 128, 256, 512, 1024})
            for (int sa : new int[]{4, 8, 16, 32, 64, 128}) {
                FmIndex fm = FmIndex.build("ecoli", ecoli, occ, sa);
                sampling.add(String.format(Locale.ROOT, "{\"occStep\": %d, \"saStep\": %d, \"indexBytesPerBase\": %.4f}",
                        occ, sa, fm.sizeInBytes() / (double) ecoli.length()));
            }
        System.err.println("sampling done");

        for (String textCase : new String[]{"random", "ecoli", "ATAT", "AAAA_naiveWorst", "AAAA_boyerMooreWorst"}) {
            String[] tp = OnlineAdversarialBenchmark.textAndPattern(textCase);
            for (var e : OnlineAdversarialBenchmark.STRATEGIES.entrySet()) {
                MatchResult r = e.getValue().search(tp[0], tp[1]);
                comparisons.add(String.format(Locale.ROOT,
                        "{\"textCase\": \"%s\", \"algorithm\": \"%s\", \"comparisonsPerBase\": %.4f, \"matches\": %d}",
                        textCase, e.getKey(), r.getComparisons() / (double) tp[0].length(), r.getPositions().size()));
            }
        }

        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, "{\n  \"scaling\": [\n    " + String.join(",\n    ", scaling)
                + "\n  ],\n  \"sampling\": [\n    " + String.join(",\n    ", sampling)
                + "\n  ],\n  \"comparisons\": [\n    " + String.join(",\n    ", comparisons) + "\n  ]\n}\n");
        System.err.println("wrote " + out);
    }
}
