package com.example.dna.controller;

import com.example.dna.core.io.FastaReader;
import com.example.dna.core.io.FastaRecord;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;

/**
 * Controller for FASTA file upload and parsing.
 * Supports standard FASTA format used in bioinformatics, plain or gzipped;
 * non-ACGT symbols are kept in place as N (see core FastaReader).
 *
 * FASTA format:
 *   >header_line
 *   ATGCATGC...
 *   GATCGATC...
 */
@RestController
@RequestMapping("/api")
@Tag(name = "File Upload", description = "FASTA file upload and parsing")
public class FileController {

    /** Cap on decompressed bases, so a small gzip upload can't expand without bound. */
    static final long MAX_BASES = 10_000_000;

    @PostMapping("/upload/fasta")
    @Operation(summary = "Upload FASTA file", description = "Parse a FASTA file and return the sequences")
    public ResponseEntity<Map<String, Object>> uploadFasta(@RequestParam("file") MultipartFile file) throws IOException {

        if (file.isEmpty())
            throw new IllegalArgumentException("File is empty");

        String filename = file.getOriginalFilename();
        if (filename != null && !filename.matches("(?i).*\\.(fasta|fa|fna|txt)(\\.gz)?$"))
            throw new IllegalArgumentException("Invalid file type. Accepted: .fasta, .fa, .fna, .txt (optionally .gz)");

        List<Map<String, String>> sequences = new ArrayList<>();
        for (FastaRecord r : FastaReader.read(file.getInputStream(), MAX_BASES)) {
            Map<String, String> entry = new LinkedHashMap<>();
            entry.put("header", r.header());
            entry.put("sequence", r.sequence().toString());
            entry.put("length", String.valueOf(r.sequence().length()));
            sequences.add(entry);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("success", true);
        res.put("filename", filename);
        res.put("sequenceCount", sequences.size());
        res.put("sequences", sequences);

        return ResponseEntity.ok(res);
    }
}
