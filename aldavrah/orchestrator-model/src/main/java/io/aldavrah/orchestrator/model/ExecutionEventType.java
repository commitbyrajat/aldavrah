package io.aldavrah.orchestrator.model;

public enum ExecutionEventType {
    EXECUTION_STARTED,
    EXECUTION_COMPLETED,
    EXECUTION_FAILED,
    NODE_STARTED,
    NODE_COMPLETED,
    NODE_FAILED,
    HUMAN_INPUT_REQUIRED,
    HUMAN_INPUT_RECEIVED
}
