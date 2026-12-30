
package net.kdt.pojavlaunch.value;

import android.util.AtomicFile;

import com.google.gson.JsonSyntaxException;

import net.kdt.pojavlaunch.Tools;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores Bedrock/Xbox accounts separately from Java Edition accounts.
 *
 * Account files are encrypted using BedrockAccountCrypto.
 * Older plaintext account files are migrated after successful validation.
 */
public final class BedrockAccountStore {

    private static final String DIRECTORY_NAME = "bedrock_accounts";
    private static final String FILE_EXTENSION = ".json";

    private BedrockAccountStore() {
        // Utility class.
    }

    private static File getAccountDirectory() {
        if (Tools.DIR_DATA == null || Tools.DIR_DATA.isEmpty()) {
            throw new IllegalStateException(
                    "PojavLauncher storage has not been initialized"
            );
        }

        return new File(Tools.DIR_DATA, DIRECTORY_NAME);
    }

    private static void ensureAccountDirectory() throws IOException {
        File directory = getAccountDirectory();

        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException(
                    "Could not create Bedrock account directory"
            );
        }

        if (!directory.isDirectory()) {
            throw new IOException(
                    "Bedrock account storage path is not a directory"
            );
        }
    }

    private static String getAccountFileName(String xuid) {
        if (!BedrockAccount.isValidXuid(xuid)) {
            throw new IllegalArgumentException(
                    "A valid numeric Xbox XUID is required"
            );
        }

        return xuid.trim() + FILE_EXTENSION;
    }

    private static byte[] readFully(FileInputStream inputStream)
            throws IOException {

        ByteArrayOutputStream outputStream =
                new ByteArrayOutputStream();

        byte[] buffer = new byte[4096];
        int count;

        while ((count = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, count);
        }

        return outputStream.toByteArray();
    }

    /**
     * Writes data atomically so an interrupted write does not
     * replace a valid account with a partially written file.
     */
    private static void writeAtomically(
            File accountFile,
            String content
    ) throws IOException {

        AtomicFile atomicFile = new AtomicFile(accountFile);
        FileOutputStream outputStream = null;

        try {
            outputStream = atomicFile.startWrite();

            outputStream.write(
                    content.getBytes(StandardCharsets.UTF_8)
            );

            atomicFile.finishWrite(outputStream);
            outputStream = null;

        } catch (IOException | RuntimeException exception) {

            if (outputStream != null) {
                atomicFile.failWrite(outputStream);
            }

            throw exception;
        }
    }

    /**
     * Validates an account before it is accepted by the store.
     */
    private static void validateAccount(
            BedrockAccount account,
            String expectedXuid
    ) throws IOException {

        if (account == null) {
            throw new IOException(
                    "Stored Bedrock account is empty"
            );
        }

        if (!"BEDROCK".equals(account.accountType)) {
            throw new IOException(
                    "Stored account has an invalid account type"
            );
        }

        if (!expectedXuid.equals(account.xuid)) {
            throw new IOException(
                    "Stored account XUID does not match its filename"
            );
        }

        if (!account.hasValidXboxIdentity()) {
            throw new IOException(
                    "Stored account does not contain a valid Xbox identity"
            );
        }
    }

    /**
     * Saves an authenticated Xbox account in encrypted form.
     *
     * Java Edition account storage is not modified.
     */
    public static synchronized void save(
            BedrockAccount account
    ) throws IOException {

        if (account == null) {
            throw new IllegalArgumentException(
                    "Bedrock account cannot be null"
            );
        }

        if (!"BEDROCK".equals(account.accountType)) {
            throw new IllegalArgumentException(
                    "Invalid account type"
            );
        }

        if (!account.hasValidXboxIdentity()) {
            throw new IllegalArgumentException(
                    "Account does not have a valid Xbox identity"
            );
        }

        ensureAccountDirectory();

        String fileName = getAccountFileName(account.xuid);

        File accountFile = new File(
                getAccountDirectory(),
                fileName
        );

        String encryptedData = BedrockAccountCrypto.encrypt(
                account.toJson()
        );

        writeAtomically(accountFile, encryptedData);
    }

    /**
     * Loads one account.
     *
     * If the file contains legacy plaintext JSON, it is migrated
     * to encrypted storage after successful validation.
     */
    public static synchronized BedrockAccount load(
            String xuid
    ) throws IOException {

        String normalizedXuid = xuid == null ? "" : xuid.trim();
        String fileName = getAccountFileName(normalizedXuid);

        File accountFile = new File(
                getAccountDirectory(),
                fileName
        );

        if (!accountFile.isFile()) {
            return null;
        }

        String storedData;

        AtomicFile atomicFile = new AtomicFile(accountFile);

        try (FileInputStream inputStream = atomicFile.openRead()) {

            byte[] data = readFully(inputStream);

            storedData = new String(
                    data,
                    StandardCharsets.UTF_8
            );
        }

        final String accountJson;
        final boolean wasEncrypted =
                BedrockAccountCrypto.isEncrypted(storedData);

        if (wasEncrypted) {
            accountJson = BedrockAccountCrypto.decrypt(storedData);
        } else {
            // Legacy plaintext account. Validate before migration.
            accountJson = storedData;
        }

        final BedrockAccount account;

        try {
            account = BedrockAccount.fromJson(accountJson);
        } catch (JsonSyntaxException exception) {
            throw new IOException(
                    "Stored Bedrock account data is invalid",
                    exception
            );
        }

        validateAccount(account, normalizedXuid);

        /*
         * Migrate only after successful decryption/parsing/validation.
         * If encryption or writing fails, the original file remains
         * recoverable through AtomicFile.
         */
        if (!wasEncrypted) {
            String encryptedData = BedrockAccountCrypto.encrypt(
                    account.toJson()
            );

            writeAtomically(accountFile, encryptedData);
        }

        return account;
    }

    /**
     * Loads all saved Bedrock accounts.
     */
    public static synchronized List<BedrockAccount> loadAll()
            throws IOException {

        ensureAccountDirectory();

        List<BedrockAccount> accounts = new ArrayList<>();

        File[] files = getAccountDirectory().listFiles(
                file -> file.isFile()
                        && file.getName().endsWith(FILE_EXTENSION)
        );

        if (files == null) {
            return accounts;
        }

        for (File file : files) {

            String fileName = file.getName();

            String xuid = fileName.substring(
                    0,
                    fileName.length() - FILE_EXTENSION.length()
            );

            try {
                BedrockAccount account = load(xuid);

                if (account != null) {
                    accounts.add(account);
                }

            } catch (IOException | IllegalArgumentException exception) {
                /*
                 * Skip invalid or undecryptable files.
                 * Never log tokens or account credentials.
                 */
            }
        }

        return accounts;
    }

    /**
     * Deletes a saved Bedrock account using its Xbox XUID.
     */
    public static synchronized boolean delete(
            String xuid
    ) throws IOException {

        String fileName = getAccountFileName(xuid);

        File accountFile = new File(
                getAccountDirectory(),
                fileName
        );

        if (!accountFile.exists()) {
            return false;
        }

        AtomicFile atomicFile = new AtomicFile(accountFile);
        atomicFile.delete();

        return !accountFile.exists();
    }

    /**
     * Checks whether a Bedrock account file exists.
     */
    public static synchronized boolean exists(
            String xuid
    ) throws IOException {

        String fileName = getAccountFileName(xuid);

        File accountFile = new File(
                getAccountDirectory(),
                fileName
        );

        return accountFile.isFile();
    }
}
