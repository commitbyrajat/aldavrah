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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class AgentWorkflowQuerySteps {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final List<String> WORKFLOW_RESOURCES = List.of(
            "workflows/sme-overdraft-blackboard.yaml",
            "workflows/sme-overdraft-debate.yaml",
            "workflows/sme-overdraft-goap.yaml",
            "workflows/sme-overdraft-p2p.yaml",
            "workflows/sme-overdraft-voting.yaml");

    private Map<String, String> workflowIdsByName = Map.of();
    private String threadId;
    private String threadResponse;

    @Given("the GraphQL endpoint and processor are running with active agentic workflows")
    public void theGraphQlEndpointAndProcessorAreRunningWithActiveAgenticWorkflows() throws Exception {
        loadContainerEnvironment();
        GraphQlEndpointSupport.requireRunning(HTTP);
        for (String resource : WORKFLOW_RESOURCES) {
            publish(resource);
        }
    }

    @When("I list active agentic workflows through GraphQL")
    public void iListActiveAgenticWorkflowsThroughGraphQl() throws Exception {
        String query = """
                query ActiveWorkflows {
                  agenticWorkflows {
                    agentId
                    name
                    version
                    pattern
                    status
                  }
                }
                """;
        Map<String, Object> response = postGraphQl(query, Map.of());
        List<Map<String, Object>> workflows = listAt(mapAt(response, "data"), "agenticWorkflows");
        Map<String, String> ids = new HashMap<>();
        for (Map<String, Object> workflow : workflows) {
            if ("ACTIVE".equals(stringAt(workflow, "status"))) {
                ids.put(stringAt(workflow, "name"), stringAt(workflow, "agentId"));
            }
        }
        workflowIdsByName = ids;
    }

    @Then("GraphQL lists active workflows with agent ids for blackboard, debate, goap, p2p, and voting")
    public void graphqlListsActiveWorkflowsWithAgentIdsForBlackboardDebateGoapP2pAndVoting() {
        for (String name : List.of(
                "sme-overdraft-blackboard",
                "sme-overdraft-debate",
                "sme-overdraft-goap",
                "sme-overdraft-p2p",
                "sme-overdraft-voting")) {
            String agentId = workflowIdsByName.get(name);
            assertNotNull("Missing active workflow " + name, agentId);
            UUID.fromString(agentId);
        }
    }

    @When("I submit the query {string} for the {string} workflow")
    public void iSubmitTheQueryForTheWorkflow(String queryText, String workflowName) throws Exception {
        String agentId = workflowIdsByName.get(workflowName);
        assertNotNull("Missing workflow id for " + workflowName, agentId);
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
                        "query", queryText)));
        Map<String, Object> thread = mapAt(mapAt(response, "data"), "submitAgentQuery");
        threadId = stringAt(thread, "threadId");
        assertEquals(agentId, stringAt(thread, "agentId"));
        assertEquals("SCHEDULED", stringAt(thread, "status"));
        assertFalse(stringAt(thread, "jobId").isBlank());
    }

    @Then("GraphQL returns a thread id for the submitted query")
    public void graphqlReturnsAThreadIdForTheSubmittedQuery() {
        assertNotNull(threadId);
        UUID.fromString(threadId);
    }

    @Then("polling the thread eventually returns the generated response")
    public void pollingTheThreadEventuallyReturnsTheGeneratedResponse() throws Exception {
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
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        while (System.nanoTime() < deadline) {
            Map<String, Object> response = postGraphQl(query, Map.of("threadId", threadId));
            Map<String, Object> thread = mapAt(mapAt(response, "data"), "agentThread");
            String status = stringAt(thread, "status");
            if ("COMPLETED".equals(status)) {
                threadResponse = stringAt(thread, "response");
                assertFalse(threadResponse.isBlank());
                String lower = threadResponse.toLowerCase();
                assertTrue(lower.contains("application") || lower.contains("udyam") || lower.contains("bank"));
                return;
            }
            if ("FAILED".equals(status)) {
                throw new AssertionError("Agent query failed: " + stringAt(thread, "error"));
            }
            Thread.sleep(1_000);
        }
        throw new AssertionError("Timed out waiting for generated thread response");
    }

    private static void publish(String resourcePath) throws Exception {
        String query = """
                mutation PublishAgentYaml($input: AgentYamlPublicationInput!) {
                  publishAgentYaml(input: $input) {
                    agentId
                    name
                    status
                  }
                }
                """;
        Map<String, Object> response = postGraphQl(query, Map.of(
                "input", Map.of(
                        "sourcePath", resourcePath,
                        "yaml", readResource("/" + resourcePath))));
        Map<String, Object> publication = mapAt(mapAt(response, "data"), "publishAgentYaml");
        assertFalse(stringAt(publication, "agentId").isBlank());
        assertEquals("ACTIVE", stringAt(publication, "status"));
    }

    private static Map<String, Object> postGraphQl(String query, Map<String, Object> variables) throws Exception {
        Map<String, Object> body = Map.of("query", query, "variables", variables);
        HttpResponse<String> response = GraphQlEndpointSupport.postGraphQl(HTTP, JSON, body, Duration.ofSeconds(30));
        assertEquals(200, response.statusCode());
        Map<String, Object> responseBody = JSON.readValue(response.body(), new TypeReference<>() {
        });
        assertFalse("GraphQL returned errors: " + response.body(), responseBody.containsKey("errors"));
        return responseBody;
    }

    private static String readResource(String resourcePath) {
        try (InputStream input = AgentWorkflowQuerySteps.class.getResourceAsStream(resourcePath)) {
            assertNotNull("Missing classpath resource " + resourcePath, input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read " + resourcePath, e);
        }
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        assertTrue("Expected mapping at key " + key, value instanceof Map<?, ?>);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> listAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        assertTrue("Expected list at key " + key, value instanceof List<?>);
        return (List<Map<String, Object>>) value;
    }

    private static String stringAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        assertTrue("Expected string at key " + key, value instanceof String);
        return (String) value;
    }
}
