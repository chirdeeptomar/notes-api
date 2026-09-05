package com.empyrean.elide.model;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

/**
 * Exercises full-text search on {@code Note.body} via {@code elide-datastore-search}'s
 * {@code infix}/{@code prefix} JSON:API filters (see README's Search section for the
 * n-gram-length and {@code prefix} case-sensitivity caveats these tests pin down).
 */
@QuarkusTest
class SearchTest {

    private static final String NOTES_PATH = "/api/v1/notes";
    private static final String JSON_API = "application/vnd.api+json";

    @Test
    void infixFindsNoteContainingTerm() {
        String marker = randomWord();
        String body = "a note about " + marker + " and nothing else";
        createNote(null, body);

        searchInfix(null, marker)
                .body("data.attributes.body", hasItem(body));
    }

    @Test
    void infixExcludesNonMatchingNotes() {
        String matching = randomWord();
        String nonMatching = randomWord();
        createNote(null, "contains " + matching);
        createNote(null, "contains " + nonMatching);

        searchInfix(null, matching)
                .body("data.attributes.body", hasItem("contains " + matching))
                .body("data.attributes.body", not(hasItem("contains " + nonMatching)));
    }

    @Test
    void infixRejectsTermsShorterThanMinNgram() {
        searchInfixRaw(null, "ab").statusCode(400);
    }

    @Test
    void infixRejectsTermsLongerThanMaxNgram() {
        searchInfixRaw(null, "toolongterm").statusCode(400);
    }

    @Test
    void prefixMatchesOnlyWhenCaseMatchesFieldValue() {
        String marker = randomWord().toUpperCase();
        String body = marker + " starts this note";
        createNote(null, body);

        searchPrefix(marker)
                .body("data.attributes.body", hasItem(body));

        searchPrefix(marker.toLowerCase())
                .body("data.attributes.body", not(hasItem(body)));
    }

    @Test
    void searchIsIsolatedPerTenant() {
        String marker = randomWord();
        String body = "tenant-a note with " + marker + " inside";
        createNote("key-a", body);

        searchInfix("key-a", marker)
                .body("data.attributes.body", hasItem(body));

        searchInfix(null, marker)
                .body("data.attributes.body", not(hasItem(body)));
    }

    /** A 5-character word, within elide-datastore-search's default 3-5 character n-gram bounds. */
    private String randomWord() {
        return "w" + UUID.randomUUID().toString().replace("-", "").substring(0, 4);
    }

    private ValidatableResponse searchInfix(String apiKey, String term) {
        return searchInfixRaw(apiKey, term).statusCode(200);
    }

    private ValidatableResponse searchInfixRaw(String apiKey, String term) {
        return withApiKey(given(), apiKey)
                .accept(JSON_API)
                .get(NOTES_PATH + "?filter[notes.body][infix]=" + term)
                .then();
    }

    private ValidatableResponse searchPrefix(String term) {
        return given()
                .accept(JSON_API)
                .get(NOTES_PATH + "?filter[notes.body][prefix]=" + term)
                .then()
                .statusCode(200);
    }

    private void createNote(String apiKey, String body) {
        withApiKey(given(), apiKey)
                .contentType(JSON_API)
                .accept(JSON_API)
                .body("""
                        {"data":{"type":"notes","attributes":{"body":"%s","email":"test@example.com"}}}
                        """.formatted(body))
                .post(NOTES_PATH)
                .then()
                .statusCode(201);
    }

    private RequestSpecification withApiKey(RequestSpecification spec, String apiKey) {
        return apiKey != null ? spec.header("X-API-KEY", apiKey) : spec;
    }
}
