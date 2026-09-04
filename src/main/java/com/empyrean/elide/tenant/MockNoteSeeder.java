package com.empyrean.elide.tenant;

import com.empyrean.elide.model.Note;
import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import net.datafaker.Faker;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.jboss.logging.Logger;

/**
 * Seeds each tenant's schema with mock {@link Note} rows at startup, for local development
 * only.
 * <p>
 * Observes {@link StartupEvent} at a higher {@code @Priority} number than
 * {@link TenantSchemaInitializer} so it always runs after the key-protected tenant schemas have
 * been provisioned. Each tenant (the default tenant plus every entry from
 * {@link TenantInfo#getTenants()}) is seeded via an explicitly tenant-scoped Hibernate
 * {@link Session}, since there is no in-flight HTTP request for {@link RequestTenantResolver} to
 * resolve a tenant from at startup time.
 */
@ApplicationScoped
@IfBuildProfile("dev")
public class MockNoteSeeder {

    private static final Logger LOG = Logger.getLogger(MockNoteSeeder.class);
    private static final int NOTES_PER_TENANT = 10;

    @Inject
    SessionFactory sessionFactory;

    @Inject
    TenantInfo tenantInfo;

    void onStart(@Observes @Priority(2) StartupEvent ev) {
        Faker faker = new Faker();

        seedTenant(tenantInfo.getDefaultTenant(), faker);
        for (String tenantId : tenantInfo.getTenants()) {
            seedTenant(tenantId, faker);
        }
    }

    private void seedTenant(String tenantId, Faker faker) {
        try (Session session = sessionFactory.withOptions().tenantIdentifier((Object) tenantId).openSession()) {
            session.beginTransaction();
            for (int i = 0; i < NOTES_PER_TENANT; i++) {
                Note note = new Note();
                note.setBody(faker.lorem().sentence());
                note.setEmail(faker.internet().emailAddress());
                session.persist(note);
            }
            session.getTransaction().commit();
            LOG.infof("Seeded %d mock notes into tenant: %s", NOTES_PER_TENANT, tenantId);
        }
    }
}
