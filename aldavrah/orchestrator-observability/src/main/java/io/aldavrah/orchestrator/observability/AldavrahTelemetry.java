package io.aldavrah.orchestrator.observability;

import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.opentelemetry.api.baggage.propagation.W3CBaggagePropagator;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.context.propagation.TextMapPropagator;
import io.opentelemetry.context.propagation.TextMapSetter;
import io.opentelemetry.exporter.otlp.http.metrics.OtlpHttpMetricExporter;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.export.PeriodicMetricReader;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class AldavrahTelemetry implements AutoCloseable {
    private static final String TRACEPARENT = "traceparent";
    private static final String TRACESTATE = "tracestate";
    private static final ContextPropagators PROPAGATORS = ContextPropagators.create(TextMapPropagator.composite(
            W3CTraceContextPropagator.getInstance(),
            W3CBaggagePropagator.getInstance()));
    private static final TextMapSetter<Map<String, String>> MAP_SETTER = (carrier, key, value) -> {
        if (carrier != null && key != null && value != null) {
            carrier.put(key, value);
        }
    };
    private static final TextMapGetter<Map<String, String>> MAP_GETTER = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(Map<String, String> carrier) {
            return carrier == null ? java.util.List.of() : carrier.keySet();
        }

        @Override
        public String get(Map<String, String> carrier, String key) {
            if (carrier == null || key == null) {
                return null;
            }
            String direct = carrier.get(key);
            if (direct != null) {
                return direct;
            }
            return carrier.get(key.toLowerCase(Locale.ROOT));
        }
    };

    private final OpenTelemetrySdk sdk;
    private final Tracer tracer;
    private final LongCounter workflowRuns;
    private final LongCounter ragDocumentsIndexed;
    private final LongCounter jobrunrJobsPersisted;

    private AldavrahTelemetry(OpenTelemetrySdk sdk) {
        this.sdk = sdk;
        this.tracer = sdk.getTracer("io.aldavrah.orchestrator");
        var meter = sdk.getMeter("io.aldavrah.orchestrator");
        this.workflowRuns = meter.counterBuilder("aldavrah.agentic.workflow.runs")
                .setDescription("Aldavrah agentic workflow runs")
                .build();
        this.ragDocumentsIndexed = meter.counterBuilder("aldavrah.rag.documents.indexed")
                .setDescription("Aldavrah RAG documents indexed")
                .build();
        this.jobrunrJobsPersisted = meter.counterBuilder("aldavrah.jobrunr.jobs.persisted")
                .setDescription("Aldavrah JobRunr jobs persisted")
                .build();
    }

    public static AldavrahTelemetry create(AldavrahProperties properties) {
        Objects.requireNonNull(properties, "properties");
        AldavrahMicrometer.ensurePrometheusEndpoint(properties);
        if (!properties.telemetry().enabled()) {
            return noop();
        }
        String endpoint = properties.telemetry().otlpEndpoint().replaceAll("/+$", "");
        Resource resource = Resource.getDefault().merge(Resource.create(Attributes.of(
                AttributeKey.stringKey("service.name"), properties.telemetry().serviceName())));
        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .setResource(resource)
                .addSpanProcessor(SimpleSpanProcessor.create(OtlpHttpSpanExporter.builder()
                        .setEndpoint(endpoint + "/v1/traces")
                        .build()))
                .build();
        SdkMeterProvider meterProvider = SdkMeterProvider.builder()
                .setResource(resource)
                .registerMetricReader(PeriodicMetricReader.builder(OtlpHttpMetricExporter.builder()
                                .setEndpoint(endpoint + "/v1/metrics")
                                .build())
                        .setInterval(Duration.ofSeconds(1))
                        .build())
                .build();
        OpenTelemetrySdk sdk = OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .setMeterProvider(meterProvider)
                .setPropagators(PROPAGATORS)
                .build();
        return new AldavrahTelemetry(sdk);
    }

    public void recordWorkflowRun(String workflowName, Runnable workflow) {
        recordWorkflowRun(workflowName, () -> {
            workflow.run();
            return null;
        });
    }

    public <T> T recordWorkflowRun(String workflowName, Supplier<T> workflow) {
        Span span = tracer.spanBuilder("aldavrah.workflow." + workflowName)
                .setAttribute("aldavrah.workflow.name", workflowName)
                .startSpan();
        try (Scope ignored = span.makeCurrent()) {
            T result = workflow.get();
            workflowRuns.add(1, Attributes.of(AttributeKey.stringKey("workflow"), workflowName));
            span.setStatus(StatusCode.OK);
            return result;
        } catch (RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    public void recordRagDocumentIndexed(String collection) {
        ragDocumentsIndexed.add(1, Attributes.of(AttributeKey.stringKey("collection"), collection));
    }

    public void recordJobRunrJobPersisted(String workflowName) {
        jobrunrJobsPersisted.add(1, Attributes.of(AttributeKey.stringKey("workflow"), workflowName));
    }

    public <T> T recordClientCall(String operationName, String peerService, Attributes attributes, Supplier<T> call) {
        Objects.requireNonNull(operationName, "operationName");
        Objects.requireNonNull(peerService, "peerService");
        Objects.requireNonNull(attributes, "attributes");
        Objects.requireNonNull(call, "call");
        Span span = tracer.spanBuilder(operationName)
                .setSpanKind(SpanKind.CLIENT)
                .setAttribute("peer.service", peerService)
                .setAllAttributes(attributes)
                .startSpan();
        try (Scope ignored = span.makeCurrent()) {
            T result = call.get();
            span.setStatus(StatusCode.OK);
            return result;
        } catch (RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    public void recordClientCall(String operationName, String peerService, Attributes attributes, Runnable call) {
        recordClientCall(operationName, peerService, attributes, () -> {
            call.run();
            return null;
        });
    }

    public <T> T withTraceContext(Map<String, String> traceContext, Supplier<T> call) {
        Objects.requireNonNull(call, "call");
        try (Scope ignored = extractTraceContext(traceContext).makeCurrent()) {
            return call.get();
        }
    }

    public <T> T recordServerCall(String operationName, Attributes attributes, Supplier<T> call) {
        return recordServerCall(operationName, attributes, currentTraceContext(), call);
    }

    public <T> T recordServerCall(String operationName, Attributes attributes, Map<String, String> traceContext, Supplier<T> call) {
        Objects.requireNonNull(operationName, "operationName");
        Objects.requireNonNull(attributes, "attributes");
        Objects.requireNonNull(call, "call");
        Span span = tracer.spanBuilder(operationName)
                .setSpanKind(SpanKind.SERVER)
                .setParent(extractTraceContext(traceContext))
                .setAllAttributes(attributes)
                .startSpan();
        try (Scope ignored = span.makeCurrent()) {
            T result = call.get();
            span.setStatus(StatusCode.OK);
            return result;
        } catch (RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    public void recordServerCall(String operationName, Attributes attributes, Runnable call) {
        recordServerCall(operationName, attributes, () -> {
            call.run();
            return null;
        });
    }

    public static Map<String, String> currentTraceContext() {
        Map<String, String> carrier = new LinkedHashMap<>();
        PROPAGATORS.getTextMapPropagator()
                .inject(Context.current(), carrier, MAP_SETTER);
        carrier.entrySet().removeIf(entry -> entry.getValue() == null || entry.getValue().isBlank());
        return normalizeTraceContext(carrier);
    }

    public static Map<String, String> traceContext(String traceParent, String traceState) {
        Map<String, String> carrier = new LinkedHashMap<>();
        if (traceParent != null && !traceParent.isBlank()) {
            carrier.put(TRACEPARENT, traceParent);
        }
        if (traceState != null && !traceState.isBlank()) {
            carrier.put(TRACESTATE, traceState);
        }
        return normalizeTraceContext(carrier);
    }

    private static Context extractTraceContext(Map<String, String> traceContext) {
        Map<String, String> normalized = normalizeTraceContext(traceContext);
        if (normalized.isEmpty()) {
            return Context.current();
        }
        return PROPAGATORS.getTextMapPropagator()
                .extract(Context.current(), normalized, MAP_GETTER);
    }

    static Map<String, String> normalizeTraceContext(Map<String, String> traceContext) {
        if (traceContext == null || traceContext.isEmpty()) {
            return Map.of();
        }
        Map<String, String> normalized = new LinkedHashMap<>(traceContext);
        String traceParent = MAP_GETTER.get(normalized, TRACEPARENT);
        if (traceParent != null && !traceParent.isBlank()) {
            normalized.put(TRACEPARENT, normalizeTraceParent(traceParent));
        }
        normalized.entrySet().removeIf(entry -> entry.getValue() == null || entry.getValue().isBlank());
        return Map.copyOf(normalized);
    }

    private static String normalizeTraceParent(String traceParent) {
        String[] parts = traceParent.split("-", -1);
        if (parts.length != 4 || parts[3].length() != 2) {
            return traceParent;
        }
        try {
            int flags = Integer.parseInt(parts[3], 16) & 0x01;
            parts[3] = "%02x".formatted(flags);
            return String.join("-", parts);
        } catch (NumberFormatException e) {
            return traceParent;
        }
    }

    public void flush() {
        sdk.getSdkTracerProvider().forceFlush().join(10, TimeUnit.SECONDS);
        sdk.getSdkMeterProvider().forceFlush().join(10, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        flush();
        sdk.close();
    }

    private static AldavrahTelemetry noop() {
        return new AldavrahTelemetry(OpenTelemetrySdk.builder()
                .setPropagators(PROPAGATORS)
                .build());
    }
}
