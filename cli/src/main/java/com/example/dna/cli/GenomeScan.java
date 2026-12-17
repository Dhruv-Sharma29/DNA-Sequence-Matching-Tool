package com.example.dna.cli;

import com.example.dna.core.crispr.CrisprSearch;
import com.example.dna.core.crispr.CrisprSearch.Guide;
import com.example.dna.core.crispr.OffTargetFormat;
import com.example.dna.core.index.FmIndex;
import com.example.dna.core.index.MismatchSearch;
import com.example.dna.core.index.MismatchSearch.Hit;
import com.example.dna.core.io.FastaReader;
import com.example.dna.core.io.FastaRecord;
import com.example.dna.core.io.PackedSequence;
import picocli.CommandLine;
import picocli.CommandLine.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

@Command(name = "genomescan", mixinStandardHelpOptions = true, version = "genomescan 3.0-dev",
        description = "Index genomes once, then search them: exact, k-mismatch and CRISPR off-target.",
        subcommands = {GenomeScan.Index.class, GenomeScan.Search.class, GenomeScan.Crispr.class})
public class GenomeScan implements Runnable {

    @Spec
    Model.CommandSpec spec;

    public static void main(String[] args) {
        System.exit(run(args, new PrintWriter(System.out, true), new PrintWriter(System.err, true)));
    }

    /** Entry point that tests call with their own writers. */
    static int run(String[] args, PrintWriter out, PrintWriter err) {
        CommandLine cli = new CommandLine(new GenomeScan()).setOut(out).setErr(err);
        cli.setExecutionExceptionHandler((e, cmd, parsed) -> {
            if (!(e instanceof IllegalArgumentException || e instanceof IOException)) throw e;
            cmd.getErr().println("error: " + e.getMessage());
            return 1;
        });
        return cli.execute(args);
    }

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    // ─── index ───────────────────────────────────────────────

    @Command(name = "index", description = "Build one FM-index file (<id>.fmi) per FASTA record.")
    static class Index implements Callable<Integer> {
        @Spec Model.CommandSpec spec;
        @Parameters(index = "0", description = "FASTA or FASTA.gz file") Path fasta;
        @Parameters(index = "1", description = "Output directory") Path outDir;

        @Override
        public Integer call() throws IOException {
            PrintWriter err = spec.commandLine().getErr();
            Files.createDirectories(outDir);
            for (FastaRecord r : FastaReader.read(fasta)) {
                if (r.sequence().length() == 0) {
                    err.println("skipping empty record " + r.id());
                    continue;
                }
                long t0 = System.nanoTime();
                FmIndex fm = FmIndex.build(r.id(), r.sequence());
                Path file = outDir.resolve(r.id().replaceAll("[^A-Za-z0-9._-]", "_") + ".fmi");
                fm.save(file);
                err.printf("%s: %,d bp -> %s (%.2f bytes/base, %,d ms)%n", r.id(), r.sequence().length(), file,
                        fm.sizeInBytes() / (double) r.sequence().length(), (System.nanoTime() - t0) / 1_000_000);
            }
            return 0;
        }
    }

    // ─── search ──────────────────────────────────────────────

    @Command(name = "search", description = "Find a pattern on both strands, with up to k mismatches. Prints TSV (1-based).")
    static class Search implements Callable<Integer> {
        @Spec Model.CommandSpec spec;
        @Parameters(index = "0", description = "Index file (.fmi) or a directory of them") Path index;
        @Parameters(index = "1", description = "Pattern (A, C, G, T)") String pattern;
        @Option(names = {"-k", "--mismatches"}, defaultValue = "0", description = "Maximum mismatches (0-6, default ${DEFAULT-VALUE})")
        int k;

        @Override
        public Integer call() throws IOException {
            String p = pattern.toUpperCase();
            if (!p.matches("[ACGT]+")) throw new IllegalArgumentException("Pattern may only contain A, C, G, T");
            if (k < 0 || k > CrisprSearch.MAX_MISMATCHES) throw new IllegalArgumentException("-k must be 0-" + CrisprSearch.MAX_MISMATCHES);
            PrintWriter out = spec.commandLine().getOut();
            out.println("chrom\tstart\tend\tstrand\tmismatches\ttarget");
            for (FmIndex fm : loadIndexes(index))
                for (Hit h : MismatchSearch.search(fm, p, k)) {
                    String target = h.strand() == '+' ? h.target()
                            : PackedSequence.of(h.target()).reverseComplement().toString();
                    out.printf("%s\t%d\t%d\t%c\t%d\t%s%n", fm.name(), h.position() + 1, h.position() + p.length(),
                            h.strand(), h.mismatches(), target);
                }
            out.flush();
            return 0;
        }
    }

    // ─── crispr ──────────────────────────────────────────────

    @Command(name = "crispr", description = "Find CRISPR off-target sites: spacer with up to k mismatches, followed by the PAM.")
    static class Crispr implements Callable<Integer> {
        enum Format { tsv, bed }

        static class Guides {
            @Option(names = "--spacer", description = "One spacer (e.g. 20 nt, without the PAM)") String spacer;
            @Option(names = "--guides", description = "File with one guide per line: <id><TAB><spacer>, or just <spacer>") Path file;
        }

        @Spec Model.CommandSpec spec;
        @Parameters(index = "0", description = "Index file (.fmi) or a directory of them") Path index;
        @ArgGroup(multiplicity = "1") Guides guides;
        @Option(names = "--pam", defaultValue = "NGG", description = "3' PAM as IUPAC codes (default ${DEFAULT-VALUE})") String pam;
        @Option(names = {"-k", "--mismatches"}, defaultValue = "4", description = "Maximum spacer mismatches (0-6, default ${DEFAULT-VALUE})") int k;
        @Option(names = "--format", defaultValue = "tsv", description = "tsv (1-based) or bed (0-based), default ${DEFAULT-VALUE}") Format format;
        @Option(names = {"-o", "--output"}, description = "Output file (default: standard output)") Path output;

        @Override
        public Integer call() throws IOException {
            List<Guide> list = guides.spacer != null ? List.of(new Guide(guides.spacer, guides.spacer)) : readGuides(guides.file);
            List<FmIndex> indexes = loadIndexes(index);
            Writer out = output == null ? spec.commandLine().getOut()
                    : Files.newBufferedWriter(output, StandardCharsets.UTF_8);
            try {
                if (format == Format.tsv) out.append(OffTargetFormat.TSV_HEADER).append('\n');
                for (Guide g : list)
                    for (FmIndex fm : indexes) {
                        var hits = CrisprSearch.find(fm, g, pam, k);
                        if (format == Format.bed) OffTargetFormat.bed(hits, out);
                        else OffTargetFormat.tsv(hits, out);
                    }
            } finally {
                if (output != null) out.close(); else out.flush();
            }
            return 0;
        }

        static List<Guide> readGuides(Path file) throws IOException {
            List<Guide> list = new ArrayList<>();
            for (String line : Files.readAllLines(file)) {
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] f = line.split("\\s+");
                list.add(f.length >= 2 ? new Guide(f[0], f[1]) : new Guide(f[0], f[0]));
            }
            if (list.isEmpty()) throw new IllegalArgumentException("No guides in " + file);
            return list;
        }
    }

    /** One .fmi file, or every .fmi file in a directory (sorted by name). */
    static List<FmIndex> loadIndexes(Path path) throws IOException {
        List<Path> files;
        if (Files.isDirectory(path)) {
            try (Stream<Path> s = Files.list(path)) {
                files = s.filter(p -> p.toString().endsWith(".fmi")).sorted().toList();
            }
        } else {
            files = List.of(path);
        }
        if (files.isEmpty()) throw new IllegalArgumentException("No .fmi index files in " + path);
        List<FmIndex> indexes = new ArrayList<>();
        for (Path f : files) indexes.add(FmIndex.load(f));
        return indexes;
    }
}
