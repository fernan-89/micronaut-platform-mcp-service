package com.thinklab.registry;

import java.util.List;

/** What came of reading one registry. {@code NOT_INSTALLED}: this edition does not have it, which is not a failure. */
public record Reading<T>(String registry, State state, List<T> items) {

    public enum State { ANSWERED, NOT_ANSWERING, NOT_INSTALLED }

    static <T> Reading<T> of(String registry, List<T> items) {
        return new Reading<>(registry, State.ANSWERED, items);
    }

    static <T> Reading<T> notAnswering(String registry) {
        return new Reading<>(registry, State.NOT_ANSWERING, List.of());
    }

    static <T> Reading<T> notInstalled(String registry) {
        return new Reading<>(registry, State.NOT_INSTALLED, List.of());
    }
}
