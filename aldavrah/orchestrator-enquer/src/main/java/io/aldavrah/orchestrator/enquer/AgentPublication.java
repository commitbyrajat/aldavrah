package io.aldavrah.orchestrator.enquer;

public record AgentPublication(
        String agentId,
        String name,
        int version,
        String pattern,
        String status) {
}
