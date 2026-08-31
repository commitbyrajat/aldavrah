package aldavrah.io.cucumber;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

final class GraphQlEndpointSupport {
    private static final String DEFAULT_GRAPHQL_URL = "http://localhost:8081/graphql";
    private static volatile AldavrahTelemetry telemetry;

    private GraphQlEndpointSupport() {
    }

    static URI graphQlUri() {
        return URI.create(configuredGraphQlUrl());
    }

    static void requireRunning(HttpClient http) {
        URI healthUri = healthUri();
        try {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(healthUri)
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals("Expected local aldavrah-enquer health endpoint at " + healthUri, 200, response.statusCode());
            assertTrue("Expected local aldavrah-enquer health response to contain UP: " + response.body(),
                    response.body().contains("UP"));
        } catch (IOException e) {
            throw new AssertionError("Expected local aldavrah-enquer to be running at " + configuredGraphQlUrl(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while checking local aldavrah-enquer at " + configuredGraphQlUrl(), e);
        }
    }

    static HttpResponse<String> postGraphQl(
            HttpClient http,
            ObjectMapper json,
            Map<String, Object> body,
            Duration timeout) throws Exception {
        return telemetry().recordClientCall(
                "graphql.request",
                "aldavrah-enquer",
                Attributes.of(
                        AttributeKey.stringKey("http.request.method"), "POST",
                        AttributeKey.stringKey("url.full"), configuredGraphQlUrl()),
                () -> sendUnchecked(http, json, body, timeout));
    }

    private static URI healthUri() {
        String graphQlUrl = configuredGraphQlUrl();
        if (graphQlUrl.endsWith("/graphql")) {
            return URI.create(graphQlUrl.substring(0, graphQlUrl.length() - "/graphql".length()) + "/health");
        }
        return URI.create(graphQlUrl.replaceAll("/+$", "") + "/health");
    }

    private static String configuredGraphQlUrl() {
        return firstNonBlank(
                System.getProperty("aldavrah.impl.graphql-url"),
                System.getProperty("aldavrah.enquer.graphql-url"),
                System.getenv("ALDAVRAH_IMPL_GRAPHQL_URL"),
                System.getenv("ALDAVRAH_ENQUER_GRAPHQL_URL"),
                DEFAULT_GRAPHQL_URL);
    }

    private static HttpResponse<String> sendUnchecked(
            HttpClient http,
            ObjectMapper json,
            Map<String, Object> body,
            Duration timeout) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(graphQlUri())
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            AldavrahTelemetry.currentTraceContext().forEach(request::header);
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException("Unable to call GraphQL endpoint " + configuredGraphQlUrl(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling GraphQL endpoint " + configuredGraphQlUrl(), e);
        }
    }

    private static AldavrahTelemetry telemetry() {
        AldavrahTelemetry current = telemetry;
        if (current != null) {
            return current;
        }
        synchronized (GraphQlEndpointSupport.class) {
            if (telemetry == null) {
                telemetry = AldavrahTelemetry.create(AldavrahProperties.from(Map.of(
                        "aldavrah.telemetry.enabled", "true",
                        "aldavrah.telemetry.service-name", "aldavrah-impl",
                        "aldavrah.telemetry.prometheus-enabled", "false"
                ), System.getenv(), System.getProperties()));
                Runtime.getRuntime().addShutdownHook(new Thread(telemetry::close, "aldavrah-impl-test-telemetry-shutdown"));
            }
            return telemetry;
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return DEFAULT_GRAPHQL_URL;
    }
}
