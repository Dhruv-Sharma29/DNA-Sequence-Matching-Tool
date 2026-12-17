package com.example.dna.core.index;

import com.example.dna.core.io.PackedSequence;
import net.jqwik.api.*;
import net.jqwik.api.constraints.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Save → memory-map → query must give the same answers as the index built in memory. */
class FmIndexFileTest {

    static Path tempFile() throws IOException {
        Path p = Files.createTempFile("genomescan", ".fmi");
        p.toFile().deleteOnExit();
        return p;
    }

    @Property(tries = 200)
    void loadedIndexAnswersLikeTheBuiltOne(@ForAll @Chars({'A', 'C', 'G', 'T', 'N'}) @StringLength(max = 800) String text,
                                           @ForAll @Chars({'A', 'C', 'G', 'T'}) @StringLength(min = 1, max = 5) String pattern)
            throws IOException {
        FmIndex built = FmIndex.build("seq1", PackedSequence.of(text));
        Path file = tempFile();
        built.save(file);
        FmIndex loaded = FmIndex.load(file);

        assertEquals("seq1", loaded.name());
        assertEquals(built.textLength(), loaded.textLength());
        assertEquals(built.sizeInBytes(), loaded.sizeInBytes());
        assertArrayEquals(FmIndexProperties.oracle(text, pattern), loaded.locate(pattern));
        assertEquals(built.searchBothStrands(pattern), loaded.searchBothStrands(pattern));
        Files.delete(file);
    }

    @Example
    void largeIndexRoundTrip() throws IOException {
        Random rnd = new Random(3);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300_000; i++) sb.append(i % 60_000 < 1_000 ? 'N' : "ACGT".charAt(rnd.nextInt(4)));
        String text = sb.toString();
        Path file = tempFile();
        FmIndex.build("big", PackedSequence.of(text)).save(file);
        FmIndex loaded = FmIndex.load(file);
        for (int k = 0; k < 300; k++) {
            int s = rnd.nextInt(text.length() - 15);
            String p = text.substring(s, s + 1 + rnd.nextInt(14)).replace('N', 'C');
            assertArrayEquals(FmIndexProperties.oracle(text, p), loaded.locate(p), p);
        }
        assertTrue(loaded.sizeInBytes() < 0.75 * text.length(), "about 0.7 bytes per base");
        Files.delete(file);
    }

    @Example
    void samplingRatesSurviveSaveAndLoad() throws IOException {
        String text = "ACGTTGCANNACGGT".repeat(200);
        Path file = tempFile();
        FmIndex.build("s", PackedSequence.of(text), 64, 7).save(file);
        FmIndex loaded = FmIndex.load(file);
        assertEquals(64, loaded.occStep());
        assertEquals(7, loaded.saStep());
        assertArrayEquals(FmIndexProperties.oracle(text, "ACGG"), loaded.locate("ACGG"));
        Files.delete(file);
    }

    @Example
    void rejectsWrongMagicVersionAndTruncation() throws IOException {
        Path file = tempFile();
        FmIndex.build("x", PackedSequence.of("ACGTNNACGTACGT".repeat(50))).save(file);
        byte[] good = Files.readAllBytes(file);

        Files.write(file, Arrays.copyOf(good, good.length / 2));
        assertThrows(IOException.class, () -> FmIndex.load(file));

        byte[] badMagic = good.clone();
        badMagic[0] ^= 1;
        Files.write(file, badMagic);
        assertThrows(IOException.class, () -> FmIndex.load(file));

        byte[] badVersion = good.clone();
        ByteBuffer.wrap(badVersion).order(ByteOrder.LITTLE_ENDIAN).putInt(4, 99);
        Files.write(file, badVersion);
        IOException e = assertThrows(IOException.class, () -> FmIndex.load(file));
        assertTrue(e.getMessage().contains("version 99"));

        Files.write(file, new byte[0]);
        assertThrows(IOException.class, () -> FmIndex.load(file));
        Files.delete(file);
    }
}
