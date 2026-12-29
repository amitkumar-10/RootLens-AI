package com.rootlens.backend.security;

import com.rootlens.backend.integration.enums.IntegrationType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Service
public class EncryptionService {

    private static final String ALGORITHM = "AES";

    private static final String TRANSFORMATION =
            "AES/GCM/NoPadding";

    private static final int IV_LENGTH = 12;

    private static final int TAG_LENGTH = 128;

    private static final int KEY_LENGTH = 32;

    private static final String VERSION = "v1";

    private final SecretKey secretKey;

    private final SecureRandom secureRandom =
            new SecureRandom();

    // Initialize encryption key
    public EncryptionService(
            @Value("${app.encryption.key}") String encodedKey) {

        byte[] decodedKey;

        try {
            decodedKey = Base64.getDecoder().decode(encodedKey);

        } catch (IllegalArgumentException ex) {

            throw new IllegalStateException(
                    "Encryption key must be valid Base64",
                    ex
            );
        }

        if (decodedKey.length != KEY_LENGTH) {

            throw new IllegalStateException(
                    "Encryption key must be exactly 256 bits"
            );
        }

        this.secretKey = new SecretKeySpec(
                decodedKey,
                ALGORITHM
        );
    }

    // Encrypt integration credentials
    public String encrypt(
            String plainText,
            UUID projectId,
            IntegrationType type) {

        if (plainText == null || plainText.isBlank()) {

            throw new IllegalArgumentException(
                    "Credentials cannot be empty"
            );
        }

        try {

            // Generate random initialization vector
            byte[] iv = new byte[IV_LENGTH];

            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(
                    TRANSFORMATION
            );

            GCMParameterSpec parameterSpec =
                    new GCMParameterSpec(TAG_LENGTH, iv);

            cipher.init(
                    Cipher.ENCRYPT_MODE,
                    secretKey,
                    parameterSpec
            );

            // Bind credentials to project and provider
            cipher.updateAAD(
                    buildAdditionalData(projectId, type)
            );

            byte[] encryptedData = cipher.doFinal(
                    plainText.getBytes(StandardCharsets.UTF_8)
            );

            // Combine IV and encrypted data
            ByteBuffer buffer = ByteBuffer.allocate(
                    iv.length + encryptedData.length
            );

            buffer.put(iv);
            buffer.put(encryptedData);

            return VERSION + ":" +
                    Base64.getEncoder()
                            .encodeToString(buffer.array());

        } catch (GeneralSecurityException ex) {

            throw new IllegalStateException(
                    "Credential encryption failed",
                    ex
            );
        }
    }

    // Decrypt integration credentials
    public String decrypt(
            String encryptedText,
            UUID projectId,
            IntegrationType type) {

        if (encryptedText == null ||
                !encryptedText.startsWith(VERSION + ":")) {

            throw new IllegalArgumentException(
                    "Invalid encrypted credential format"
            );
        }

        try {

            String encodedData =
                    encryptedText.substring(VERSION.length() + 1);

            byte[] combinedData = Base64.getDecoder()
                    .decode(encodedData);

            if (combinedData.length < IV_LENGTH + TAG_LENGTH / 8) {

                throw new IllegalArgumentException(
                        "Invalid encrypted credential length"
                );
            }

            ByteBuffer buffer = ByteBuffer.wrap(combinedData);

            // Extract initialization vector
            byte[] iv = new byte[IV_LENGTH];
            buffer.get(iv);

            // Extract encrypted credentials
            byte[] encryptedData =
                    new byte[buffer.remaining()];

            buffer.get(encryptedData);

            Cipher cipher = Cipher.getInstance(
                    TRANSFORMATION
            );

            GCMParameterSpec parameterSpec =
                    new GCMParameterSpec(TAG_LENGTH, iv);

            cipher.init(
                    Cipher.DECRYPT_MODE,
                    secretKey,
                    parameterSpec
            );

            cipher.updateAAD(
                    buildAdditionalData(projectId, type)
            );

            byte[] decryptedData =
                    cipher.doFinal(encryptedData);

            return new String(
                    decryptedData,
                    StandardCharsets.UTF_8
            );

        } catch (GeneralSecurityException |
                 IllegalArgumentException ex) {

            throw new IllegalStateException(
                    "Credential decryption failed",
                    ex
            );
        }
    }

    // Additional Authenticated Data
    private byte[] buildAdditionalData(
            UUID projectId,
            IntegrationType type) {

        if (projectId == null || type == null) {

            throw new IllegalArgumentException(
                    "Project ID and integration type are required"
            );
        }

        String data = VERSION + ":"
                + projectId + ":"
                + type.name();

        return data.getBytes(StandardCharsets.UTF_8);
    }
}