package com.empyrean.elide.datastore;

import com.yahoo.elide.core.utils.ClassScanner;
import com.yahoo.elide.core.utils.DefaultClassScanner;

import java.lang.annotation.Annotation;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Wraps {@link DefaultClassScanner}, re-resolving every scanned class through the current thread's
 * context class loader and dropping classes that aren't ours to bind.
 * <p>
 * Elide's {@code ClassScannerCache} is a JVM-wide {@code static final} cache populated by a single
 * ClassGraph scan the first time the class is touched. Under Quarkus that first touch happens during
 * {@code ElideRecorder}'s build-time augmentation, before the runtime {@code QuarkusClassLoader}
 * exists, so the cache holds {@link Class} objects loaded by the plain system class loader. Those
 * are *different* {@code Class} objects than the ones Quarkus serves at runtime: for
 * {@code com.empyrean.elide.model.Note}, {@code getDeclaredAnnotation(Entity.class)} returns
 * {@code null} on the stale copy, so Elide's {@code EntityDictionary.isJPAEntity()} says false and
 * {@code getRelationships()} then throws {@code IllegalArgumentException: Unbound Entity}.
 * <p>
 * Re-resolving each class by name through the context class loader hands {@code MetaDataStore} the
 * same {@code Class} objects the rest of the application uses, so annotations resolve normally.
 * Anything that can't be re-resolved (or that lives in a package we don't own) is dropped, which
 * also excludes Hibernate ORM 7.4's built-in {@code org.hibernate.audit.*} {@code @Entity} classes
 * ({@code DefaultChangelog}, {@code DefaultTrackingModifiedEntitiesChangelog}). Those back
 * Hibernate's own {@code REVINFO} audit table, are never Elide-bound, and would fail the same
 * {@code Unbound Entity} check. This project uses neither {@code @Audited} nor {@code @Changelog}.
 */
class RuntimeClassLoaderClassScanner implements ClassScanner {

    /** Only models under this package are candidates for Elide's aggregation metadata store. */
    private static final String MODEL_PACKAGE_PREFIX = "com.empyrean.elide.";

    private final ClassScanner delegate = new DefaultClassScanner();

    @Override
    public Set<Class<?>> getAnnotatedClasses(Package toScan, Class<? extends Annotation> annotation) {
        return reresolve(delegate.getAnnotatedClasses(toScan, annotation));
    }

    @Override
    public Set<Class<?>> getAnnotatedClasses(String packageName, Class<? extends Annotation> annotation) {
        return reresolve(delegate.getAnnotatedClasses(packageName, annotation));
    }

    @Override
    public Set<Class<?>> getAnnotatedClasses(List<Class<? extends Annotation>> annotations, FilterExpression filter) {
        return reresolve(delegate.getAnnotatedClasses(annotations, filter));
    }

    @Override
    public Set<Class<?>> getAnnotatedClasses(List<Class<? extends Annotation>> annotations) {
        return reresolve(delegate.getAnnotatedClasses(annotations));
    }

    @Override
    @SafeVarargs
    public final Set<Class<?>> getAnnotatedClasses(Class<? extends Annotation>... annotations) {
        return reresolve(delegate.getAnnotatedClasses(annotations));
    }

    @Override
    public Set<Class<?>> getAllClasses(String packageName) {
        return reresolve(delegate.getAllClasses(packageName));
    }

    private Set<Class<?>> reresolve(Set<Class<?>> classes) {
        ClassLoader runtimeLoader = Thread.currentThread().getContextClassLoader();
        Set<Class<?>> resolved = new LinkedHashSet<>();

        for (Class<?> stale : classes) {
            if (!stale.getName().startsWith(MODEL_PACKAGE_PREFIX)) {
                continue;
            }
            try {
                resolved.add(Class.forName(stale.getName(), false, runtimeLoader));
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(
                        "Scanned class " + stale.getName() + " is not visible to the runtime class loader", e);
            }
        }

        return resolved;
    }
}
