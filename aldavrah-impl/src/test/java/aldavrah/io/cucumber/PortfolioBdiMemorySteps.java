package aldavrah.io.cucumber;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.ChatMessage;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.core.InvocationMode;
import io.aldavrah.orchestrator.core.WorkflowInvocation;
import io.aldavrah.orchestrator.jobrunr.AldavrahJobRunr;
import io.aldavrah.orchestrator.langchain4j.AldavrahChatModel;
import io.aldavrah.orchestrator.memory.AldavrahPostgresChatMemoryStore;
import io.aldavrah.orchestrator.migration.AldavrahAgentDbMigration;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;
import io.aldavrah.orchestrator.persistence.AldavrahPostgresDataSourceFactory;
import io.aldavrah.orchestrator.pattern.bdi.AldavrahBdiWorkflowInvocationService;
import io.aldavrah.orchestrator.rag.AldavrahQdrantRagClient;
import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.yaml.snakeyaml.Yaml;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class PortfolioBdiMemorySteps {
    static {
        loadContainerEnvironment();
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private final AldavrahProperties properties = AldavrahProperties.fromClasspathApplicationYaml();
    private final RecordingChatModel chatModel = new RecordingChatModel();
    private DataSource jobRunrDataSource;
    private DataSource agentDataSource;
    private AldavrahJobRunr jobRunr;
    private AldavrahQdrantRagClient ragClient;
    private AldavrahTelemetry telemetry;
    private AldavrahPostgresChatMemoryStore memoryStore;
    private String memoryId;
    private String graphQlAgentId;
    private String initialRecommendation;
    private String followUpRecommendation;

    @Given("the portfolio advisor declares Postgres memory")
    @Given("the SME overdraft advisor declares Postgres memory")
    public void thePortfolioAdvisorDeclaresPostgresMemory() {
        Map<String, Object> yaml = loadYaml("/agents/sme-overdraft-advisor.yaml");
        Map<String, Object> advisor = mapAt(mapAt(yaml, "agents"), "sme-overdraft-advisor");
        assertEquals("postgres", stringAt(mapAt(advisor, "memory"), "type"));
    }

    @Given("the Aldavrah agent memory database is ready")
    public void theAldavrahAgentMemoryDatabaseIsReady() throws SQLException {
        jobRunrDataSource = AldavrahPostgresDataSourceFactory.create(properties.persistence());
        agentDataSource = AldavrahPostgresDataSourceFactory.create(new AldavrahProperties.Persistence(
                "postgres",
                properties.agentDb().jdbcUrl(),
                properties.agentDb().username(),
                properties.agentDb().password()));
        AldavrahAgentDbMigration.migrate(agentDataSource);
        memoryStore = new AldavrahPostgresChatMemoryStore(agentDataSource);
        memoryId = "sme-overdraft-bdi-memory-bdd-" + Instant.now().toEpochMilli();
        try (var connection = agentDataSource.getConnection();
             var statement = connection.prepareStatement("delete from agent_memory_threads where memory_id = ?")) {
            statement.setString(1, memoryId);
            statement.executeUpdate();
        }
        jobRunr = AldavrahJobRunr.initializeScheduler(properties, jobRunrDataSource);
        telemetry = AldavrahTelemetry.create(AldavrahProperties.from(Map.of(
                "aldavrah.telemetry.enabled", "true",
                "aldavrah.telemetry.service-name", "aldavrah-impl-memory-bdd",
                "aldavrah.telemetry.prometheus-enabled", "false"
        ), System.getenv(), System.getProperties()));
    }

    @Given("market research is available for the memory workflow")
    @Given("SME overdraft journey knowledge is available for the memory workflow")
    public void marketResearchIsAvailableForTheMemoryWorkflow() {
        ragClient = new AldavrahQdrantRagClient(properties.rag().qdrant());
        ragClient.index(
                "memory-bdd-sme-overdraft",
                "A user previously asked to preserve the SME overdraft application number, Udyam number, PAN-linked accounts, and uploaded statement status for follow-up questions.",
                List.of(0.12f, 0.48f, 0.31f, 0.09f));
    }

    @When("the portfolio BDI workflow runs twice with the same memory id")
    @When("the SME overdraft BDI workflow runs twice with the same memory id")
    public void thePortfolioBdiWorkflowRunsTwiceWithTheSameMemoryId() {
        invoke("memory-test-marker-one", "application ODF-MEM-1001 for UDYAM-KA-12-1234567 has one statement uploaded");
        assertEquals(2, memoryStore.getMessages(memoryId).size());
        invoke("memory-test-marker-two", "the applicant is asking which document remains before submission");
    }

    @When("I ask an initial question and then a follow-up through GraphQL using the same agent id")
    public void iAskAnInitialQuestionAndThenAFollowUpThroughGraphQlUsingTheSameAgentId() throws Exception {
        graphQlAgentId = publishPortfolioBdiWorkflow();
        memoryId = graphQlAgentId;
        memoryStore.deleteMessages(memoryId);
        String initialQuery = """
                Remember these SME overdraft application details for follow-up questions:
                application number ODF-MEM-2027,
                Udyam number UDYAM-KA-12-7654321,
                account 1111222233334444 statement is uploaded,
                account 5555666677778888 statement is still pending.
                What should I do next? Acknowledge the pending 5555666677778888 bank statement.
                """;
        String initialThreadId = submitAgentQuery(graphQlAgentId, initialQuery);
        initialRecommendation = pollThreadUntilCompleted(initialThreadId);
        assertTrue("Expected first real advisor response", initialRecommendation != null && !initialRecommendation.isBlank());
        assertEquals(2, memoryStore.getMessages(memoryId).size());

        String followUpQuery = """
                I want to resume the overdraft application.
                Which bank statement is still pending, and which application number should I use?
                Include the exact remembered application number and pending account number.
                """;
        String followUpThreadId = submitAgentQuery(graphQlAgentId, followUpQuery);
        followUpRecommendation = pollThreadUntilCompleted(followUpThreadId);
    }

    @Then("the second BDI prompt includes the first turn from agent memory")
    public void theSecondBdiPromptIncludesTheFirstTurnFromAgentMemory() {
        assertEquals(2, chatModel.prompts.size());
        String firstPrompt = chatModel.prompts.get(0);
        String secondPrompt = chatModel.prompts.get(1);
        assertTrue(firstPrompt.contains("Agent memory:"));
        assertTrue(firstPrompt.contains("No prior memory."));
        assertTrue(secondPrompt.contains("Agent memory:"));
        assertTrue(secondPrompt.contains("USER:"));
        assertTrue(secondPrompt.contains("memory-test-marker-one"));
        assertTrue(secondPrompt.contains("AI: memory-response-1"));
    }

    @Then("the follow-up answer uses the remembered portfolio constraints")
    @Then("the follow-up answer uses the remembered SME overdraft constraints")
    public void theFollowUpAnswerUsesTheRememberedPortfolioConstraints() {
        assertTrue("Expected real follow-up response", followUpRecommendation != null && !followUpRecommendation.isBlank());
        String lower = followUpRecommendation.toLowerCase();
        assertTrue("Expected follow-up to remember the application number. Response: " + followUpRecommendation,
                lower.contains("odf-mem-2027"));
        assertTrue("Expected follow-up to remember pending account number. Response: " + followUpRecommendation,
                lower.contains("5555666677778888"));
        assertTrue("Expected follow-up to remember bank statement status. Response: " + followUpRecommendation,
                lower.contains("pending") || lower.contains("statement"));
    }

    @Then("the portfolio advisor memory is persisted in Postgres")
    @Then("the SME overdraft advisor memory is persisted in Postgres")
    public void thePortfolioAdvisorMemoryIsPersistedInPostgres() throws SQLException {
        List<ChatMessage> messages = memoryStore.getMessages(memoryId);
        assertEquals(4, messages.size());
        try (var connection = agentDataSource.getConnection();
             var statement = connection.prepareStatement("""
                     select jsonb_array_length(messages_json) as message_count
                     from agent_memory_threads
                     where memory_id = ?
                     """)) {
            statement.setString(1, memoryId);
            try (var resultSet = statement.executeQuery()) {
                assertTrue(resultSet.next());
                assertEquals(4, resultSet.getInt("message_count"));
            }
        }
    }

    @After
    public void closeMemoryResources() {
        if (telemetry != null) {
            telemetry.close();
        }
        if (ragClient != null) {
            ragClient.close();
        }
        if (jobRunr != null) {
            jobRunr.close();
        }
    }

    private void invoke(String marker, String applicationFacts) {
        var result = invokeResult(chatModel, Map.of(
                "memoryId", memoryId,
                "mobileNumber", "9876543210",
                "panNumber", "ABCDE1234F",
                "applicationNumber", "ODF-MEM-1001",
                "udyamNumber", "UDYAM-KA-12-1234567",
                "documentStatus", marker + ": " + applicationFacts));
        assertEquals("postgres", result.result().get("memoryType"));
        assertEquals(memoryId, result.result().get("memoryId"));
    }

    private String invokeWith(AldavrahChatModel model, Map<String, Object> input) {
        var result = invokeResult(model, input);
        assertEquals("postgres", result.result().get("memoryType"));
        assertEquals(memoryId, result.result().get("memoryId"));
        return String.valueOf(result.result().get("recommendation"));
    }

    private static String publishPortfolioBdiWorkflow() throws Exception {
        String query = """
                mutation PublishAgentYaml($input: AgentYamlPublicationInput!) {
                  publishAgentYaml(input: $input) {
                    agentId
                    name
                    pattern
                    status
                  }
                }
                """;
        Map<String, Object> response = postGraphQl(query, Map.of(
                "input", Map.of(
                        "sourcePath", "workflows/sme-overdraft-bdi.yaml",
                        "yaml", readResourceText("/workflows/sme-overdraft-bdi.yaml"))));
        Map<String, Object> publication = mapAt(mapAt(response, "data"), "publishAgentYaml");
        assertEquals("sme-overdraft-bdi", stringAt(publication, "name"));
        assertEquals("bdi", stringAt(publication, "pattern"));
        assertEquals("ACTIVE", stringAt(publication, "status"));
        return stringAt(publication, "agentId");
    }

    private static String submitAgentQuery(String agentId, String queryText) throws Exception {
        String query = """
                mutation SubmitAgentQuery($input: AgentQueryInput!) {
                  submitAgentQuery(input: $input) {
                    threadId
                    agentId
                    status
                    jobId
                    error
                  }
                }
                """;
        Map<String, Object> input = Map.of("agentId", agentId, "query", queryText);
        Map<String, Object> response = postGraphQl(query, Map.of("input", input));
        Map<String, Object> thread = mapAt(mapAt(response, "data"), "submitAgentQuery");
        assertEquals(agentId, stringAt(thread, "agentId"));
        assertEquals("SCHEDULED", stringAt(thread, "status"));
        assertTrue("Expected JobRunr job id", !stringAt(thread, "jobId").isBlank());
        return stringAt(thread, "threadId");
    }

    private static String pollThreadUntilCompleted(String threadId) throws Exception {
        String query = """
                query AgentThread($threadId: ID!) {
                  agentThread(threadId: $threadId) {
                    threadId
                    status
                    response
                    error
                  }
                }
                """;
        long deadline = System.nanoTime() + Duration.ofSeconds(120).toNanos();
        while (System.nanoTime() < deadline) {
            Map<String, Object> response = postGraphQl(query, Map.of("threadId", threadId));
            Map<String, Object> thread = mapAt(mapAt(response, "data"), "agentThread");
            assertEquals(threadId, stringAt(thread, "threadId"));
            String status = stringAt(thread, "status");
            if ("COMPLETED".equals(status)) {
                return stringAt(thread, "response");
            }
            if ("FAILED".equals(status)) {
                throw new AssertionError("Agent query failed: " + stringAt(thread, "error"));
            }
            Thread.sleep(1_000);
        }
        throw new AssertionError("Timed out waiting for thread " + threadId);
    }

    private static Map<String, Object> postGraphQl(String query, Map<String, Object> variables) throws Exception {
        HttpResponse<String> response = GraphQlEndpointSupport.postGraphQl(HTTP, JSON, Map.of(
                "query", query,
                "variables", variables), Duration.ofSeconds(30));
        assertEquals(200, response.statusCode());
        Map<String, Object> responseBody = JSON.readValue(response.body(), new TypeReference<>() {
        });
        assertTrue("GraphQL returned errors: " + response.body(), !responseBody.containsKey("errors"));
        return responseBody;
    }

    private io.aldavrah.orchestrator.core.InvocationResult invokeResult(
            AldavrahChatModel model,
            Map<String, Object> input) {
        var service = new AldavrahBdiWorkflowInvocationService(
                model,
                ragClient,
                jobRunr,
                telemetry,
                Map.of(),
                memoryStore);
        return service.invokeWorkflow(new WorkflowInvocation(
                "sme-overdraft-bdi",
                1,
                input,
                InvocationMode.WAIT_FOR_RESULT));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadYaml(String resourcePath) {
        try (InputStream input = PortfolioBdiMemorySteps.class.getResourceAsStream(resourcePath)) {
            assertNotNull("Missing classpath resource " + resourcePath, input);
            Object loaded = new Yaml().load(input);
            assertTrue("Expected YAML mapping in " + resourcePath, loaded instanceof Map<?, ?>);
            return (Map<String, Object>) loaded;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to load " + resourcePath, e);
        }
    }

    private static String readResourceText(String resourcePath) {
        try (InputStream input = PortfolioBdiMemorySteps.class.getResourceAsStream(resourcePath)) {
            assertNotNull("Missing classpath resource " + resourcePath, input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to load " + resourcePath, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        assertTrue("Expected mapping at key " + key, value instanceof Map<?, ?>);
        return (Map<String, Object>) value;
    }

    private static String stringAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        assertTrue("Expected string at key " + key, value instanceof String);
        return (String) value;
    }

    private static void loadContainerEnvironment() {
        Path envFile = findContainerEnvFile();
        if (envFile == null) {
            return;
        }
        try {
            for (String line : Files.readAllLines(envFile, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int separator = trimmed.indexOf('=');
                if (separator <= 0) {
                    continue;
                }
                setIfAbsent(trimmed.substring(0, separator).trim(), trimmed.substring(separator + 1).trim());
            }
            String liteLlmKey = firstNonBlank(System.getProperty("LITELLM_MASTER_KEY"), System.getenv("LITELLM_MASTER_KEY"));
            if (liteLlmKey != null && !liteLlmKey.isBlank()) {
                setIfAbsent("LLM_API_KEY", liteLlmKey);
                setIfAbsent("aldavrah.llm.api-key", liteLlmKey);
            }
            setIfAbsent("LLM_API_HOST", "http://localhost:4000/v1");
            setIfAbsent("aldavrah.llm.api-host", "http://localhost:4000/v1");
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read " + envFile, e);
        }
    }

    private static Path findContainerEnvFile() {
        return List.of(Path.of("..", "containers", ".env"), Path.of("containers", ".env")).stream()
                .filter(Files::isRegularFile)
                .findFirst()
                .orElse(null);
    }

    private static void setIfAbsent(String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (System.getProperty(key) == null && System.getenv(key) == null) {
            System.setProperty(key, value);
        }
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second != null && !second.isBlank() ? second : null;
    }

    private static final class RecordingChatModel implements AldavrahChatModel {
        private final List<String> prompts = new ArrayList<>();

        @Override
        public String chat(String prompt) {
            prompts.add(prompt);
            return "memory-response-" + prompts.size()
                    + " continue the SME overdraft application and collect pending bank statements.";
        }
    }
}
