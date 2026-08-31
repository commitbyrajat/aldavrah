package com.example.overdraft.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "overdraft_journeys")
public class OverdraftJourney {
    @Id
    private String id;

    @Column(nullable = false)
    private String mobileNumber;

    @Column(nullable = false)
    private String panNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private JourneyStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private JourneyStep currentStep;

    private String udyamNumber;
    private String enterpriseName;
    private String enterpriseType;
    private String registeredAddress;
    private String applicantName;
    private String email;
    private String dateOfBirth;
    private String residentialAddress;

    @Column(nullable = false, unique = true)
    private String applicationNumber;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal netWorth = BigDecimal.ZERO;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "journey", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<BankStatement> bankStatements = new ArrayList<>();

    protected OverdraftJourney() {
    }

    public OverdraftJourney(String id, String mobileNumber, String panNumber, Instant now) {
        this.id = id;
        this.mobileNumber = mobileNumber;
        this.panNumber = panNumber;
        this.applicationNumber = "ODF-" + id.replace("-", "").substring(0, 10).toUpperCase();
        this.status = JourneyStatus.IN_PROGRESS;
        this.currentStep = JourneyStep.UDYAM_REQUIRED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public String getId() {
        return id;
    }

    public String getMobileNumber() {
        return mobileNumber;
    }

    public String getPanNumber() {
        return panNumber;
    }

    public JourneyStatus getStatus() {
        return status;
    }

    public JourneyStep getCurrentStep() {
        return currentStep;
    }

    public void setCurrentStep(JourneyStep currentStep) {
        this.currentStep = currentStep;
    }

    public String getUdyamNumber() {
        return udyamNumber;
    }

    public void setUdyamNumber(String udyamNumber) {
        this.udyamNumber = udyamNumber;
    }

    public String getEnterpriseName() {
        return enterpriseName;
    }

    public void setEnterpriseName(String enterpriseName) {
        this.enterpriseName = enterpriseName;
    }

    public String getEnterpriseType() {
        return enterpriseType;
    }

    public void setEnterpriseType(String enterpriseType) {
        this.enterpriseType = enterpriseType;
    }

    public String getRegisteredAddress() {
        return registeredAddress;
    }

    public void setRegisteredAddress(String registeredAddress) {
        this.registeredAddress = registeredAddress;
    }

    public String getApplicantName() {
        return applicantName;
    }

    public void setApplicantName(String applicantName) {
        this.applicantName = applicantName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(String dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public String getResidentialAddress() {
        return residentialAddress;
    }

    public void setResidentialAddress(String residentialAddress) {
        this.residentialAddress = residentialAddress;
    }

    public String getApplicationNumber() {
        return applicationNumber;
    }

    public void setApplicationNumber(String applicationNumber) {
        this.applicationNumber = applicationNumber;
    }

    public BigDecimal getNetWorth() {
        return netWorth;
    }

    public void setNetWorth(BigDecimal netWorth) {
        this.netWorth = netWorth;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public List<BankStatement> getBankStatements() {
        return bankStatements;
    }

    public void submit(Instant now) {
        this.status = JourneyStatus.SUBMITTED;
        this.currentStep = JourneyStep.APPLICATION_SUBMITTED;
        this.updatedAt = now;
    }
}
