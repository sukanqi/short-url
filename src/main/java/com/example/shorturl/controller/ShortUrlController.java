package com.example.shorturl.controller;

import com.example.shorturl.service.ShortUrlService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

@RestController
public class ShortUrlController {

    private static final Logger log = LoggerFactory.getLogger(ShortUrlController.class);

    @Autowired
    private ShortUrlService shortUrlService;

    /**
     * Shorten a long URL into a short code.
     * <p>
     * Request body (JSON):
     * {
     *   "longUrl": "https://example.com/very/long/url",
     *   "expireSeconds": 86400
     * }
     * <p>
     * expireSeconds is optional, defaults to 30 days if not provided or <= 0.
     */
    @PostMapping("/api/shorten")
    public ResponseEntity<Map<String, Object>> shorten(@RequestBody Map<String, Object> request) {
        String longUrl = (String) request.get("longUrl");
        if (longUrl == null || longUrl.trim().isEmpty()) {
            Map<String, Object> error = new HashMap<>();
            error.put("code", 400);
            error.put("message", "longUrl is required");
            return ResponseEntity.badRequest().body(error);
        }

        Long expireSeconds = null;
        if (request.containsKey("expireSeconds") && request.get("expireSeconds") != null) {
            Object val = request.get("expireSeconds");
            if (val instanceof Number) {
                expireSeconds = ((Number) val).longValue();
            }
        }

        try {
            String shortCode = shortUrlService.shortenUrl(longUrl, expireSeconds);

            Map<String, Object> response = new HashMap<>();
            response.put("code", 200);
            response.put("shortCode", shortCode);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Failed to shorten URL: {}", longUrl, e);
            Map<String, Object> error = new HashMap<>();
            error.put("code", 500);
            error.put("message", "Failed to shorten URL: " + e.getMessage());
            return ResponseEntity.internalServerError().body(error);
        }
    }

    /**
     * Redirect to the original long URL via 302.
     */
    @GetMapping("/{code}")
    public ResponseEntity<Void> redirect(@PathVariable("code") String code) {
        if (code == null || code.trim().isEmpty()) {
            return ResponseEntity.badRequest().build();
        }

        String longUrl = shortUrlService.getLongUrl(code);
        if (longUrl == null) {
            log.warn("Short code not found or expired: {}", code);
            return ResponseEntity.notFound().build();
        }

        log.debug("Redirecting shortCode={} -> {}", code, longUrl);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(longUrl))
                .build();
    }
}
