package com.empyrean.elide.openapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.smallrye.openapi.runtime.OpenApiDocumentService;
import io.smallrye.openapi.runtime.io.Format;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.util.Map;

/**
 * Bridges Quarkus/SmallRye's build-time JAX-RS scan into Elide's Swagger
 * document, so that hand-written {@code @Path} resources appear in
 * {@code /api-docs} automatically instead of being described by hand.
 * <p>
 * The two halves of the document come from libraries that model OpenAPI with
 * different, unrelated class hierarchies: {@code quarkus-smallrye-openapi}
 * builds an {@code org.eclipse.microprofile.openapi.models.OpenAPI}, while
 * Elide's {@code OpenApiBuilder} builds an
 * {@code io.swagger.v3.oas.models.OpenAPI}. There is no shared supertype and no
 * conversion API between them, so the models are bridged through their common
 * serialized form: the scan's rendered JSON is re-read with Swagger's own
 * {@link Json31} mapper. The round trip happens once, when the {@code apiDocs}
 * bean is produced, not per request.
 * <p>
 * The scan result is read from {@link OpenApiDocumentService} rather than
 * SmallRye's {@code OpenApiDocument.INSTANCE}: Quarkus performs the scan at
 * build time and records the rendered document into that service, leaving the
 * SmallRye singleton uninitialized at runtime.
 */
@ApplicationScoped
public class ScannedResourcePaths {

    private static final Logger LOG = Logger.getLogger(ScannedResourcePaths.class);

    /**
     * Key under which Quarkus records the application's single scanned document.
     * {@link OpenApiDocumentService#getDocument} looks the name up in a map of
     * named documents and quietly returns an empty document for an unknown key,
     * so this must match the name Quarkus registers.
     */
    private static final String DEFAULT_DOCUMENT = "<default>";

    @Inject
    OpenApiDocumentService documentService;

    @ConfigProperty(name = "elide.api-docs.path", defaultValue = "/api-docs")
    String apiDocsPath;

    /**
     * Copies every path and schema discovered by the JAX-RS scan into
     * {@code target}.
     * <p>
     * Elide's generated entity paths win on conflict: the scan also sees Elide's
     * own {@code ApiDocsEndpoint} and any other framework-provided resource, and
     * those are described far more precisely by {@code OpenApiBuilder} than by a
     * generic annotation scan. Paths already present in {@code target} are
     * therefore left untouched.
     *
     * @param target the Elide-generated document to add scanned paths to
     * @param basePath the JSON:API base path, stripped from scanned paths so they
     *        are relative to the document's server URL
     */
    public void mergeInto(OpenAPI target, String basePath) {
        OpenAPI scanned = readScannedDocument();
        if (scanned == null) {
            return;
        }

        mergePaths(target, scanned, basePath);
        mergeComponents(target, scanned);
    }

    /**
     * Reads the build-time scan result and converts it to Swagger's model.
     * <p>
     * Returns {@code null} rather than throwing when the scanned document is
     * unavailable or unreadable: a missing JAX-RS scan should cost the
     * hand-written resources their documentation, not take down application
     * startup along with the Elide-generated half of the document.
     */
    private OpenAPI readScannedDocument() {
        try {
            byte[] json = documentService.getDocument(DEFAULT_DOCUMENT, Format.JSON);
            if (json == null || json.length == 0) {
                LOG.debug("No scanned OpenAPI document available; skipping JAX-RS path merge");
                return null;
            }
            ObjectMapper mapper = Json31.mapper();
            return mapper.readValue(json, OpenAPI.class);
        } catch (Exception e) {
            LOG.warn("Could not merge scanned JAX-RS endpoints into the API docs", e);
            return null;
        }
    }

    private void mergePaths(OpenAPI target, OpenAPI scanned, String basePath) {
        Paths scannedPaths = scanned.getPaths();
        if (scannedPaths == null || scannedPaths.isEmpty()) {
            return;
        }
        if (target.getPaths() == null) {
            target.setPaths(new Paths());
        }

        for (Map.Entry<String, PathItem> entry : scannedPaths.entrySet()) {
            String path = relativize(entry.getKey(), basePath);
            if (path == null || isFrameworkPath(path) || target.getPaths().containsKey(path)) {
                continue;
            }
            target.getPaths().addPathItem(path, entry.getValue());
        }
    }

    /**
     * Carries over schemas backing the scanned operations, so request and response
     * bodies that reference {@code #/components/schemas/...} still resolve once the
     * operations are transplanted into Elide's document.
     */
    private void mergeComponents(OpenAPI target, OpenAPI scanned) {
        if (scanned.getComponents() == null || scanned.getComponents().getSchemas() == null) {
            return;
        }
        if (target.getComponents() == null) {
            target.setComponents(new Components());
        }
        scanned.getComponents().getSchemas().forEach((name, schema) -> {
            if (target.getComponents().getSchemas() == null
                    || !target.getComponents().getSchemas().containsKey(name)) {
                target.getComponents().addSchemas(name, schema);
            }
        });
    }

    /**
     * Filters out endpoints that belong to the framework rather than to this
     * application's API.
     * <p>
     * The scan sees every JAX-RS resource on the classpath, not just this
     * application's. Elide's own {@code JsonApiEndpoint} registers a templated
     * catch-all ({@code /api/v1/{path}}) that implements every entity route
     * generically, and {@code ApiDocsEndpoint} serves the document being built
     * here. Publishing either documents the plumbing rather than the API, and the
     * catch-all is actively harmful in Swagger UI, where it shadows the concrete
     * entity paths {@code OpenApiBuilder} generates.
     * <p>
     * Resources outside the JSON:API base path, such as the GraphQL endpoint, are
     * already discarded by {@link #relativize} and need no entry here.
     */
    private boolean isFrameworkPath(String path) {
        return path.startsWith("/{")
                || "/".equals(path)
                || path.equals(apiDocsPath)
                || path.startsWith(apiDocsPath + "/");
    }

    /**
     * Rewrites a scanned absolute path to be relative to the document's server URL.
     * <p>
     * The scan reports the full path a resource is served at ({@code /api/v1/hello}
     * for {@link com.empyrean.elide.resource.HelloResource}), but the document
     * declares {@code basePath} as its server URL, so Elide's own paths are stored
     * without it. A scanned path outside {@code basePath} belongs to a different
     * server and is dropped ({@code null}) rather than being shown under the wrong
     * base.
     */
    private String relativize(String path, String basePath) {
        if (basePath == null || basePath.isEmpty() || "/".equals(basePath)) {
            return path;
        }
        if (!path.startsWith(basePath)) {
            return null;
        }
        String relative = path.substring(basePath.length());
        if (relative.isEmpty()) {
            return "/";
        }
        return relative.startsWith("/") ? relative : "/" + relative;
    }
}
