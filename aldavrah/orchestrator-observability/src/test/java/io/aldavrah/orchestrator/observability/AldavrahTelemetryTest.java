package io.aldavrah.orchestrator.observability;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AldavrahTelemetryTest {
    @Test
    void normalizesReservedTraceFlagsBeforePropagation() {
        Map<String, String> context = AldavrahTelemetry.traceContext(
                "00-23f052eb227c6f4e14c6c4a629dfbcd0-1b82c6c19f823f12-03",
                "");

        assertEquals(
                "00-23f052eb227c6f4e14c6c4a629dfbcd0-1b82c6c19f823f12-01",
                context.get("traceparent"));
    }

    @Test
    void keepsUnsampledTraceFlagsValid() {
        Map<String, String> context = AldavrahTelemetry.traceContext(
                "00-23f052eb227c6f4e14c6c4a629dfbcd0-1b82c6c19f823f12-02",
                "");

        assertEquals(
                "00-23f052eb227c6f4e14c6c4a629dfbcd0-1b82c6c19f823f12-00",
                context.get("traceparent"));
    }
}
