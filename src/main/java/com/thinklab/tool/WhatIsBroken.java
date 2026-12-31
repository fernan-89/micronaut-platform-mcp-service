package com.thinklab.tool;

import com.thinklab.kit.promises.PromiseResponse;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.jsonschema.JsonSchema;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * What the registries say is broken, the oldest first.
 *
 * @param total        how many promises are broken in the registries that answered
 * @param totalAtLeast true when a registry has more than it answers at once, so there are more than the total
 * @param promises     the ones that fit the limit
 * @param answered     the registries that were read
 * @param notAnswering the registries that did not answer: what they would say is not here
 */
@Serdeable
@JsonSchema
public record WhatIsBroken(int total, boolean totalAtLeast, List<BrokenPromise> promises, List<String> answered, List<String> notAnswering) {

    /**
     * One broken promise.
     *
     * @param registry  who judged it
     * @param id        its id in that registry
     * @param name      what the company calls it
     * @param assetId   the asset it is about, if any
     * @param reason    the fixed code of what is wrong
     * @param status    its status in that registry
     * @param changedAt when it last changed, in ISO 8601
     */
    @Serdeable
    public record BrokenPromise(String registry, String id, String name, @Nullable String assetId, @Nullable String reason, String status, String changedAt) {

        static BrokenPromise of(String registry, PromiseResponse promise) {
            return new BrokenPromise(registry, promise.id().toString(), promise.name(), promise.assetId() == null ? null : promise.assetId().toString(),
                    promise.code(), promise.status(), promise.changedAt().toString());
        }
    }
}
