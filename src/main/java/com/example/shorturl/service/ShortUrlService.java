package com.example.shorturl.service;

public interface ShortUrlService {

    /**
     * Generate a short code for the given long URL.
     *
     * @param longUrl       the original long URL
     * @param expireSeconds expiration time in seconds, null or <= 0 means default (30 days)
     * @return the generated short code
     */
    String shortenUrl(String longUrl, Long expireSeconds);

    /**
     * Retrieve the original long URL by short code.
     *
     * @param shortCode the short code
     * @return the original long URL, or null if not found or expired
     */
    String getLongUrl(String shortCode);

    /**
     * Clean up expired URL mappings from database and caches.
     */
    void cleanupExpiredUrls();
}
