package com.example.shorturl.util;

import org.springframework.stereotype.Component;

/**
 * Base62 encoder/decoder for generating short URL codes.
 * <p>
 * Character set: 0-9 (10) + A-Z (26) + a-z (26) = 62 characters.
 * 7 characters can represent 62^7 = ~3.5 trillion unique values.
 */
@Component
public class Base62Encoder {

    private static final String BASE62_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int BASE = 62;
    private static final int CODE_LENGTH = 7;

    /**
     * Encode a positive long value into a 7-character Base62 string.
     *
     * @param value the positive long value to encode (e.g., a snowflake ID)
     * @return a zero-padded 7-character Base62 string
     */
    public String encode(long value) {
        if (value < 0) {
            throw new IllegalArgumentException("Value must be non-negative: " + value);
        }

        // Build from least significant to most
        char[] chars = new char[CODE_LENGTH];
        for (int i = CODE_LENGTH - 1; i >= 0; i--) {
            chars[i] = BASE62_CHARS.charAt((int) (value % BASE));
            value /= BASE;
        }
        // If value is 0, the entire array becomes '0' characters, which is the correct encoding for 0.

        return new String(chars);
    }

    /**
     * Decode a Base62 string back into a long value.
     *
     * @param str the Base62 string (up to 7 characters)
     * @return the decoded long value
     */
    public long decode(String str) {
        if (str == null || str.isEmpty()) {
            throw new IllegalArgumentException("Input string must not be empty");
        }
        if (str.length() > CODE_LENGTH) {
            throw new IllegalArgumentException(
                    "Input string length must not exceed " + CODE_LENGTH + ", got " + str.length());
        }

        long result = 0;
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            int digit = BASE62_CHARS.indexOf(c);
            if (digit < 0) {
                throw new IllegalArgumentException("Invalid character '" + c + "' in Base62 string");
            }
            result = result * BASE + digit;
        }
        return result;
    }
}
