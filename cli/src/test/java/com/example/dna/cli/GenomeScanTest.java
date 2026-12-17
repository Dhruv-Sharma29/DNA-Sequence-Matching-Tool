package com.example.dna.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** End to end: FASTA → index directory → search and crispr output. */
class GenomeScanTest {

    static final String SPACER = "GACGCATAAAGATGAGACGC";

    record Result(int code, String out, String err) {}

    static Result run(String... args) {
        StringWriter out = new StringWriter(), err = new StringWriter();
        int code = GenomeScan.run(args, new PrintWriter(out, true), new PrintWriter(err, true));
        return new Result(code, out.toString(), err.toString());
    }

    @Test
    void indexThenSearchAndCrispr(@TempDir Path dir) throws Exception {
        Path fasta = dir.resolve("g.fa");
        Files.writeString(fasta, ">chr1 test\n" + "T".repeat(30) + SPACER + "TGG" + "T".repeat(30)
                + "\n>chr2\n" + "C".repeat(10) + "GACGCATAAAGATGAGACCC" + "AGG" + "C".repeat(10) + "\n>empty\n");
        Path idx = dir.resolve("idx");

        Result index = run("index", fasta.toString(), idx.toString());
        assertEquals(0, index.code(), index.err());
        assertTrue(Files.exists(idx.resolve("chr1.fmi")) && Files.exists(idx.resolve("chr2.fmi")));
        assertTrue(index.err().contains("skipping empty record empty"));

        Result search = run("search", idx.toString(), SPACER);
        assertEquals("chrom\tstart\tend\tstrand\tmismatches\ttarget\nchr1\t31\t50\t+\t0\t" + SPACER + "\n", search.out());

        Result crispr = run("crispr", idx.toString(), "--spacer", SPACER, "-k", "2");
        assertEquals(0, crispr.code(), crispr.err());
        assertEquals("guide\tchrom\tstart\tend\tstrand\tmismatches\ttarget\tpam\n"
                + SPACER + "\tchr1\t31\t53\t+\t0\t" + SPACER + "TGG\tTGG\n"
                + SPACER + "\tchr2\t11\t33\t+\t1\tGACGCATAAAGATGAGACcCAGG\tAGG\n",
                crispr.out());

        Path guides = dir.resolve("guides.txt");
        Files.writeString(guides, "# id spacer\ng1\t" + SPACER + "\n");
        Path bed = dir.resolve("out.bed");
        assertEquals(0, run("crispr", idx.toString(), "--guides", guides.toString(), "-k", "0",
                "--format", "bed", "-o", bed.toString()).code());
        assertEquals("chr1\t30\t53\tg1\t0\t+\n", Files.readString(bed)); // chr2's site has 1 mismatch
    }

    @Test
    void reportsBadInputWithoutStackTrace(@TempDir Path dir) {
        Result r = run("search", dir.toString(), "ACGT");
        assertEquals(1, r.code());
        assertTrue(r.err().startsWith("error: No .fmi index files"), r.err());

        Result bad = run("crispr", dir.toString());
        assertNotEquals(0, bad.code()); // --spacer or --guides is required
    }
}
