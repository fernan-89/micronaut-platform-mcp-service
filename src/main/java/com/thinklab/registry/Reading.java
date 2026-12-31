package com.thinklab.registry;

import java.util.List;
import java.util.stream.Stream;

/** What came of reading one registry. {@code NOT_INSTALLED}: this edition does not have it, which is not a failure. */
public record Reading<T>(String registry, State state, List<T> items) {

    public enum State { ANSWERED, NOT_ANSWERING, NOT_INSTALLED }

    /** The first items, for a tool that shows only so many. */
    public Stream<T> first(int most) {
        return items.stream().limit(most);
    }

    /** Which of them have more than {@code most} items. */
    public static List<String> withMoreThan(int most, List<Reading<?>> readings) {
        return readings.stream().filter(reading -> reading.items().size() > most).map(Reading::registry).toList();
    }

    /** Which of them did not answer. One that the edition does not have is not one of them. */
    public static List<String> notAnswering(List<? extends Reading<?>> readings) {
        return readings.stream().filter(reading -> reading.state() == State.NOT_ANSWERING).map(Reading::registry).toList();
    }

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
