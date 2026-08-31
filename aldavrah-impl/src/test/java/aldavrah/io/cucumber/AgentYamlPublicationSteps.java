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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class AgentYamlPublicationSteps {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private String agentId;
    private String expectedName;
    private String expectedPattern;
    private String threadId;

    @Given("the enquer GraphQL endpoint is running with an agent database")
    public void theEnquerGraphQlEndpointIsRunningWithAnAgentDatabase() {
        GraphQlEndpointSupport.requireRunning(HTTP);
    }

    @When("I publish the {string} YAML to the GraphQL endpoint")
    public void iPublishTheYamlToTheGraphQlEndpoint(String resourcePath) throws Exception {
        String yaml = readResource("/" + resourcePath);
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
        Map<String, Object> body = Map.of(
                "query", query,
                "variables", Map.of(
                        "input", Map.of(
                                "sourcePath", resourcePath,
                                "yaml", yaml)));
        HttpResponse<String> response = GraphQlEndpointSupport.postGraphQl(HTTP, JSON, body, Duration.ofSeconds(20));
        assertEquals(200, response.statusCode());
        Map<String, Object> responseBody = JSON.readValue(response.body(), new TypeReference<>() {
        });
        assertFalse("GraphQL returned errors: " + response.body(), responseBody.containsKey("errors"));
        Map<String, Object> data = mapAt(responseBody, "data");
        Map<String, Object> publication = mapAt(data, "publishAgentYaml");
        agentId = stringAt(publication, "agentId");
        expectedName = stringAt(publication, "name");
        expectedPattern = stringAt(publication, "pattern");
        assertEquals("ACTIVE", stringAt(publication, "status"));
    }

    @Then("GraphQL returns an agent id for {string} with pattern {string}")
    public void graphqlReturnsAnAgentIdForWithPattern(String name, String pattern) {
        assertNotNull(agentId);
        UUID.fromString(agentId);
        assertEquals(name, expectedName);
        assertEquals(pattern, expectedPattern);
    }

    @Then("the published agent YAML is saved in the agent database")
    public void thePublishedAgentYamlIsSavedInTheAgentDatabase() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:postgresql://localhost:5433/agentdb", "agentdb", "agentdb");
             var statement = connection.prepareStatement("""
                     select d.name,
                            d.pattern,
                            d.status,
                            d.raw_yaml,
                            d.document_json,
                            (select count(*) from agent_document_resources r where r.agent_id = d.id) as resource_count,
                            (select count(*) from agent_document_dependencies dep where dep.agent_id = d.id) as dependency_count
                     from agent_documents d
                     where d.id = ?::uuid
                     """)) {
            statement.setString(1, agentId);
            try (var resultSet = statement.executeQuery()) {
                assertTrue(resultSet.next());
                assertEquals(expectedName, resultSet.getString("name"));
                assertEquals(expectedPattern, resultSet.getString("pattern"));
                assertEquals("ACTIVE", resultSet.getString("status"));
                assertTrue(resultSet.getString("raw_yaml").contains("kind: AgenticWorkflow"));
                Map<String, Object> document = JSON.readValue(resultSet.getString("document_json"), new TypeReference<>() {
                });
                assertEquals(expectedPattern, stringAt(mapAt(document, "spec"), "pattern"));
                assertTrue("Expected normalized resource rows", resultSet.getInt("resource_count") > 0);
                assertTrue("Expected normalized dependency rows", resultSet.getInt("dependency_count") > 0);
            }
        }
    }

    @Then("the published agent is executed by the processor")
    public void thePublishedAgentIsExecutedByTheProcessor() throws Exception {
        submitAgentQuery();
        pollThreadUntilCompleted();
    }

    private void submitAgentQuery() throws Exception {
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
        Map<String, Object> response = postGraphQl(query, Map.of(
                "input", Map.of(
                        "agentId", agentId,
                        "query", "Explain how the " + expectedName
                                + " workflow handles an SME overdraft application with pending bank statements.")));
        Map<String, Object> thread = mapAt(mapAt(response, "data"), "submitAgentQuery");
        threadId = stringAt(thread, "threadId");
        assertEquals(agentId, stringAt(thread, "agentId"));
        assertEquals("SCHEDULED", stringAt(thread, "status"));
        assertFalse("Expected JobRunr job id for thread " + threadId, stringAt(thread, "jobId").isBlank());
        UUID.fromString(threadId);
    }

    private void pollThreadUntilCompleted() throws Exception {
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
        long deadline = System.nanoTime() + Duration.ofSeconds(120).toNanos();
        while (System.nanoTime() < deadline) {
            Map<String, Object> response = postGraphQl(query, Map.of("threadId", threadId));
            Map<String, Object> thread = mapAt(mapAt(response, "data"), "agentThread");
            assertEquals(threadId, stringAt(thread, "threadId"));
            assertEquals(agentId, stringAt(thread, "agentId"));
            String status = stringAt(thread, "status");
            if ("COMPLETED".equals(status)) {
                assertFalse("Expected processor response for thread " + threadId, stringAt(thread, "response").isBlank());
                return;
            }
            if ("FAILED".equals(status)) {
                throw new AssertionError("Published agent execution failed for thread "
                        + threadId + ": " + stringAt(thread, "error"));
            }
            Thread.sleep(1_000);
        }
        throw new AssertionError("Timed out waiting for processor to complete thread " + threadId);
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
        try (InputStream input = AgentYamlPublicationSteps.class.getResourceAsStream(resourcePath)) {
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
}
