package com.example.dna.core.io;

/** One FASTA record: the header line without '>', and its sequence. */
public record FastaRecord(String header, PackedSequence sequence) {

    /** The sequence ID: the header up to the first whitespace (e.g. "NC_000913.3"). */
    public String id() {
        int space = header.indexOf(' ');
        return space < 0 ? header : header.substring(0, space);
    }
}
