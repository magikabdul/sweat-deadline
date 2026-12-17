package cloud.cholewa.sweatdeadline.support;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Test-only AES-256 keys, built from readable 32-character phrases at run time so that no key-shaped literal sits in
 * the sources. They protect nothing and are never used outside tests.
 */
public final class TestKeys {

    /** Key of the test application. */
    public static final String ENCRYPTION_KEY = key("test-key-test-key-test-key-00000");
    /** A second key, standing for a wrong or rotated {@code GARMIN_TOKEN_ENCRYPTION_KEY}. */
    public static final String OTHER_KEY = key("other-key-other-key-other-key-00");

    private TestKeys() {
    }

    private static String key(String phrase) {
        byte[] bytes = phrase.getBytes(StandardCharsets.US_ASCII);
        if (bytes.length != 32) {
            throw new IllegalArgumentException("A test key phrase must be 32 characters long");
        }
        return Base64.getEncoder().encodeToString(bytes);
    }
}
