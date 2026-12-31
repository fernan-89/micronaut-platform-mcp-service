package com.thinklab.tool;

import com.thinklab.McpServerFixture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchToolTest {

    private static final String ID = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0aa1";
    private static final String ASSETS = "/it-asset-registry/v1/retrieve";
    private static final String ARTICLES = "/it-knowledge-base/v1/retrieve";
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
    void assetsAndPublishedArticlesComeTogetherWithOnlyTheFieldsOfTheList() {
        mcp.platform.answers(ASSETS, 200, "[{\"id\":\"" + ID + "\",\"name\":\"srv-01\",\"category\":\"SERVER\",\"serialNumber\":\"SN1\",\"status\":\"DEPLOYED\",\"specifications\":{\"root\":\"s3cret\"},\"assignedToUserId\":\"" + ID + "\"}]");
        mcp.platform.answers(ARTICLES, 200, "[" + article(ID) + "]");
        mcp.platform.answers(textOf(ID), 200, "{\"id\":\"" + ID + "\",\"body\":\"Restart it\",\"reviewComment\":\"internal\"}");

        JsonNode answer = answerOf("  srv 01&status=DRAFT ");

        assertEquals("[{\"id\":\"" + ID + "\",\"name\":\"srv-01\",\"category\":\"SERVER\",\"serialNumber\":\"SN1\",\"status\":\"DEPLOYED\"}]", answer.path("assets").toString());
        assertEquals("[{\"id\":\"" + ID + "\",\"title\":\"How to\",\"category\":\"OPS\",\"publishedAt\":\"2026-12-01T00:00:00Z\",\"excerpt\":\"Restart it\"}]", answer.path("articles").toString());
        assertEquals("limit=21&search=srv+01%26status%3DDRAFT", mcp.platform.askedOf(ASSETS).getFirst().query());
        assertEquals("limit=21&status=PUBLISHED&q=srv+01%26status%3DDRAFT", mcp.platform.askedOf(ARTICLES).getFirst().query());
    }

    @Test
    void aLongArticleIsCutAndALongListSaysThereIsMore() {
        mcp.platform.answers(ASSETS, 200, "[" + IntStream.range(0, 21).mapToObj(n -> "{\"id\":\"" + ID + "\",\"name\":\"srv\",\"category\":\"SERVER\",\"status\":\"READY\"}").collect(Collectors.joining(",")) + "]");
        mcp.platform.answers(ARTICLES, 200, "[" + article(ID) + "]");
        mcp.platform.answers(textOf(ID), 200, "{\"body\":\"" + "x".repeat(501) + "\"}");

        JsonNode answer = answerOf("srv");

        assertEquals(20, answer.path("assets").size());
        assertEquals("[\"it-asset-registry\"]", answer.path("more").toString());
        assertEquals("x".repeat(500) + "…", answer.at("/articles/0/excerpt").asString());
    }

    @Test
    void onlyTheFirstArticlesAreOpenedAndOneThatCannotBeReadIsFoundAllTheSame() {
        List<String> ids = IntStream.range(0, 7).mapToObj(n -> ID.substring(0, 35) + n).toList();
        mcp.platform.answers(ARTICLES, 200, "[" + ids.stream().map(SearchToolTest::article).collect(Collectors.joining(",")) + "]");
        ids.forEach(id -> mcp.platform.answers(textOf(id), 200, "{\"body\":\"Of " + id + "\"}"));
        mcp.platform.answers(textOf(ids.get(1)), 500, "{}");
        mcp.platform.answers(textOf(ids.get(2)), 404, "{}");

        JsonNode articles = answerOf("srv").path("articles");

        assertEquals(ids, articles.valueStream().map(article -> article.path("id").asString()).toList());
        assertEquals(List.of("Of " + ids.get(0), "", "", "Of " + ids.get(3), "Of " + ids.get(4), "", ""), articles.valueStream().map(article -> article.path("excerpt").asString("")).toList());
        assertTrue(mcp.platform.askedOf(textOf(ids.get(5))).isEmpty());
    }

    @Test
    void aRegistryThatFailsIsNamedAndOneTheEditionDoesNotHaveIsNot() {
        mcp.platform.answers(ASSETS, 500, "{}");

        JsonNode answer = answerOf("srv");

        assertEquals("[\"it-asset-registry\"]", answer.path("notAnswering").toString());
        assertTrue(answer.path("articles").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 101})
    void aTextTooShortOrTooLongIsRefused(int length) {
        JsonNode error = mcp.call("search", "{\"text\":\" " + "a".repeat(length) + " \"}").path("error");

        assertEquals("The text must be between 2 and 100 characters.", error.path("message").asString());
    }

    private static JsonNode answerOf(String text) {
        JsonNode result = mcp.call("search", "{\"text\":\"" + text + "\"}").path("result");
        assertFalse(result.path("isError").asBoolean(), result.toString());
        return result.path("structuredContent");
    }

    /** As the list brings it: without the text. */
    private static String article(String id) {
        return "{\"id\":\"" + id + "\",\"title\":\"How to\",\"category\":\"OPS\",\"publishedAt\":\"2026-12-01T00:00:00Z\",\"authorId\":\"somebody\"}";
    }

    private static String textOf(String id) {
        return "/it-knowledge-base/v1/" + id + "/retrieve";
    }
}
