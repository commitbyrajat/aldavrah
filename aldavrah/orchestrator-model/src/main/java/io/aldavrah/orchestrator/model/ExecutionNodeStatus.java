package io.aldavrah.orchestrator.model;

public enum ExecutionNodeStatus {
    PENDING,
    SCHEDULED,
    RUNNING,
    WAITING_FOR_HUMAN,
    COMPLETED,
    FAILED,
    SKIPPED,
    CANCELLED
}
