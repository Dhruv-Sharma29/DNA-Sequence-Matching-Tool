package com.example.dna.core.bench;

import com.example.dna.core.io.FastaReader;
import com.example.dna.core.io.PackedSequence;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Loads the E. coli K-12 genome fetched by scripts/fetch-genomes.sh. */
final class Ecoli {
    private Ecoli() {}

    static PackedSequence load() {
        Path fasta = Path.of(System.getProperty("genomescan.data", "data"), "genomes", "NC_000913.3.fasta");
        if (!Files.exists(fasta)) throw new IllegalStateException("Run scripts/fetch-genomes.sh first: " + fasta);
        try {
            return FastaReader.read(fasta).get(0).sequence();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
