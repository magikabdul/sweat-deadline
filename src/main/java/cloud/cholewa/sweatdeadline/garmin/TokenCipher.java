package cloud.cholewa.sweatdeadline.garmin;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM encryption of the stored Garmin tokens. The stored payload is the 12-byte nonce followed by the
 * ciphertext with its 128-bit tag. Without a valid key the application still starts; Garmin is then reported as
 * {@link GarminFailure#NOT_CONFIGURED}.
 */
@Slf4j
@Component
public class TokenCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;
    private static final byte[] ASSOCIATED_DATA = "sweat-deadline:garmin_token:v1".getBytes(StandardCharsets.UTF_8);

    private final SecretKey key;
    private final String problem;
    private final SecureRandom random = new SecureRandom();

    public TokenCipher(GarminProperties properties) {
        String encoded = properties.tokenEncryptionKey();
        SecretKey parsed = null;
        String issue = null;
        if (encoded == null || encoded.isBlank()) {
            issue = "GARMIN_TOKEN_ENCRYPTION_KEY is not set";
        } else {
            try {
                byte[] bytes = Base64.getDecoder().decode(encoded.trim());
                if (bytes.length == KEY_BYTES) {
                    parsed = new SecretKeySpec(bytes, "AES");
                } else {
                    issue = "GARMIN_TOKEN_ENCRYPTION_KEY must be base64 of 32 bytes, got " + bytes.length;
                }
                Arrays.fill(bytes, (byte) 0);
            } catch (IllegalArgumentException e) {
                issue = "GARMIN_TOKEN_ENCRYPTION_KEY is not valid base64";
            }
        }
        this.key = parsed;
        this.problem = issue;
        if (issue != null) {
            log.warn("Garmin is disabled: {}", issue);
        }
    }

    public boolean isConfigured() {
        return key != null;
    }

    /**
     * Why the cipher cannot be used, or {@code null} when it can.
     */
    public String problem() {
        return problem;
    }

    public byte[] encrypt(String plaintext) {
        requireKey();
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(ASSOCIATED_DATA);
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(NONCE_BYTES + ciphertext.length).put(nonce).put(ciphertext).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption of the Garmin tokens failed", e);
        }
    }

    /**
     * @throws GarminException {@link GarminFailure#LOGIN_REQUIRED} when the payload does not decrypt with this key
     */
    public String decrypt(byte[] payload) {
        requireKey();
        if (payload == null || payload.length <= NONCE_BYTES) {
            throw new GarminException(GarminFailure.LOGIN_REQUIRED, "Stored Garmin tokens are damaged");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, payload, 0, NONCE_BYTES));
            cipher.updateAAD(ASSOCIATED_DATA);
            byte[] plaintext = cipher.doFinal(payload, NONCE_BYTES, payload.length - NONCE_BYTES);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new GarminException(GarminFailure.LOGIN_REQUIRED,
                "Stored Garmin tokens do not decrypt with the current GARMIN_TOKEN_ENCRYPTION_KEY");
        }
    }

    private void requireKey() {
        if (key == null) {
            throw new GarminException(GarminFailure.NOT_CONFIGURED, problem);
        }
    }
}
