package aldavrah.io.cucumber;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.core.InvocationMode;
import io.aldavrah.orchestrator.core.InvocationResult;
import io.aldavrah.orchestrator.core.InvocationService;
import io.aldavrah.orchestrator.core.WorkflowInvocation;
import io.aldavrah.orchestrator.jobrunr.AldavrahJobRunr;
import io.aldavrah.orchestrator.langchain4j.AldavrahChatModel;
import io.aldavrah.orchestrator.langchain4j.AldavrahOpenAiCompatibleChatModel;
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
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class PortfolioBdiWorkflowSteps {
    static {
        loadContainerEnvironment();
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final AldavrahProperties properties = AldavrahProperties.fromClasspathApplicationYaml();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private DataSource dataSource;
    private AldavrahJobRunr jobRunr;
    private AldavrahQdrantRagClient ragClient;
    private AldavrahTelemetry telemetry;
    private AldavrahChatModel chatModel;
    private String recommendation;
    private String jobId;
    private boolean llmInvoked;
    private Map<String, Object> workflowResource;
    private List<String> selectedDesires = List.of();
    private String graphQlBdiRequestId;
    private String graphQlBdiJobId;
    private long qdrantPointCountBefore;
    private long qdrantPointCountAfter;

    @Given("LLM endpoint and API key are configured")
    public void llmEndpointAndApiKeyAreConfigured() {
        chatModel = AldavrahOpenAiCompatibleChatModel.create(properties);
    }

    @Given("the aldavrah infrastructure is running")
    public void theAldavrahInfrastructureIsRunning() throws Exception {
        dataSource = AldavrahPostgresDataSourceFactory.create(properties.persistence());
        try (Connection connection = dataSource.getConnection()) {
            assertTrue(connection.isValid(2));
        }
        assertHttpOk(properties.rag().qdrant().url() + "/collections");
        assertHttpOk("http://localhost:3000/api/health");
    }

    @Given("JobRunr is initialized with Postgres")
    public void jobrunrIsInitializedWithPostgres() {
        jobRunr = AldavrahJobRunr.initialize(properties, dataSource);
        assertTrue(jobRunr.totalJobs() >= 0);
    }

    @Given("market research is indexed in Qdrant")
    @Given("SME overdraft journey knowledge is indexed in Qdrant")
    public void marketResearchIsIndexedInQdrant() {
        ragClient = new AldavrahQdrantRagClient(properties.rag().qdrant());
        ragClient.index(
                "sme-overdraft-journey",
                "SME overdraft applications start with mobile and PAN login, resume in-progress application numbers, collect Udyam details, personal details, PAN-linked bank statement PDFs, calculate net worth, and submit after documents are complete.",
                List.of(0.12f, 0.48f, 0.31f, 0.09f));
        telemetry = AldavrahTelemetry.create(properties);
        telemetry.recordRagDocumentIndexed(properties.rag().qdrant().collection());
    }

    @Given("the GraphQL endpoint and processor are running for BDI workflow execution")
    public void theGraphQlEndpointAndProcessorAreRunningForBdiWorkflowExecution() throws Exception {
        GraphQlEndpointSupport.requireRunning(http);
        dataSource = AldavrahPostgresDataSourceFactory.create(properties.persistence());
        try (Connection connection = dataSource.getConnection()) {
            assertTrue(connection.isValid(2));
        }
        assertHttpOk(properties.rag().qdrant().url() + "/collections");
    }

    @Given("Qdrant contains the market research collection")
    @Given("Qdrant contains the SME overdraft journey collection")
    public void qdrantContainsTheMarketResearchCollection() {
        try (AldavrahQdrantRagClient ignored = new AldavrahQdrantRagClient(properties.rag().qdrant())) {
            qdrantPointCountBefore = qdrantPointCount();
        }
    }

    @Given("the portfolio BDI workflow resource is loaded")
    @Given("the SME overdraft BDI workflow resource is loaded")
    public void thePortfolioBdiWorkflowResourceIsLoaded() {
        workflowResource = loadYaml("/workflows/sme-overdraft-bdi.yaml");
        assertNotNull(workflowResource);
    }

    @Then("the workflow resource should describe a BDI workflow named {string}")
    public void theWorkflowResourceShouldDescribeABdiWorkflowNamed(String expectedName) {
        assertEquals("orchestrator.ai/v1", stringAt(workflowResource, "apiVersion"));
        assertEquals("AgenticWorkflow", stringAt(workflowResource, "kind"));
        assertEquals(expectedName, stringAt(mapAt(workflowResource, "metadata"), "name"));
        assertEquals(1, numberAt(mapAt(workflowResource, "metadata"), "version").intValue());
        assertEquals("bdi", stringAt(mapAt(workflowResource, "spec"), "pattern"));
    }

    @Then("the workflow resource should reference existing advisor and market research resources")
    @Then("the workflow resource should reference existing advisor and SME journey resources")
    public void theWorkflowResourceShouldReferenceExistingAdvisorAndMarketResearchResources() {
        Map<String, Object> spec = mapAt(workflowResource, "spec");
        Map<String, Object> patternConfig = mapAt(spec, "patternConfig");

        String advisorKey = stringAt(patternConfig, "agent");
        String advisorRef = stringAt(mapAt(mapAt(spec, "agents"), advisorKey), "ref");
        Map<String, Object> agentResource = loadYaml("/agents/" + advisorRef + ".yaml");
        assertTrue(mapAt(agentResource, "agents").containsKey(advisorRef));

        String ragRef = stringAt(mapAt(mapAt(spec, "rag"), "market"), "ref");
        Map<String, Object> ragResource = loadYaml("/rag/" + ragRef + ".yaml");
        assertTrue(mapAt(ragResource, "rag").containsKey(ragRef));

        List<Map<String, Object>> sources = listAt(mapAt(patternConfig, "beliefs"), "sources");
        assertTrue(sources.stream().anyMatch(source -> "input".equals(source.get("type")) && "mobileNumber".equals(source.get("key"))));
        assertTrue(sources.stream().anyMatch(source -> "input".equals(source.get("type")) && "panNumber".equals(source.get("key"))));
        assertTrue(sources.stream().anyMatch(source -> "input".equals(source.get("type")) && "udyamNumber".equals(source.get("key"))));
        assertTrue(sources.stream().anyMatch(source -> "input".equals(source.get("type")) && "bankAccounts".equals(source.get("key"))));
        assertTrue(sources.stream().anyMatch(source -> "rag".equals(source.get("type")) && ragRef.equals(source.get("ref"))));
    }

    @Then("the workflow resource should select the top {int} desires by priority")
    public void theWorkflowResourceShouldSelectTheTopDesiresByPriority(int expectedCount) {
        Map<String, Object> patternConfig = mapAt(mapAt(workflowResource, "spec"), "patternConfig");
        Map<String, Object> intentionSelection = mapAt(patternConfig, "intentionSelection");
        assertEquals("priority", stringAt(intentionSelection, "strategy"));
        assertEquals(expectedCount, numberAt(intentionSelection, "maxActiveIntentions").intValue());

        List<Map<String, Object>> desires = new ArrayList<>(listAt(patternConfig, "desires"));
        assertFalse(desires.isEmpty());
        selectedDesires = desires.stream()
                .sorted(Comparator.comparing((Map<String, Object> desire) -> numberAt(desire, "priority").intValue()).reversed())
                .limit(expectedCount)
                .map(desire -> stringAt(desire, "id"))
                .toList();

        assertEquals(List.of(
                "locate-or-create-application",
                "collect-udyam-and-sme-details",
                "collect-personal-and-bank-documents"), selectedDesires);
        assertEquals("goap", stringAt(mapAt(patternConfig, "planning"), "strategy"));
        assertEquals(8, numberAt(mapAt(patternConfig, "execution"), "maxIterations").intValue());
        assertEquals("application-submitted", stringAt(mapAt(mapAt(patternConfig, "execution"), "stopWhen"), "type"));
    }

    @When("the portfolio BDI workflow runs for a concentrated portfolio")
    @When("the SME overdraft BDI workflow runs for an application intake")
    public void thePortfolioBdiWorkflowRunsForAConcentratedPortfolio() {
        runPortfolioWorkflow("sme-overdraft-bdi");
    }

    @When("the portfolio BDI workflow resource runs for a concentrated portfolio")
    @When("the SME overdraft BDI workflow resource runs for an application intake")
    public void thePortfolioBdiWorkflowResourceRunsForAConcentratedPortfolio() {
        if (selectedDesires.isEmpty()) {
            theWorkflowResourceShouldSelectTheTopDesiresByPriority(3);
        }
        runPortfolioWorkflow(stringAt(mapAt(workflowResource, "metadata"), "name"));
    }

    @When("I enqueue the portfolio BDI workflow through GraphQL")
    @When("I enqueue the SME overdraft BDI workflow through GraphQL")
    public void iEnqueueThePortfolioBdiWorkflowThroughGraphQl() throws Exception {
        String query = """
                mutation EnqueuePortfolioWorkflow($input: WorkflowSubmissionInput!) {
                  enqueuePortfolioWorkflow(input: $input) {
                    requestId
                    workflowName
                    workflowPath
                    ragPath
                    agentPath
                    status
                    jobId
                    error
                  }
                }
                """;
        Map<String, Object> response = postGraphQl(query, Map.of(
                "input", Map.of(
                        "workflowPath", "workflows/sme-overdraft-bdi.yaml",
                        "workflowYaml", readResourceText("/workflows/sme-overdraft-bdi.yaml"),
                        "ragPath", "rag/sme-overdraft-journey.yaml",
                        "ragYaml", readResourceText("/rag/sme-overdraft-journey.yaml"),
                        "agentPath", "agents/sme-overdraft-advisor.yaml",
                        "agentYaml", readResourceText("/agents/sme-overdraft-advisor.yaml"))));
        Map<String, Object> request = mapAt(mapAt(response, "data"), "enqueuePortfolioWorkflow");
        graphQlBdiRequestId = stringAt(request, "requestId");
        graphQlBdiJobId = stringAt(request, "jobId");
        assertEquals("sme-overdraft-bdi", stringAt(request, "workflowName"));
        assertEquals("workflows/sme-overdraft-bdi.yaml", stringAt(request, "workflowPath"));
        assertEquals("rag/sme-overdraft-journey.yaml", stringAt(request, "ragPath"));
        assertEquals("agents/sme-overdraft-advisor.yaml", stringAt(request, "agentPath"));
        assertEquals("SCHEDULED", stringAt(request, "status"));
        assertTrue("Expected scheduled JobRunr job id", graphQlBdiJobId != null && !graphQlBdiJobId.isBlank());
    }

    private void runPortfolioWorkflow(String workflowName) {
        InvocationService invocationService = new AldavrahBdiWorkflowInvocationService(
                chatModel,
                ragClient,
                jobRunr,
                telemetry);
        InvocationResult result = invocationService.invokeWorkflow(new WorkflowInvocation(
                workflowName,
                1,
                Map.of(
                        "mobileNumber", "9876543210",
                        "panNumber", "ABCDE1234F",
                        "udyamNumber", "UDYAM-KA-12-1234567",
                        "personalDetails", "Riya Sharma, riya.sharma@example.com, 1988-04-12, Indiranagar Bengaluru",
                        "bankAccounts", "1111222233334444, 5555666677778888",
                        "documentStatus", "two PAN-linked bank statement PDFs uploaded"),
                InvocationMode.WAIT_FOR_RESULT));
        recommendation = String.valueOf(result.result().get("recommendation"));
        jobId = String.valueOf(result.result().get("jobId"));
        llmInvoked = Boolean.TRUE.equals(result.result().get("llmInvoked"));
    }

    @Then("the workflow should recommend reducing concentration risk")
    @Then("the workflow should recommend the next overdraft application action")
    public void theWorkflowShouldRecommendReducingConcentrationRisk() {
        assertTrue("Expected the Aldavrah BDI workflow to invoke the configured LLM", llmInvoked);
        assertTrue("Expected non-empty LLM recommendation", recommendation != null && !recommendation.isBlank());
        String lower = recommendation.toLowerCase();
        assertTrue(lower.contains("udyam") || lower.contains("application") || lower.contains("bank"));
    }

    @Then("GraphQL returns a BDI workflow request id")
    public void graphQlReturnsABdiWorkflowRequestId() {
        assertNotNull(graphQlBdiRequestId);
        UUID.fromString(graphQlBdiRequestId);
        assertTrue("Expected scheduled JobRunr job id", graphQlBdiJobId != null && !graphQlBdiJobId.isBlank());
    }

    @Then("the BDI workflow request eventually completes through GraphQL polling")
    public void theBdiWorkflowRequestEventuallyCompletesThroughGraphQlPolling() throws Exception {
        String query = """
                query WorkflowRequest($id: ID!) {
                  workflowRequest(id: $id) {
                    requestId
                    workflowName
                    status
                    jobId
                    error
                  }
                }
                """;
        long deadline = System.nanoTime() + Duration.ofSeconds(120).toNanos();
        while (System.nanoTime() < deadline) {
            Map<String, Object> response = postGraphQl(query, Map.of("id", graphQlBdiRequestId));
            Map<String, Object> request = mapAt(mapAt(response, "data"), "workflowRequest");
            assertEquals(graphQlBdiRequestId, stringAt(request, "requestId"));
            assertEquals("sme-overdraft-bdi", stringAt(request, "workflowName"));
            String status = stringAt(request, "status");
            if ("COMPLETED".equals(status)) {
                return;
            }
            if ("FAILED".equals(status)) {
                throw new AssertionError("GraphQL BDI workflow failed: " + stringAt(request, "error"));
            }
            Thread.sleep(1_000);
        }
        throw new AssertionError("Timed out waiting for GraphQL BDI workflow request " + graphQlBdiRequestId);
    }

    @Then("Qdrant should contain newly indexed market research for the BDI request")
    @Then("Qdrant should contain newly indexed SME overdraft knowledge for the BDI request")
    public void qdrantShouldContainNewlyIndexedMarketResearchForTheBdiRequest() throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (System.nanoTime() < deadline) {
            qdrantPointCountAfter = qdrantPointCount();
            if (qdrantPointCountAfter > qdrantPointCountBefore) {
                return;
            }
            Thread.sleep(1_000);
        }
        throw new AssertionError("Expected Qdrant point count to increase after BDI execution. before="
                + qdrantPointCountBefore + " after=" + qdrantPointCountAfter);
    }

    @Then("a JobRunr job should be persisted in Postgres")
    public void aJobrunrJobShouldBePersistedInPostgres() throws Exception {
        assertTrue(jobId != null && !jobId.isBlank());
        try (Connection connection = dataSource.getConnection();
             ResultSet result = connection.getMetaData().getTables(null, null, "jobrunr_jobs", null)) {
            assertTrue(result.next());
        }
    }

    @Then("workflow telemetry should be visible in Grafana")
    public void workflowTelemetryShouldBeVisibleInGrafana() throws Exception {
        waitForGrafanaPrometheusQuery(
                "sum(max_over_time(aldavrah_agentic_workflow_runs_total[5m]))",
                "aldavrah_agentic_workflow_runs_total",
                Duration.ofSeconds(30));
        waitForGrafanaPrometheusQuery(
                "sum(max_over_time(traces_service_graph_request_total[5m]))",
                "traces_service_graph_request_total",
                Duration.ofSeconds(30));
        waitForGrafanaTempoTrace(Duration.ofSeconds(30));
        assertEquals(200, getGrafana("http://localhost:3000/api/dashboards/uid/aldavrah-agentic-workflow").statusCode());
        HttpResponse<String> tempo = getGrafana("http://localhost:3000/api/datasources/uid/tempo");
        assertEquals(200, tempo.statusCode());
        assertTrue(tempo.body().contains("\"type\":\"tempo\""));
    }

    @After
    public void close() {
        closeQuietly(telemetry);
        closeQuietly(ragClient);
        closeQuietly(jobRunr);
    }

    private void waitForGrafanaPrometheusQuery(String promQl, String metricName, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        String query = URLEncoder.encode(promQl, StandardCharsets.UTF_8);
        while (System.nanoTime() < deadline) {
            HttpResponse<String> response = getGrafana(
                    "http://localhost:3000/api/datasources/proxy/uid/prometheus/api/v1/query?query=" + query);
            if (response.statusCode() == 200
                    && response.body().contains("\"status\":\"success\"")
                    && response.body().contains("\"result\":[{")) {
                return;
            }
            Thread.sleep(1_000);
        }
        throw new AssertionError(metricName + " was not visible through Grafana's Prometheus datasource");
    }

    private void waitForGrafanaTempoTrace(Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        String tags = URLEncoder.encode("service.name=aldavrah-impl", StandardCharsets.UTF_8);
        while (System.nanoTime() < deadline) {
            HttpResponse<String> response = getGrafana(
                    "http://localhost:3000/api/datasources/proxy/uid/tempo/api/search?tags=" + tags + "&limit=20");
            if (response.statusCode() == 200 && response.body().contains("\"rootServiceName\":\"aldavrah-impl\"")) {
                return;
            }
            Thread.sleep(1_000);
        }
        throw new AssertionError("aldavrah-impl traces were not visible through Grafana's Tempo datasource");
    }

    private void assertHttpOk(String url) throws Exception {
        int status = get(url).statusCode();
        assertTrue("Expected HTTP 2xx from " + url + " but got " + status, status >= 200 && status < 300);
    }

    private HttpResponse<String> get(String url) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> getGrafana(String url) throws IOException, InterruptedException {
        String credentials = Base64.getEncoder().encodeToString("admin:admin".getBytes(StandardCharsets.UTF_8));
        return http.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Basic " + credentials)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private Map<String, Object> postGraphQl(String query, Map<String, Object> variables) throws Exception {
        HttpResponse<String> response = GraphQlEndpointSupport.postGraphQl(
                http,
                JSON,
                Map.of("query", query, "variables", variables),
                Duration.ofSeconds(30));
        assertEquals(200, response.statusCode());
        Map<String, Object> responseBody = JSON.readValue(response.body(), new TypeReference<>() {
        });
        assertFalse("GraphQL returned errors: " + response.body(), responseBody.containsKey("errors"));
        return responseBody;
    }

    private long qdrantPointCount() {
        String url = properties.rag().qdrant().url().replaceAll("/+$", "")
                + "/collections/" + properties.rag().qdrant().collection() + "/points/count";
        try {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"exact\":true}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals("Expected Qdrant point count response: " + response.body(), 200, response.statusCode());
            Map<String, Object> body = JSON.readValue(response.body(), new TypeReference<>() {
            });
            return numberAt(mapAt(body, "result"), "count").longValue();
        } catch (IOException e) {
            throw new IllegalStateException("Unable to query Qdrant point count at " + url, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while querying Qdrant point count at " + url, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadYaml(String resourcePath) {
        try (InputStream input = PortfolioBdiWorkflowSteps.class.getResourceAsStream(resourcePath)) {
            assertNotNull("Missing classpath resource " + resourcePath, input);
            Object loaded = new Yaml().load(input);
            assertTrue("Expected YAML mapping in " + resourcePath, loaded instanceof Map<?, ?>);
            return (Map<String, Object>) loaded;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read " + resourcePath, e);
        }
    }

    private static String readResourceText(String resourcePath) {
        try (InputStream input = PortfolioBdiWorkflowSteps.class.getResourceAsStream(resourcePath)) {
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

    private static Number numberAt(Map<String, Object> source, String key) {
        Object value = source.get(key);
        assertTrue("Expected number at key " + key, value instanceof Number);
        return (Number) value;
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
                String key = trimmed.substring(0, separator).trim();
                String value = trimmed.substring(separator + 1).trim();
                setIfAbsent(key, value);
            }
            String liteLlmKey = System.getProperty("LITELLM_MASTER_KEY");
            if (liteLlmKey != null && !liteLlmKey.isBlank()) {
                setIfAbsent("LLM_API_KEY", liteLlmKey);
            }
            setIfAbsent("LLM_API_HOST", "http://localhost:4000/v1");
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read " + envFile, e);
        }
    }

    private static Path findContainerEnvFile() {
        List<Path> candidates = List.of(
                Path.of("..", "containers", ".env"),
                Path.of("containers", ".env"));
        return candidates.stream()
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

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
        }
    }
}
