package com.example.overdraft.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(description = "Applicant personal details captured after SME details are fetched.")
public record PersonalDetailsRequest(
        @Schema(description = "Applicant full name.", example = "Riya Sharma")
        @NotBlank String applicantName,

        @Schema(description = "Applicant email address.", example = "riya.sharma@example.com")
        @NotBlank @Email String email,

        @Schema(description = "Applicant date of birth in yyyy-MM-dd format.", example = "1988-04-12")
        @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String dateOfBirth,

        @Schema(description = "Applicant residential address.", example = "Indiranagar, Bengaluru")
        @NotBlank String residentialAddress) {
}
