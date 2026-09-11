package com.empyrean.elide.upload;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;

/**
 * Exercises {@code POST /api/v1/uploads}: a file of any type is accepted, measured and reported,
 * and a request with no file part is rejected.
 * <p>
 * These tests assert only what holds regardless of which handlers are deployed - the file is
 * accepted and described accurately. Handler dispatch itself is covered by
 * {@link UploadHandlerSeamTest}, which deploys a handler of its own; asserting a specific
 * {@code handler} value here would couple these tests to the set of beans on the classpath.
 */
@QuarkusTest
class UploadResourceTest {

    private static final String UPLOADS_PATH = "/api/v1/uploads";

    @Test
    void acceptsCsvFile() {
        byte[] csv = "body,email\nfirst,one@example.com\n".getBytes(StandardCharsets.UTF_8);

        given()
                .multiPart("file", "notes.csv", csv, "text/csv")
                .when()
                .post(UPLOADS_PATH)
                .then()
                .statusCode(200)
                .body("fileName", equalTo("notes.csv"))
                .body("contentType", equalTo("text/csv"))
                .body("size", equalTo(csv.length))
                .body("errors", empty());
    }

    /**
     * The endpoint must take any file type, not just text. A binary upload with no handler for it
     * is received and described rather than rejected.
     */
    @Test
    void acceptsBinaryFile() {
        byte[] bytes = new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };

        given()
                .multiPart("file", "logo.png", bytes, "image/png")
                .when()
                .post(UPLOADS_PATH)
                .then()
                .statusCode(200)
                .body("fileName", equalTo("logo.png"))
                .body("contentType", equalTo("image/png"))
                .body("size", equalTo(bytes.length))
                .body("handler", equalTo("none"))
                .body("details", anEmptyMap())
                .body("errors", empty());
    }

    /** An empty file is still a valid upload: it is reported with size 0, not rejected. */
    @Test
    void acceptsEmptyFile() {
        given()
                .multiPart("file", "empty.csv", new byte[0], "text/csv")
                .when()
                .post(UPLOADS_PATH)
                .then()
                .statusCode(200)
                .body("fileName", equalTo("empty.csv"))
                .body("size", equalTo(0));
    }

    @Test
    void rejectsRequestWithNoFilePart() {
        given()
                .multiPart("notthefile", "x.csv", "a,b\n".getBytes(StandardCharsets.UTF_8), "text/csv")
                .when()
                .post(UPLOADS_PATH)
                .then()
                .statusCode(400);
    }

    @Test
    void rejectsNonMultipartRequest() {
        given()
                .contentType("application/json")
                .body("{}")
                .when()
                .post(UPLOADS_PATH)
                .then()
                .statusCode(415);
    }

    /** The endpoint should appear in the merged OpenAPI document with no doc code written. */
    @Test
    void isDocumentedAutomatically() {
        given()
                .accept("application/json")
                .when()
                .get("/api-docs")
                .then()
                .statusCode(200)
                .body("paths.'/uploads'.post.summary", containsString("Upload a file"));
    }
}
