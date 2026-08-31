package aldavrah.io.cucumber;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class SmeOverdraftWorkflowGraphQlExecutionSteps {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final List<WorkflowCase> WORKFLOWS = List.of(
            new WorkflowCase("workflows/sme-overdraft-bdi.yaml", "sme-overdraft-bdi", "bdi"),
            new WorkflowCase("workflows/sme-overdraft-blackboard.yaml", "sme-overdraft-blackboard", "blackboard"),
            new WorkflowCase("workflows/sme-overdraft-debate.yaml", "sme-overdraft-debate", "debate"),
            new WorkflowCase("workflows/sme-overdraft-goap.yaml", "sme-overdraft-goap", "goap"),
            new WorkflowCase("workflows/sme-overdraft-p2p.yaml", "sme-overdraft-p2p", "p2p"),
            new WorkflowCase("workflows/sme-overdraft-voting.yaml", "sme-overdraft-voting", "voting"));

    private final Map<String, WorkflowExecution> executionsByName = new LinkedHashMap<>();

    @Given("the live enquer GraphQL endpoint is available for SME workflow execution")
    public void theLiveEnquerGraphQlEndpointIsAvailableForSmeWorkflowExecution() {
        GraphQlEndpointSupport.requireRunning(HTTP);
    }

    @When("I publish all updated SME overdraft workflow YAMLs through GraphQL")
    public void iPublishAllUpdatedSmeOverdraftWorkflowYamlsThroughGraphQl() throws Exception {
        executionsByName.clear();
        String query = """
                mutation PublishAgentYaml($input: AgentYamlPublicationInput!) {
                  publishAgentYaml(input: $input) {
                    agentId
                    name
                    version
                    pattern
                    status
                  }
                }
                """;
        for (WorkflowCase workflow : WORKFLOWS) {
            Map<String, Object> response = postGraphQl(query, Map.of(
                    "input", Map.of(
                            "sourcePath", workflow.resourcePath(),
                            "yaml", readResource("/" + workflow.resourcePath()))));
            Map<String, Object> publication = mapAt(mapAt(response, "data"), "publishAgentYaml");
            WorkflowExecution execution = new WorkflowExecution(
                    workflow,
                    stringAt(publication, "agentId"),
                    null,
                    null,
                    stringAt(publication, "status"),
                    null);
            assertEquals(workflow.name(), stringAt(publication, "name"));
            assertEquals(workflow.pattern(), stringAt(publication, "pattern"));
            executionsByName.put(workflow.name(), execution);
        }
    }

    @Then("GraphQL validates and activates every SME overdraft workflow")
    public void graphQlValidatesAndActivatesEverySmeOverdraftWorkflow() throws Exception {
        assertEquals(WORKFLOWS.size(), executionsByName.size());
        for (WorkflowCase workflow : WORKFLOWS) {
            WorkflowExecution execution = executionsByName.get(workflow.name());
            assertNotNull("Missing publication for " + workflow.name(), execution);
            UUID.fromString(execution.agentId());
            assertEquals("ACTIVE", execution.status());
            assertAgentDocumentPersisted(execution);
        }
    }

    @When("I submit an execution query for each validated SME overdraft workflow")
    public void iSubmitAnExecutionQueryForEachValidatedSmeOverdraftWorkflow() throws Exception {
        String query = """
                mutation SubmitAgentQuery($input: AgentQueryInput!) {
                  submitAgentQuery(input: $input) {
                    threadId
                    agentId
                    query
                    status
                    jobId
                    response
                    error
                  }
                }
                """;
        for (WorkflowExecution execution : List.copyOf(executionsByName.values())) {
            Map<String, Object> response = postGraphQl(query, Map.of(
                    "input", Map.of(
                            "agentId", execution.agentId(),
                            "query", executionQuery(execution.workflow()))));
            Map<String, Object> thread = mapAt(mapAt(response, "data"), "submitAgentQuery");
            assertEquals(execution.agentId(), stringAt(thread, "agentId"));
            assertEquals("SCHEDULED", stringAt(thread, "status"));
            String threadId = stringAt(thread, "threadId");
            String jobId = stringAt(thread, "jobId");
            UUID.fromString(threadId);
            assertFalse("Expected JobRunr job id for " + execution.workflow().name(), jobId.isBlank());
            executionsByName.put(execution.workflow().name(), execution.withThread(threadId, jobId));
        }
    }

    @Then("enquer creates JobRunr jobs for every validated SME overdraft workflow")
    public void enquerCreatesJobRunrJobsForEveryValidatedSmeOverdraftWorkflow() throws Exception {
        for (WorkflowExecution execution : executionsByName.values()) {
            assertNotNull("Missing thread id for " + execution.workflow().name(), execution.threadId());
            assertNotNull("Missing job id for " + execution.workflow().name(), execution.jobId());
            assertThreadPersistedAsScheduledOrLater(execution);
        }
    }

    @Then("the processor completes every scheduled SME overdraft workflow")
    public void theProcessorCompletesEveryScheduledSmeOverdraftWorkflow() throws Exception {
        String query = """
                query AgentThread($threadId: ID!) {
                  agentThread(threadId: $threadId) {
                    threadId
                    agentId
                    status
                    jobId
                    response
                    error
                  }
                }
                """;
        long deadline = System.nanoTime() + Duration.ofSeconds(180).toNanos();
        while (System.nanoTime() < deadline) {
            boolean allCompleted = true;
            for (WorkflowExecution execution : List.copyOf(executionsByName.values())) {
                if ("COMPLETED".equals(execution.status())) {
                    continue;
                }
                Map<String, Object> response = postGraphQl(query, Map.of("threadId", execution.threadId()));
                Map<String, Object> thread = mapAt(mapAt(response, "data"), "agentThread");
                assertEquals(execution.threadId(), stringAt(thread, "threadId"));
                assertEquals(execution.agentId(), stringAt(thread, "agentId"));
                assertEquals(execution.jobId(), stringAt(thread, "jobId"));
                String status = stringAt(thread, "status");
                if ("FAILED".equals(status)) {
                    throw new AssertionError("Processor failed " + execution.workflow().name()
                            + " thread " + execution.threadId() + ": " + stringAt(thread, "error"));
                }
                if ("COMPLETED".equals(status)) {
                    String responseText = stringAt(thread, "response");
                    assertUsefulSmeResponse(execution.workflow().name(), responseText);
                    executionsByName.put(execution.workflow().name(), execution.withCompletion(responseText));
                } else {
                    allCompleted = false;
                }
            }
            if (allCompleted) {
                return;
            }
            Thread.sleep(1_000);
        }
        throw new AssertionError("Timed out waiting for processor completion. Current statuses: " + currentStatuses());
    }

    @Then("each completed SME overdraft workflow stores a thread response")
    public void eachCompletedSmeOverdraftWorkflowStoresAThreadResponse() throws Exception {
        for (WorkflowExecution execution : executionsByName.values()) {
            assertEquals("COMPLETED", execution.status());
            assertUsefulSmeResponse(execution.workflow().name(), execution.response());
            assertThreadResponsePersisted(execution);
        }
    }

    private static void assertAgentDocumentPersisted(WorkflowExecution execution) throws Exception {
        try (var connection = DriverManager.getConnection(agentDbJdbcUrl(), agentDbUser(), agentDbPassword());
             var statement = connection.prepareStatement("""
                     select name, pattern, status
                     from agent_documents
                     where id = ?::uuid
                     """)) {
            statement.setString(1, execution.agentId());
            try (var resultSet = statement.executeQuery()) {
                assertTrue("Missing agent document " + execution.agentId(), resultSet.next());
                assertEquals(execution.workflow().name(), resultSet.getString("name"));
                assertEquals(execution.workflow().pattern(), resultSet.getString("pattern"));
                assertEquals("ACTIVE", resultSet.getString("status"));
            }
        }
    }

    private static void assertThreadPersistedAsScheduledOrLater(WorkflowExecution execution) throws Exception {
        try (var connection = DriverManager.getConnection(agentDbJdbcUrl(), agentDbUser(), agentDbPassword());
             var statement = connection.prepareStatement("""
                     select agent_id, status, job_id
                     from agent_threads
                     where id = ?::uuid
                     """)) {
            statement.setString(1, execution.threadId());
            try (var resultSet = statement.executeQuery()) {
                assertTrue("Missing agent thread " + execution.threadId(), resultSet.next());
                assertEquals(execution.agentId(), resultSet.getString("agent_id"));
                assertEquals(execution.jobId(), resultSet.getString("job_id"));
                assertTrue("Expected scheduled or processor-updated status for " + execution.threadId(),
                        List.of("SCHEDULED", "RUNNING", "COMPLETED").contains(resultSet.getString("status")));
            }
        }
    }

    private static void assertThreadResponsePersisted(WorkflowExecution execution) throws Exception {
        try (var connection = DriverManager.getConnection(agentDbJdbcUrl(), agentDbUser(), agentDbPassword());
             var statement = connection.prepareStatement("""
                     select response_text
                     from thread_responses
                     where thread_id = ?::uuid
                     """)) {
            statement.setString(1, execution.threadId());
            try (var resultSet = statement.executeQuery()) {
                assertTrue("Missing thread response " + execution.threadId(), resultSet.next());
                assertUsefulSmeResponse(execution.workflow().name(), resultSet.getString("response_text"));
            }
        }
    }

    private static String executionQuery(WorkflowCase workflow) {
        return """
                Execute the %s SME overdraft workflow.
                Applicant mobile number is 9876543210 and PAN is ABCDE1234F.
                The application is in progress: login is complete, Udyam number UDYAM-MH-12-0001234 is captured,
                SME details and personal details are available, one PAN-linked bank statement PDF is still pending.
                Identify the next action and explain which SME overdraft API tool should be used next.
                """.formatted(workflow.name());
    }

    private static void assertUsefulSmeResponse(String workflowName, String response) {
        assertNotNull("Missing response for " + workflowName, response);
        assertFalse("Expected non-empty response for " + workflowName, response.isBlank());
        String lower = response.toLowerCase();
        assertTrue("Expected SME overdraft response for " + workflowName + ": " + response,
                lower.contains("application")
                        || lower.contains("udyam")
                        || lower.contains("bank")
                        || lower.contains("statement")
                        || lower.contains("document")
                        || lower.contains("overdraft"));
    }

    private String currentStatuses() {
        Map<String, String> statuses = new LinkedHashMap<>();
        for (WorkflowExecution execution : executionsByName.values()) {
            statuses.put(execution.workflow().name(), execution.status());
        }
        return statuses.toString();
    }

    private static Map<String, Object> postGraphQl(String query, Map<String, Object> variables) throws Exception {
        HttpResponse<String> response = GraphQlEndpointSupport.postGraphQl(HTTP, JSON, Map.of(
                "query", query,
                "variables", variables), Duration.ofSeconds(30));
        assertEquals(200, response.statusCode());
        Map<String, Object> responseBody = JSON.readValue(response.body(), new TypeReference<>() {
        });
        assertFalse("GraphQL returned errors: " + response.body(), responseBody.containsKey("errors"));
        return responseBody;
    }

    private static String readResource(String resourcePath) {
        try (InputStream input = SmeOverdraftWorkflowGraphQlExecutionSteps.class.getResourceAsStream(resourcePath)) {
            assertNotNull("Missing classpath resource " + resourcePath, input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read " + resourcePath, e);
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

    private static String agentDbJdbcUrl() {
        return firstNonBlank(
                System.getProperty("aldavrah.impl.agentdb-jdbc-url"),
                System.getenv("ALDAVRAH_IMPL_AGENTDB_JDBC_URL"),
                "jdbc:postgresql://localhost:5433/agentdb");
    }

    private static String agentDbUser() {
        return firstNonBlank(
                System.getProperty("aldavrah.impl.agentdb-username"),
                System.getenv("ALDAVRAH_IMPL_AGENTDB_USERNAME"),
                "agentdb");
    }

    private static String agentDbPassword() {
        return firstNonBlank(
                System.getProperty("aldavrah.impl.agentdb-password"),
                System.getenv("ALDAVRAH_IMPL_AGENTDB_PASSWORD"),
                "agentdb");
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private record WorkflowCase(String resourcePath, String name, String pattern) {
    }

    private record WorkflowExecution(
            WorkflowCase workflow,
            String agentId,
            String threadId,
            String jobId,
            String status,
            String response) {

        WorkflowExecution withThread(String threadId, String jobId) {
            return new WorkflowExecution(workflow, agentId, threadId, jobId, "SCHEDULED", null);
        }

        WorkflowExecution withCompletion(String response) {
            return new WorkflowExecution(workflow, agentId, threadId, jobId, "COMPLETED", response);
        }
    }
}
