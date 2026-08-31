package io.aldavrah.orchestrator.enquer;

import java.util.Map;

public record AgentYamlDocument(
        String apiVersion,
        String kind,
        String name,
        int version,
        String description,
        String pattern,
        Map<String, Object> root,
        Map<String, Object> spec,
        Map<String, Object> patternConfig) {
}
