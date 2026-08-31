package io.aldavrah.orchestrator.processor;

public record AgentQueryThread(
        String threadId,
        String agentId,
        String agentName,
        int agentVersion,
        String pattern,
        String rawYaml,
        String query,
        String traceParent,
        String traceState) {
}
