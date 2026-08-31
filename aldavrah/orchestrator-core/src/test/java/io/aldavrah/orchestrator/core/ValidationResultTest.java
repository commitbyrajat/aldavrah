package io.aldavrah.orchestrator.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ValidationResultTest {
    @Test
    void validWhenNoErrorsArePresent() {
        assertTrue(ValidationResult.validResult().valid());
    }

    @Test
    void invalidWhenErrorsArePresent() {
        ValidationResult result = new ValidationResult(List.of(new ValidationError("$.spec", "missing nodes")));

        assertFalse(result.valid());
    }
}
