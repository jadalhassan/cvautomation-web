package com.cvautomation.web.security;

import java.nio.charset.StandardCharsets;

public final class ConstantTimeComparison {

    private ConstantTimeComparison() {
    }

    public static boolean equals(byte[] actual, byte[] expected) {
        if (actual.length != expected.length) {
            return false;
        }
        int result = 0;
        for (int index = 0; index < actual.length; index++) {
            result |= actual[index] ^ expected[index];
        }
        return result == 0;
    }

    public static boolean equals(String actual, String expected) {
        return equals(
                actual.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }
}
