package io.aldavrah.orchestrator.rag;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.qdrant.QdrantEmbeddingStore;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;
import io.grpc.CallCredentials;
import io.grpc.Metadata;
import io.grpc.Status;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.VectorParams;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

public final class AldavrahQdrantRagClient implements AutoCloseable {
    private static final Metadata.Key<String> TRACEPARENT_KEY =
            Metadata.Key.of("traceparent", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> TRACESTATE_KEY =
            Metadata.Key.of("tracestate", Metadata.ASCII_STRING_MARSHALLER);

    private final AldavrahProperties.Qdrant properties;
    private final QdrantClient qdrantClient;
    private final QdrantEmbeddingStore embeddingStore;

    public AldavrahQdrantRagClient(AldavrahProperties.Qdrant properties) {
        this.properties = Objects.requireNonNull(properties, "properties");
        this.qdrantClient = new QdrantClient(QdrantGrpcClient.newBuilder(
                host(properties.url()),
                properties.grpcPort(),
                useTls(properties.url()))
                .withCallCredentials(new TraceContextCallCredentials(AldavrahTelemetry.currentTraceContext()))
                .build());
        ensureCollection();
        this.embeddingStore = QdrantEmbeddingStore.builder()
                .client(qdrantClient)
                .collectionName(properties.collection())
                .build();
    }

    public EmbeddingStore<TextSegment> embeddingStore() {
        return embeddingStore;
    }

    public void index(String id, String text, List<Float> vector) {
        if (vector.size() != properties.vectorSize()) {
            throw new IllegalArgumentException("vector size must be " + properties.vectorSize());
        }
        embeddingStore.add(Embedding.from(vector), TextSegment.from(text));
    }

    public String retrieveText(List<Float> vector, int maxResults) {
        var result = embeddingStore.search(EmbeddingSearchRequest.builder()
                .queryEmbedding(Embedding.from(vector))
                .maxResults(maxResults)
                .build());
        return result.matches().stream()
                .map(match -> match.embedded().text())
                .findFirst()
                .orElse("");
    }

    @Override
    public void close() {
        embeddingStore.close();
        qdrantClient.close();
    }

    private void ensureCollection() {
        try {
            if (qdrantClient.collectionExistsAsync(properties.collection()).get(10, TimeUnit.SECONDS)) {
                return;
            }
            VectorParams vectorParams = VectorParams.newBuilder()
                    .setSize(properties.vectorSize())
                    .setDistance(Distance.Cosine)
                    .build();
            qdrantClient.createCollectionAsync(properties.collection(), vectorParams).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while initializing Qdrant collection " + properties.collection(), e);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize Qdrant collection " + properties.collection(), e);
        }
    }

    private static String host(String url) {
        URI uri = URI.create(url);
        if (uri.getHost() != null) {
            return uri.getHost();
        }
        return url.replace("http://", "").replace("https://", "").replaceAll(":\\d+$", "");
    }

    private static boolean useTls(String url) {
        return url.startsWith("https://");
    }

    private static final class TraceContextCallCredentials extends CallCredentials {
        private final Map<String, String> fallbackTraceContext;

        private TraceContextCallCredentials(Map<String, String> fallbackTraceContext) {
            this.fallbackTraceContext = Map.copyOf(fallbackTraceContext);
        }

        @Override
        public void applyRequestMetadata(RequestInfo requestInfo, Executor appExecutor, MetadataApplier applier) {
            appExecutor.execute(() -> {
                try {
                    Map<String, String> traceContext = AldavrahTelemetry.currentTraceContext();
                    if (traceContext.isEmpty()) {
                        traceContext = fallbackTraceContext;
                    }
                    Metadata metadata = new Metadata();
                    put(metadata, TRACEPARENT_KEY, traceContext.get("traceparent"));
                    put(metadata, TRACESTATE_KEY, traceContext.get("tracestate"));
                    applier.apply(metadata);
                } catch (RuntimeException e) {
                    applier.fail(Status.UNAUTHENTICATED.withDescription("Unable to propagate trace context").withCause(e));
                }
            });
        }

        @Override
        public void thisUsesUnstableApi() {
        }

        private static void put(Metadata metadata, Metadata.Key<String> key, String value) {
            if (value != null && !value.isBlank()) {
                metadata.put(key, value);
            }
        }
    }
}
