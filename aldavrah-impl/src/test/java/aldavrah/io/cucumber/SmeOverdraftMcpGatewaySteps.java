package aldavrah.io.cucumber;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SmeOverdraftMcpGatewaySteps {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"");
    private static final List<String> EXPECTED_TOOLS = List.of(
            "api_overdraft_applications_login",
            "api_overdraft_applications_applicationnumber",
            "api_overdraft_applications_applicationnumber_udyam",
            "api_overdraft_applications_applicationnumber_personal-details",
            "api_overdraft_applications_applicationnumber_bank-statements",
            "api_overdraft_applications_applicationnumber_complete-documents");

    private String sessionId;
    private String toolsBody;

    @Given("the SME overdraft MCP server is registered on AgentGateway")
    public void theSmeOverdraftMcpServerIsRegisteredOnAgentGateway() throws Exception {
        HttpResponse<String> response = postMcp("""
                {
                  "jsonrpc": "2.0",
                  "id": "initialize",
                  "method": "initialize",
                  "params": {
                    "protocolVersion": "2025-06-18",
                    "capabilities": {},
                    "clientInfo": {
                      "name": "aldavrah-impl-bdd",
                      "version": "1.0.0"
                    }
                  }
                }
                """, null);

        assertEquals(200, response.statusCode());
        sessionId = firstSessionIdHeader(response);
        assertFalse("Expected AgentGateway to return mcp-session-id", sessionId.isBlank());
        String initializeBody = response.body();
        assertTrue("Expected SME overdraft MCP server info from AgentGateway: " + initializeBody,
                initializeBody.contains("\"name\":\"sme-overdraft-openapi-mcp\""));
    }

    @When("I list MCP tools through AgentGateway")
    public void iListMcpToolsThroughAgentGateway() throws Exception {
        HttpResponse<String> response = postMcp("""
                {
                  "jsonrpc": "2.0",
                  "id": "tools-list",
                  "method": "tools/list",
                  "params": {}
                }
                """, sessionId);

        assertEquals(200, response.statusCode());
        toolsBody = response.body();
    }

    @Then("AgentGateway exposes the SME overdraft MCP tools")
    public void agentGatewayExposesTheSmeOverdraftMcpTools() {
        Set<String> actualToolNames = new HashSet<>();
        var matcher = TOOL_NAME_PATTERN.matcher(toolsBody);
        while (matcher.find()) {
            actualToolNames.add(matcher.group(1));
        }
        for (String toolName : EXPECTED_TOOLS) {
            assertTrue("Expected MCP tool '" + toolName + "' from AgentGateway. Response: " + toolsBody,
                    actualToolNames.contains(toolName));
        }
    }

    private static HttpResponse<String> postMcp(String body, String sessionId) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(mcpGatewayUri())
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (sessionId != null && !sessionId.isBlank()) {
            request.header("mcp-session-id", sessionId);
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static URI mcpGatewayUri() {
        return URI.create(firstNonBlank(
                System.getProperty("aldavrah.impl.agentgateway-mcp-url"),
                System.getenv("ALDAVRAH_IMPL_AGENTGATEWAY_MCP_URL"),
                "http://localhost:4000/mcp"));
    }

    private static String firstSessionIdHeader(HttpResponse<String> response) {
        return response.headers().map().entrySet().stream()
                .filter(entry -> "mcp-session-id".equals(entry.getKey().toLowerCase(Locale.ROOT)))
                .flatMap(entry -> entry.getValue().stream())
                .findFirst()
                .orElse("");
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "http://localhost:4000/mcp";
    }
}
