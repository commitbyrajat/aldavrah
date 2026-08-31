package io.aldavrah.orchestrator.pattern.bdi;

import io.aldavrah.orchestrator.core.AgentInvocation;
import io.aldavrah.orchestrator.core.InvocationResult;
import io.aldavrah.orchestrator.core.InvocationService;
import io.aldavrah.orchestrator.core.RagInvocation;
import io.aldavrah.orchestrator.core.WorkflowInvocation;
import io.aldavrah.orchestrator.jobrunr.AldavrahJobRunr;
import io.aldavrah.orchestrator.langchain4j.AldavrahChatModel;
import io.aldavrah.orchestrator.memory.AldavrahAgentMemory;
import io.aldavrah.orchestrator.memory.AldavrahNoopChatMemoryStore;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;
import io.aldavrah.orchestrator.rag.AldavrahQdrantRagClient;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class AldavrahBdiWorkflowInvocationService implements InvocationService {
    private static final List<Float> DEFAULT_QUERY_VECTOR = List.of(0.12f, 0.48f, 0.31f, 0.09f);

    private final AldavrahChatModel chatModel;
    private final AldavrahQdrantRagClient ragClient;
    private final AldavrahJobRunr jobRunr;
    private final AldavrahTelemetry telemetry;
    private final Map<String, String> resourceYamlByPath;
    private final AldavrahAgentMemory memory;

    public AldavrahBdiWorkflowInvocationService(
            AldavrahChatModel chatModel,
            AldavrahQdrantRagClient ragClient,
            AldavrahJobRunr jobRunr,
            AldavrahTelemetry telemetry) {
        this(chatModel, ragClient, jobRunr, telemetry, Map.of());
    }

    public AldavrahBdiWorkflowInvocationService(
            AldavrahChatModel chatModel,
            AldavrahQdrantRagClient ragClient,
            AldavrahJobRunr jobRunr,
            AldavrahTelemetry telemetry,
            Map<String, String> resourceYamlByPath) {
        this(chatModel, ragClient, jobRunr, telemetry, resourceYamlByPath, new AldavrahNoopChatMemoryStore());
    }

    public AldavrahBdiWorkflowInvocationService(
            AldavrahChatModel chatModel,
            AldavrahQdrantRagClient ragClient,
            AldavrahJobRunr jobRunr,
            AldavrahTelemetry telemetry,
            Map<String, String> resourceYamlByPath,
            ChatMemoryStore memoryStore) {
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel");
        this.ragClient = Objects.requireNonNull(ragClient, "ragClient");
        this.jobRunr = Objects.requireNonNull(jobRunr, "jobRunr");
        this.telemetry = Objects.requireNonNull(telemetry, "telemetry");
        this.resourceYamlByPath = Map.copyOf(Objects.requireNonNull(resourceYamlByPath, "resourceYamlByPath"));
        this.memory = new AldavrahAgentMemory(Objects.requireNonNull(memoryStore, "memoryStore"));
    }

    @Override
    public InvocationResult invokeAgent(AgentInvocation invocation) {
        throw new UnsupportedOperationException("Direct agent invocation is not implemented by the BDI workflow service");
    }

    @Override
    public InvocationResult invokeRag(RagInvocation invocation) {
        throw new UnsupportedOperationException("Direct RAG invocation is not implemented by the BDI workflow service");
    }

    @Override
    public InvocationResult invokeWorkflow(WorkflowInvocation invocation) {
        Map<String, Object> workflow = loadYaml("/workflows/" + invocation.workflowName() + ".yaml");
        Map<String, Object> metadata = mapAt(workflow, "metadata");
        Map<String, Object> spec = mapAt(workflow, "spec");
        Map<String, Object> patternConfig = mapAt(spec, "patternConfig");

        String workflowName = stringAt(metadata, "name");
        if (!workflowName.equals(invocation.workflowName())) {
            throw new IllegalArgumentException("Workflow resource name " + workflowName
                    + " does not match invocation " + invocation.workflowName());
        }
        if (!"bdi".equals(stringAt(spec, "pattern"))) {
            throw new IllegalArgumentException("Workflow " + workflowName + " is not a BDI workflow");
        }

        String agentRef = resolveAgentRef(spec, patternConfig);
        String ragRef = resolveRagRef(spec);
        Map<String, Object> agent = mapAt(mapAt(loadYaml("/agents/" + agentRef + ".yaml"), "agents"), agentRef);
        loadYaml("/rag/" + ragRef + ".yaml");
        String memoryType = resolveMemoryType(agent);
        String memoryId = memoryId(workflowName, agentRef, invocation);
        List<ChatMessage> priorMemory = "postgres".equals(memoryType) ? memory.load(memoryId) : List.of();

        List<String> beliefs = collectBeliefs(patternConfig, invocation.input());
        List<String> selectedDesires = selectDesires(patternConfig);
        String marketContext = telemetry.recordClientCall(
                "qdrant.retrieve",
                "qdrant",
                Attributes.of(
                        AttributeKey.stringKey("db.system"), "qdrant",
                        AttributeKey.stringKey("db.name"), ragRef,
                        AttributeKey.stringKey("server.address"), "qdrant"),
                () -> ragClient.retrieveText(DEFAULT_QUERY_VECTOR, 1));
        String prompt = buildPrompt(workflowName, agent, beliefs, selectedDesires, marketContext, invocation.input(), priorMemory);

        UUID executionId = UUID.randomUUID();
        List<String> jobIds = new ArrayList<>();
        List<String> answer = new ArrayList<>(1);
        telemetry.recordWorkflowRun(workflowName, () -> {
            answer.add(telemetry.recordClientCall(
                    "llm.chat",
                    "agentgateway",
                    Attributes.of(
                            AttributeKey.stringKey("rpc.system"), "openai-compatible",
                            AttributeKey.stringKey("server.address"), "agentgateway"),
                    () -> chatModel.chat(prompt)));
            if ("postgres".equals(memoryType) && !answer.isEmpty()) {
                telemetry.recordClientCall(
                        "agent_memory.update",
                        "postgres",
                        Attributes.of(
                                AttributeKey.stringKey("db.system"), "postgresql",
                                AttributeKey.stringKey("db.name"), "agentdb",
                                AttributeKey.stringKey("aldavrah.memory.id"), memoryId,
                                AttributeKey.stringKey("aldavrah.memory.type"), memoryType),
                        () -> {
                            memory.appendTurn(memoryId, prompt, answer.getFirst());
                            return null;
                        });
            }
            jobIds.add(telemetry.recordClientCall(
                    "jobrunr.enqueue",
                    "postgres",
                    Attributes.of(
                            AttributeKey.stringKey("db.system"), "postgresql",
                            AttributeKey.stringKey("db.name"), "jobrunr",
                            AttributeKey.stringKey("server.address"), "postgres"),
                    () -> jobRunr.enqueueWorkflowCheckpoint(workflowName)));
            telemetry.recordJobRunrJobPersisted(workflowName);
        });
        telemetry.flush();

        return new InvocationResult(executionId, Map.ofEntries(
                Map.entry("workflowName", workflowName),
                Map.entry("agentRef", agentRef),
                Map.entry("ragRef", ragRef),
                Map.entry("memoryId", memoryId),
                Map.entry("memoryType", memoryType),
                Map.entry("memoryMessagesBefore", priorMemory.size()),
                Map.entry("selectedDesires", selectedDesires),
                Map.entry("ragContext", marketContext),
                Map.entry("llmInvoked", true),
                Map.entry("jobId", jobIds.isEmpty() ? "" : jobIds.getFirst()),
                Map.entry("recommendation", answer.isEmpty() ? "" : answer.getFirst())), true);
    }

    private static String resolveAgentRef(Map<String, Object> spec, Map<String, Object> patternConfig) {
        String agentKey = stringAt(patternConfig, "agent");
        return stringAt(mapAt(mapAt(spec, "agents"), agentKey), "ref");
    }

    private static String resolveRagRef(Map<String, Object> spec) {
        return stringAt(mapAt(mapAt(spec, "rag"), "market"), "ref");
    }

    private static List<String> collectBeliefs(Map<String, Object> patternConfig, Map<String, Object> input) {
        List<String> beliefs = new ArrayList<>();
        for (Map<String, Object> source : listAt(mapAt(patternConfig, "beliefs"), "sources")) {
            String type = stringAt(source, "type");
            if ("input".equals(type)) {
                String key = stringAt(source, "key");
                beliefs.add(key + ": " + input.getOrDefault(key, ""));
            } else if ("rag".equals(type)) {
                beliefs.add("rag: " + stringAt(source, "ref"));
            }
        }
        return beliefs;
    }

    private static List<String> selectDesires(Map<String, Object> patternConfig) {
        int maxActiveIntentions = numberAt(mapAt(patternConfig, "intentionSelection"), "maxActiveIntentions").intValue();
        List<Map<String, Object>> desires = new ArrayList<>(listAt(patternConfig, "desires"));
        return desires.stream()
                .sorted(Comparator.comparing((Map<String, Object> desire) -> numberAt(desire, "priority").intValue()).reversed())
                .limit(maxActiveIntentions)
                .map(desire -> stringAt(desire, "id") + ": " + stringAt(desire, "description"))
                .toList();
    }

    private static String buildPrompt(
            String workflowName,
            Map<String, Object> agent,
            List<String> beliefs,
            List<String> selectedDesires,
            String marketContext,
            Map<String, Object> input,
            List<ChatMessage> priorMemory) {
        return """
                %s

                Execute Aldavrah BDI workflow `%s`.
                Agent memory:
                %s

                Beliefs:
                %s

                Selected intentions:
                %s

                Retrieved market context:
                %s

                Original workflow input:
                %s

                Return a concise portfolio advisory result. It must include concrete actions, call out concentration risk, and preserve liquidity constraints.
                """.formatted(
                stringAt(agent, "systemPrompt"),
                workflowName,
                AldavrahAgentMemory.render(priorMemory),
                String.join("\n", beliefs),
                String.join("\n", selectedDesires),
                marketContext,
                input);
    }

    private static String resolveMemoryType(Map<String, Object> agent) {
        Object memory = agent.get("memory");
        if (!(memory instanceof Map<?, ?> memoryMap)) {
            return "none";
        }
        Object type = memoryMap.get("type");
        if (!(type instanceof String value) || value.isBlank()) {
            return "none";
        }
        return value;
    }

    private static String memoryId(String workflowName, String agentRef, WorkflowInvocation invocation) {
        Object configured = invocation.input().get("memoryId");
        if (configured instanceof String value && !value.isBlank()) {
            return value;
        }
        return workflowName + ":" + agentRef + ":default";
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> loadYaml(String resourcePath) {
        String configuredYaml = resourceYamlByPath.get(resourcePath);
        if (configuredYaml != null) {
            return parseYaml(resourcePath, configuredYaml);
        }
        try (InputStream input = AldavrahBdiWorkflowInvocationService.class.getResourceAsStream(resourcePath)) {
            if (input == null) {
                throw new IllegalArgumentException("Missing classpath resource " + resourcePath);
            }
            return parseYaml(resourcePath, input);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read " + resourcePath, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseYaml(String resourcePath, String yaml) {
        Object loaded = new Yaml().load(yaml);
        if (!(loaded instanceof Map<?, ?>)) {
            throw new IllegalArgumentException("Expected YAML mapping in " + resourcePath);
        }
        return (Map<String, Object>) loaded;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseYaml(String resourcePath, InputStream input) {
        Object loaded = new Yaml().load(input);
        if (!(loaded instanceof Map<?, ?>)) {
            throw new IllegalArgumentException("Expected YAML mapping in " + resourcePath);
        }
        return (Map<String, Object>) loaded;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof Map<?, ?>)) {
            throw new IllegalArgumentException("Expected mapping at key " + key);
        }
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> listAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof List<?>)) {
            throw new IllegalArgumentException("Expected list at key " + key);
        }
        return (List<Map<String, Object>>) value;
    }

    private static String stringAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof String)) {
            throw new IllegalArgumentException("Expected string at key " + key);
        }
        return (String) value;
    }

    private static Number numberAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException("Expected number at key " + key);
        }
        return (Number) value;
    }
}
