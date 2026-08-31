package io.aldavrah.orchestrator.model;

public enum ExecutionStatus {
    PENDING,
    RUNNING,
    WAITING_FOR_HUMAN,
    COMPLETED,
    FAILED,
    CANCELLED
}
