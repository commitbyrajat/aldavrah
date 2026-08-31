package io.aldavrah.orchestrator.processor;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.core.InvocationMode;
import io.aldavrah.orchestrator.core.InvocationResult;
import io.aldavrah.orchestrator.core.WorkflowInvocation;
import io.aldavrah.orchestrator.jobrunr.AldavrahJobRunr;
import io.aldavrah.orchestrator.langchain4j.AldavrahOpenAiCompatibleChatModel;
import io.aldavrah.orchestrator.memory.AldavrahNoopChatMemoryStore;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;
import io.aldavrah.orchestrator.pattern.bdi.AldavrahBdiWorkflowInvocationService;
import io.aldavrah.orchestrator.rag.AldavrahQdrantRagClient;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class WorkflowProcessor {
    private static final Logger LOGGER = LoggerFactory.getLogger(WorkflowProcessor.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final WorkflowMetadataRepository repository;
    private final AldavrahProperties properties;
    private final ChatMemoryStore memoryStore;
    private final CountDownLatch jobRunrReady = new CountDownLatch(1);
    private volatile AldavrahJobRunr jobRunr;

    public WorkflowProcessor(
            WorkflowMetadataRepository repository,
            AldavrahProperties properties) {
        this(repository, properties, new AldavrahNoopChatMemoryStore());
    }

    public WorkflowProcessor(
            WorkflowMetadataRepository repository,
            AldavrahProperties properties,
            ChatMemoryStore memoryStore) {
        this.repository = repository;
        this.properties = properties;
        this.memoryStore = memoryStore;
    }

    public void setJobRunr(AldavrahJobRunr jobRunr) {
        this.jobRunr = jobRunr;
        this.jobRunrReady.countDown();
        LOGGER.info("Workflow processor attached to JobRunr");
    }

    public void process(String requestId) {
        LOGGER.info("Workflow job started requestId={}", requestId);
        repository.markRunning(requestId);
        try (AldavrahTelemetry telemetry = AldavrahTelemetry.create(properties)) {
            WorkflowMetadata metadata = repository.find(requestId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown workflow request " + requestId));
            LOGGER.info("Workflow metadata loaded requestId={} workflow={} workflowPath={}",
                    requestId, metadata.workflowName(), metadata.workflowPath());
            InvocationResult result = telemetry.withTraceContext(
                    AldavrahTelemetry.traceContext(metadata.traceParent(), metadata.traceState()),
                    () -> execute(metadata, telemetry));
            telemetry.withTraceContext(
                    AldavrahTelemetry.traceContext(metadata.traceParent(), metadata.traceState()),
                    () -> {
                        repository.markCompleted(requestId, toJson(result.result()));
                        return null;
                    });
            LOGGER.info("Workflow job completed requestId={} workflow={}", requestId, metadata.workflowName());
        } catch (RuntimeException e) {
            repository.markFailed(requestId, e.getMessage());
            LOGGER.error("Workflow job failed requestId={}", requestId, e);
            throw e;
        }
    }

    private InvocationResult execute(WorkflowMetadata metadata, AldavrahTelemetry telemetry) {
        try (AldavrahQdrantRagClient ragClient = new AldavrahQdrantRagClient(properties.rag().qdrant())) {
            seedMarketResearch(ragClient, metadata);
            var invocationService = new AldavrahBdiWorkflowInvocationService(
                    AldavrahOpenAiCompatibleChatModel.create(properties),
                    ragClient,
                    jobRunr(),
                    telemetry,
                    Map.of(
                            "/" + metadata.workflowPath(), metadata.workflowYaml(),
                            "/" + metadata.ragPath(), metadata.ragYaml(),
                            "/" + metadata.agentPath(), metadata.agentYaml()),
                    memoryStore);
            return invocationService.invokeWorkflow(new WorkflowInvocation(
                    metadata.workflowName(),
                    1,
                    Map.of(
                            "portfolio", "72% single technology stock, 18% sector ETF, 10% cash",
                            "riskProfile", "moderate",
                            "constraints", "preserve at least 10% liquidity and do not execute trades directly"),
                    InvocationMode.WAIT_FOR_RESULT));
        }
    }

    private AldavrahJobRunr jobRunr() {
        try {
            if (!jobRunrReady.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for JobRunr initialization");
            }
            return jobRunr;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for JobRunr initialization", e);
        }
    }

    private void seedMarketResearch(AldavrahQdrantRagClient ragClient, WorkflowMetadata metadata) {
        LOGGER.info("Indexing market research into Qdrant requestId={}", metadata.id());
        ragClient.index(
                "metadata-" + metadata.id(),
                "Concentrated portfolios should reduce single asset and sector exposure while preserving liquidity.",
                java.util.List.of(0.12f, 0.48f, 0.31f, 0.09f));
    }

    private static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to serialize workflow result", e);
        }
    }
}
