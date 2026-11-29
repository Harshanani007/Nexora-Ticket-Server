package com.nexora.ticketing.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class Hashing {
    private Hashing() {}

    public static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available in this Java runtime.", ex);
        }
    }

    public static boolean constantTimeEqualsHex(String leftHex, String rightHex) {
        if (leftHex == null || rightHex == null) return false;
        try {
            byte[] left = HexFormat.of().parseHex(leftHex);
            byte[] right = HexFormat.of().parseHex(rightHex);
            return MessageDigest.isEqual(left, right);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
