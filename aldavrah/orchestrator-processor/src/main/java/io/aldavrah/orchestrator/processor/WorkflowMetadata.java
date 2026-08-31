package io.aldavrah.orchestrator.processor;

import java.time.OffsetDateTime;

public record WorkflowMetadata(
        String id,
        String workflowName,
        String workflowPath,
        String workflowYaml,
        String ragPath,
        String ragYaml,
        String agentPath,
        String agentYaml,
        String status,
        String jobId,
        String resultJson,
        String error,
        String traceParent,
        String traceState,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
