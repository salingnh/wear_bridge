package vn.nam.wearbridge;

import android.app.Person;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** The key and URI a source gives a sender, kept only as digests. */
record SenderId(String key, String uri) {
    static SenderId from(Person person) {
        return person == null ? new SenderId(null, null)
                : new SenderId(identity(person.getKey()), identity(person.getUri()));
    }

    private static String identity(String value) {
        return value == null || value.trim().isEmpty() ? null : digest(value);
    }

    boolean distinctFrom(SenderId other) {
        if (key != null && other.key != null) return !key.equals(other.key);
        return uri != null && other.uri != null && !uri.equals(other.uri);
    }

    boolean hasIdentity() { return key != null || uri != null; }

    /** Lets private text be compared without keeping it in memory. */
    static String digest(String value) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
