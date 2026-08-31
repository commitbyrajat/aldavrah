package io.aldavrah.orchestrator.core;

import java.util.List;
import java.util.Objects;

public record ValidationResult(List<ValidationError> errors) {
    public ValidationResult {
        errors = List.copyOf(Objects.requireNonNullElse(errors, List.of()));
    }

    public boolean valid() {
        return errors.isEmpty();
    }

    public static ValidationResult validResult() {
        return new ValidationResult(List.of());
    }
}
