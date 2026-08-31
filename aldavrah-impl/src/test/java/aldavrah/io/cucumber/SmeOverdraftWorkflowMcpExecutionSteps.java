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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.LockSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class SmeOverdraftWorkflowMcpExecutionSteps {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final String WORKFLOW_RESOURCE = "/workflows/sme-overdraft-voting.yaml";
    private static final String WORKFLOW_NAME = "sme-overdraft-voting";

    private String agentId;
    private String threadId;
    private String jobId;
    private String responseText;
    private String mobileNumber;
    private String panNumber;

    @Given("the live enquer GraphQL endpoint is available for SME MCP workflow execution")
    public void theLiveEnquerGraphQlEndpointIsAvailableForSmeMcpWorkflowExecution() {
        GraphQlEndpointSupport.requireRunning(HTTP);
    }

    @When("I publish the SME overdraft voting workflow through GraphQL")
    public void iPublishTheSmeOverdraftVotingWorkflowThroughGraphQl() throws Exception {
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
                        "sourcePath", WORKFLOW_RESOURCE.substring(1),
                        "yaml", readWorkflowResource())));
        Map<String, Object> publication = mapAt(mapAt(response, "data"), "publishAgentYaml");
        assertEquals(WORKFLOW_NAME, stringAt(publication, "name"));
        assertEquals("voting", stringAt(publication, "pattern"));
        assertEquals("ACTIVE", stringAt(publication, "status"));
        agentId = stringAt(publication, "agentId");
        assertEquals(agentId, UUID.fromString(agentId).toString());
    }

    @When("I submit an SME overdraft voting query that requires MCP tool execution")
    public void iSubmitAnSmeOverdraftVotingQueryThatRequiresMcpToolExecution() throws Exception {
        mobileNumber = "98" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        panNumber = "ABCDE" + ThreadLocalRandom.current().nextInt(1000, 9999) + "F";
        String query = """
                mutation SubmitAgentQuery($input: AgentQueryInput!) {
                  submitAgentQuery(input: $input) {
                    threadId
                    agentId
                    query
                    status
                    jobId
                    error
                  }
                }
                """;
        Map<String, Object> response = postGraphQl(query, Map.of(
                "input", Map.of(
                        "agentId", agentId,
                        "query", """
                                Execute the SME overdraft voting workflow for mobile %s and PAN %s.
                                Login must locate or create the in-progress overdraft application.
                                Use the available SME overdraft MCP tools and answer what the workflow found.
                                """.formatted(mobileNumber, panNumber))));
        Map<String, Object> thread = mapAt(mapAt(response, "data"), "submitAgentQuery");
        assertEquals(agentId, stringAt(thread, "agentId"));
        assertEquals("SCHEDULED", stringAt(thread, "status"));
        threadId = stringAt(thread, "threadId");
        jobId = stringAt(thread, "jobId");
        assertEquals(threadId, UUID.fromString(threadId).toString());
        assertFalse("Expected JobRunr job id", jobId.isBlank());
    }

    @Then("the processor completes the SME overdraft MCP backed workflow")
    public void theProcessorCompletesTheSmeOverdraftMcpBackedWorkflow() throws Exception {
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
            Map<String, Object> response = postGraphQl(query, Map.of("threadId", threadId));
            Map<String, Object> thread = mapAt(mapAt(response, "data"), "agentThread");
            assertEquals(threadId, stringAt(thread, "threadId"));
            assertEquals(agentId, stringAt(thread, "agentId"));
            assertEquals(jobId, stringAt(thread, "jobId"));
            String status = stringAt(thread, "status");
            if ("FAILED".equals(status)) {
                throw new AssertionError("Processor failed MCP workflow thread " + threadId + ": " + stringAt(thread, "error"));
            }
            if ("COMPLETED".equals(status)) {
                responseText = stringAt(thread, "response");
                assertNotNull(responseText);
                assertFalse(responseText.isBlank());
                return;
            }
            awaitNextPoll();
        }
        throw new AssertionError("Timed out waiting for MCP workflow thread " + threadId);
    }

    @Then("the workflow response contains actual MCP tool execution for login and application status")
    public void theWorkflowResponseContainsActualMcpToolExecutionForLoginAndApplicationStatus() throws Exception {
        assertMcpEvidence(responseText);
        try (var connection = DriverManager.getConnection(agentDbJdbcUrl(), agentDbUser(), agentDbPassword());
             var statement = connection.prepareStatement("""
                     select response_text
                     from thread_responses
                     where thread_id = ?::uuid
                     """)) {
            statement.setString(1, threadId);
            try (var resultSet = statement.executeQuery()) {
                assertTrue("Missing persisted thread response " + threadId, resultSet.next());
                assertMcpEvidence(resultSet.getString("response_text"));
            }
        }
    }

    private void assertMcpEvidence(String response) {
        String lower = response.toLowerCase();
        assertTrue("Expected MCP execution evidence in response: " + response,
                lower.contains("actual mcp tool executions"));
        assertTrue("Expected login tool execution in response: " + response,
                lower.contains("- api_overdraft_applications_login"));
        assertTrue("Expected get application tool execution in response: " + response,
                lower.contains("- api_overdraft_applications_applicationnumber"));
        assertTrue("Expected generated SME overdraft application number in response: " + response,
                response.contains("ODF-"));
        assertTrue("Expected response to include submitted mobile number: " + response,
                response.contains(mobileNumber));
        assertTrue("Expected response to include submitted PAN: " + response,
                response.contains(panNumber));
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

    private static String readWorkflowResource() {
        String resourcePath = WORKFLOW_RESOURCE;
        try (InputStream input = SmeOverdraftWorkflowMcpExecutionSteps.class.getResourceAsStream(resourcePath)) {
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

    private static void awaitNextPoll() throws InterruptedException {
        LockSupport.parkNanos(Duration.ofSeconds(1).toNanos());
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Interrupted while polling");
        }
    }
}
