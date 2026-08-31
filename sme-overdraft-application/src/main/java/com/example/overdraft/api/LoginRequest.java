package com.example.overdraft.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(description = "Mobile and PAN credentials used to locate an existing overdraft application or start a new one.")
public record LoginRequest(
        @Schema(description = "Applicant mobile number.", example = "9876543210")
        @NotBlank
        @Pattern(regexp = "\\d{10}", message = "mobileNumber must be 10 digits")
        String mobileNumber,

        @Schema(description = "Applicant PAN number.", example = "ABCDE1234F")
        @NotBlank
        @Pattern(regexp = "[A-Z]{5}[0-9]{4}[A-Z]", message = "panNumber must be a valid PAN")
        String panNumber) {
}
