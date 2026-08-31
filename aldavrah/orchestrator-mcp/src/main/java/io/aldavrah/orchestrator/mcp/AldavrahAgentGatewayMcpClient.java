package io.aldavrah.orchestrator.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.service.tool.ToolExecutionResult;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AldavrahAgentGatewayMcpClient implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final McpClient mcpClient;

    public AldavrahAgentGatewayMcpClient(String gatewayUrl) {
        StreamableHttpMcpTransport transport = StreamableHttpMcpTransport.builder()
                .url(gatewayUrl)
                .customHeaders(AldavrahTelemetry::currentTraceContext)
                .timeout(Duration.ofSeconds(30))
                .build();
        this.mcpClient = DefaultMcpClient.builder()
                .key("aldavrah-agentgateway-" + UUID.randomUUID())
                .clientName("aldavrah-processor")
                .clientVersion("1.0-SNAPSHOT")
                .transport(transport)
                .initializationTimeout(Duration.ofSeconds(30))
                .toolExecutionTimeout(Duration.ofSeconds(60))
                .cacheToolList(false)
                .build();
    }

    public void initialize(String clientName) {
        mcpClient.checkHealth();
    }

    public List<AldavrahMcpTool> listTools() {
        return mcpClient.listTools().stream()
                .map(AldavrahAgentGatewayMcpClient::toAldavrahTool)
                .toList();
    }

    public List<ToolSpecification> listToolSpecifications() {
        return mcpClient.listTools();
    }

    public McpToolProvider toolProvider(List<String> allowedToolNames) {
        McpToolProvider.Builder builder = McpToolProvider.builder()
                .mcpClients(mcpClient)
                .failIfOneServerFails(true);
        if (allowedToolNames != null && !allowedToolNames.isEmpty()) {
            builder.filterToolNames(allowedToolNames);
        }
        return builder.build();
    }

    public AldavrahMcpToolCallResult callTool(String toolName, Map<String, Object> arguments) {
        try {
            ToolExecutionRequest request = ToolExecutionRequest.builder()
                    .name(toolName)
                    .arguments(JSON.writeValueAsString(arguments))
                    .build();
            ToolExecutionResult result = mcpClient.executeTool(request);
            return new AldavrahMcpToolCallResult(
                    toolName,
                    arguments,
                    result.resultText(),
                    result.isError());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to serialize MCP tool arguments for " + toolName, e);
        }
    }

    @Override
    public void close() {
        try {
            mcpClient.close();
        } catch (Exception e) {
            // Closing the MCP session is best-effort; callers have already captured execution results.
        }
    }

    private static AldavrahMcpTool toAldavrahTool(ToolSpecification specification) {
        return new AldavrahMcpTool(
                specification.name(),
                specification.description(),
                inputSchema(specification),
                specification);
    }

    private static Map<String, Object> inputSchema(ToolSpecification specification) {
        try {
            Map<String, Object> json = JSON.readValue(specification.toJson(), MAP_TYPE);
            Object parameters = json.get("parameters");
            if (parameters instanceof Map<?, ?> map) {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((key, value) -> copy.put(String.valueOf(key), value));
                return copy;
            }
        } catch (RuntimeException | JsonProcessingException ignored) {
            // The original ToolSpecification is retained for LangChain4j calls.
        }
        return Map.of("type", "object");
    }
}
