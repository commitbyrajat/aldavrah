package io.aldavrah.orchestrator.enquer;

public record AgentQueryThread(
        String threadId,
        String agentId,
        String query,
        String status,
        String jobId,
        String response,
        String error,
        String traceParent,
        String traceState) {
}
