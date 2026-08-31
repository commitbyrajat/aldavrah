package io.aldavrah.orchestrator.enquer;

import org.yaml.snakeyaml.Yaml;

import java.util.Map;
import java.util.Set;

public final class AgentYamlValidator {
    private static final Set<String> SUPPORTED_PATTERNS = Set.of("bdi", "blackboard", "debate", "goap", "p2p", "voting", "workflow");

    public AgentYamlDocument validate(String yaml) {
        Object loaded = new Yaml().load(yaml);
        if (!(loaded instanceof Map<?, ?> root)) {
            throw new IllegalArgumentException("YAML must be a mapping");
        }
        Map<String, Object> document = castMap(root);
        String apiVersion = requiredString(document, "apiVersion");
        if (!"orchestrator.ai/v1".equals(apiVersion)) {
            throw new IllegalArgumentException("apiVersion must be orchestrator.ai/v1");
        }
        String kind = requiredString(document, "kind");
        if (!"AgenticWorkflow".equals(kind)) {
            throw new IllegalArgumentException("kind must be AgenticWorkflow");
        }
        Map<String, Object> metadata = requiredMap(document, "metadata");
        String name = requiredString(metadata, "name");
        int version = requiredInt(metadata, "version");
        if (version < 1) {
            throw new IllegalArgumentException("metadata.version must be >= 1");
        }
        String description = optionalString(metadata, "description");
        Map<String, Object> spec = requiredMap(document, "spec");
        String pattern = requiredString(spec, "pattern");
        if (!SUPPORTED_PATTERNS.contains(pattern)) {
            throw new IllegalArgumentException("Unsupported agentic pattern " + pattern);
        }
        Map<String, Object> patternConfig = requiredMap(spec, "patternConfig");
        validatePatternConfig(pattern, patternConfig);
        return new AgentYamlDocument(apiVersion, kind, name, version, description, pattern, document, spec, patternConfig);
    }

    private static void validatePatternConfig(String pattern, Map<String, Object> patternConfig) {
        switch (pattern) {
            case "blackboard" -> {
                requiredString(patternConfig, "board");
                requiredList(patternConfig, "contributors");
            }
            case "debate" -> {
                requiredList(patternConfig, "participants");
                requiredMap(patternConfig, "moderation");
            }
            case "goap" -> {
                requiredList(patternConfig, "goals");
                requiredList(patternConfig, "actions");
            }
            case "p2p" -> {
                requiredList(patternConfig, "peers");
                requiredMap(patternConfig, "protocol");
            }
            case "voting" -> {
                requiredList(patternConfig, "voters");
                requiredMap(patternConfig, "decision");
            }
            case "bdi" -> requiredString(patternConfig, "agent");
            case "workflow" -> {
                if (patternConfig.isEmpty()) {
                    throw new IllegalArgumentException("workflow patternConfig must not be empty");
                }
            }
            default -> throw new IllegalArgumentException("Unsupported agentic pattern " + pattern);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> value) {
        return (Map<String, Object>) value;
    }

    private static Map<String, Object> requiredMap(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException(key + " mapping is required");
        }
        return castMap(map);
    }

    private static void requiredList(Map<String, Object> source, String key) {
        if (!(source.get(key) instanceof java.util.List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException(key + " list is required");
        }
    }

    private static String requiredString(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof String string) || string.isBlank()) {
            throw new IllegalArgumentException(key + " is required");
        }
        return string;
    }

    private static String optionalString(Map<String, Object> source, String key) {
        Object value = source.get(key);
        return value instanceof String string && !string.isBlank() ? string : null;
    }

    private static int requiredInt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException(key + " integer is required");
        }
        return number.intValue();
    }
}
