package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.WorkflowDefinition;

public interface WorkflowValidator {
    ValidationResult validate(WorkflowDefinition workflow);
}
