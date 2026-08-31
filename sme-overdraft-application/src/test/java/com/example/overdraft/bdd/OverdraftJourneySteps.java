package com.example.overdraft.bdd;

import com.example.overdraft.repository.BankStatementRepository;
import com.example.overdraft.repository.OverdraftJourneyRepository;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OverdraftJourneySteps {
    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private OverdraftJourneyRepository journeys;

    @Autowired
    private BankStatementRepository bankStatements;

    private Map<String, Object> lastBody;
    private String applicationNumber;
    private String existingApplicationNumber;

    @Given("no in-progress overdraft application exists for mobile {string} and PAN {string}")
    public void noInProgressOverdraftApplicationExists(String mobileNumber, String panNumber) {
        bankStatements.deleteAll();
        journeys.deleteAll();
    }

    @Given("an applicant has reached personal details for mobile {string} and PAN {string}")
    public void applicantHasReachedPersonalDetails(String mobileNumber, String panNumber) {
        bankStatements.deleteAll();
        journeys.deleteAll();
        postJson("/api/overdraft/applications/login", Map.of(
                "mobileNumber", mobileNumber,
                "panNumber", panNumber));
        applicationNumber = stringAt("applicationNumber");
        existingApplicationNumber = applicationNumber;
        postJson("/api/overdraft/applications/" + applicationNumber + "/udyam", Map.of(
                "udyamNumber", "UDYAM-KA-12-7654321"));
        assertEquals("PERSONAL_DETAILS_REQUIRED", stringAt("currentStep"));
    }

    @Given("an applicant has submitted an overdraft application for mobile {string} and PAN {string}")
    public void applicantHasSubmittedApplication(String mobileNumber, String panNumber) {
        bankStatements.deleteAll();
        journeys.deleteAll();
        postJson("/api/overdraft/applications/login", Map.of(
                "mobileNumber", mobileNumber,
                "panNumber", panNumber));
        applicationNumber = stringAt("applicationNumber");
        existingApplicationNumber = applicationNumber;
        postJson("/api/overdraft/applications/" + applicationNumber + "/udyam", Map.of(
                "udyamNumber", "UDYAM-KA-12-7654321"));
        postJson("/api/overdraft/applications/" + applicationNumber + "/personal-details", Map.of(
                "applicantName", "Riya Sharma",
                "email", "riya.sharma@example.com",
                "dateOfBirth", "1988-04-12",
                "residentialAddress", "Indiranagar, Bengaluru"));
        uploadPdfStatement("1111222233334444");
        postJson("/api/overdraft/applications/" + applicationNumber + "/complete-documents", Map.of());
        assertEquals("SUBMITTED", stringAt("status"));
    }

    @When("the applicant logs in with mobile {string} and PAN {string}")
    public void applicantLogsIn(String mobileNumber, String panNumber) {
        postJson("/api/overdraft/applications/login", Map.of(
                "mobileNumber", mobileNumber,
                "panNumber", panNumber));
        applicationNumber = stringAt("applicationNumber");
    }

    @Then("a new overdraft application number is issued at {string}")
    public void newApplicationNumberIsIssuedAt(String expectedStep) {
        assertFalse(booleanAt("resumed"));
        assertFalse(booleanAt("existingApplication"));
        assertEquals("IN_PROGRESS", stringAt("status"));
        assertEquals(expectedStep, stringAt("currentStep"));
        assertNotNull(applicationNumber);
        assertTrue(applicationNumber.startsWith("ODF-"));
    }

    @Then("the API asks the applicant to enter the Udyam number")
    public void apiAsksForUdyamNumber() {
        assertTrue(stringAt("nextAction").contains("Udyam number"));
    }

    @When("the applicant submits Udyam number {string}")
    public void applicantSubmitsUdyamNumber(String udyamNumber) {
        postJson("/api/overdraft/applications/" + applicationNumber + "/udyam", Map.of("udyamNumber", udyamNumber));
    }

    @Then("SME details are fetched for {string}")
    public void smeDetailsAreFetched(String udyamNumber) {
        Map<String, Object> smeDetails = mapAt("smeDetails");
        assertEquals(udyamNumber, smeDetails.get("udyamNumber"));
        assertTrue(String.valueOf(smeDetails.get("enterpriseName")).startsWith("Udyam SME"));
    }

    @Then("the application asks for personal details")
    public void applicationAsksForPersonalDetails() {
        assertEquals("PERSONAL_DETAILS_REQUIRED", stringAt("currentStep"));
        assertTrue(stringAt("nextAction").contains("personal details"));
    }

    @When("the applicant submits personal details")
    public void applicantSubmitsPersonalDetails() {
        postJson("/api/overdraft/applications/" + applicationNumber + "/personal-details", Map.of(
                "applicantName", "Riya Sharma",
                "email", "riya.sharma@example.com",
                "dateOfBirth", "1988-04-12",
                "residentialAddress", "Indiranagar, Bengaluru"));
    }

    @Then("the application asks for PAN-linked bank account statements")
    public void applicationAsksForPanLinkedBankAccountStatements() {
        assertEquals("BANK_DETAILS_REQUIRED", stringAt("currentStep"));
        assertTrue(stringAt("nextAction").contains("bank account statement PDFs"));
    }

    @When("the applicant uploads PDF statements for bank accounts")
    public void applicantUploadsPdfStatementsForBankAccounts(DataTable dataTable) {
        for (Map<String, String> row : dataTable.asMaps()) {
            uploadPdfStatement(row.get("accountNumber"));
        }
        assertEquals(2, listSizeAt("bankStatements"));
    }

    @When("the applicant completes document upload")
    public void applicantCompletesDocumentUpload() {
        postJson("/api/overdraft/applications/" + applicationNumber + "/complete-documents", Map.of());
    }

    @Then("the same application number is submitted")
    public void sameApplicationNumberIsSubmitted() {
        assertEquals("SUBMITTED", stringAt("status"));
        assertEquals("APPLICATION_SUBMITTED", stringAt("currentStep"));
        assertEquals(applicationNumber, stringAt("applicationNumber"));
    }

    @Then("the calculated net worth is {string}")
    public void calculatedNetWorthIs(String expectedNetWorth) {
        assertEquals(0, new BigDecimal(expectedNetWorth)
                .compareTo(new BigDecimal(String.valueOf(lastBody.get("netWorth")))));
    }

    @Then("the existing overdraft application number is returned at {string}")
    public void existingApplicationNumberIsReturnedAt(String expectedStep) {
        assertTrue(booleanAt("resumed"));
        assertTrue(booleanAt("existingApplication"));
        assertEquals("IN_PROGRESS", stringAt("status"));
        assertEquals(expectedStep, stringAt("currentStep"));
        assertEquals(existingApplicationNumber, stringAt("applicationNumber"));
    }

    @Then("the submitted overdraft application number is returned for tracking")
    public void submittedApplicationNumberIsReturnedForTracking() {
        assertFalse(booleanAt("resumed"));
        assertTrue(booleanAt("existingApplication"));
        assertEquals("SUBMITTED", stringAt("status"));
        assertEquals("APPLICATION_SUBMITTED", stringAt("currentStep"));
        assertEquals(existingApplicationNumber, stringAt("applicationNumber"));
        assertTrue(stringAt("nextAction").contains("application number"));
    }

    @Then("the API asks the applicant to continue with personal details")
    public void apiAsksApplicantToContinueWithPersonalDetails() {
        assertTrue(stringAt("nextAction").contains("personal details"));
    }

    @SuppressWarnings("unchecked")
    private void postJson(String path, Map<String, Object> body) {
        ResponseEntity<Map> response = rest.postForEntity(path, body, Map.class);
        assertEquals(200, response.getStatusCode().value(), String.valueOf(response.getBody()));
        lastBody = response.getBody();
        assertNotNull(lastBody);
    }

    @SuppressWarnings("unchecked")
    private void uploadPdfStatement(String accountNumber) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("accountNumber", accountNumber);
        body.add("statementPdf", new PdfResource(accountNumber));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        ResponseEntity<Map> response = rest.exchange(
                "/api/overdraft/applications/" + applicationNumber + "/bank-statements",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                Map.class);
        assertEquals(200, response.getStatusCode().value(), String.valueOf(response.getBody()));
        lastBody = response.getBody();
        assertNotNull(lastBody);
    }

    private String stringAt(String key) {
        Object value = lastBody.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    private boolean booleanAt(String key) {
        Object value = lastBody.get(key);
        return Boolean.TRUE.equals(value);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> mapAt(String key) {
        Object value = lastBody.get(key);
        assertTrue(value instanceof Map<?, ?>, "Expected map at " + key + " but got " + value);
        return (Map<String, Object>) value;
    }

    private int listSizeAt(String key) {
        Object value = lastBody.get(key);
        assertTrue(value instanceof java.util.List<?>, "Expected list at " + key + " but got " + value);
        return ((java.util.List<?>) value).size();
    }

    private static final class PdfResource extends ByteArrayResource {
        private final String accountNumber;

        private PdfResource(String accountNumber) {
            super(("%PDF-1.4\nstatement for " + accountNumber + "\n%%EOF").getBytes(StandardCharsets.UTF_8));
            this.accountNumber = accountNumber;
        }

        @Override
        public String getFilename() {
            return accountNumber + "-statement.pdf";
        }
    }
}
