package io.aldavrah.orchestrator.enquer;

public record AgentWorkflowSummary(
        String agentId,
        String name,
        int version,
        String pattern,
        String status) {
}
