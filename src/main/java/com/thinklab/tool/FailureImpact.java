package com.thinklab.tool;

import io.micronaut.jsonschema.JsonSchema;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * What is hit when an asset fails, the nearest first.
 *
 * @param inTopology false when the asset was never placed in the topology: then nobody knows, which is not the same as nothing being hit
 * @param maxHops    how far it looked
 * @param total      how many things are hit
 * @param affected   the ones that fit here, at most 100
 */
@Serdeable
@JsonSchema
public record FailureImpact(String assetId, boolean inTopology, int maxHops, int total, List<Affected> affected) {

    /**
     * One thing that depends on the asset, directly or through others.
     *
     * @param type what it is in the topology, such as ASSET
     * @param id   its id in the registry of its type: for an ASSET, what asset_summary asks for
     * @param hops how many steps away it is; 1 depends on it directly
     */
    @Serdeable
    public record Affected(String type, String id, String name, int hops) {
    }
}
