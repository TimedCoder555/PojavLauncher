package net.kdt.pojavlaunch.value;

import android.app.Application;
import android.security.KeyPairGeneratorSpec;
import android.util.Base64;

import net.kdt.pojavlaunch.lifecycle.ContextExecutor;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.util.Calendar;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.security.auth.x500.X500Principal;

/**
 * Encrypts Bedrock account data before it is written to storage.
 *
 * AES-GCM encrypts the account JSON.
 * An RSA key stored in Android Keystore protects the AES key.
 *
 * Never log plaintext account data, tokens, or encryption keys.
 */
public final class BedrockAccountCrypto {

    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String KEY_ALIAS =
            "pojav_bedrock_account_encryption";

    private static final String ENVELOPE_FORMAT =
            "POJAV_BEDROCK_ENCRYPTED_V1";

    private static final String RSA_TRANSFORMATION =
            "RSA/ECB/PKCS1Padding";

    private static final String AES_TRANSFORMATION =
            "AES/GCM/NoPadding";

    private static final int AES_KEY_SIZE = 256;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int GCM_IV_LENGTH_BYTES = 12;

    private BedrockAccountCrypto() {
        // Utility class.
    }

    /**
     * Encrypts plaintext account JSON into a versioned envelope.
     */
    public static synchronized String encrypt(String plaintext)
            throws IOException {

        if (plaintext == null || plaintext.isEmpty()) {
            throw new IOException("Cannot encrypt empty account data");
        }

        try {
            byte[] aesKeyBytes = new byte[AES_KEY_SIZE / 8];
            SecureRandom secureRandom = new SecureRandom();
            secureRandom.nextBytes(aesKeyBytes);

            SecretKey aesKey = new SecretKeySpec(
                    aesKeyBytes,
                    "AES"
            );

            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher aesCipher = Cipher.getInstance(AES_TRANSFORMATION);
            aesCipher.init(
                    Cipher.ENCRYPT_MODE,
                    aesKey,
                    new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            );

            byte[] ciphertext = aesCipher.doFinal(
                    plaintext.getBytes(StandardCharsets.UTF_8)
            );

            Cipher rsaCipher = Cipher.getInstance(RSA_TRANSFORMATION);
            rsaCipher.init(
                    Cipher.ENCRYPT_MODE,
                    getPublicKey()
            );

            byte[] wrappedKey = rsaCipher.doFinal(aesKeyBytes);

            JSONObject envelope = new JSONObject();
            envelope.put("format", ENVELOPE_FORMAT);
            envelope.put(
                    "wrappedKey",
                    Base64.encodeToString(wrappedKey, Base64.NO_WRAP)
            );
            envelope.put(
                    "iv",
                    Base64.encodeToString(iv, Base64.NO_WRAP)
            );
            envelope.put(
                    "ciphertext",
                    Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            );

            return envelope.toString();

        } catch (GeneralSecurityException | JSONException exception) {
            throw new IOException(
                    "Could not encrypt Bedrock account data",
                    exception
            );
        }
    }

    /**
     * Decrypts a previously encrypted account envelope.
     *
     * This method deliberately does not fall back to plaintext.
     */
    public static synchronized String decrypt(String encrypted)
            throws IOException {

        if (encrypted == null || encrypted.isEmpty()) {
            throw new IOException("Encrypted account data is empty");
        }

        try {
            JSONObject envelope = new JSONObject(encrypted);

            if (!ENVELOPE_FORMAT.equals(
                    envelope.optString("format", "")
            )) {
                throw new IOException(
                        "Unsupported Bedrock encryption format"
                );
            }

            byte[] wrappedKey = Base64.decode(
                    envelope.getString("wrappedKey"),
                    Base64.NO_WRAP
            );

            byte[] iv = Base64.decode(
                    envelope.getString("iv"),
                    Base64.NO_WRAP
            );

            byte[] ciphertext = Base64.decode(
                    envelope.getString("ciphertext"),
                    Base64.NO_WRAP
            );

            if (iv.length != GCM_IV_LENGTH_BYTES) {
                throw new IOException(
                        "Invalid encrypted account IV"
                );
            }

            Cipher rsaCipher = Cipher.getInstance(RSA_TRANSFORMATION);
            rsaCipher.init(
                    Cipher.DECRYPT_MODE,
                    getPrivateKey()
            );

            byte[] aesKeyBytes = rsaCipher.doFinal(wrappedKey);

            if (aesKeyBytes.length != AES_KEY_SIZE / 8) {
                throw new IOException(
                        "Invalid encrypted account key"
                );
            }

            SecretKey aesKey = new SecretKeySpec(
                    aesKeyBytes,
                    "AES"
            );

            Cipher aesCipher = Cipher.getInstance(AES_TRANSFORMATION);
            aesCipher.init(
                    Cipher.DECRYPT_MODE,
                    aesKey,
                    new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            );

            byte[] plaintext = aesCipher.doFinal(ciphertext);

            return new String(
                    plaintext,
                    StandardCharsets.UTF_8
            );

        } catch (GeneralSecurityException | JSONException
                 | IllegalArgumentException exception) {

            throw new IOException(
                    "Could not decrypt Bedrock account data",
                    exception
            );
        }
    }

    /**
     * Checks whether stored JSON is one of our encrypted envelopes.
     */
    public static boolean isEncrypted(String storedData) {
        if (storedData == null || storedData.isEmpty()) {
            return false;
        }

        try {
            JSONObject object = new JSONObject(storedData);

            return ENVELOPE_FORMAT.equals(
                    object.optString("format", "")
            );

        } catch (JSONException exception) {
            return false;
        }
    }

    /**
     * Returns the RSA public key, creating the Keystore key pair if needed.
     */
    private static java.security.PublicKey getPublicKey()
            throws GeneralSecurityException, IOException {

        KeyStore keyStore = loadKeyStore();

        if (!keyStore.containsAlias(KEY_ALIAS)) {
            generateKeyPair();
            keyStore = loadKeyStore();
        }

        Certificate certificate = keyStore.getCertificate(KEY_ALIAS);

        if (certificate == null) {
            throw new GeneralSecurityException(
                    "Bedrock encryption certificate is unavailable"
            );
        }

        return certificate.getPublicKey();
    }

    /**
     * Returns the RSA private key from Android Keystore.
     */
    private static java.security.PrivateKey getPrivateKey()
            throws GeneralSecurityException, IOException {

        KeyStore keyStore = loadKeyStore();

        java.security.Key key = keyStore.getKey(KEY_ALIAS, null);

        if (!(key instanceof java.security.PrivateKey)) {
            throw new GeneralSecurityException(
                    "Bedrock encryption private key is unavailable"
            );
        }

        return (java.security.PrivateKey) key;
    }

    /**
     * Loads the Android Keystore.
     */
    private static KeyStore loadKeyStore()
            throws GeneralSecurityException, IOException {

        KeyStore keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER);
        keyStore.load(null);

        return keyStore;
    }

    /**
     * Generates an RSA key pair protected by Android Keystore.
     *
     * KeyPairGeneratorSpec is used for compatibility with API 21 and 22.
     */
    private static void generateKeyPair()
            throws GeneralSecurityException, IOException {

        Application application = ContextExecutor.getApplication();

        if (application == null) {
            throw new IOException(
                    "Application context is not available for encryption"
            );
        }

        Calendar start = Calendar.getInstance();
        Calendar end = Calendar.getInstance();
        end.add(Calendar.YEAR, 30);

        KeyPairGeneratorSpec spec =
                new KeyPairGeneratorSpec.Builder(application)
                        .setAlias(KEY_ALIAS)
                        .setSubject(new X500Principal(
                                "CN=Pojav Bedrock Account Encryption"
                        ))
                        .setSerialNumber(BigInteger.ONE)
                        .setStartDate(start.getTime())
                        .setEndDate(end.getTime())
                        .build();

        KeyPairGenerator generator = KeyPairGenerator.getInstance(
                "RSA",
                KEYSTORE_PROVIDER
        );

        generator.initialize(spec);
        generator.generateKeyPair();
    }
}
