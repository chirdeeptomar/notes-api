package com.empyrean.elide.tenant;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Owns the tenant-to-API-key mapping configured under {@code notes.tenant.*} (each property
 * name after the prefix is a tenant name; its value is that tenant's API key), plus the
 * identity of the default tenant that needs no key.
 * <p>
 * The default tenant ({@link #getDefaultTenant()}) is deliberately not part of
 * {@code notes.tenant.*} — it is not reachable by any key, only by omitting the
 * {@code X-API-KEY} header.
 */
@ApplicationScoped
public class TenantInfo {

    private static final String DEFAULT_TENANT = "public";

    @ConfigProperty(name = "notes.tenant")
    Map<String, String> tenantToKey;

    private Map<String, String> keyToTenant;

    /**
     * @return the names of every configured, key-protected tenant (excludes the default tenant)
     */
    public Set<String> getTenants() {
        return tenantToKey.keySet();
    }

    /**
     * @return the number of configured, key-protected tenants (excludes the default tenant)
     */
    public int getTenantCount() {
        return tenantToKey.size();
    }

    /**
     * @return an unmodifiable view of the tenant name to API key mapping
     */
    public Map<String, String> getTenantToKeyMapping() {
        return Collections.unmodifiableMap(tenantToKey);
    }

    /**
     * Looks up which tenant a given API key belongs to. The reverse (key-to-tenant) index is
     * built lazily on first use and cached.
     *
     * @param apiKey the API key presented by the caller
     * @return the matching tenant name, or {@code null} if the key is not configured
     */
    public String getTenantForKey(String apiKey) {
        if (keyToTenant == null) {
            Map<String, String> inverted = new HashMap<>();
            tenantToKey.forEach((tenant, key) -> inverted.put(key, tenant));
            keyToTenant = inverted;
        }
        return keyToTenant.get(apiKey);
    }

    /**
     * @return the name of the tenant used when no API key is presented; this tenant requires
     * no key and is not present in {@link #getTenantToKeyMapping()}
     */
    public String getDefaultTenant() {
        return DEFAULT_TENANT;
    }
}
