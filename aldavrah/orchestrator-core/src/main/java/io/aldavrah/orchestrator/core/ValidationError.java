package io.aldavrah.orchestrator.core;

public record ValidationError(String path, String message) {
    public ValidationError {
        if (path == null || path.isBlank()) {
            path = "$";
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be blank");
        }
    }
}
