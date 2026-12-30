package com.thinklab.tool;

import com.thinklab.McpServerFixture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FailureImpactToolTest {

    private static final String ASSET = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0aa1";
    private static final String OTHER = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0aa2";
    private static final String NODE = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0bb1";
    private static final String NODES = "/it-topology-graph/v1/retrieve";
    private static final String RADIUS = "/it-topology-graph/v1/" + NODE + "/blast-radius/retrieve";
    private static McpServerFixture mcp;

    @BeforeAll
    static void start() {
        mcp = new McpServerFixture();
    }

    @AfterAll
    static void stop() {
        mcp.close();
    }

    @BeforeEach
    void reset() {
        mcp.reset();
    }

    @Test
    void whatDependsOnTheAssetComesNearestFirst() {
        mcp.platform.answers(NODES, 200, "[" + node(OTHER, OTHER) + "," + node(NODE, ASSET) + "]");
        radiusIs(hit("portal", 2), hit("db", 1));

        JsonNode answer = answerOf("{\"assetId\":\"" + ASSET + "\"}");

        assertEquals("{\"assetId\":\"" + ASSET + "\",\"inTopology\":true,\"maxHops\":5,\"total\":2,\"affected\":[{\"type\":\"ASSET\",\"id\":\"" + OTHER + "\",\"name\":\"db\",\"hops\":1},"
                + "{\"type\":\"ASSET\",\"id\":\"" + OTHER + "\",\"name\":\"portal\",\"hops\":2}]}", answer.toString());
        assertEquals("nodeType=ASSET&externalId=" + ASSET, mcp.platform.askedOf(NODES).getFirst().query());
        assertEquals("direction=UPSTREAM&maxHops=5", mcp.platform.askedOf(RADIUS).getFirst().query());
    }

    @Test
    void aLongListIsCutAndTheTotalSaysHowManyThereAre() {
        mcp.platform.answers(NODES, 200, "[" + node(NODE, ASSET) + "]");
        radiusIs(IntStream.range(0, 101).mapToObj(n -> hit("n" + n, 1)).toArray(String[]::new));

        JsonNode answer = answerOf("{\"assetId\":\"" + ASSET + "\",\"maxHops\":10}");

        assertEquals(101, answer.path("total").asInt());
        assertEquals(100, answer.path("affected").size());
        assertEquals("direction=UPSTREAM&maxHops=10", mcp.platform.askedOf(RADIUS).getFirst().query());
    }

    @Test
    void anAssetThatIsNotInTheTopologyIsNotAnAssetThatAffectsNothing() {
        mcp.platform.answers(NODES, 200, "[" + node(NODE, OTHER) + "]");

        assertFalse(answerOf("{\"assetId\":\"" + ASSET + "\"}").path("inTopology").asBoolean(true));
    }

    @Test
    void anEditionWithoutTopologyAndATopologyThatIsDownAreDifferentThings() {
        assertEquals("This edition of ThinkLab has no topology, so it does not know what depends on what.", messageOf("{\"assetId\":\"" + ASSET + "\"}"));

        mcp.platform.answers(NODES, 503, "{}");
        assertEquals("The topology is not answering right now. Try again in a moment.", messageOf("{\"assetId\":\"" + ASSET + "\"}"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 11})
    void theNumberOfStepsHasLimits(int hops) {
        assertEquals("The number of steps must be between 1 and 10.", messageOf("{\"assetId\":\"" + ASSET + "\",\"maxHops\":" + hops + "}"));
    }

    private static JsonNode answerOf(String arguments) {
        JsonNode result = mcp.call("what_a_failure_affects", arguments).path("result");
        assertFalse(result.path("isError").asBoolean(), result.toString());
        return result.path("structuredContent");
    }

    private static String messageOf(String arguments) {
        return mcp.call("what_a_failure_affects", arguments).at("/error/message").asString();
    }

    private static String node(String id, String externalId) {
        return "{\"id\":\"" + id + "\",\"nodeType\":\"ASSET\",\"externalId\":\"" + externalId + "\",\"label\":\"x\",\"status\":\"ACTIVE\"}";
    }

    private static String hit(String label, int hops) {
        return "{\"nodeId\":\"" + OTHER + "\",\"nodeType\":\"ASSET\",\"externalId\":\"" + OTHER + "\",\"label\":\"" + label + "\",\"hops\":" + hops + ",\"direction\":\"UPSTREAM\"}";
    }

    private static void radiusIs(String... hits) {
        mcp.platform.answers(RADIUS, 200, "{\"nodeId\":\"" + NODE + "\",\"maxHops\":5,\"direction\":\"UPSTREAM\",\"impactedNodes\":[" + String.join(",", hits) + "]}");
    }
}
