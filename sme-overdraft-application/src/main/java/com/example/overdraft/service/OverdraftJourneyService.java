package com.example.overdraft.service;

import com.example.overdraft.api.BankStatementResponse;
import com.example.overdraft.api.JourneyResponse;
import com.example.overdraft.api.LoginRequest;
import com.example.overdraft.api.PersonalDetailsRequest;
import com.example.overdraft.api.SmeDetailsResponse;
import com.example.overdraft.api.UdyamRequest;
import com.example.overdraft.domain.BankStatement;
import com.example.overdraft.domain.JourneyStatus;
import com.example.overdraft.domain.JourneyStep;
import com.example.overdraft.domain.OverdraftJourney;
import com.example.overdraft.repository.BankStatementRepository;
import com.example.overdraft.repository.OverdraftJourneyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class OverdraftJourneyService {
    private final OverdraftJourneyRepository journeys;
    private final BankStatementRepository bankStatements;
    private final Clock clock;

    @Autowired
    public OverdraftJourneyService(
            OverdraftJourneyRepository journeys,
            BankStatementRepository bankStatements) {
        this(journeys, bankStatements, Clock.systemUTC());
    }

    OverdraftJourneyService(
            OverdraftJourneyRepository journeys,
            BankStatementRepository bankStatements,
            Clock clock) {
        this.journeys = journeys;
        this.bankStatements = bankStatements;
        this.clock = clock;
    }

    @Transactional
    public JourneyResponse login(LoginRequest request) {
        return journeys.findFirstByMobileNumberAndPanNumberOrderByUpdatedAtDesc(
                        request.mobileNumber(),
                        request.panNumber())
                .map(journey -> toResponse(journey, journey.getStatus() == JourneyStatus.IN_PROGRESS, true))
                .orElseGet(() -> {
                    OverdraftJourney created = new OverdraftJourney(
                            UUID.randomUUID().toString(),
                            request.mobileNumber(),
                            request.panNumber(),
                            now());
                    return toResponse(journeys.save(created), false, false);
                });
    }

    @Transactional
    public JourneyResponse provideUdyam(String applicationNumber, UdyamRequest request) {
        OverdraftJourney journey = loadByApplicationNumber(applicationNumber);
        requireStep(journey, JourneyStep.UDYAM_REQUIRED);

        SmeDetailsResponse smeDetails = fetchSmeDetails(request.udyamNumber());
        journey.setUdyamNumber(smeDetails.udyamNumber());
        journey.setEnterpriseName(smeDetails.enterpriseName());
        journey.setEnterpriseType(smeDetails.enterpriseType());
        journey.setRegisteredAddress(smeDetails.registeredAddress());
        journey.setCurrentStep(JourneyStep.PERSONAL_DETAILS_REQUIRED);
        journey.setUpdatedAt(now());
        return toResponse(journey, false, true);
    }

    @Transactional
    public JourneyResponse providePersonalDetails(String applicationNumber, PersonalDetailsRequest request) {
        OverdraftJourney journey = loadByApplicationNumber(applicationNumber);
        requireStep(journey, JourneyStep.PERSONAL_DETAILS_REQUIRED);

        journey.setApplicantName(request.applicantName());
        journey.setEmail(request.email());
        journey.setDateOfBirth(request.dateOfBirth());
        journey.setResidentialAddress(request.residentialAddress());
        journey.setCurrentStep(JourneyStep.BANK_DETAILS_REQUIRED);
        journey.setUpdatedAt(now());
        return toResponse(journey, false, true);
    }

    @Transactional
    public JourneyResponse uploadBankStatement(String applicationNumber, String accountNumber, MultipartFile statementPdf) {
        OverdraftJourney journey = loadByApplicationNumber(applicationNumber);
        requireStep(journey, JourneyStep.BANK_DETAILS_REQUIRED);
        validateAccountNumber(accountNumber);
        byte[] content = readPdf(statementPdf);

        BankStatement statement = new BankStatement(
                UUID.randomUUID().toString(),
                journey,
                accountNumber,
                statementPdf.getOriginalFilename() == null ? "statement.pdf" : statementPdf.getOriginalFilename(),
                statementPdf.getContentType() == null ? "application/pdf" : statementPdf.getContentType(),
                content,
                deriveBalance(accountNumber),
                now());
        bankStatements.save(statement);
        journey.setNetWorth(calculateNetWorth(journey.getId()));
        journey.setUpdatedAt(now());
        return toResponse(journey, false, true);
    }

    @Transactional
    public JourneyResponse completeDocuments(String applicationNumber) {
        OverdraftJourney journey = loadByApplicationNumber(applicationNumber);
        requireStep(journey, JourneyStep.BANK_DETAILS_REQUIRED);
        if (bankStatements.findByJourneyIdOrderByAccountNumber(journey.getId()).isEmpty()) {
            throw new IllegalStateException("At least one bank statement PDF is required before submission");
        }
        journey.setNetWorth(calculateNetWorth(journey.getId()));
        journey.submit(now());
        return toResponse(journey, false, true);
    }

    @Transactional(readOnly = true)
    public JourneyResponse getApplication(String applicationNumber) {
        return toResponse(loadByApplicationNumber(applicationNumber), false, true);
    }

    private OverdraftJourney loadByApplicationNumber(String applicationNumber) {
        return journeys.findByApplicationNumber(applicationNumber)
                .orElseThrow(() -> new IllegalArgumentException("Application not found: " + applicationNumber));
    }

    private void requireStep(OverdraftJourney journey, JourneyStep expected) {
        if (journey.getStatus() != JourneyStatus.IN_PROGRESS || journey.getCurrentStep() != expected) {
            throw new IllegalStateException("Application " + journey.getApplicationNumber() + " is at "
                    + journey.getCurrentStep() + " and cannot accept " + expected + " input");
        }
    }

    private static void validateAccountNumber(String accountNumber) {
        if (accountNumber == null || !accountNumber.matches("\\d{9,18}")) {
            throw new IllegalArgumentException("accountNumber must contain 9 to 18 digits");
        }
    }

    private static byte[] readPdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("statementPdf is required");
        }
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!filename.endsWith(".pdf") && !"application/pdf".equals(contentType)) {
            throw new IllegalArgumentException("statementPdf must be a PDF");
        }
        try {
            byte[] content = file.getBytes();
            if (content.length < 4 || content[0] != '%' || content[1] != 'P'
                    || content[2] != 'D' || content[3] != 'F') {
                throw new IllegalArgumentException("statementPdf content must start with a PDF signature");
            }
            return content;
        } catch (IOException e) {
            throw new IllegalArgumentException("Unable to read statementPdf", e);
        }
    }

    private BigDecimal calculateNetWorth(String journeyId) {
        return bankStatements.findByJourneyIdOrderByAccountNumber(journeyId)
                .stream()
                .map(BankStatement::getDerivedBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal deriveBalance(String accountNumber) {
        String lastFour = accountNumber.substring(accountNumber.length() - 4);
        return new BigDecimal(lastFour).multiply(new BigDecimal("100.00")).setScale(2, RoundingMode.HALF_UP);
    }

    private static SmeDetailsResponse fetchSmeDetails(String udyamNumber) {
        String suffix = udyamNumber.substring(udyamNumber.length() - 4);
        return new SmeDetailsResponse(
                udyamNumber,
                "Udyam SME " + suffix,
                "MICRO",
                "Registered industrial estate, Bengaluru");
    }

    private JourneyResponse toResponse(OverdraftJourney journey, boolean resumed, boolean existingApplication) {
        List<BankStatementResponse> statements = bankStatements.findByJourneyIdOrderByAccountNumber(journey.getId())
                .stream()
                .map(statement -> new BankStatementResponse(
                        statement.getAccountNumber(),
                        statement.getFileName(),
                        statement.getDerivedBalance()))
                .toList();
        SmeDetailsResponse smeDetails = journey.getUdyamNumber() == null ? null : new SmeDetailsResponse(
                journey.getUdyamNumber(),
                journey.getEnterpriseName(),
                journey.getEnterpriseType(),
                journey.getRegisteredAddress());
        return new JourneyResponse(
                journey.getApplicationNumber(),
                journey.getStatus(),
                journey.getCurrentStep(),
                resumed,
                existingApplication,
                nextAction(journey.getCurrentStep()),
                smeDetails,
                journey.getNetWorth(),
                statements);
    }

    private static String nextAction(JourneyStep step) {
        return switch (step) {
            case UDYAM_REQUIRED -> "Enter Udyam number to fetch SME details";
            case PERSONAL_DETAILS_REQUIRED -> "Enter applicant personal details";
            case BANK_DETAILS_REQUIRED -> "Upload PAN-linked bank account statement PDFs";
            case APPLICATION_SUBMITTED -> "Use application number to track the overdraft request";
        };
    }

    private Instant now() {
        return Instant.now(clock);
    }
}
