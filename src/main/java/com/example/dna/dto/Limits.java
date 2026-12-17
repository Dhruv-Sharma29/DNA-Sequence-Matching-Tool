package com.example.dna.dto;

/** Input caps for the request DTOs, so one request can't exhaust CPU or memory. */
final class Limits {
    static final int MAX_TEXT = 5_000_000;   // fits E. coli (~4.6 Mb)
    static final int MAX_PATTERN = 1_000;
    static final int MAX_PATTERNS = 100;
    static final int MAX_UTILS_SEQ = 10_000; // edit distance is O(n·m) time

    private Limits() {}
}
