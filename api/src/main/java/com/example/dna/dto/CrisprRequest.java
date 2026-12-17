package com.example.dna.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

/** Request for POST /api/crispr: off-target sites of one or more guides. */
public record CrisprRequest(
        @NotBlank(message = "genome is required")
        String genome,

        @NotEmpty(message = "guides must contain at least one guide")
        @Size(max = 100, message = "At most 100 guides per request")
        List<@NotNull @Valid Guide> guides,

        @Pattern(regexp = "[ACGTRYSWKMBDHVNacgtryswkmbdhvn]{1,8}", message = "pam must be 1-8 IUPAC codes")
        String pam,

        @Min(value = 0, message = "maxMismatches must be 0-4")
        @Max(value = 4, message = "maxMismatches must be 0-4")
        Integer maxMismatches
) {
    public CrisprRequest {
        if (pam == null) pam = "NGG";
        if (maxMismatches == null) maxMismatches = 4;
    }

    /** @param id optional label for the output; defaults to the spacer */
    public record Guide(
            @Size(max = 100, message = "guide id is limited to 100 characters")
            String id,

            @NotNull(message = "spacer is required")
            @Pattern(regexp = "[ACGTacgt]{15,30}", message = "spacer must be 15-30 bases of A, C, G, T")
            String spacer) {
    }
}
