package com.empyrean.elide.openapi;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

/**
 * Verifies that hand-written JAX-RS resources reach {@code /api-docs} through
 * Quarkus's build-time scan, without being registered by hand in
 * {@link com.empyrean.elide.ElideSetting}.
 */
@QuarkusTest
class ApiDocsScanTest {

    /**
     * {@link com.empyrean.elide.resource.HelloResource} used to be described by a
     * hand-built {@code PathItem}; it must still be documented now that the entry
     * is gone.
     */
    @Test
    void documentsHandWrittenResource() {
        given()
                .accept(ContentType.JSON)
                .when()
                .get("/api-docs")
                .then()
                .statusCode(200)
                .body("paths", hasKey("/hello"))
                .body("paths.'/hello'.get", notNullValue());
    }

    /**
     * The load-bearing assertion: {@link ScannedTestResource} is referenced nowhere
     * in the OpenAPI wiring, so its presence can only come from the automatic scan.
     */
    @Test
    void documentsResourceAddedWithoutAnyOpenApiWiring() {
        given()
                .accept(ContentType.JSON)
                .when()
                .get("/api-docs")
                .then()
                .statusCode(200)
                .body("paths", hasKey("/scanned-probe"))
                .body("paths.'/scanned-probe'.get.summary", equalTo("Probe endpoint"));
    }

    /**
     * The scan sees every JAX-RS resource on the classpath, including Elide's own
     * doc endpoint and its templated JSON:API catch-all. Those describe the
     * framework, not this API, and {@code /{path}} would shadow real entity paths
     * in Swagger UI.
     */
    @Test
    void omitsFrameworkEndpoints() {
        given()
                .accept(ContentType.JSON)
                .when()
                .get("/api-docs")
                .then()
                .statusCode(200)
                .body("paths", not(hasKey("/{path}")))
                .body("paths", not(hasKey("/api-docs")))
                .body("paths", not(hasKey("/graphql/api/v1")))
                .body("paths", not(hasKey("/")));
    }

    /**
     * Elide's generated entity paths must survive the merge, and stay relative to
     * the document's server URL rather than picking up the {@code /api/v1} prefix
     * that the scan reports.
     */
    @Test
    void keepsElideGeneratedPaths() {
        given()
                .accept(ContentType.JSON)
                .when()
                .get("/api-docs")
                .then()
                .statusCode(200)
                .body("paths", hasKey("/notes"))
                .body("paths", not(hasKey("/api/v1/notes")))
                .body("paths", not(hasKey("/api/v1/hello")))
                .body("servers[0].url", equalTo("/api/v1"))
                .body("info.title", equalTo("Notes API"));
    }
}
