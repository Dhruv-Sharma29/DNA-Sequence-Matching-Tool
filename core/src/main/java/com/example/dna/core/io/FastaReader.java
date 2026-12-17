package com.example.dna.core.io;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Reads multi-record FASTA, plain or gzip-compressed (detected from the magic
 * bytes, so the file name doesn't matter; bgzip's multi-member files work too).
 *
 * <p>Sequence lines are streamed base by base into a {@link PackedSequence}, so
 * a genome never sits in memory as a String. Whitespace (including CR from
 * Windows line endings) is skipped; every other non-ACGT symbol is kept in
 * place as N. Lines starting with ';' are old-style comments and are ignored.
 */
public final class FastaReader {

    private FastaReader() {}

    public static List<FastaRecord> read(Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            return read(in, Long.MAX_VALUE);
        }
    }

    /**
     * @param maxBases total bases allowed across all records; guards against
     *                 decompression bombs on untrusted input
     * @throws IllegalArgumentException if the input is not FASTA or exceeds maxBases
     */
    public static List<FastaRecord> read(InputStream in, long maxBases) throws IOException {
        BufferedInputStream buffered = new BufferedInputStream(in);
        buffered.mark(2);
        boolean gzip = buffered.read() == 0x1f && buffered.read() == 0x8b;
        buffered.reset();
        InputStream source = gzip ? new GZIPInputStream(buffered) : buffered;

        List<FastaRecord> records = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.US_ASCII));
        String header = null;
        PackedSequence.Builder seq = null;
        long total = 0;
        int lineNo = 0;
        String line;
        while ((line = reader.readLine()) != null) {
            lineNo++;
            if (line.startsWith(">")) {
                if (header != null) records.add(new FastaRecord(header, seq.build()));
                header = line.substring(1).strip();
                seq = new PackedSequence.Builder();
                continue;
            }
            if (line.startsWith(";") || line.isBlank()) continue;
            if (header == null)
                throw new IllegalArgumentException("Not FASTA: sequence data before the first '>' header (line " + lineNo + ")");
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (Character.isWhitespace(c)) continue;
                if (++total > maxBases)
                    throw new IllegalArgumentException("FASTA exceeds the limit of " + maxBases + " bases");
                seq.append(c);
            }
        }
        if (header != null) records.add(new FastaRecord(header, seq.build()));
        return records;
    }
}
