package io.aldavrah.orchestrator.enquer;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import graphql.ExecutionInput;
import graphql.GraphQL;
import graphql.schema.idl.RuntimeWiring;
import graphql.schema.idl.SchemaGenerator;
import graphql.schema.idl.SchemaParser;
import io.aldavrah.orchestrator.jobrunr.AldavrahJobRunr;
import io.aldavrah.orchestrator.jobrunr.AgentQueryProcessingJob;
import io.aldavrah.orchestrator.jobrunr.WorkflowProcessingJob;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

public final class WorkflowGraphQlService {
    private static final Logger LOGGER = LoggerFactory.getLogger(WorkflowGraphQlService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AttributeKey<String> DB_SYSTEM = AttributeKey.stringKey("db.system");
    private static final AttributeKey<String> DB_NAME = AttributeKey.stringKey("db.name");
    private static final AttributeKey<String> GRAPHQL_FIELD = AttributeKey.stringKey("graphql.field.name");
    private static final AttributeKey<String> GRAPHQL_OPERATION = AttributeKey.stringKey("graphql.operation.name");
    private static final AttributeKey<String> HTTP_REQUEST_METHOD = AttributeKey.stringKey("http.request.method");
    private static final AttributeKey<String> JOB_TYPE = AttributeKey.stringKey("aldavrah.job.type");
    private static final AttributeKey<String> REQUEST_ID = AttributeKey.stringKey("aldavrah.request.id");
    private static final AttributeKey<String> AGENT_ID = AttributeKey.stringKey("aldavrah.agent.id");
    private static final AttributeKey<String> THREAD_ID = AttributeKey.stringKey("aldavrah.thread.id");
    private static final AttributeKey<String> WORKFLOW_NAME = AttributeKey.stringKey("aldavrah.workflow.name");
    private static final AttributeKey<String> AGENT_PATTERN = AttributeKey.stringKey("aldavrah.agent.pattern");
    private static final AttributeKey<String> URL_PATH = AttributeKey.stringKey("url.path");

    private final WorkflowMetadataRepository repository;
    private final AgentRegistryRepository agentRegistryRepository;
    private final AgentYamlValidator agentYamlValidator = new AgentYamlValidator();
    private final AldavrahJobRunr jobRunr;
    private final AldavrahTelemetry telemetry;
    private final GraphQL graphQL;

    public WorkflowGraphQlService(
            WorkflowMetadataRepository repository,
            AgentRegistryRepository agentRegistryRepository,
            AldavrahJobRunr jobRunr,
            AldavrahTelemetry telemetry) {
        this.repository = repository;
        this.agentRegistryRepository = agentRegistryRepository;
        this.jobRunr = jobRunr;
        this.telemetry = telemetry;
        this.graphQL = GraphQL.newGraphQL(new SchemaGenerator().makeExecutableSchema(
                new SchemaParser().parse(schema()),
                        RuntimeWiring.newRuntimeWiring()
                        .type("Query", builder -> builder.dataFetcher("workflowRequest", env -> {
                            String id = env.getArgument("id");
                            var metadata = telemetry.recordClientCall(
                                            "agentdb.workflow_request.find",
                                            "postgres",
                                            Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "agentdb", GRAPHQL_FIELD, "workflowRequest", REQUEST_ID, id),
                                            () -> repository.find(id));
                            LOGGER.info("GraphQL workflowRequest lookup requestId={} status={} jobId={}",
                                    id,
                                    metadata.map(WorkflowMetadata::status).orElse("NOT_FOUND"),
                                    metadata.map(WorkflowMetadata::jobId).orElse(""));
                            return metadata.map(this::toMap).orElse(null);
                        }).dataFetcher("agenticWorkflows", env -> {
                            List<Map<String, Object>> workflows = telemetry.recordClientCall(
                                            "agentdb.agent_documents.list_active",
                                            "postgres",
                                            Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "agentdb", GRAPHQL_FIELD, "agenticWorkflows"),
                                            agentRegistryRepository::listActive)
                                    .stream()
                                    .map(this::toMap)
                                    .toList();
                            LOGGER.info("GraphQL agenticWorkflows listed count={}", workflows.size());
                            return workflows;
                        }).dataFetcher("agentThread", env -> {
                            String id = env.getArgument("threadId");
                            AgentQueryThread thread = telemetry.recordClientCall(
                                    "agentdb.thread.find",
                                    "postgres",
                                    Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "agentdb", GRAPHQL_FIELD, "agentThread", THREAD_ID, id),
                                    () -> agentRegistryRepository.findThread(id));
                            LOGGER.info("GraphQL agentThread lookup threadId={} status={} jobId={}",
                                    id,
                                    thread == null ? "NOT_FOUND" : thread.status(),
                                    thread == null || thread.jobId() == null ? "" : thread.jobId());
                            return thread == null ? null : toMap(thread);
                        }))
                        .type("Mutation", builder -> builder.dataFetcher("enqueuePortfolioWorkflow", env -> {
                            Map<String, Object> input = env.getArgument("input");
                            return enqueue(input);
                        }).dataFetcher("publishAgentYaml", env -> {
                            Map<String, Object> input = env.getArgument("input");
                            return publishAgentYaml(input);
                        }).dataFetcher("submitAgentQuery", env -> {
                            Map<String, Object> input = env.getArgument("input");
                            return submitAgentQuery(input);
                        }))
                        .build()))
                .build();
    }

    public HttpServer start(int port) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext("/graphql", this::handleGraphQl);
            server.createContext("/health", this::handleHealth);
            server.setExecutor(Executors.newFixedThreadPool(4));
            server.start();
            LOGGER.info("GraphQL server started port={}", port);
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to start GraphQL server", e);
        }
    }

    private Map<String, Object> enqueue(Map<String, Object> input) {
        String workflowPath = stringOrDefault(input.get("workflowPath"), "workflows/portfolio-bdi.yaml");
        String ragPath = stringOrDefault(input.get("ragPath"), "rag/market-research.yaml");
        String agentPath = stringOrDefault(input.get("agentPath"), "agents/portfolio-advisor.yaml");
        String workflowYaml = required(input, "workflowYaml");
        String ragYaml = required(input, "ragYaml");
        String agentYaml = required(input, "agentYaml");
        String workflowName = workflowName(workflowYaml);
        String id = UUID.randomUUID().toString();
        Map<String, String> traceContext = AldavrahTelemetry.currentTraceContext();

        WorkflowMetadata metadata = telemetry.recordClientCall(
                "aldavrah.metadata.insert",
                "postgres",
                Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "agentdb", REQUEST_ID, id, WORKFLOW_NAME, workflowName),
                () -> repository.insert(
                        id,
                        workflowName,
                        workflowPath,
                        workflowYaml,
                        ragPath,
                        ragYaml,
                        agentPath,
                        agentYaml,
                        traceContext));
        String jobId = telemetry.recordClientCall(
                "jobrunr.enqueue.workflow",
                "postgres",
                Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "jobrunr", JOB_TYPE, "workflow", WORKFLOW_NAME, workflowName),
                () -> jobRunr.jobScheduler()
                        .enqueue(() -> new WorkflowProcessingJob().process(id))
                        .toString());
        telemetry.recordJobRunrJobPersisted(workflowName);
        telemetry.recordClientCall(
                "aldavrah.metadata.mark_scheduled",
                "postgres",
                Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "agentdb", REQUEST_ID, id, WORKFLOW_NAME, workflowName),
                () -> repository.markScheduled(id, jobId));
        LOGGER.info("Scheduled workflow requestId={} workflow={} jobId={}", id, workflowName, jobId);
        return toMap(new WorkflowMetadata(
                metadata.id(),
                metadata.workflowName(),
                metadata.workflowPath(),
                metadata.workflowYaml(),
                metadata.ragPath(),
                metadata.ragYaml(),
                metadata.agentPath(),
                metadata.agentYaml(),
                "SCHEDULED",
                jobId,
                metadata.resultJson(),
                metadata.error(),
                metadata.traceParent(),
                metadata.traceState(),
                metadata.createdAt(),
                metadata.updatedAt()));
    }

    private Map<String, Object> publishAgentYaml(Map<String, Object> input) {
        String yaml = required(input, "yaml");
        String sourcePath = stringOrDefault(input.get("sourcePath"), "graphql");
        LOGGER.info("Agent workflow validation started sourcePath={} yamlBytes={}", sourcePath, yaml.length());
        AgentYamlDocument document = agentYamlValidator.validate(yaml);
        LOGGER.info("Agent workflow validation succeeded name={} version={} pattern={} sourcePath={}",
                document.name(), document.version(), document.pattern(), sourcePath);
        AgentPublication publication = telemetry.recordClientCall(
                "agentdb.agent_documents.save",
                "postgres",
                Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "agentdb", WORKFLOW_NAME, document.name(), AGENT_PATTERN, document.pattern()),
                () -> agentRegistryRepository.save(yaml, sourcePath, document));
        LOGGER.info("Agent workflow persisted stage=ACTIVE agentId={} name={} version={} pattern={} sourcePath={}",
                publication.agentId(), publication.name(), publication.version(), publication.pattern(), sourcePath);
        return Map.of(
                "agentId", publication.agentId(),
                "name", publication.name(),
                "version", publication.version(),
                "pattern", publication.pattern(),
                "status", publication.status());
    }

    private Map<String, Object> submitAgentQuery(Map<String, Object> input) {
        String agentId = required(input, "agentId");
        String query = required(input, "query");
        Map<String, String> traceContext = AldavrahTelemetry.currentTraceContext();
        LOGGER.info("Agent query scheduling requested agentId={} queryLength={}", agentId, query.length());
        AgentQueryThread thread = telemetry.recordClientCall(
                "agentdb.thread.create",
                "postgres",
                Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "agentdb", AGENT_ID, agentId),
                () -> agentRegistryRepository.createThread(agentId, query, traceContext));
        LOGGER.info("Agent query thread persisted stage=QUEUED agentId={} threadId={}", agentId, thread.threadId());
        String jobId = telemetry.recordClientCall(
                "jobrunr.enqueue.agent_query",
                "postgres",
                Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "jobrunr", JOB_TYPE, "agent-query", AGENT_ID, agentId, THREAD_ID, thread.threadId()),
                () -> jobRunr.jobScheduler()
                        .enqueue(() -> new AgentQueryProcessingJob().process(thread.threadId()))
                        .toString());
        telemetry.recordJobRunrJobPersisted("agent-query");
        LOGGER.info("Agent query JobRunr job created agentId={} threadId={} jobId={}", agentId, thread.threadId(), jobId);
        AgentQueryThread scheduledThread = telemetry.recordClientCall(
                "agentdb.thread.mark_scheduled",
                "postgres",
                Attributes.of(DB_SYSTEM, "postgresql", DB_NAME, "agentdb", AGENT_ID, agentId, THREAD_ID, thread.threadId()),
                () -> agentRegistryRepository.markThreadScheduled(thread.threadId(), jobId));
        LOGGER.info("Agent query scheduled stage=SCHEDULED agentId={} threadId={} jobId={}",
                agentId, thread.threadId(), jobId);
        return toMap(scheduledThread);
    }

    private void handleGraphQl(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            write(exchange, 405, Map.of("error", "POST /graphql is required"));
            return;
        }
        Map<String, Object> request = JSON.readValue(
                exchange.getRequestBody(),
                new TypeReference<>() {
                });
        String query = required(request, "query");
        String operationName = request.get("operationName") instanceof String name && !name.isBlank()
                ? name
                : operationLabel(query);
        long started = System.nanoTime();
        LOGGER.info("GraphQL request received operation={}", operationName);
        Map<String, Object> variables = request.get("variables") instanceof Map<?, ?> map
                ? (Map<String, Object>) map
                : Map.of();
        var result = telemetry.recordServerCall(
                "graphql.request",
                Attributes.of(
                        HTTP_REQUEST_METHOD, exchange.getRequestMethod(),
                        URL_PATH, exchange.getRequestURI().getPath(),
                        GRAPHQL_OPERATION, operationName),
                incomingTraceContext(exchange),
                () -> graphQL.execute(ExecutionInput.newExecutionInput()
                        .query(query)
                        .variables(variables)
                        .build()));
        telemetry.flush();
        LOGGER.info("GraphQL request completed operation={} errors={} durationMs={}",
                operationName,
                result.getErrors().size(),
                (System.nanoTime() - started) / 1_000_000);
        write(exchange, 200, result.toSpecification());
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        write(exchange, 200, Map.of("status", "UP"));
    }

    private void write(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private Map<String, Object> toMap(WorkflowMetadata metadata) {
        return Map.of(
                "requestId", metadata.id(),
                "workflowName", metadata.workflowName(),
                "workflowPath", metadata.workflowPath(),
                "ragPath", metadata.ragPath(),
                "agentPath", metadata.agentPath(),
                "status", metadata.status(),
                "jobId", metadata.jobId() == null ? "" : metadata.jobId(),
                "error", metadata.error() == null ? "" : metadata.error());
    }

    private Map<String, Object> toMap(AgentWorkflowSummary workflow) {
        return Map.of(
                "agentId", workflow.agentId(),
                "name", workflow.name(),
                "version", workflow.version(),
                "pattern", workflow.pattern(),
                "status", workflow.status());
    }

    private Map<String, Object> toMap(AgentQueryThread thread) {
        return Map.of(
                "threadId", thread.threadId(),
                "agentId", thread.agentId(),
                "query", thread.query(),
                "status", thread.status(),
                "jobId", thread.jobId() == null ? "" : thread.jobId(),
                "response", thread.response() == null ? "" : thread.response(),
                "error", thread.error() == null ? "" : thread.error());
    }

    private static Map<String, String> incomingTraceContext(HttpExchange exchange) {
        return AldavrahTelemetry.traceContext(
                exchange.getRequestHeaders().getFirst("traceparent"),
                exchange.getRequestHeaders().getFirst("tracestate"));
    }

    private static String schema() {
        return """
                type Query {
                  workflowRequest(id: ID!): WorkflowRequest
                  agenticWorkflows: [AgenticWorkflowSummary!]!
                  agentThread(threadId: ID!): AgentThread
                }

                type Mutation {
                  enqueuePortfolioWorkflow(input: WorkflowSubmissionInput!): WorkflowRequest!
                  publishAgentYaml(input: AgentYamlPublicationInput!): AgentPublication!
                  submitAgentQuery(input: AgentQueryInput!): AgentThread!
                }

                input WorkflowSubmissionInput {
                  workflowPath: String
                  workflowYaml: String!
                  ragPath: String
                  ragYaml: String!
                  agentPath: String
                  agentYaml: String!
                }

                type WorkflowRequest {
                  requestId: ID!
                  workflowName: String!
                  workflowPath: String!
                  ragPath: String!
                  agentPath: String!
                  status: String!
                  jobId: String!
                  error: String!
                }

                input AgentYamlPublicationInput {
                  sourcePath: String
                  yaml: String!
                }

                type AgentPublication {
                  agentId: ID!
                  name: String!
                  version: Int!
                  pattern: String!
                  status: String!
                }

                type AgenticWorkflowSummary {
                  agentId: ID!
                  name: String!
                  version: Int!
                  pattern: String!
                  status: String!
                }

                input AgentQueryInput {
                  agentId: ID!
                  query: String!
                }

                type AgentThread {
                  threadId: ID!
                  agentId: ID!
                  query: String!
                  status: String!
                  jobId: String!
                  response: String!
                  error: String!
                }
                """;
    }

    private static String workflowName(String workflowYaml) {
        Object loaded = new Yaml().load(workflowYaml);
        if (!(loaded instanceof Map<?, ?> root)) {
            throw new IllegalArgumentException("workflowYaml must be a YAML mapping");
        }
        Object metadata = root.get("metadata");
        if (!(metadata instanceof Map<?, ?> metadataMap)) {
            throw new IllegalArgumentException("workflowYaml metadata mapping is required");
        }
        Object name = metadataMap.get("name");
        if (!(name instanceof String workflowName) || workflowName.isBlank()) {
            throw new IllegalArgumentException("workflowYaml metadata.name is required");
        }
        return workflowName;
    }

    private static String required(Map<String, Object> input, String key) {
        Object value = input.get(key);
        if (!(value instanceof String string) || string.isBlank()) {
            throw new IllegalArgumentException(key + " is required");
        }
        return string;
    }

    private static String stringOrDefault(Object value, String fallback) {
        return value instanceof String string && !string.isBlank() ? string : fallback;
    }

    private static String operationLabel(String query) {
        String normalized = query.replaceAll("\\s+", " ").trim();
        if (normalized.length() > 80) {
            return normalized.substring(0, 80);
        }
        return normalized;
    }
}
