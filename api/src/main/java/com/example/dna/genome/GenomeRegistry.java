package com.example.dna.genome;

import com.example.dna.core.index.FmIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Genomes the API can search, loaded once at startup. Each subdirectory of
 * {@code genomescan.genomes-dir} is one genome; its .fmi files (as written by
 * {@code genomescan index}) are its chromosomes. Indexes are memory-mapped,
 * so they cost page cache, not heap.
 */
@Component
public class GenomeRegistry {

    private static final Logger log = LoggerFactory.getLogger(GenomeRegistry.class);

    public record Genome(String name, List<FmIndex> chromosomes) {
        public long length() {
            return chromosomes.stream().mapToLong(FmIndex::textLength).sum();
        }

        public long indexBytes() {
            return chromosomes.stream().mapToLong(FmIndex::sizeInBytes).sum();
        }
    }

    private final Map<String, Genome> genomes = new TreeMap<>();

    public GenomeRegistry(@Value("${genomescan.genomes-dir:}") String dir) throws IOException {
        if (dir.isBlank()) {
            log.info("genomescan.genomes-dir not set: no indexed genomes available");
            return;
        }
        List<Path> subdirs;
        try (Stream<Path> s = Files.list(Path.of(dir))) {
            subdirs = s.filter(Files::isDirectory).sorted().toList();
        }
        for (Path d : subdirs) {
            List<FmIndex> chromosomes = new ArrayList<>();
            try (Stream<Path> s = Files.list(d)) {
                for (Path f : s.filter(p -> p.toString().endsWith(".fmi")).sorted().toList())
                    chromosomes.add(FmIndex.load(f));
            }
            if (chromosomes.isEmpty()) continue;
            Genome g = new Genome(d.getFileName().toString(), List.copyOf(chromosomes));
            genomes.put(g.name(), g);
            log.info("Loaded genome {}: {} sequence(s), {} bp, index {} bytes", g.name(),
                    chromosomes.size(), g.length(), g.indexBytes());
        }
    }

    public Collection<Genome> all() {
        return genomes.values();
    }

    public Genome get(String name) {
        Genome g = genomes.get(name);
        if (g == null)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown genome: " + name + ". Available: " + genomes.keySet());
        return g;
    }
}
