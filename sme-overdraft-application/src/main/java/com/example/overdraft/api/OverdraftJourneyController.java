package com.example.overdraft.api;

import com.example.overdraft.service.OverdraftJourneyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@Validated
@Tag(name = "SME Overdraft Applications", description = "Start, resume, update, submit, and track SME overdraft applications.")
@RequestMapping("/api/overdraft/applications")
public class OverdraftJourneyController {
    private final OverdraftJourneyService service;

    public OverdraftJourneyController(OverdraftJourneyService service) {
        this.service = service;
    }

    @PostMapping("/login")
    @Operation(
            operationId = "login",
            summary = "Start or locate an overdraft application",
            description = "Uses mobile number and PAN to return an existing application number or create a new in-progress application.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Application located or created",
                            content = @Content(schema = @Schema(implementation = JourneyResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid mobile number or PAN")
            }
    )
    public JourneyResponse login(@Valid @RequestBody LoginRequest request) {
        return service.login(request);
    }

    @GetMapping("/{applicationNumber}")
    @Operation(
            operationId = "getApplication",
            summary = "Get application status",
            description = "Returns the current state and next action for an application number.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Application state returned",
                            content = @Content(schema = @Schema(implementation = JourneyResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Application number not found")
            }
    )
    public JourneyResponse getApplication(
            @Parameter(description = "Application number returned by login.", example = "ODF-A80263832A")
            @PathVariable String applicationNumber) {
        return service.getApplication(applicationNumber);
    }

    @PostMapping("/{applicationNumber}/udyam")
    @Operation(
            operationId = "provideUdyam",
            summary = "Submit Udyam number",
            description = "Stores the Udyam number, fetches SME details, and advances the application to personal details.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "SME details fetched",
                            content = @Content(schema = @Schema(implementation = JourneyResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid state, application number, or Udyam number")
            }
    )
    public JourneyResponse provideUdyam(
            @Parameter(description = "Application number returned by login.", example = "ODF-A80263832A")
            @PathVariable String applicationNumber,
            @Valid @RequestBody UdyamRequest request) {
        return service.provideUdyam(applicationNumber, request);
    }

    @PostMapping("/{applicationNumber}/personal-details")
    @Operation(
            operationId = "providePersonalDetails",
            summary = "Submit personal details",
            description = "Stores applicant personal details and advances the application to bank statement upload.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Personal details accepted",
                            content = @Content(schema = @Schema(implementation = JourneyResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid state, application number, or personal details")
            }
    )
    public JourneyResponse providePersonalDetails(
            @Parameter(description = "Application number returned by login.", example = "ODF-A80263832A")
            @PathVariable String applicationNumber,
            @Valid @RequestBody PersonalDetailsRequest request) {
        return service.providePersonalDetails(applicationNumber, request);
    }

    @PostMapping(path = "/{applicationNumber}/bank-statements", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            operationId = "uploadBankStatement",
            summary = "Upload a bank statement PDF",
            description = "Accepts one PAN-linked account number and its PDF statement, then recalculates application net worth.",
            parameters = {
                    @Parameter(name = "accountNumber", in = ParameterIn.QUERY,
                            description = "PAN-linked bank account number.", example = "1111222233334444")
            },
            responses = {
                    @ApiResponse(responseCode = "200", description = "Bank statement accepted",
                            content = @Content(schema = @Schema(implementation = JourneyResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid state, application number, account number, or PDF")
            }
    )
    public JourneyResponse uploadBankStatement(
            @Parameter(description = "Application number returned by login.", example = "ODF-A80263832A")
            @PathVariable String applicationNumber,
            @RequestParam @Pattern(regexp = "\\d{9,18}") String accountNumber,
            @Parameter(description = "Bank statement PDF file.", content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE))
            @RequestParam MultipartFile statementPdf) {
        return service.uploadBankStatement(applicationNumber, accountNumber, statementPdf);
    }

    @PostMapping("/{applicationNumber}/complete-documents")
    @Operation(
            operationId = "completeDocuments",
            summary = "Submit application after document upload",
            description = "Validates that at least one bank statement PDF is uploaded and marks the application submitted.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Application submitted",
                            content = @Content(schema = @Schema(implementation = JourneyResponse.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid state, missing documents, or application number")
            }
    )
    public JourneyResponse completeDocuments(
            @Parameter(description = "Application number returned by login.", example = "ODF-A80263832A")
            @PathVariable String applicationNumber) {
        return service.completeDocuments(applicationNumber);
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> handleBadRequest(RuntimeException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidation(MethodArgumentNotValidException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", "Invalid request: " + e.getFieldError().getDefaultMessage()));
    }
}
