package com.peerstack.identity;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class AccountLinks {
    private final SecretKeySpec key;

    AccountLinks(@Value("${peerstack.jwt-secret}") String secret) {
        key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    String token(UUID deliveryId) {
        try {
            Mac mac = Mac.getInstance(key.getAlgorithm());
            mac.init(key);
            // Keep this input separate from any other use of the application signing key.
            byte[] input = ("peerstack-account-link-v1:" + deliveryId).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(mac.doFinal(input));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Unable to create an account link", error);
        }
    }

    static String digest(String token) {
        try {
            byte[] input = token.getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Unable to hash an account link", error);
        }
    }
}
