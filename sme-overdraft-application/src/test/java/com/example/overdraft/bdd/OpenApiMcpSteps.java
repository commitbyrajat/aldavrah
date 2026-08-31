package com.example.overdraft.bdd;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OpenApiMcpSteps {
    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"");

    @Autowired
    private TestRestTemplate restTemplate;

    @LocalServerPort
    private int port;

    private String listedToolsResponse;

    @Given("the overdraft OpenAPI document is available at {string}")
    public void theOverdraftOpenApiDocumentIsAvailableAt(String openApiUrl) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(openApiUrl))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), "Expected the overdraft OpenAPI endpoint to be running");
        assertTrue(response.body().contains("\"openapi\""), "Expected an OpenAPI JSON document");
    }

    @When("the MCP client lists tools from the stateless endpoint")
    public void theMcpClientListsToolsFromTheStatelessEndpoint() {
        postMcp("""
                {
                  "jsonrpc": "2.0",
                  "id": "initialize",
                  "method": "initialize",
                  "params": {
                    "protocolVersion": "2025-06-18",
                    "capabilities": {},
                    "clientInfo": {
                      "name": "sme-overdraft-bdd",
                      "version": "1.0.0"
                    }
                  }
                }
                """);

        listedToolsResponse = postMcp("""
                {
                  "jsonrpc": "2.0",
                  "id": "tools-list",
                  "method": "tools/list",
                  "params": {}
                }
                """);
    }

    @Then("the MCP tool list contains:")
    public void theMcpToolListContains(DataTable dataTable) {
        Set<String> actualToolNames = new HashSet<>();
        var matcher = TOOL_NAME_PATTERN.matcher(listedToolsResponse);
        while (matcher.find()) {
            actualToolNames.add(matcher.group(1));
        }

        List<String> expectedToolNames = dataTable.asMaps().stream()
                .map(row -> row.get("toolName"))
                .toList();

        for (String expectedToolName : expectedToolNames) {
            assertTrue(actualToolNames.contains(expectedToolName),
                    () -> "Expected MCP tool '" + expectedToolName + "' in response from http://localhost:" + port
                            + "/mcp but got: " + listedToolsResponse);
        }
    }

    private String postMcp(String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM));

        ResponseEntity<String> response = restTemplate.exchange(
                "/mcp",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                String.class
        );

        assertTrue(response.getStatusCode().is2xxSuccessful(),
                () -> "MCP request failed with " + response.getStatusCode() + ": " + response.getBody());
        return response.getBody() == null ? "" : response.getBody();
    }
}
