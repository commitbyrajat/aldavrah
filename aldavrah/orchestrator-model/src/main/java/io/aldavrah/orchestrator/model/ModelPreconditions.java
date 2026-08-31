package io.aldavrah.orchestrator.model;

import java.util.Collection;
import java.util.Objects;

final class ModelPreconditions {
    private ModelPreconditions() {
    }

    static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    static <T> Collection<T> requireNonEmpty(Collection<T> value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be empty");
        }
        return value;
    }
}
