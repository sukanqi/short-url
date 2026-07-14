package com.example.shorturl.service.impl;

import com.example.shorturl.bloom.BloomFilter;
import com.example.shorturl.entity.UrlMapping;
import com.example.shorturl.mapper.UrlMappingMapper;
import com.example.shorturl.service.ShortUrlService;
import com.example.shorturl.util.Base62Encoder;
import com.example.shorturl.util.SnowflakeIdWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class ShortUrlServiceImpl implements ShortUrlService {

    private static final Logger log = LoggerFactory.getLogger(ShortUrlServiceImpl.class);

    private static final String REDIS_KEY_PREFIX = "short:url:";
    private static final String LOCK_KEY_PREFIX = "lock:shorturl:";
    private static final long LOCK_EXPIRE_SECONDS = 5L;
    private static final long CACHE_TTL_SECONDS = 24 * 60 * 60L; // 24 hours
    private static final long DEFAULT_EXPIRE_SECONDS = 30 * 24 * 3600L; // 30 days
    private static final int MAX_COLLISION_RETRIES = 10;
    private static final long LOCK_WAIT_MILLIS = 100L;

    @Autowired
    private SnowflakeIdWorker snowflakeIdWorker;

    @Autowired
    private Base62Encoder base62Encoder;

    @Autowired
    private UrlMappingMapper urlMappingMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private BloomFilter bloomFilter;

    @PostConstruct
    public void initBloomFilter() {
        log.info("Initializing Bloom filter with existing short codes from database...");
        try {
            List<String> allCodes = urlMappingMapper.findAllShortCodes();
            for (String code : allCodes) {
                bloomFilter.put(code);
            }
            log.info("Bloom filter initialized with {} existing short codes", allCodes.size());
        } catch (Exception e) {
            log.error("Failed to initialize Bloom filter from database", e);
        }
    }

    @Override
    public String shortenUrl(String longUrl, Long expireSeconds) {
        if (longUrl == null || longUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("longUrl must not be empty");
        }

        if (expireSeconds == null || expireSeconds <= 0) {
            expireSeconds = DEFAULT_EXPIRE_SECONDS;
        }

        // Generate short code with collision detection
        String shortCode = null;
        long id = 0;
        int retryCount = 0;

        while (retryCount < MAX_COLLISION_RETRIES) {
            id = snowflakeIdWorker.nextId();
            shortCode = base62Encoder.encode(id);

            // Check Redis for collision
            Boolean exists = stringRedisTemplate.hasKey(REDIS_KEY_PREFIX + shortCode);
            if (!Boolean.TRUE.equals(exists)) {
                // Also check Caffeine cache for collision
                Cache cache = getCaffeineCache();
                boolean collision = false;
                if (cache != null) {
                    Cache.ValueWrapper wrapper = cache.get(shortCode);
                    collision = (wrapper != null && wrapper.get() != null);
                }
                if (!collision) {
                    break;
                }
            }
            retryCount++;
        }

        if (shortCode == null) {
            throw new RuntimeException("Failed to generate unique short code after " + MAX_COLLISION_RETRIES + " retries");
        }

        // Build entity
        LocalDateTime now = LocalDateTime.now();
        UrlMapping urlMapping = new UrlMapping();
        urlMapping.setId(id);
        urlMapping.setShortCode(shortCode);
        urlMapping.setLongUrl(longUrl);
        urlMapping.setCreatedAt(now);
        urlMapping.setExpiredAt(now.plusSeconds(expireSeconds));
        urlMapping.setAccessCount(0L);

        // Save to database
        urlMappingMapper.insert(urlMapping);
        log.info("Saved URL mapping: shortCode={}, longUrl={}", shortCode, longUrl);

        // Save to Redis
        stringRedisTemplate.opsForValue().set(
                REDIS_KEY_PREFIX + shortCode,
                longUrl,
                expireSeconds,
                TimeUnit.SECONDS
        );

        // Add to Bloom filter
        bloomFilter.put(shortCode);

        // Save to Caffeine
        Cache cache = getCaffeineCache();
        if (cache != null) {
            cache.put(shortCode, longUrl);
        }

        return shortCode;
    }

    @Override
    public String getLongUrl(String shortCode) {
        if (shortCode == null || shortCode.trim().isEmpty()) {
            return null;
        }

        // 1. Check Caffeine (L1 cache)
        Cache caffeine = getCaffeineCache();
        if (caffeine != null) {
            Cache.ValueWrapper wrapper = caffeine.get(shortCode);
            if (wrapper != null && wrapper.get() != null) {
                String longUrl = (String) wrapper.get();
                log.debug("Caffeine L1 cache hit: shortCode={}", shortCode);
                return longUrl;
            }
        }

        // 2. Check Bloom filter to prevent cache penetration
        if (!bloomFilter.mightContain(shortCode)) {
            log.debug("Bloom filter blocked non-existent shortCode={}", shortCode);
            return null;
        }

        // 3. Check Redis (L2 cache)
        String redisKey = REDIS_KEY_PREFIX + shortCode;
        String longUrl = stringRedisTemplate.opsForValue().get(redisKey);
        if (longUrl != null) {
            log.debug("Redis L2 cache hit: shortCode={}", shortCode);
            // Populate Caffeine
            if (caffeine != null) {
                caffeine.put(shortCode, longUrl);
            }
            return longUrl;
        }

        // 4. Acquire distributed lock via SETNX to prevent cache stampede
        String lockKey = LOCK_KEY_PREFIX + shortCode;
        String lockValue = UUID.randomUUID().toString();
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(
                lockKey, lockValue, LOCK_EXPIRE_SECONDS, TimeUnit.SECONDS
        );

        if (Boolean.TRUE.equals(locked)) {
            try {
                // Double-check Redis cache (another thread may have populated it)
                longUrl = stringRedisTemplate.opsForValue().get(redisKey);
                if (longUrl != null) {
                    if (caffeine != null) {
                        caffeine.put(shortCode, longUrl);
                    }
                    return longUrl;
                }

                // Query database
                UrlMapping urlMapping = urlMappingMapper.findByShortCode(shortCode);
                if (urlMapping == null) {
                    log.warn("URL mapping not found in database: shortCode={}", shortCode);
                    return null;
                }

                // Check expiration
                if (urlMapping.getExpiredAt() != null && urlMapping.getExpiredAt().isBefore(LocalDateTime.now())) {
                    log.info("URL mapping expired: shortCode={}, expiredAt={}", shortCode, urlMapping.getExpiredAt());
                    return null;
                }

                // Increment access count asynchronously-friendly (inline for simplicity)
                urlMappingMapper.incrementAccessCount(urlMapping.getId());

                // Calculate remaining TTL for Redis cache
                long ttl = CACHE_TTL_SECONDS;
                if (urlMapping.getExpiredAt() != null) {
                    long remaining = Duration.between(LocalDateTime.now(), urlMapping.getExpiredAt()).getSeconds();
                    if (remaining > 0) {
                        ttl = Math.min(remaining, CACHE_TTL_SECONDS);
                    } else {
                        return null; // already expired
                    }
                }

                // Populate Redis
                stringRedisTemplate.opsForValue().set(
                        redisKey,
                        urlMapping.getLongUrl(),
                        ttl,
                        TimeUnit.SECONDS
                );

                // Populate Caffeine
                if (caffeine != null) {
                    caffeine.put(shortCode, urlMapping.getLongUrl());
                }

                log.debug("Cache populated from database: shortCode={}", shortCode);
                return urlMapping.getLongUrl();
            } finally {
                // Release lock only if we still hold it
                String currentLockValue = stringRedisTemplate.opsForValue().get(lockKey);
                if (lockValue.equals(currentLockValue)) {
                    stringRedisTemplate.delete(lockKey);
                }
            }
        } else {
            // Another thread is rebuilding the cache, wait and retry
            try {
                Thread.sleep(LOCK_WAIT_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
            // Recursive retry
            return getLongUrl(shortCode);
        }
    }

    /**
     * Clean up expired URLs every 60 seconds.
     */
    @Scheduled(fixedRate = 60_000)
    @Override
    public void cleanupExpiredUrls() {
        log.debug("Starting expired URL cleanup...");
        try {
            List<UrlMapping> expiredUrls = urlMappingMapper.findExpiredUrls(LocalDateTime.now());
            if (expiredUrls.isEmpty()) {
                return;
            }
            log.info("Found {} expired URL(s) to clean up", expiredUrls.size());

            Cache caffeine = getCaffeineCache();
            for (UrlMapping mapping : expiredUrls) {
                String shortCode = mapping.getShortCode();

                // Delete from database
                urlMappingMapper.deleteById(mapping.getId());

                // Delete from Redis
                stringRedisTemplate.delete(REDIS_KEY_PREFIX + shortCode);

                // Evict from Caffeine
                if (caffeine != null) {
                    caffeine.evict(shortCode);
                }

                log.debug("Cleaned up expired URL: shortCode={}", shortCode);
            }
        } catch (Exception e) {
            log.error("Error during expired URL cleanup", e);
        }
    }

    private Cache getCaffeineCache() {
        return cacheManager.getCache("shortUrlCache");
    }
}
