package com.example.shorturl.bloom;

import com.google.common.hash.Funnels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;

/**
 * Bloom filter wrapper based on Guava's BloomFilter.
 * <p>
 * Used to prevent cache penetration by quickly rejecting queries for
 * short codes that definitely do not exist in the system.
 * <p>
 * Note: Bloom filters do not support element removal. Once an element
 * is added, it stays in the filter. False positives are possible but
 * false negatives are not (after initialization).
 */
@Component
public class BloomFilter {

    private static final Logger log = LoggerFactory.getLogger(BloomFilter.class);

    private final com.google.common.hash.BloomFilter<String> bloomFilter;

    /**
     * Expected number of insertions and false positive probability.
     * These can be tuned based on expected scale.
     */
    private static final long EXPECTED_INSERTIONS = 100_000L;
    private static final double FALSE_POSITIVE_PROBABILITY = 0.01;

    public BloomFilter() {
        this.bloomFilter = com.google.common.hash.BloomFilter.create(
                Funnels.stringFunnel(StandardCharsets.UTF_8),
                EXPECTED_INSERTIONS,
                FALSE_POSITIVE_PROBABILITY
        );
    }

    @PostConstruct
    public void init() {
        log.info("Guava BloomFilter initialized: expectedInsertions={}, fpp={}",
                EXPECTED_INSERTIONS, FALSE_POSITIVE_PROBABILITY);
    }

    /**
     * Add a short code to the Bloom filter.
     *
     * @param value the short code to add
     */
    public void put(String value) {
        if (value != null) {
            bloomFilter.put(value);
        }
    }

    /**
     * Check if the Bloom filter might contain the given short code.
     * <p>
     * Returns {@code false} if the code is definitely NOT in the set,
     * {@code true} if it MIGHT be in the set (with a small false positive rate).
     *
     * @param value the short code to check
     * @return {@code false} if definitely not present, {@code true} if possibly present
     */
    public boolean mightContain(String value) {
        if (value == null) {
            return false;
        }
        return bloomFilter.mightContain(value);
    }

    /**
     * Get the approximate number of elements in the Bloom filter.
     */
    public long approximateElementCount() {
        return bloomFilter.approximateElementCount();
    }
}
