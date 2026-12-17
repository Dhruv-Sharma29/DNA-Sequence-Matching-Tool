package com.example.dna.core.bench;

import com.example.dna.core.io.PackedSequence;

import java.util.SplittableRandom;

/** Synthetic genomes for scaling runs: uniform random A/C/G/T, fixed seed. */
final class Synthetic {
    private Synthetic() {}

    static PackedSequence random(int length, long seed) {
        SplittableRandom rnd = new SplittableRandom(seed);
        PackedSequence.Builder b = new PackedSequence.Builder();
        for (int i = 0; i < length; i++) b.append("ACGT".charAt(rnd.nextInt(4)));
        return b.build();
    }

    /** count substrings of the text, each length long, at random positions. */
    static String[] substrings(String text, int count, int length, long seed) {
        SplittableRandom rnd = new SplittableRandom(seed);
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            int start = rnd.nextInt(text.length() - length);
            out[i] = text.substring(start, start + length);
        }
        return out;
    }
}
