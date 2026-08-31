package com.example.overdraft.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "bank_statements")
public class BankStatement {
    @Id
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "journey_id", nullable = false)
    private OverdraftJourney journey;

    @Column(nullable = false)
    private String accountNumber;

    @Column(nullable = false)
    private String fileName;

    @Column(nullable = false)
    private String contentType;

    @Lob
    @Column(nullable = false)
    private byte[] content;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal derivedBalance;

    @Column(nullable = false)
    private Instant uploadedAt;

    protected BankStatement() {
    }

    public BankStatement(
            String id,
            OverdraftJourney journey,
            String accountNumber,
            String fileName,
            String contentType,
            byte[] content,
            BigDecimal derivedBalance,
            Instant uploadedAt) {
        this.id = id;
        this.journey = journey;
        this.accountNumber = accountNumber;
        this.fileName = fileName;
        this.contentType = contentType;
        this.content = content;
        this.derivedBalance = derivedBalance;
        this.uploadedAt = uploadedAt;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public String getFileName() {
        return fileName;
    }

    public BigDecimal getDerivedBalance() {
        return derivedBalance;
    }
}
