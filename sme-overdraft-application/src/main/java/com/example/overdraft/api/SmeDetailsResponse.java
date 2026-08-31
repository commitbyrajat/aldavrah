package com.example.overdraft.api;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "SME details fetched from Udyam registration.")
public record SmeDetailsResponse(
        @Schema(example = "UDYAM-KA-12-1234567")
        String udyamNumber,

        @Schema(example = "Udyam SME 4567")
        String enterpriseName,

        @Schema(example = "MICRO")
        String enterpriseType,

        @Schema(example = "Registered industrial estate, Bengaluru")
        String registeredAddress) {
}
