package com.empyrean.elide.datastore;

import com.empyrean.elide.tenant.TenantInfo;
import com.yahoo.elide.core.datastore.DataStore;
import com.yahoo.elide.core.dictionary.EntityDictionary;
import com.yahoo.elide.core.dictionary.Injector;
import com.yahoo.elide.core.utils.ClassScanner;
import com.yahoo.elide.datastores.aggregation.AggregationDataStore;
import com.yahoo.elide.datastores.aggregation.QueryEngine;
import com.yahoo.elide.datastores.aggregation.core.Slf4jQueryLogger;
import com.yahoo.elide.datastores.aggregation.metadata.MetaDataStore;
import com.yahoo.elide.datastores.aggregation.queryengines.sql.ConnectionDetails;
import com.yahoo.elide.datastores.aggregation.queryengines.sql.SQLQueryEngine;
import com.yahoo.elide.datastores.aggregation.queryengines.sql.dialects.SQLDialect;
import com.yahoo.elide.datastores.aggregation.queryengines.sql.dialects.SQLDialectFactory;
import com.yahoo.elide.datastores.jpa.JpaDataStore;
import com.yahoo.elide.datastores.jpa.transaction.NonJtaTransaction;
import com.yahoo.elide.datastores.multiplex.MultiplexManager;
import com.yahoo.elide.datastores.search.SearchDataStore;
import com.yahoo.elide.modelconfig.DynamicConfiguration;
import com.yahoo.elide.modelconfig.validator.DynamicConfigValidator;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.hibernate.Session;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Replaces {@code elide-quarkus-extension}'s default {@code DataStore} bean (a bare
 * {@link JpaDataStore}) with a {@link MultiplexManager} of a {@link SearchDataStore}-wrapped
 * {@link JpaDataStore} plus an {@link AggregationDataStore}, so Elide serves regular JSON:API CRUD
 * models (like {@code Note}, full-text filterable/sortable via {@code @FullTextField}), HJSON-defined
 * analytic views (like {@code noteStats}, under {@code src/main/resources/analytics/models/tables}),
 * and Lucene-backed search, all from the same {@code /api/v1} endpoint.
 * <p>
 * {@code elide-quarkus-extension} 7.1.17 has no built-in aggregation-store or search-store support
 * (unlike {@code elide-spring-boot-autoconfigure}), so this wiring is done by hand, following the
 * same shape Spring's {@code AggregationStoreConfiguration}/{@code SearchStoreConfiguration} use.
 */
@ApplicationScoped
@Alternative
@Priority(1)
@Slf4j
public class AnalyticsDataStoreProducer {

    @ConfigProperty(name = "notes.analytics.config-path", defaultValue = "analytics")
    String dynamicConfigPath;

    @ConfigProperty(name = "quarkus.datasource.db-kind")
    String dbKind;

    @Inject
    TenantInfo tenantInfo;

    private static final Injector NOOP_INJECTOR = entity -> { };

    @Produces
    @ApplicationScoped
    public DataStore produceDataStore(EntityDictionary dictionary, EntityManagerFactory entityManagerFactory,
                                       ClassScanner scanner, DataSource dataSource) {
        JpaDataStore jpaDataStore = buildJpaDataStore(entityManagerFactory);

        // Wraps the JPA store: read queries filterable/sortable by @FullTextField (e.g. Note.body)
        // are served from the Lucene index instead of the DB; everything else (writes, all other
        // reads) passes through untouched. `indexOnStartup=true` runs a one-time MassIndexer pass
        // so pre-existing rows (e.g. from MockNoteSeeder) are searchable without waiting for a write.
        SearchDataStore searchDataStore = new SearchDataStore(jpaDataStore, entityManagerFactory, true);

        AggregationDataStore aggregationDataStore = buildAggregationDataStore(scanner, dataSource);

        DataStore store = new MultiplexManager(searchDataStore, aggregationDataStore);
        store.populateEntityDictionary(dictionary);
        return store;
    }

    private JpaDataStore buildJpaDataStore(EntityManagerFactory entityManagerFactory) {
        Consumer<EntityManager> txCancel = em -> em.unwrap(Session.class).cancelQuery();
        return new JpaDataStore(entityManagerFactory::createEntityManager,
                em -> new NonJtaTransaction(em, txCancel), entityManagerFactory::getMetamodel);
    }

    private AggregationDataStore buildAggregationDataStore(ClassScanner scanner, DataSource dataSource) {
        try {
            String resolvedConfigPath = extractConfigToFilesystem(dynamicConfigPath);
            DynamicConfigValidator validator = new DynamicConfigValidator(scanner, resolvedConfigPath);
            validator.readAndValidateConfigs();
            DynamicConfiguration dynamicConfig = validator;

            TenantAwareDataSource tenantAwareDataSource = new TenantAwareDataSource(dataSource, tenantInfo);
            ConnectionDetails defaultConnectionDetails =
                    new ConnectionDetails(tenantAwareDataSource, resolveDialect());

            // MetaDataStore scans for org.hibernate.annotations.Subselect, which isn't in the
            // fixed annotation list elide-quarkus-extension precomputes at build time (ElideRecorder.ANNOTATIONS)
            // for the injected ClassScanner — a full reflection-based scan is used here instead, via
            // RuntimeClassLoaderClassScanner (which repairs the stale, build-time-class-loader classes
            // Elide's static scan cache holds — see that class's javadoc for why that matters).
            //
            // The CDI-backed Injector is also unusable here: it requires every class Elide instantiates to be a
            // CDI bean, but framework internals like DefaultMetricProjectionMaker aren't registered as beans.
            // Injector.instantiate()'s default (plain reflection) is used instead via this no-op Injector.
            MetaDataStore metaDataStore = new MetaDataStore(new RuntimeClassLoaderClassScanner(),
                    NOOP_INJECTOR, dynamicConfig.getTables(), dynamicConfig.getNamespaceConfigurations(), true);

            QueryEngine queryEngine = new SQLQueryEngine(metaDataStore, unused -> defaultConnectionDetails);

            return AggregationDataStore.builder()
                    .queryEngine(queryEngine)
                    .dynamicCompiledClasses(metaDataStore.getDynamicTypes())
                    .queryLogger(new Slf4jQueryLogger())
                    .build();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize analytics data store from HJSON config at '"
                    + dynamicConfigPath + "'", e);
        }
    }

    /**
     * Resolves {@code configPath} (a classpath-relative directory, e.g.
     * {@code src/main/resources/analytics}) to a real filesystem directory containing the same
     * HJSON files, copying them out of the jar first if necessary.
     * <p>
     * {@link DynamicConfigValidator} only accepts a classpath location or a filesystem path, and
     * resolves the classpath location using the classloader that loaded
     * {@code elide-model-config} itself. Under Quarkus dev mode that classloader is not the one
     * serving this application's own resources, so the classpath lookup silently fails there —
     * resolving to a real directory here (via this class's own, correctly-scoped classloader)
     * works the same way in dev mode and in a packaged jar.
     */
    private String extractConfigToFilesystem(String configPath) throws IOException {
        URL resourceUrl = getClass().getClassLoader().getResource(configPath);
        if (resourceUrl == null) {
            throw new IllegalStateException("Analytics config path not found on classpath: " + configPath);
        }

        if ("file".equals(resourceUrl.getProtocol())) {
            return toFilesystemPath(resourceUrl);
        }

        Path tempDir = Files.createTempDirectory("notes-analytics-config-");
        tempDir.toFile().deleteOnExit();

        URLConnection connection = resourceUrl.openConnection();
        if (connection instanceof java.net.JarURLConnection jarConnection) {
            JarFile jarFile = jarConnection.getJarFile();
            String prefix = configPath.endsWith("/") ? configPath : configPath + "/";
            Enumeration<JarEntry> entries = jarFile.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().startsWith(prefix)) {
                    continue;
                }
                Path target = tempDir.resolve(entry.getName().substring(prefix.length()));
                Files.createDirectories(target.getParent());
                try (InputStream in = jarFile.getInputStream(entry)) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
                target.toFile().deleteOnExit();
            }
        } else {
            throw new UncheckedIOException(new IOException(
                    "Unsupported resource URL for analytics config: " + resourceUrl));
        }

        return tempDir.toString();
    }

    /**
     * Converts a {@code file:} URL to the filesystem path it names.
     * <p>
     * {@link URL#getPath()} is not usable here: it returns the URL's path component, not a
     * filesystem path. On Windows that means a leading slash ahead of the drive letter
     * ({@code /C:/dir}), which {@link Path#of(String, String...)} rejects outright, and on every
     * platform it leaves percent-escapes encoded, so a directory containing a space arrives as
     * {@code %20}. Going through {@link URI} hands the conversion to the platform's
     * {@code FileSystemProvider}, which handles both.
     */
    static String toFilesystemPath(URL resourceUrl) throws IOException {
        try {
            return Path.of(resourceUrl.toURI()).toString();
        } catch (URISyntaxException e) {
            throw new IOException("Malformed analytics config URL: " + resourceUrl, e);
        }
    }

    private SQLDialect resolveDialect() {
        return "postgresql".equalsIgnoreCase(dbKind)
                ? SQLDialectFactory.getPostgresDialect()
                : SQLDialectFactory.getH2Dialect();
    }
}
