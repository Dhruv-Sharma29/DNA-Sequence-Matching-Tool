package com.example.dna.core.io;

import net.jqwik.api.*;
import net.jqwik.api.constraints.IntRange;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class FastaReaderTest {

    static List<FastaRecord> read(String fasta) throws IOException {
        return FastaReader.read(new ByteArrayInputStream(fasta.getBytes(StandardCharsets.US_ASCII)), Long.MAX_VALUE);
    }

    static byte[] gzip(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(data);
        }
        return out.toByteArray();
    }

    @Provide
    Arbitrary<List<String[]>> records() {
        Arbitrary<String> header = Arbitraries.strings().alpha().numeric().withChars(' ', '_', '.', '|')
                .ofMinLength(1).ofMaxLength(30);
        Arbitrary<String> sequence = Arbitraries.strings().withChars("ACGTNacgtRY-").ofMaxLength(300);
        return Combinators.combine(header, sequence).as((h, s) -> new String[]{h, s}).list().ofMaxSize(5);
    }

    /** Write records with any line width, LF or CRLF, plain or gzip; reading gives them back. */
    @Property(tries = 300)
    void roundTrip(@ForAll("records") List<String[]> records,
                   @ForAll @IntRange(min = 1, max = 80) int width,
                   @ForAll boolean crlf, @ForAll boolean gzipped) throws IOException {
        String eol = crlf ? "\r\n" : "\n";
        StringBuilder fasta = new StringBuilder();
        for (String[] r : records) {
            fasta.append('>').append(r[0]).append(eol);
            for (int i = 0; i < r[1].length(); i += width)
                fasta.append(r[1], i, Math.min(r[1].length(), i + width)).append(eol);
        }
        byte[] bytes = fasta.toString().getBytes(StandardCharsets.US_ASCII);
        if (gzipped) bytes = gzip(bytes);

        List<FastaRecord> got = FastaReader.read(new ByteArrayInputStream(bytes), Long.MAX_VALUE);
        assertEquals(records.size(), got.size());
        for (int i = 0; i < records.size(); i++) {
            assertEquals(records.get(i)[0].strip(), got.get(i).header());
            assertEquals(PackedSequenceProperties.expected(records.get(i)[1]), got.get(i).sequence().toString());
        }
    }

    @Example
    void skipsBlankLinesAndComments() throws IOException {
        List<FastaRecord> r = read(";old comment\n>NC_000913.3 Escherichia coli\n\nACGT\n  acgN \n");
        assertEquals(1, r.size());
        assertEquals("NC_000913.3", r.get(0).id());
        assertEquals("ACGTACGN", r.get(0).sequence().toString());
    }

    @Example
    void keepsEmptyRecords() throws IOException {
        List<FastaRecord> r = read(">empty\n>full\nAC\n");
        assertEquals(0, r.get(0).sequence().length());
        assertEquals("AC", r.get(1).sequence().toString());
    }

    @Example
    void emptyInputHasNoRecords() throws IOException {
        assertTrue(read("").isEmpty());
    }

    @Example
    void sequenceBeforeHeaderIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> read("ACGT\n>a\nAC\n"));
    }

    @Example
    void baseLimitStopsOversizedInput() throws IOException {
        byte[] bomb = gzip((">a\n" + "A".repeat(10_000)).getBytes(StandardCharsets.US_ASCII));
        assertThrows(IllegalArgumentException.class,
                () -> FastaReader.read(new ByteArrayInputStream(bomb), 9_999));
        assertEquals(10_000, FastaReader.read(new ByteArrayInputStream(bomb), 10_000).get(0).sequence().length());
    }
}
