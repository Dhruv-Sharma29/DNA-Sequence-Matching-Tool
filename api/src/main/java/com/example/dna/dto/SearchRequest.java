package com.example.dna.dto;

import jakarta.validation.constraints.*;

import java.util.List;

/**
 * Request for POST /api/search: exact or k-mismatch search of an indexed genome.
 *
 * @param strands "both" (default), "+" or "-"
 */
public record SearchRequest(
        @NotBlank(message = "genome is required")
        String genome,

        @NotEmpty(message = "patterns must contain at least one pattern")
        @Size(max = 100, message = "At most 100 patterns per request")
        List<@NotNull @Pattern(regexp = "[ACGTacgt]{8,64}", message = "patterns must be 8-64 bases of A, C, G, T") String> patterns,

        @Min(value = 0, message = "maxMismatches must be 0-4")
        @Max(value = 4, message = "maxMismatches must be 0-4")
        Integer maxMismatches,

        @Pattern(regexp = "both|\\+|-", message = "strands must be both, + or -")
        String strands
) {
    public SearchRequest {
        if (maxMismatches == null) maxMismatches = 0; // optional: exact search
        if (strands == null) strands = "both";
    }
}
