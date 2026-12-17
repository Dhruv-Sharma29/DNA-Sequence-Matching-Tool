package com.example.dna.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request DTO for the /api/match endpoint.
 * Send either {@code pattern} or {@code patterns} (multiple patterns: AHO-CORASICK only).
 */
public record MatchRequest(

        @NotBlank(message = "Genome text must not be empty")
        @Size(max = Limits.MAX_TEXT, message = "Genome text is limited to " + Limits.MAX_TEXT + " characters")
        String text,

        @Size(max = Limits.MAX_PATTERN, message = "Pattern is limited to " + Limits.MAX_PATTERN + " characters")
        String pattern,

        @Size(max = Limits.MAX_PATTERNS, message = "At most " + Limits.MAX_PATTERNS + " patterns")
        List<@NotBlank @Size(max = Limits.MAX_PATTERN) String> patterns,

        @NotBlank(message = "Algorithm name must not be empty")
        @Pattern(regexp = "(?i)NAIVE|KMP|RABIN-KARP|BOYER-MOORE|Z-ALGORITHM|AHO-CORASICK|ALL",
                 message = "Invalid algorithm. Allowed: NAIVE, KMP, RABIN-KARP, BOYER-MOORE, Z-ALGORITHM, AHO-CORASICK, ALL")
        String algo
) {
    /** The patterns to search for: {@code patterns} if given, else the single {@code pattern}. */
    public List<String> allPatterns() {
        if (patterns != null && !patterns.isEmpty()) return patterns;
        return List.of(pattern == null ? "" : pattern);
    }
}
