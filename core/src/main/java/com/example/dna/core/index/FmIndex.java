package com.example.dna.core.index;

import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.search.StrandedSearch;
import com.example.dna.core.search.StrandedSearch.Hit;

import java.io.IOException;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;

/**
 * FM-index over one sequence: BWT, C table, checkpointed occurrence counts and
 * a sampled suffix array. Built once (SA-IS, linear time); each query then costs
 * O(m) rank queries to count hits, independent of genome size, plus at most
 * saStep - 1 LF steps to locate each hit.
 *
 * <p>Symbols: $=0, A=1, C=2, G=3, T=4, N=5. N is a real symbol of the index,
 * not replaced by a base, so a pattern of A/C/G/T can never match across an
 * N run: counts and positions are exact with no post-filtering.
 *
 * <p>Layout (about 0.7 bytes per base):
 * <ul>
 *   <li>BWT at 2 bits per row (A,C,G,T = 0..3). The single $ row and the N rows
 *       store 0 and are listed separately: N rows as sorted intervals, which stay
 *       few because suffixes inside an N run sort next to each other.</li>
 *   <li>Occ checkpoints every occStep rows for A,C,G,T (default 128: 4 ints per 128 rows).</li>
 *   <li>SA values for text positions divisible by saStep (default 32), found via a
 *       bit vector with per-word rank counts.</li>
 * </ul>
 *
 * <p>Every structure is a {@link LongBuffer}/{@link IntBuffer}: heap arrays after
 * {@link #build}, or views of a read-only memory-mapped file after {@link #load},
 * so a saved index opens without being read into the heap.
 */
public final class FmIndex {

    /** Default Occ checkpoint spacing in BWT rows. Must be a power of two, at least 32 (one word). */
    public static final int DEFAULT_OCC_STEP = 128;
    /** Default SA sampling: keep SA values for text positions that are multiples of this. */
    public static final int DEFAULT_SA_STEP = 32;

    private static final int SYMBOLS = 6; // $ A C G T N
    private static final long EVEN_BITS = 0x5555555555555555L;
    private static final int MAGIC = 0x4d465347; // "GSFM" little-endian
    private static final int VERSION = 1;

    private final String name;
    private final int occStep, occShift, saStep;
    private final int rows;            // text length + 1 (the $ row)
    private final int dollarRow;
    private final int[] c;             // c[s] = number of symbols < s in the text
    private final LongBuffer bwt;      // 2-bit codes, 32 rows per long
    private final IntBuffer occ;       // occ[block * 4 + code] = code count among real bases in bwt[0, block * occStep)
    private final IntBuffer nStart, nEnd, nBefore; // N rows: intervals [start, end); nBefore[k] = N rows in intervals < k
    private final LongBuffer sampled;  // bit r set if sa[r] % saStep == 0
    private final IntBuffer sampledBefore; // set bits in sampled[0, w)
    private final IntBuffer samples;   // sa[r] for sampled rows, in row order

    private FmIndex(String name, int occStep, int saStep, int rows, int dollarRow, int[] c, LongBuffer bwt, IntBuffer occ,
                    IntBuffer nStart, IntBuffer nEnd, IntBuffer nBefore,
                    LongBuffer sampled, IntBuffer sampledBefore, IntBuffer samples) {
        this.name = name;
        this.occStep = occStep;
        this.occShift = Integer.numberOfTrailingZeros(occStep);
        this.saStep = saStep;
        this.rows = rows;
        this.dollarRow = dollarRow;
        this.c = c;
        this.bwt = bwt;
        this.occ = occ;
        this.nStart = nStart;
        this.nEnd = nEnd;
        this.nBefore = nBefore;
        this.sampled = sampled;
        this.sampledBefore = sampledBefore;
        this.samples = samples;
    }

    public static FmIndex build(PackedSequence seq) {
        return build("", seq);
    }

    /** @param name sequence name kept with the index, e.g. the FASTA ID ("NC_000913.3") */
    public static FmIndex build(String name, PackedSequence seq) {
        return build(name, seq, DEFAULT_OCC_STEP, DEFAULT_SA_STEP);
    }

    /**
     * Build with explicit sampling rates: the memory/speed trade-off. Smaller steps
     * mean a bigger index and faster queries.
     *
     * @param occStep Occ checkpoint spacing: a power of two from 32 to 4096
     * @param saStep  SA sampling: 1 (full suffix array) to 1024
     */
    public static FmIndex build(String name, PackedSequence seq, int occStep, int saStep) {
        checkSteps(occStep, saStep);
        int n = seq.length() + 1;
        byte[] text = new byte[n];
        for (int i = 0; i < seq.length(); i++)
            text[i] = (byte) (seq.isN(i) ? 5 : seq.code(i) + 1);
        text[n - 1] = 0; // $

        int[] sa = SuffixArray.sais(text, SYMBOLS);

        int[] count = new int[SYMBOLS];
        for (byte b : text) count[b]++;
        int[] c = new int[SYMBOLS];
        for (int s = 1; s < SYMBOLS; s++) c[s] = c[s - 1] + count[s - 1];

        long[] bwt = new long[(n + 31) >>> 5];
        int[] occ = new int[(n / occStep + 1) * 4];
        IntList nStart = new IntList(), nEnd = new IntList();
        int[] running = new int[4];
        int dollarRow = -1;
        for (int r = 0; r <= n; r++) {
            if (r % occStep == 0) System.arraycopy(running, 0, occ, (r / occStep) * 4, 4);
            if (r == n) break;
            int sym = sa[r] == 0 ? 0 : text[sa[r] - 1];
            if (sym == 0) {
                dollarRow = r;
            } else if (sym == 5) {
                if (nEnd.size > 0 && nEnd.last() == r) nEnd.set(nEnd.size - 1, r + 1);
                else { nStart.add(r); nEnd.add(r + 1); }
            } else {
                bwt[r >>> 5] |= (long) (sym - 1) << ((r & 31) << 1);
                running[sym - 1]++;
            }
        }
        int[] nBefore = new int[nStart.size];
        for (int k = 1; k < nStart.size; k++) nBefore[k] = nBefore[k - 1] + nEnd.get(k - 1) - nStart.get(k - 1);

        long[] sampled = new long[(n + 63) >>> 6];
        int sampleCount = 0;
        for (int r = 0; r < n; r++)
            if (sa[r] % saStep == 0) { sampled[r >>> 6] |= 1L << r; sampleCount++; }
        int[] sampledBefore = new int[sampled.length];
        for (int w = 1; w < sampled.length; w++)
            sampledBefore[w] = sampledBefore[w - 1] + Long.bitCount(sampled[w - 1]);
        int[] samples = new int[sampleCount];
        for (int r = 0, k = 0; r < n; r++) if (sa[r] % saStep == 0) samples[k++] = sa[r];

        return new FmIndex(name, occStep, saStep, n, dollarRow, c, LongBuffer.wrap(bwt), IntBuffer.wrap(occ),
                IntBuffer.wrap(nStart.toArray()), IntBuffer.wrap(nEnd.toArray()), IntBuffer.wrap(nBefore),
                LongBuffer.wrap(sampled), IntBuffer.wrap(sampledBefore), IntBuffer.wrap(samples));
    }

    public String name() {
        return name;
    }

    /** Length of the indexed sequence (excluding the $ sentinel). */
    public int textLength() {
        return rows - 1;
    }

    /** Number of occurrences of the pattern on the forward strand. */
    public int count(CharSequence pattern) {
        long range = range(pattern);
        return (int) (range & 0xffffffffL) - (int) (range >>> 32);
    }

    /** Sorted 0-based start positions of the pattern on the forward strand. */
    public int[] locate(CharSequence pattern) {
        long range = range(pattern);
        return locateRows((int) (range >>> 32), (int) (range & 0xffffffffL));
    }

    /** Sorted text positions of SA rows [lo, hi). */
    int[] locateRows(int lo, int hi) {
        int[] hits = new int[hi - lo];
        for (int r = lo; r < hi; r++) {
            int row = r, steps = 0;
            while (!isSampled(row)) { // walk back through the text until a sampled position
                row = lf(row);
                if (++steps >= saStep) // a sound index always reaches a sample sooner
                    throw new IllegalStateException("Corrupt index: no SA sample within " + saStep + " steps");
            }
            hits[r - lo] = samples.get(sampledRank(row)) + steps;
        }
        Arrays.sort(hits);
        return hits;
    }

    /** Hits on both strands, in forward-strand coordinates (see {@link StrandedSearch}). */
    public List<Hit> searchBothStrands(String pattern) {
        return StrandedSearch.search(this::locate, pattern);
    }

    /** Bytes of the index structures (the same on the heap and on disk, give or take the header). */
    public long sizeInBytes() {
        return bwt.capacity() * 8L + occ.capacity() * 4L + (nStart.capacity() + nEnd.capacity() + nBefore.capacity()) * 4L
                + sampled.capacity() * 8L + sampledBefore.capacity() * 4L + samples.capacity() * 4L;
    }

    public int occStep() {
        return occStep;
    }

    public int saStep() {
        return saStep;
    }

    private static void checkSteps(int occStep, int saStep) {
        if (occStep < 32 || occStep > 4096 || Integer.bitCount(occStep) != 1)
            throw new IllegalArgumentException("occStep must be a power of two from 32 to 4096: " + occStep);
        if (saStep < 1 || saStep > 1024)
            throw new IllegalArgumentException("saStep must be 1 to 1024: " + saStep);
    }

    // ─── Queries ─────────────────────────────────────────────

    /** Backward search: the SA row range [lo, hi) of suffixes starting with the pattern, packed as lo << 32 | hi. */
    private long range(CharSequence pattern) {
        if (pattern.isEmpty()) return 0;
        int lo = 0, hi = rows;
        for (int i = pattern.length() - 1; i >= 0 && lo < hi; i--) {
            int code = switch (pattern.charAt(i)) {
                case 'A' -> 0; case 'C' -> 1; case 'G' -> 2; case 'T' -> 3;
                default -> -1; // anything else can never match
            };
            if (code < 0) return 0;
            lo = c[code + 1] + occ(code, lo);
            hi = c[code + 1] + occ(code, hi);
        }
        return lo < hi ? (long) lo << 32 | hi : 0;
    }

    /** Number of SA rows; [0, rows()) is the range of the empty pattern. */
    int rows() {
        return rows;
    }

    /** One backward-search step: prepend base code (0..3) to the range [lo, hi). Packed lo << 32 | hi, or 0 if empty. */
    long extend(int code, int lo, int hi) {
        int newLo = c[code + 1] + occ(code, lo), newHi = c[code + 1] + occ(code, hi);
        return newLo < newHi ? (long) newLo << 32 | newHi : 0;
    }

    /** Occurrences of base code (0..3) in bwt[0, row), excluding the $ and N rows. */
    private int occ(int code, int row) {
        int block = row >>> occShift, start = block << occShift;
        int count = occ.get(block * 4 + code);
        long pattern = code * EVEN_BITS; // the code repeated in every 2-bit slot
        int r = start;
        for (; r + 32 <= row; r += 32) count += Long.bitCount(matches(bwt.get(r >>> 5), pattern));
        if (r < row) count += Long.bitCount(matches(bwt.get(r >>> 5), pattern) & ((1L << ((row - r) << 1)) - 1));
        if (code == 0) // $ and N rows are stored as 0 (A): take them back out
            count -= nRowsBefore(row) - nRowsBefore(start) + (dollarRow >= start && dollarRow < row ? 1 : 0);
        return count;
    }

    /** One bit (the low bit of each 2-bit slot) per slot of word equal to the pattern's code. */
    private static long matches(long word, long pattern) {
        long x = word ^ pattern;
        return ~(x | x >>> 1) & EVEN_BITS;
    }

    /** N rows in [0, row). */
    private int nRowsBefore(int row) {
        int lo = 0, hi = nStart.capacity(); // first interval starting at or after row
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (nStart.get(mid) < row) lo = mid + 1; else hi = mid;
        }
        if (lo == 0) return 0;
        int k = lo - 1;
        return nBefore.get(k) + Math.min(row, nEnd.get(k)) - nStart.get(k);
    }

    /** LF mapping: the row of the suffix one position earlier in the text. */
    private int lf(int row) {
        // never the $ row: text position 0 is always sampled, so the walk stops first
        if (nRowsBefore(row + 1) != nRowsBefore(row)) return c[5] + nRowsBefore(row);
        int code = (int) (bwt.get(row >>> 5) >>> ((row & 31) << 1)) & 3;
        return c[code + 1] + occ(code, row);
    }

    private boolean isSampled(int row) {
        return (sampled.get(row >>> 6) & 1L << row) != 0;
    }

    private int sampledRank(int row) {
        return sampledBefore.get(row >>> 6) + Long.bitCount(sampled.get(row >>> 6) & ((1L << row) - 1));
    }

    // ─── File format ─────────────────────────────────────────
    //
    // Little-endian. Header: magic, version, rows, dollarRow, occStep, saStep,
    // c[6], name length + UTF-8 name, padded to 8 bytes. Then each array as
    // (long element count, elements), each section padded to 8 bytes so views
    // of the mapped file stay aligned.

    /** Write the index to a file that {@link #load} can memory-map. */
    public void save(Path path) throws IOException {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        ByteBuffer header = ByteBuffer.allocate(align8(4 * 12 + 4 + nameBytes.length)).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(MAGIC).putInt(VERSION).putInt(rows).putInt(dollarRow).putInt(occStep).putInt(saStep);
        for (int x : c) header.putInt(x);
        header.putInt(nameBytes.length).put(nameBytes);
        try (FileChannel ch = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            writeFully(ch, header.clear());
            write(ch, bwt);
            write(ch, occ);
            write(ch, nStart);
            write(ch, nEnd);
            write(ch, nBefore);
            write(ch, sampled);
            write(ch, sampledBefore);
            write(ch, samples);
        }
    }

    /** Memory-map an index written by {@link #save}. Queries read straight from the mapped file. */
    public static FmIndex load(Path path) throws IOException {
        try (FileChannel ch = FileChannel.open(path, StandardOpenOption.READ)) {
            if (ch.size() > Integer.MAX_VALUE) throw new IOException("Index file over 2 GB is not supported: " + path);
            ByteBuffer buf = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size()).order(ByteOrder.LITTLE_ENDIAN);
            try {
                if (buf.getInt() != MAGIC) throw new IOException("Not a GenomeScan FM-index: " + path);
                int version = buf.getInt();
                if (version != VERSION) throw new IOException("Unsupported index version " + version + " (expected " + VERSION + ")");
                int rows = buf.getInt(), dollarRow = buf.getInt(), occStep = buf.getInt(), saStep = buf.getInt();
                checkSteps(occStep, saStep);
                int[] c = new int[SYMBOLS];
                for (int s = 0; s < SYMBOLS; s++) c[s] = buf.getInt();
                byte[] nameBytes = new byte[buf.getInt()];
                buf.get(nameBytes);
                buf.position(align8(buf.position()));
                FmIndex fm = new FmIndex(new String(nameBytes, StandardCharsets.UTF_8), occStep, saStep, rows, dollarRow, c,
                        readLongs(buf), readInts(buf), readInts(buf), readInts(buf), readInts(buf),
                        readLongs(buf), readInts(buf), readInts(buf));
                if (buf.hasRemaining() || fm.bwt.capacity() != (rows + 31) >>> 5
                        || fm.occ.capacity() != (rows / occStep + 1) * 4)
                    throw new IOException("Corrupt index (unexpected size): " + path);
                return fm;
            } catch (BufferUnderflowException | IndexOutOfBoundsException | IllegalArgumentException | ArithmeticException e) {
                throw new IOException("Corrupt or truncated index: " + path, e);
            }
        }
    }

    private static void write(FileChannel ch, LongBuffer data) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(8 + data.capacity() * 8).order(ByteOrder.LITTLE_ENDIAN);
        b.putLong(data.capacity());
        for (int i = 0; i < data.capacity(); i++) b.putLong(data.get(i));
        writeFully(ch, b.flip());
    }

    private static void write(FileChannel ch, IntBuffer data) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(align8(8 + data.capacity() * 4)).order(ByteOrder.LITTLE_ENDIAN);
        b.putLong(data.capacity());
        for (int i = 0; i < data.capacity(); i++) b.putInt(data.get(i));
        writeFully(ch, b.clear());
    }

    private static void writeFully(FileChannel ch, ByteBuffer b) throws IOException {
        while (b.hasRemaining()) ch.write(b);
    }

    private static LongBuffer readLongs(ByteBuffer buf) {
        int bytes = Math.multiplyExact(Math.toIntExact(buf.getLong()), 8);
        LongBuffer view = buf.slice(buf.position(), bytes).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer();
        buf.position(buf.position() + bytes);
        return view;
    }

    private static IntBuffer readInts(ByteBuffer buf) {
        int bytes = Math.multiplyExact(Math.toIntExact(buf.getLong()), 4);
        IntBuffer view = buf.slice(buf.position(), bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        buf.position(align8(buf.position() + bytes));
        return view;
    }

    private static int align8(int x) {
        return (x + 7) & ~7;
    }

    /** Growable int array for the N-row intervals. */
    private static final class IntList {
        int[] a = new int[8];
        int size;
        void add(int x) { if (size == a.length) a = Arrays.copyOf(a, size * 2); a[size++] = x; }
        int get(int i) { return a[i]; }
        void set(int i, int x) { a[i] = x; }
        int last() { return a[size - 1]; }
        int[] toArray() { return Arrays.copyOf(a, size); }
    }
}
