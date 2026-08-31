package com.example.overdraft.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(description = "Udyam registration payload used to fetch SME details.")
public record UdyamRequest(
        @Schema(description = "Udyam registration number.", example = "UDYAM-KA-12-1234567")
        @NotBlank
        @Pattern(regexp = "UDYAM-[A-Z]{2}-\\d{2}-\\d{7}", message = "udyamNumber must match UDYAM-XX-00-0000000")
        String udyamNumber) {
}
