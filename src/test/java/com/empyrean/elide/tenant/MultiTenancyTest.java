package com.empyrean.elide.tenant;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

@QuarkusTest
class MultiTenancyTest {

    private static final String NOTES_PATH = "/api/v1/notes";
    private static final String JSON_API = "application/vnd.api+json";

    @Test
    void createsAndListsNoteUnderPublicTenant() {
        String body = "public note " + UUID.randomUUID();
        createNote(null, body, "public@example.com");

        listNotes(null)
                .body("data.attributes.body", hasItem(body));
    }

    @Test
    void tenantsAreFullyIsolatedFromEachOther() {
        String bodyA = "tenant a note " + UUID.randomUUID();
        String bodyB = "tenant b note " + UUID.randomUUID();
        createNote("key-a", bodyA, "a@example.com");
        createNote("key-b", bodyB, "b@example.com");

        listNotes("key-a")
                .body("data.attributes.body", hasItem(bodyA))
                .body("data.attributes.body", not(hasItem(bodyB)));

        listNotes("key-b")
                .body("data.attributes.body", hasItem(bodyB))
                .body("data.attributes.body", not(hasItem(bodyA)));
    }

    @Test
    void missingApiKeyServesPublicTenant() {
        listNotes(null);
    }

    @Test
    void unknownApiKeyIsRejected() {
        given()
                .header("X-API-KEY", "not-a-real-key")
                .accept(JSON_API)
                .get(NOTES_PATH)
                .then()
                .statusCode(401);
    }

    private ValidatableResponse listNotes(String apiKey) {
        return withApiKey(given(), apiKey)
                .accept(JSON_API)
                .get(NOTES_PATH)
                .then()
                .statusCode(200);
    }

    private void createNote(String apiKey, String body, String email) {
        withApiKey(given(), apiKey)
                .contentType(JSON_API)
                .accept(JSON_API)
                .body("""
                        {"data":{"type":"notes","attributes":{"body":"%s","email":"%s"}}}
                        """.formatted(body, email))
                .post(NOTES_PATH)
                .then()
                .statusCode(201);
    }

    private RequestSpecification withApiKey(RequestSpecification spec, String apiKey) {
        return apiKey != null ? spec.header("X-API-KEY", apiKey) : spec;
    }
}
