package com.opspilot.investigation.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Component
public class ProviderCredentials {
    private static final int NONCE_LENGTH = 12;
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    public ProviderCredentials(@Value("${opspilot.ai.encryption-key:}") String encoded) {
        if (encoded.isEmpty()) {
            key = null;
            return;
        }
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (bytes.length != 32) {
            throw new IllegalArgumentException("AI encryption key must contain 32 bytes");
        }
        key = new SecretKeySpec(bytes, "AES");
    }

    public byte[] seal(UUID project, String model, String secret) {
        byte[] nonce = new byte[NONCE_LENGTH];
        random.nextBytes(nonce);
        byte[] ciphertext = crypt(Cipher.ENCRYPT_MODE, project, model, nonce,
                secret.getBytes(StandardCharsets.UTF_8));
        return ByteBuffer.allocate(nonce.length + ciphertext.length).put(nonce).put(ciphertext).array();
    }

    public String open(UUID project, String model, byte[] stored) {
        if (stored.length <= NONCE_LENGTH + 16) {
            throw unavailable();
        }
        var input = ByteBuffer.wrap(stored);
        byte[] nonce = new byte[NONCE_LENGTH];
        input.get(nonce);
        byte[] ciphertext = new byte[input.remaining()];
        input.get(ciphertext);
        return new String(crypt(Cipher.DECRYPT_MODE, project, model, nonce, ciphertext), StandardCharsets.UTF_8);
    }

    private byte[] crypt(int mode, UUID project, String model, byte[] nonce, byte[] input) {
        if (key == null) {
            throw unavailable();
        }
        try {
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(128, nonce));
            cipher.updateAAD(("opspilot:v1:" + project + ":OPENAI:" + model).getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException failure) {
            throw unavailable();
        }
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "AI credential unavailable");
    }
}
