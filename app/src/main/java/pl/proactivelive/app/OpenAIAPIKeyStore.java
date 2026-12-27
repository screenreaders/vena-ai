package pl.proactivelive.app;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores only the OpenAI credential, encrypted with a dedicated Android Keystore key. */
final class OpenAIAPIKeyStore {
    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "pl.proactivelive.app.openai.api-key.v1";
    private static final String PREFERENCES = "openai_secure_credentials";
    private static final String VALUE = "api_key_ciphertext";
    private static final String IV = "api_key_iv";
    private final android.content.SharedPreferences preferences;
    private final KeyStore keyStore;

    OpenAIAPIKeyStore(android.content.Context context) throws GeneralSecurityException {
        preferences = context.getApplicationContext().getSharedPreferences(PREFERENCES, android.content.Context.MODE_PRIVATE);
        keyStore = KeyStore.getInstance(STORE);
        try { keyStore.load(null); }
        catch (IOException error) { throw new GeneralSecurityException("Could not load Android Keystore", error); }
    }

    synchronized boolean hasKey() {
        return preferences.contains(VALUE) && preferences.contains(IV);
    }

    synchronized void save(String value) throws GeneralSecurityException, IOException {
        String key = normalize(value);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] encrypted = cipher.doFinal(key.getBytes(StandardCharsets.UTF_8));
        boolean stored = preferences.edit().putString(VALUE, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(IV, Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)).commit();
        Arrays.fill(encrypted, (byte) 0);
        if (!stored) throw new IOException("Could not save OpenAI API key");
    }

    synchronized String read() throws GeneralSecurityException {
        String encoded = preferences.getString(VALUE, null), encodedIv = preferences.getString(IV, null);
        if (encoded == null && encodedIv == null) return null;
        if (encoded == null || encodedIv == null) throw new GeneralSecurityException("Incomplete OpenAI credential");
        try {
            byte[] encrypted = Base64.decode(encoded, Base64.NO_WRAP), iv = Base64.decode(encodedIv, Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
            byte[] plaintext = cipher.doFinal(encrypted);
            try { return normalize(new String(plaintext, StandardCharsets.UTF_8)); }
            finally { Arrays.fill(plaintext, (byte) 0); Arrays.fill(encrypted, (byte) 0); Arrays.fill(iv, (byte) 0); }
        } catch (IllegalArgumentException error) { throw new GeneralSecurityException("Invalid OpenAI credential storage", error); }
    }

    synchronized void clear() throws GeneralSecurityException, IOException {
        if (!preferences.edit().remove(VALUE).remove(IV).commit()) throw new IOException("Could not clear OpenAI API key");
        if (keyStore.containsAlias(ALIAS)) keyStore.deleteEntry(ALIAS);
    }

    private SecretKey getOrCreateKey() throws GeneralSecurityException {
        if (keyStore.containsAlias(ALIAS)) return (SecretKey) keyStore.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }

    static String normalize(String value) {
        if (value == null || value.isEmpty()
                || value.codePoints().anyMatch(codePoint ->
                        Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint))) {
            throw new IllegalArgumentException("OpenAI API key must be nonempty and contain no whitespace");
        }
        return value;
    }
}
