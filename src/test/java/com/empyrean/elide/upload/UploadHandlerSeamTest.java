package com.empyrean.elide.upload;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/**
 * Verifies the {@link UploadHandler} extension point: a handler registered as a CDI bean is
 * discovered by {@link UploadResource}, claims the file types it wants, receives the bytes, and
 * has its {@code details} returned to the caller - with no change to the endpoint itself.
 * <p>
 * This is the contract a real handler (CSV parsing, note import) plugs into.
 */
@QuarkusTest
@TestProfile(UploadHandlerSeamTest.WithTestHandler.class)
class UploadHandlerSeamTest {

    private static final String UPLOADS_PATH = "/api/v1/uploads";

    /**
     * Enables {@link CountingTextHandler} for this test class only.
     * <p>
     * The handler is declared {@code @Alternative}, which keeps it out of CDI resolution by
     * default; a nested {@code @ApplicationScoped} class would otherwise be a bean for every
     * test in the module and would claim uploads in {@link UploadResourceTest} too.
     */
    public static class WithTestHandler implements QuarkusTestProfile {
        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(CountingTextHandler.class);
        }
    }

    /**
     * A handler that claims {@code text/*} and counts the lines it was given, proving the bytes
     * actually reach the handler rather than just its metadata.
     */
    @ApplicationScoped
    @Alternative
    @Priority(1)
    public static class CountingTextHandler implements UploadHandler {

        @Override
        public String name() {
            return "counting-text";
        }

        @Override
        public boolean supports(String contentType, String fileName) {
            return contentType != null && contentType.startsWith("text/");
        }

        @Override
        public UploadResult handle(String fileName, String contentType, long size, InputStream content)
                throws IOException {
            String text = new String(content.readAllBytes(), StandardCharsets.UTF_8);
            long lines = text.isEmpty() ? 0 : text.lines().count();
            return UploadResult.handled(fileName, contentType, size, name(), Map.of("lines", lines));
        }
    }

    @Test
    void handlerClaimsSupportedTypeAndReceivesContent() {
        byte[] text = "one\ntwo\nthree\n".getBytes(StandardCharsets.UTF_8);

        given()
                .multiPart("file", "lines.txt", text, "text/plain")
                .when()
                .post(UPLOADS_PATH)
                .then()
                .statusCode(200)
                .body("handler", equalTo("counting-text"))
                .body("details.lines", equalTo(3))
                .body("size", equalTo(text.length));
    }

    /** A type the handler declines still falls through to the unhandled path. */
    @Test
    void unsupportedTypeFallsThroughToNoHandler() {
        given()
                .multiPart("file", "logo.png", new byte[] { 1, 2, 3 }, "image/png")
                .when()
                .post(UPLOADS_PATH)
                .then()
                .statusCode(200)
                .body("handler", equalTo("none"));
    }
}
