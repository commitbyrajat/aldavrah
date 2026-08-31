package io.aldavrah.orchestrator.observability;

import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.micrometer.metrics.listeners.MicrometerMetricsChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.jvm.ClassLoaderMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmGcMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics;
import io.micrometer.core.instrument.binder.system.ProcessorMetrics;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public final class AldavrahMicrometer {
    private static final Map<String, PrometheusRuntime> RUNTIMES = new ConcurrentHashMap<>();

    private AldavrahMicrometer() {
    }

    public static MeterRegistry registry(AldavrahProperties properties) {
        return runtime(properties).registry();
    }

    public static void ensurePrometheusEndpoint(AldavrahProperties properties) {
        runtime(properties);
    }

    public static List<ChatModelListener> chatModelListeners(AldavrahProperties properties) {
        if (!properties.telemetry().prometheusEnabled()
                || !properties.telemetry().langchain4jMicrometerEnabled()) {
            return List.of();
        }
        return List.of(new MicrometerMetricsChatModelListener(registry(properties)));
    }

    private static PrometheusRuntime runtime(AldavrahProperties properties) {
        Objects.requireNonNull(properties, "properties");
        AldavrahProperties.Telemetry telemetry = properties.telemetry();
        if (!telemetry.prometheusEnabled()) {
            return PrometheusRuntime.noop();
        }
        String path = normalizedPath(telemetry.prometheusPath());
        String key = telemetry.prometheusPort() + path;
        return RUNTIMES.computeIfAbsent(key, ignored -> start(telemetry, path));
    }

    private static PrometheusRuntime start(AldavrahProperties.Telemetry telemetry, String path) {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        registry.config().commonTags("service", telemetry.serviceName());
        new ClassLoaderMetrics().bindTo(registry);
        new JvmMemoryMetrics().bindTo(registry);
        new JvmGcMetrics().bindTo(registry);
        new ProcessorMetrics().bindTo(registry);
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(telemetry.prometheusPort()), 0);
            server.createContext(path, exchange -> {
                byte[] response = registry.scrape().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/plain; version=0.0.4; charset=utf-8");
                exchange.sendResponseHeaders(200, response.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(response);
                }
            });
            server.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                server.stop(0);
                registry.close();
            }, "aldavrah-prometheus-shutdown-" + telemetry.prometheusPort()));
            return new PrometheusRuntime(registry, server);
        } catch (IOException e) {
            registry.close();
            throw new UncheckedIOException("Unable to start Prometheus metrics endpoint on port "
                    + telemetry.prometheusPort() + " path " + path, e);
        }
    }

    private static String normalizedPath(String path) {
        if (path == null || path.isBlank()) {
            return "/metrics";
        }
        return path.startsWith("/") ? path : "/" + path;
    }

    private record PrometheusRuntime(PrometheusMeterRegistry registry, HttpServer server) {
        private static PrometheusRuntime noop() {
            return new PrometheusRuntime(new PrometheusMeterRegistry(PrometheusConfig.DEFAULT), null);
        }
    }
}
