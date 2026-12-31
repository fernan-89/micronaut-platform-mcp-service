package com.thinklab.tool;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.jsonschema.JsonSchema;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * What the registries know about one asset, up to 20 lines of each.
 *
 * @param openIncidents the incidents that affect it and are not over
 * @param openProblems  the problems that affect it and are not over
 * @param healthChecks  what watches it
 * @param promises      what was promised for it and how each promise stands now
 * @param addresses     its addresses in the network
 * @param more          the registries that have more than what fits here
 * @param notAnswering  the registries that did not answer: what they know is not here
 */
@Serdeable
@JsonSchema
public record AssetSummary(SummarisedAsset asset, List<Ticket> openIncidents, List<Ticket> openProblems, List<Watch> healthChecks, List<Promised> promises,
                           List<Address> addresses, List<String> more, List<String> notAnswering) {

    /** The asset itself. Its specifications are left out: they are free text, where anybody can have written anything. */
    @Serdeable
    public record SummarisedAsset(String id, String name, String category, @Nullable String serialNumber, String status, @Nullable String updatedAt) {
    }

    /** An incident or a problem, by its title. */
    @Serdeable
    public record Ticket(String id, String title, @Nullable String priority, String status, String createdAt) {
    }

    /**
     * A health check.
     *
     * @param health what it says now
     * @param status whether it is running
     */
    @Serdeable
    public record Watch(String id, String name, String health, String status, @Nullable String lastCheckedAt) {
    }

    /**
     * One promise about the asset.
     *
     * @param registry who judges it
     * @param name     what the company calls it
     * @param verdict  how it stands now, in the words of that registry
     * @param status   whether it is in force
     */
    @Serdeable
    public record Promised(String registry, String id, String name, String verdict, String status) {
    }

    /** An address of the asset. */
    @Serdeable
    public record Address(String ip, @Nullable String hostname, String status) {
    }
}
