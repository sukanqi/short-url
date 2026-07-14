package com.example.shorturl.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.concurrent.TimeUnit;

/**
 * Caffeine cache configuration (L1 local cache).
 * <p>
 * Used as the first-level cache before checking Redis.
 * This reduces network round-trips and Redis load for hot keys.
 */
@Configuration
public class CaffeineConfig {

    public static final String SHORT_URL_CACHE = "shortUrlCache";

    /**
     * Configure Caffeine as the Spring CacheManager.
     * <p>
     * Settings:
     * - maximumSize: 10,000 entries (prevents OOM)
     * - expireAfterWrite: 10 minutes (short TTL for local cache consistency)
     * - recordStats: enabled for monitoring
     */
    @Bean
    @Primary
    public CacheManager caffeineCacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(SHORT_URL_CACHE);
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .recordStats()
        );
        cacheManager.setAllowNullValues(false);
        return cacheManager;
    }

    /**
     * Expose the raw Caffeine Cache for direct programmatic access if needed.
     */
    @Bean
    public com.github.benmanes.caffeine.cache.Cache<String, String> caffeineCache() {
        return Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .recordStats()
                .build();
    }
}
