package com.thinklab.tool;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.jsonschema.JsonSchema;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * The assets and the published articles that match a text.
 *
 * @param assets       found by name or serial number, the newest first
 * @param articles     found by their words
 * @param more         the registries that have more than what fits here: a longer text narrows it
 * @param notAnswering the registries that did not answer: what they have is not here
 */
@Serdeable
@JsonSchema
public record SearchResult(List<FoundAsset> assets, List<FoundArticle> articles, List<String> more, List<String> notAnswering) {

    /** An asset, by what identifies it. Its id is what the other tools ask for. */
    @Serdeable
    public record FoundAsset(String id, String name, String category, @Nullable String serialNumber, String status) {
    }

    /**
     * A published article of the knowledge base.
     *
     * @param excerpt how its text begins, in the first ones; the others are found and not opened
     */
    @Serdeable
    public record FoundArticle(String id, String title, @Nullable String category, @Nullable String publishedAt, @Nullable String excerpt) {
    }
}
