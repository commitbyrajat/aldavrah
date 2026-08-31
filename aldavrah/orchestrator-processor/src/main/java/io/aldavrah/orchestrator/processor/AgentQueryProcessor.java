package io.aldavrah.orchestrator.processor;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.langchain4j.AldavrahOpenAiCompatibleChatModel;
import io.aldavrah.orchestrator.memory.AldavrahAgentMemory;
import io.aldavrah.orchestrator.memory.AldavrahNoopChatMemoryStore;
import io.aldavrah.orchestrator.mcp.AldavrahAgentGatewayMcpClient;
import io.aldavrah.orchestrator.mcp.AldavrahMcpTool;
import io.aldavrah.orchestrator.mcp.AldavrahMcpToolCallResult;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.ToolExecution;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AgentQueryProcessor {
    private static final Logger LOGGER = LoggerFactory.getLogger(AgentQueryProcessor.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };
    private static final Pattern MOBILE_NUMBER = Pattern.compile("\\b\\d{10}\\b");
    private static final Pattern PAN_NUMBER = Pattern.compile("\\b[A-Z]{5}\\d{4}[A-Z]\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern APPLICATION_NUMBER = Pattern.compile("\\bODF-[A-Z0-9-]+\\b", Pattern.CASE_INSENSITIVE);
    private static final List<String> LOGIN_TOOL_NAMES = List.of("login", "api_overdraft_applications_login");
    private static final List<String> GET_APPLICATION_TOOL_NAMES = List.of(
            "getapplication",
            "api_overdraft_applications_applicationnumber");

    private final AgentQueryRepository repository;
    private final AldavrahProperties properties;
    private final AldavrahAgentMemory memory;

    public AgentQueryProcessor(AgentQueryRepository repository, AldavrahProperties properties) {
        this(repository, properties, new AldavrahNoopChatMemoryStore());
    }

    public AgentQueryProcessor(
            AgentQueryRepository repository,
            AldavrahProperties properties,
            ChatMemoryStore memoryStore) {
        this.repository = repository;
        this.properties = properties;
        this.memory = new AldavrahAgentMemory(memoryStore);
    }

    public void process(String threadId) {
        LOGGER.info("Agent query processor picked job stage=PICKED threadId={}", threadId);
        try (AldavrahTelemetry telemetry = AldavrahTelemetry.create(properties)) {
            AgentQueryThread thread = repository.markRunningAndLoad(threadId);
            LOGGER.info("Agent query thread loaded stage=RUNNING threadId={} agentId={} agentName={} pattern={}",
                    threadId, thread.agentId(), thread.agentName(), thread.pattern());
            logWorkflowStages(thread);
            String memoryId = thread.agentId();
            List<ChatMessage> priorMemory = memory.load(memoryId);
            LOGGER.info("Agent query memory loaded stage=MEMORY_LOADED threadId={} memoryId={} messages={}",
                    threadId, memoryId, priorMemory.size());
            String response = telemetry.withTraceContext(
                    AldavrahTelemetry.traceContext(thread.traceParent(), thread.traceState()),
                    () -> {
                        McpExecution mcpExecution = executeMcpTools(thread, telemetry);
                        List<ToolSpecification> toolSpecifications = toToolSpecifications(mcpExecution.tools());
                        String generatedResponse = telemetry.recordWorkflowRun(
                                thread.agentName(),
                                () -> telemetry.recordClientCall(
                                        "llm.chat",
                                        "agentgateway",
                                        Attributes.builder()
                                                .put(AttributeKey.stringKey("aldavrah.agent.id"), thread.agentId())
                                                .put(AttributeKey.stringKey("aldavrah.agent.name"), thread.agentName())
                                                .put(AttributeKey.stringKey("aldavrah.agent.pattern"), thread.pattern())
                                                .put(AttributeKey.stringKey("aldavrah.memory.id"), memoryId)
                                                .put(AttributeKey.longKey("aldavrah.mcp.tool.count"), toolSpecifications.size())
                                                .put(AttributeKey.longKey("aldavrah.mcp.call.count"), mcpExecution.calls().size())
                                                .put(AttributeKey.stringKey("rpc.system"), "openai-compatible")
                                                .put(AttributeKey.stringKey("server.address"), "agentgateway")
                                                .build(),
                                        () -> {
                                            LOGGER.info("Agent query LLM call started stage=LLM_REQUEST threadId={} agentId={} pattern={} mcpTools={} mcpCalls={}",
                                                    threadId, thread.agentId(), thread.pattern(), toolSpecifications.size(), mcpExecution.calls().size());
                                            String llmResponse = generateResponseWithTools(
                                                    thread,
                                                    priorMemory,
                                                    mcpExecution,
                                                    toolSpecifications,
                                                    telemetry);
                                            llmResponse = appendMcpEvidence(llmResponse, mcpExecution.calls());
                                            LOGGER.info("Agent query LLM call completed stage=LLM_RESPONSE threadId={} responseLength={}",
                                                    threadId, llmResponse.length());
                                            return llmResponse;
                                        }));
                        telemetry.recordClientCall(
                                "agent_memory.update",
                                "postgres",
                                Attributes.of(
                                        AttributeKey.stringKey("db.system"), "postgresql",
                                        AttributeKey.stringKey("db.name"), "agentdb",
                                        AttributeKey.stringKey("aldavrah.memory.id"), memoryId),
                                () -> {
                                    memory.appendTurn(memoryId, thread.query(), generatedResponse);
                                    LOGGER.info("Agent query memory updated stage=MEMORY_UPDATED threadId={} memoryId={}",
                                            threadId, memoryId);
                                    return null;
                                });
                        return generatedResponse;
                    });
            telemetry.flush();
            LOGGER.info("Agent query response persistence started stage=THREAD_RESPONSE_PERSIST threadId={}", threadId);
            repository.markCompleted(threadId, response);
            LOGGER.info("Agent query job completed stage=COMPLETED threadId={} responseLength={}", threadId, response.length());
        } catch (RuntimeException e) {
            repository.markFailed(threadId, e.getMessage());
            LOGGER.error("Agent query job failed stage=FAILED threadId={}", threadId, e);
            throw e;
        }
    }

    private McpExecution executeMcpTools(AgentQueryThread thread, AldavrahTelemetry telemetry) {
        List<McpToolConfig> configs = mcpToolConfigs(thread);
        if (configs.isEmpty()) {
            LOGGER.info("Agent query MCP skipped stage=MCP_CONFIG_UNAVAILABLE threadId={} reason=noMcpTools",
                    thread.threadId());
            return McpExecution.empty();
        }
        List<AldavrahMcpTool> tools = new ArrayList<>();
        List<AldavrahMcpToolCallResult> calls = new ArrayList<>();
        Map<String, String> gatewayUrlsByToolName = new LinkedHashMap<>();
        for (McpToolConfig config : configs) {
            try (AldavrahAgentGatewayMcpClient client = new AldavrahAgentGatewayMcpClient(config.gatewayUrl())) {
                telemetry.recordClientCall(
                        "mcp.initialize",
                        "agentgateway",
                        mcpAttributes(thread, config, "initialize", ""),
                        () -> {
                            LOGGER.info("Agent query MCP initialize started stage=MCP_INITIALIZE threadId={} target={} gatewayUrl={}",
                                    thread.threadId(), config.target(), config.gatewayUrl());
                            client.initialize("aldavrah-processor");
                            return null;
                        });
                List<AldavrahMcpTool> listedTools = telemetry.recordClientCall(
                        "mcp.tools.list",
                        "agentgateway",
                        mcpAttributes(thread, config, "tools/list", ""),
                        client::listTools);
                LOGGER.info("Agent query MCP tools listed stage=MCP_TOOLS_LIST threadId={} target={} tools={}",
                        thread.threadId(), config.target(), listedTools.stream().map(AldavrahMcpTool::name).toList());
                for (AldavrahMcpTool tool : listedTools) {
                    if (config.allows(tool.name())) {
                        tools.add(tool);
                        gatewayUrlsByToolName.put(normalize(tool.name()), config.gatewayUrl());
                    }
                }
                callDeterministicSmeTools(thread, telemetry, config, client, listedTools, calls);
            } catch (RuntimeException e) {
                LOGGER.warn("Agent query MCP execution failed stage=MCP_FAILED threadId={} target={} gatewayUrl={}",
                        thread.threadId(), config.target(), config.gatewayUrl(), e);
                throw e;
            }
        }
        return new McpExecution(tools, calls, gatewayUrlsByToolName);
    }

    private void callDeterministicSmeTools(
            AgentQueryThread thread,
            AldavrahTelemetry telemetry,
            McpToolConfig config,
            AldavrahAgentGatewayMcpClient client,
            List<AldavrahMcpTool> listedTools,
            List<AldavrahMcpToolCallResult> calls) {
        Map<String, AldavrahMcpTool> byName = new LinkedHashMap<>();
        for (AldavrahMcpTool tool : listedTools) {
            byName.put(normalize(tool.name()), tool);
        }
        Optional<Map<String, Object>> loginArguments = loginArguments(thread.query());
        Optional<String> loginToolName = firstAllowedToolName(config, byName, LOGIN_TOOL_NAMES);
        if (loginArguments.isPresent() && loginToolName.isPresent()) {
            AldavrahMcpToolCallResult loginResult = callMcpTool(
                    thread,
                    telemetry,
                    config,
                    client,
                    loginToolName.get(),
                    loginArguments.get());
            calls.add(loginResult);
        }
        Optional<String> applicationNumberFromLogin = calls.stream()
                .filter(call -> isLoginToolName(call.toolName()))
                .map(AldavrahMcpToolCallResult::text)
                .map(AgentQueryProcessor::applicationNumberFromToolResult)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .findFirst();
        Optional<String> getApplicationToolName = firstAllowedToolName(config, byName, GET_APPLICATION_TOOL_NAMES);
        if (applicationNumberFromLogin.isPresent() && getApplicationToolName.isPresent()) {
            calls.add(callMcpTool(
                    thread,
                    telemetry,
                    config,
                    client,
                    getApplicationToolName.get(),
                    Map.of("applicationNumber", applicationNumberFromLogin.get())));
        }
    }

    private static Optional<String> firstAllowedToolName(
            McpToolConfig config,
            Map<String, AldavrahMcpTool> toolsByName,
            List<String> candidateNames) {
        return candidateNames.stream()
                .filter(name -> config.allows(name) && toolsByName.containsKey(normalize(name)))
                .findFirst();
    }

    private AldavrahMcpToolCallResult callMcpTool(
            AgentQueryThread thread,
            AldavrahTelemetry telemetry,
            McpToolConfig config,
            AldavrahAgentGatewayMcpClient client,
            String toolName,
            Map<String, Object> arguments) {
        LOGGER.info("Agent query MCP tool call started stage=MCP_TOOL_CALL threadId={} tool={} target={}",
                thread.threadId(), toolName, config.target());
        AldavrahMcpToolCallResult result = telemetry.recordClientCall(
                "mcp.tools.call." + toolName,
                "agentgateway",
                mcpAttributes(thread, config, "tools/call", toolName),
                () -> client.callTool(toolName, arguments));
        LOGGER.info("Agent query MCP tool call completed stage=MCP_TOOL_RESULT threadId={} tool={} error={} resultLength={}",
                thread.threadId(), toolName, result.error(), result.text().length());
        return result;
    }

    private String generateResponseWithTools(
            AgentQueryThread thread,
            List<ChatMessage> priorMemory,
            McpExecution mcpExecution,
            List<ToolSpecification> toolSpecifications,
            AldavrahTelemetry telemetry) {
        AldavrahOpenAiCompatibleChatModel model = AldavrahOpenAiCompatibleChatModel.create(properties);
        String prompt = prompt(thread, priorMemory, mcpExecution.calls());
        List<McpToolConfig> configs = mcpToolConfigs(thread);
        if (toolSpecifications.isEmpty() || configs.isEmpty()) {
            return model.chat(prompt);
        }
        List<AldavrahAgentGatewayMcpClient> clients = new ArrayList<>();
        try {
            List<ToolProvider> providers = new ArrayList<>();
            for (McpToolConfig config : configs) {
                AldavrahAgentGatewayMcpClient client = new AldavrahAgentGatewayMcpClient(config.gatewayUrl());
                clients.add(client);
                providers.add(client.toolProvider(config.requiredTools()));
            }
            WorkflowAiService workflowAiService = AiServices.builder(WorkflowAiService.class)
                    .chatModel(model.chatModel())
                    .toolProviders(providers)
                    .maxToolCallingRoundTrips(4)
                    .beforeToolExecution(before -> LOGGER.info(
                            "Agent query LangChain4j MCP tool requested stage=MCP_TOOL_REQUESTED threadId={} tool={}",
                            thread.threadId(), before.request().name()))
                    .afterToolExecution(after -> recordLangChain4jToolExecution(thread, telemetry, mcpExecution, after))
                    .build();
            return nullToBlank(workflowAiService.chat(prompt));
        } finally {
            clients.forEach(AldavrahAgentGatewayMcpClient::close);
        }
    }

    private void recordLangChain4jToolExecution(
            AgentQueryThread thread,
            AldavrahTelemetry telemetry,
            McpExecution mcpExecution,
            ToolExecution execution) {
        AldavrahMcpToolCallResult result = new AldavrahMcpToolCallResult(
                execution.request().name(),
                parseArguments(execution.request().arguments()),
                execution.result(),
                execution.hasFailed());
        mcpExecution.calls().add(result);
        telemetry.recordClientCall(
                "mcp.tools.call." + execution.request().name(),
                "agentgateway",
                mcpAttributes(thread, new McpToolConfig("langchain4j", "", "agentgateway", List.of()),
                        "tools/call", execution.request().name()),
                () -> null);
        LOGGER.info("Agent query LangChain4j MCP tool completed stage=MCP_TOOL_RESULT threadId={} tool={} error={} durationMs={} resultLength={}",
                thread.threadId(),
                execution.request().name(),
                execution.hasFailed(),
                execution.duration() == null ? -1 : execution.duration().toMillis(),
                execution.result() == null ? 0 : execution.result().length());
    }

    private static List<ToolSpecification> toToolSpecifications(List<AldavrahMcpTool> tools) {
        List<ToolSpecification> specifications = new ArrayList<>();
        for (AldavrahMcpTool tool : tools) {
            try {
                if (tool.specification() != null) {
                    specifications.add(tool.specification());
                    continue;
                }
                Map<String, Object> schema = tool.inputSchema() == null || tool.inputSchema().isEmpty()
                        ? Map.of("type", "object")
                        : tool.inputSchema();
                Map<String, Object> specification = new LinkedHashMap<>();
                specification.put("name", tool.name());
                specification.put("description", tool.description());
                specification.put("parameters", schema);
                specifications.add(ToolSpecification.fromJson(JSON.writeValueAsString(specification)));
            } catch (RuntimeException | JsonProcessingException e) {
                LOGGER.warn("Skipping MCP tool specification name={} reason={}", tool.name(), e.getMessage());
            }
        }
        return specifications;
    }

    private static List<McpToolConfig> mcpToolConfigs(AgentQueryThread thread) {
        Object loaded = new Yaml().load(thread.rawYaml());
        if (!(loaded instanceof Map<?, ?> root)) {
            return List.of();
        }
        Object specValue = root.get("spec");
        if (!(specValue instanceof Map<?, ?> spec)) {
            return List.of();
        }
        Object toolsValue = spec.get("tools");
        if (!(toolsValue instanceof Map<?, ?> tools)) {
            return List.of();
        }
        List<McpToolConfig> configs = new ArrayList<>();
        tools.forEach((key, value) -> {
            if (value instanceof Map<?, ?> tool && "mcp".equals(String.valueOf(tool.get("type")))) {
                configs.add(new McpToolConfig(
                        String.valueOf(key),
                        resolvePlaceholders(stringValue(tool.get("gatewayUrl"))),
                        stringValue(tool.get("target")),
                        stringList(tool.get("requiredTools"))));
            }
        });
        return configs.stream()
                .filter(config -> !config.gatewayUrl().isBlank())
                .toList();
    }

    private static Optional<Map<String, Object>> loginArguments(String query) {
        Optional<String> mobile = firstMatch(MOBILE_NUMBER, query).map(String::toUpperCase);
        Optional<String> pan = firstMatch(PAN_NUMBER, query).map(value -> value.toUpperCase(Locale.ROOT));
        if (mobile.isEmpty() || pan.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Map.of(
                "mobileNumber", mobile.get(),
                "panNumber", pan.get()));
    }

    private static Optional<String> applicationNumber(String value) {
        return firstMatch(APPLICATION_NUMBER, value).map(text -> text.toUpperCase(Locale.ROOT));
    }

    private static Optional<String> applicationNumberFromToolResult(String toolResult) {
        try {
            Map<String, Object> value = JSON.readValue(toolResult, MAP_TYPE);
            Object applicationNumber = value.get("applicationNumber");
            if (applicationNumber != null && !String.valueOf(applicationNumber).isBlank()) {
                return Optional.of(String.valueOf(applicationNumber));
            }
        } catch (RuntimeException | IOException ignored) {
            // Fall back to regex extraction below.
        }
        return applicationNumber(toolResult);
    }

    private static Optional<String> firstMatch(Pattern pattern, String value) {
        Matcher matcher = pattern.matcher(value == null ? "" : value);
        if (matcher.find()) {
            return Optional.of(matcher.group());
        }
        return Optional.empty();
    }

    private static Map<String, Object> parseArguments(String arguments) {
        if (arguments == null || arguments.isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(arguments, MAP_TYPE);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to parse MCP tool arguments: " + arguments, e);
        }
    }

    private static Attributes mcpAttributes(
            AgentQueryThread thread,
            McpToolConfig config,
            String method,
            String toolName) {
        return Attributes.builder()
                .put(AttributeKey.stringKey("aldavrah.agent.id"), thread.agentId())
                .put(AttributeKey.stringKey("aldavrah.agent.name"), thread.agentName())
                .put(AttributeKey.stringKey("aldavrah.agent.pattern"), thread.pattern())
                .put(AttributeKey.stringKey("aldavrah.mcp.target"), config.target())
                .put(AttributeKey.stringKey("aldavrah.mcp.tool"), toolName)
                .put(AttributeKey.stringKey("rpc.system"), "jsonrpc")
                .put(AttributeKey.stringKey("rpc.method"), method)
                .put(AttributeKey.stringKey("server.address"), "agentgateway")
                .build();
    }

    private static String appendMcpEvidence(String response, List<AldavrahMcpToolCallResult> calls) {
        if (calls.isEmpty()) {
            return nullToBlank(response);
        }
        return nullToBlank(response) + "\n\nActual MCP tool executions:\n" + renderMcpExecutions(calls);
    }

    private static String renderMcpExecutions(List<AldavrahMcpToolCallResult> calls) {
        if (calls.isEmpty()) {
            return "No MCP tools executed.";
        }
        List<String> rendered = new ArrayList<>();
        for (AldavrahMcpToolCallResult call : calls) {
            rendered.add("- " + call.toolName()
                    + " error=" + call.error()
                    + " arguments=" + toJson(call.arguments())
                    + " result=" + call.text());
        }
        return String.join("\n", rendered);
    }

    private static String toJson(Map<String, Object> value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return String.valueOf(value);
        }
    }

    private static String resolvePlaceholders(String value) {
        if (value == null) {
            return "";
        }
        Matcher matcher = Pattern.compile("\\$\\{([^}:]+)(?::([^}]+))?}").matcher(value);
        StringBuilder resolved = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            String fallback = matcher.group(2) == null ? "" : matcher.group(2);
            String replacement = firstNonBlank(System.getProperty(key), System.getenv(key), fallback);
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(resolved);
        return resolved.toString();
    }

    private static List<String> stringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(String::valueOf).toList();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static boolean isLoginToolName(String value) {
        String normalizedValue = normalize(value);
        return LOGIN_TOOL_NAMES.stream().map(AgentQueryProcessor::normalize).anyMatch(normalizedValue::equals);
    }

    private static String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String nullToBlank(String value) {
        return value == null ? "" : value;
    }

    private static void logWorkflowStages(AgentQueryThread thread) {
        try {
            Object loaded = new Yaml().load(thread.rawYaml());
            if (!(loaded instanceof Map<?, ?> root)) {
                LOGGER.info("Agent workflow stage plan stage=WORKFLOW_CONFIG_UNAVAILABLE threadId={} pattern={} reason=nonMappingYaml",
                        thread.threadId(), thread.pattern());
                return;
            }
            Object specValue = root.get("spec");
            if (!(specValue instanceof Map<?, ?> spec)) {
                LOGGER.info("Agent workflow stage plan stage=WORKFLOW_CONFIG_UNAVAILABLE threadId={} pattern={} reason=missingSpec",
                        thread.threadId(), thread.pattern());
                return;
            }
            Object configValue = spec.get("patternConfig");
            if (!(configValue instanceof Map<?, ?> config)) {
                LOGGER.info("Agent workflow stage plan stage=WORKFLOW_CONFIG_UNAVAILABLE threadId={} pattern={} reason=missingPatternConfig",
                        thread.threadId(), thread.pattern());
                return;
            }
            switch (thread.pattern()) {
                case "bdi" -> LOGGER.info(
                        "Agent workflow stage plan stage=BDI_PLAN threadId={} agent={} desires={} intentionStrategy={} maxIterations={}",
                        thread.threadId(),
                        config.get("agent"),
                        listSize(config.get("desires")),
                        valueAt(config.get("intentionSelection"), "strategy"),
                        valueAt(config.get("execution"), "maxIterations"));
                case "blackboard" -> LOGGER.info(
                        "Agent workflow stage plan stage=BLACKBOARD_PLAN threadId={} board={} contributors={}",
                        thread.threadId(),
                        config.get("board"),
                        listSize(config.get("contributors")));
                case "debate" -> LOGGER.info(
                        "Agent workflow stage plan stage=DEBATE_PLAN threadId={} participants={} moderation={}",
                        thread.threadId(),
                        listSize(config.get("participants")),
                        keys(config.get("moderation")));
                case "goap" -> LOGGER.info(
                        "Agent workflow stage plan stage=GOAP_PLAN threadId={} goals={} actions={}",
                        thread.threadId(),
                        listSize(config.get("goals")),
                        listSize(config.get("actions")));
                case "p2p" -> LOGGER.info(
                        "Agent workflow stage plan stage=P2P_PLAN threadId={} peers={} protocol={}",
                        thread.threadId(),
                        listSize(config.get("peers")),
                        keys(config.get("protocol")));
                case "voting" -> LOGGER.info(
                        "Agent workflow stage plan stage=VOTING_PLAN threadId={} voters={} decision={}",
                        thread.threadId(),
                        listSize(config.get("voters")),
                        keys(config.get("decision")));
                default -> LOGGER.info(
                        "Agent workflow stage plan stage=GENERIC_PLAN threadId={} pattern={} configKeys={}",
                        thread.threadId(),
                        thread.pattern(),
                        config.keySet());
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Agent workflow stage plan logging failed threadId={} pattern={}",
                    thread.threadId(), thread.pattern(), e);
        }
    }

    private static int listSize(Object value) {
        return value instanceof List<?> list ? list.size() : 0;
    }

    private static Object valueAt(Object value, String key) {
        return value instanceof Map<?, ?> map ? map.get(key) : "";
    }

    private static Object keys(Object value) {
        return value instanceof Map<?, ?> map ? map.keySet() : List.of();
    }

    private static String prompt(
            AgentQueryThread thread,
            List<ChatMessage> priorMemory,
            List<AldavrahMcpToolCallResult> mcpCalls) {
        return """
                You are executing an Aldavrah agentic workflow document.

                Agent id: %s
                Workflow name: %s
                Version: %d
                Pattern: %s

                Workflow YAML:
                %s

                Agent memory:
                %s

                Actual MCP tool execution results:
                %s

                User query:
                %s

                Answer the query using the workflow purpose, agent roles, pattern configuration, constraints in the YAML, actual MCP tool results, and any relevant agent memory.
                Only call getapplication when login returned an application number or the user explicitly asks to fetch an existing application from the SME service.
                Do not call getapplication for application numbers provided only as facts to remember.
                Return a concise, directly usable response.
                """.formatted(
                thread.agentId(),
                thread.agentName(),
                thread.agentVersion(),
                thread.pattern(),
                thread.rawYaml(),
                AldavrahAgentMemory.render(priorMemory),
                renderMcpExecutions(mcpCalls),
                thread.query());
    }

    private record McpExecution(
            List<AldavrahMcpTool> tools,
            List<AldavrahMcpToolCallResult> calls,
            Map<String, String> gatewayUrlsByToolName) {

        static McpExecution empty() {
            return new McpExecution(List.of(), new ArrayList<>(), Map.of());
        }
    }

    private record McpToolConfig(
            String key,
            String gatewayUrl,
            String target,
            List<String> requiredTools) {

        boolean allows(String toolName) {
            if (requiredTools == null || requiredTools.isEmpty()) {
                return true;
            }
            String normalizedToolName = normalize(toolName);
            return requiredTools.stream().map(AgentQueryProcessor::normalize).anyMatch(normalizedToolName::equals);
        }
    }

    private interface WorkflowAiService {
        String chat(String message);
    }
}
