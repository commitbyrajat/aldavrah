package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.WorkflowDefinition;

public interface WorkflowCompiler {
    WorkflowDefinition compile(String workflowYaml);
}
