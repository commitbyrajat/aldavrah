package io.aldavrah.orchestrator.mcp;

import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.Map;

public record AldavrahMcpTool(
        String name,
        String description,
        Map<String, Object> inputSchema,
        ToolSpecification specification) {

    public AldavrahMcpTool(String name, String description, Map<String, Object> inputSchema) {
        this(name, description, inputSchema, null);
    }
}
