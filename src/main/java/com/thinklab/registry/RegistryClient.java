package com.thinklab.registry;

import com.thinklab.access.Caller;
import com.thinklab.domain.exception.AccessKeyRejectedException;
import com.thinklab.kit.client.DependencyFailures;
import io.micronaut.core.type.Argument;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.List;

/** Reads the registries through the gateway, as the owner of the key: each one checks the token and the company in it again. */
@Singleton
public class RegistryClient {

    private static final Logger log = LoggerFactory.getLogger(RegistryClient.class);

    private final HttpClient client;

    public RegistryClient(@Client("mcp-gateway") HttpClient client) {
        this.client = client;
    }

    /** What a registry answers to one list. A registry that fails is part of the answer: the others still say what they know. */
    public <T> Mono<Reading<T>> list(Caller caller, String registry, String path, Class<T> type) {
        return get(caller, registry, path, Argument.listOf(type))
                .map(items -> Reading.of(registry, items))
                .defaultIfEmpty(Reading.of(registry, List.<T>of()))
                .onErrorResume(failure -> {
                    if (statusOf(failure) == HttpStatus.NOT_FOUND) {
                        return Mono.just(Reading.<T>notInstalled(registry));
                    }
                    if (failure instanceof AccessKeyRejectedException) {
                        return Mono.error(failure);
                    }
                    log.warn("[ACTION: READ_REGISTRY] [REGISTRY: {}] - Did not answer: {}", registry, failure.getMessage());
                    return Mono.just(Reading.<T>notAnswering(registry));
                });
    }

    /**
     * One item, or nothing when the registry does not have it. Without the item there is no answer, so here a registry that fails is a failure,
     * and {@code calledByPeople} is its name in the words of that failure.
     */
    public <T> Mono<T> one(Caller caller, String registry, String calledByPeople, String path, Class<T> type) {
        return get(caller, registry, path, Argument.of(type))
                .onErrorResume(failure -> statusOf(failure) == HttpStatus.NOT_FOUND, failure -> Mono.empty())
                .onErrorMap(failure -> DependencyFailures.translate(calledByPeople, failure));
    }

    private <T> Mono<T> get(Caller caller, String registry, String path, Argument<T> type) {
        HttpRequest<?> request = HttpRequest.GET("/" + registry + "/v1/" + path).bearerAuth(caller.token());
        return Mono.from(client.retrieve(request, type))
                // One question makes several calls at once, so the person can go over the rate limit of the gateway for a moment.
                .retryWhen(Retry.fixedDelay(2, Duration.ofSeconds(1)).filter(failure -> statusOf(failure) == HttpStatus.TOO_MANY_REQUESTS).onRetryExhaustedThrow((spec, signal) -> signal.failure()))
                // The key was cancelled after its token was issued: the platform knows it before this service asks again.
                .onErrorMap(failure -> statusOf(failure) == HttpStatus.UNAUTHORIZED, failure -> new AccessKeyRejectedException());
    }

    private static HttpStatus statusOf(Throwable failure) {
        return failure instanceof HttpClientResponseException answered ? answered.getStatus() : null;
    }
}
