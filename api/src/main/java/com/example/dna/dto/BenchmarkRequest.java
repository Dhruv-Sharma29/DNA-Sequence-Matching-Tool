package com.example.dna.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request DTO for the /api/benchmark endpoint.
 */
public record BenchmarkRequest(

        @NotBlank(message = "Genome text must not be empty")
        @Size(max = Limits.MAX_TEXT, message = "Genome text is limited to " + Limits.MAX_TEXT + " characters")
        String text,

        @NotBlank(message = "Pattern must not be empty")
        @Size(max = Limits.MAX_PATTERN, message = "Pattern is limited to " + Limits.MAX_PATTERN + " characters")
        String pattern
) {}
