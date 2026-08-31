package com.example.overdraft.api;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Uploaded bank statement summary.")
public record BankStatementResponse(
        @Schema(description = "PAN-linked bank account number.", example = "1111222233334444")
        String accountNumber,

        @Schema(description = "Uploaded PDF filename.", example = "1111222233334444-statement.pdf")
        String fileName,

        @Schema(description = "Derived account balance used in net-worth calculation.", example = "444400.00")
        BigDecimal derivedBalance) {
}
