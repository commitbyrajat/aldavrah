package com.example.overdraft.api;

import com.example.overdraft.domain.JourneyStatus;
import com.example.overdraft.domain.JourneyStep;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Current state of an SME overdraft application.")
public record JourneyResponse(
        @Schema(description = "Application number used for all subsequent API calls.", example = "ODF-A80263832A")
        String applicationNumber,

        @Schema(description = "Overall application status.", example = "IN_PROGRESS")
        JourneyStatus status,

        @Schema(description = "Current application step.", example = "UDYAM_REQUIRED")
        JourneyStep currentStep,

        @Schema(description = "True when login found an in-progress application.")
        boolean resumed,

        @Schema(description = "True when login found an already existing application in any state.")
        boolean existingApplication,

        @Schema(description = "Next action expected from the applicant.", example = "Enter Udyam number to fetch SME details")
        String nextAction,

        SmeDetailsResponse smeDetails,

        @Schema(description = "Calculated net worth derived from uploaded bank statements.", example = "1333200.00")
        BigDecimal netWorth,

        List<BankStatementResponse> bankStatements) {
}
