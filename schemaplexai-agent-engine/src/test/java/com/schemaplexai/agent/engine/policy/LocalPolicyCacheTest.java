package com.schemaplexai.agent.engine.policy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LocalPolicyCacheTest {

    private LocalPolicyCache cache;

    @BeforeEach
    void setUp() {
        cache = new LocalPolicyCache();
    }

    @Test
    void shouldReturnNullOnCacheMiss() {
        assertThat(cache.get(1L, "approval")).isNull();
    }

    @Test
    void shouldStoreAndRetrievePolicy() {
        cache.put(1L, "approval", "{\"mode\":\"strict\"}");

        assertThat(cache.get(1L, "approval")).isEqualTo("{\"mode\":\"strict\"}");
        assertThat(cache.get(1L, "tool_whitelist")).isNull();
        assertThat(cache.stats().hitCount()).isEqualTo(1);
        assertThat(cache.stats().missCount()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void shouldInvalidateSingleEntry() {
        cache.put(1L, "approval", "a");
        cache.put(1L, "tool_whitelist", "b");

        cache.invalidate(1L, "approval");

        assertThat(cache.get(1L, "approval")).isNull();
        assertThat(cache.get(1L, "tool_whitelist")).isEqualTo("b");
    }

    @Test
    void shouldInvalidateAllPoliciesForTenantOnly() {
        cache.put(1L, "approval", "a");
        cache.put(1L, "tool_whitelist", "b");
        cache.put(2L, "approval", "c");
        cache.put(12L, "approval", "d");

        cache.invalidateTenant(1L);

        assertThat(cache.get(1L, "approval")).isNull();
        assertThat(cache.get(1L, "tool_whitelist")).isNull();
        assertThat(cache.get(2L, "approval")).isEqualTo("c");
        assertThat(cache.get(12L, "approval")).isEqualTo("d");
    }

    @Test
    void shouldClearEntireCache() {
        cache.put(1L, "approval", "a");
        cache.put(2L, "approval", "b");

        cache.invalidateAll();

        assertThat(cache.get(1L, "approval")).isNull();
        assertThat(cache.get(2L, "approval")).isNull();
    }
}
