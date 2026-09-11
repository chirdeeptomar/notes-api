package com.empyrean.elide;

import com.empyrean.elide.openapi.ScannedResourcePaths;
import com.yahoo.elide.Elide;
import com.yahoo.elide.core.dictionary.EntityDictionary;
import com.yahoo.elide.swagger.OpenApiBuilder;
import com.yahoo.elide.swagger.resources.ApiDocsEndpoint;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * Overrides the Swagger/OpenAPI document that {@code elide-quarkus-extension}
 * produces by
 * default, so the generated document reflects {@code notes.json-api.title} and
 * {@code elide.json-api.path} instead of the extension's generic defaults.
 * <p>
 * The document combines two sources: Elide's {@link OpenApiBuilder}, which
 * describes the JSON:API endpoints generated from {@code @Include} entities,
 * and {@link ScannedResourcePaths}, which folds in every hand-written JAX-RS
 * resource found by Quarkus's build-time scan. Adding a {@code @Path} resource
 * is therefore enough to have it documented - no entry needs to be added here.
 * <p>
 * The title is read from a {@code notes.*}-prefixed property rather than
 * {@code elide.json-api.title}: {@code elide} is a reserved
 * {@code @ConfigMapping} prefix ({@code ElideConfig}), and Quarkus's stricter
 * unknown-property validation rejects any {@code elide.*} key that isn't part
 * of that mapping's declared shape, even if (as here) it's otherwise only read
 * via a plain {@code @ConfigProperty} injection.
 * <p>
 * Must carry both {@link Alternative} and {@link Priority} at the class level
 * to be selected
 * over the extension's own {@code apiDocs} producer bean.
 */
@ApplicationScoped
@Alternative
@Priority(1)
public class ElideSetting {

    @Inject
    Elide elide;

    @Inject
    ScannedResourcePaths scannedResourcePaths;

    @ConfigProperty(name = "elide.json-api.path", defaultValue = "/api/v1")
    String jsonApiPath;

    @ConfigProperty(name = "notes.json-api.title", defaultValue = "Elide API")
    String apiTitle;

    /**
     * Builds one {@link ApiDocsEndpoint.ApiDocsRegistration} per API version known
     * to Elide's
     * entity dictionary, each carrying an OpenAPI document titled and served under
     * the
     * configured JSON:API path, with the scanned JAX-RS endpoints merged in.
     *
     * @return the Swagger/OpenAPI document registrations exposed at
     *         {@code /api-docs}
     */
    @Produces
    @Named("apiDocs")
    @ApplicationScoped
    public List<ApiDocsEndpoint.ApiDocsRegistration> buildSwagger() {
        EntityDictionary dictionary = elide.getElideSettings().getEntityDictionary();
        List<ApiDocsEndpoint.ApiDocsRegistration> docs = new ArrayList<>();

        dictionary.getApiVersions().forEach(apiVersion -> {
            Info info = new Info().title(apiTitle).version(apiVersion);
            OpenApiBuilder builder = new OpenApiBuilder(dictionary).apiVersion(apiVersion);
            OpenAPI openApi = builder.build().info(info).addServersItem(new Server().url(jsonApiPath));
            scannedResourcePaths.mergeInto(openApi, jsonApiPath);
            docs.add(new ApiDocsEndpoint.ApiDocsRegistration("api", () -> openApi, apiVersion));
        });

        return docs;
    }
}
