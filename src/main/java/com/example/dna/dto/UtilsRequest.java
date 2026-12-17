package com.example.dna.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request DTO for the /api/dna/utils endpoint.
 */
public record UtilsRequest(

        @NotBlank(message = "Operation must not be empty")
        String op,

        @NotBlank(message = "Sequence must not be empty")
        @Size(max = Limits.MAX_UTILS_SEQ, message = "Sequence is limited to " + Limits.MAX_UTILS_SEQ + " characters")
        String seq,

        @Size(max = Limits.MAX_UTILS_SEQ, message = "Second sequence is limited to " + Limits.MAX_UTILS_SEQ + " characters")
        String seq2,

        @Min(value = 1, message = "k must be at least 1")
        int k
) {
    /** Provide default k=3 when not supplied */
    public UtilsRequest {
        if (k <= 0) k = 3;
    }
}
