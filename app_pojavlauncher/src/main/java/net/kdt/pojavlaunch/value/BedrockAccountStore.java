
package net.kdt.pojavlaunch.value;

import android.util.AtomicFile;

import com.google.gson.JsonSyntaxException;

import net.kdt.pojavlaunch.Tools;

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
 * Bedrock accounts are saved inside:
 *     app-private-data/bedrock_accounts/
 *
 * This prevents the existing Java account spinner from loading them.
 */
public final class BedrockAccountStore {

    private static final String DIRECTORY_NAME = "bedrock_accounts";
    private static final String FILE_EXTENSION = ".json";

    private BedrockAccountStore() {
        // Utility class. Do not instantiate.
    }

    /**
     * Returns the separate Bedrock account directory.
     */
    private static File getAccountDirectory() {
        if (Tools.DIR_DATA == null || Tools.DIR_DATA.isEmpty()) {
            throw new IllegalStateException(
                    "PojavLauncher storage has not been initialized"
            );
        }

        return new File(Tools.DIR_DATA, DIRECTORY_NAME);
    }

    /**
     * Creates the Bedrock account directory if necessary.
     */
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

    /**
     * Generates a safe filename using the Xbox XUID.
     *
     * XUID is used instead of the username because usernames
     * can change and are not guaranteed to be unique.
     */
    private static String getAccountFileName(String xuid) {
        if (xuid == null || xuid.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Xbox XUID is required"
            );
        }

        String safeXuid = xuid.trim();

        if (!safeXuid.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException(
                    "Xbox XUID contains invalid characters"
            );
        }

        return safeXuid + FILE_EXTENSION;
    }

    /**
     * Saves an authenticated Bedrock account.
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

        AtomicFile atomicFile = new AtomicFile(accountFile);

        FileOutputStream outputStream = null;

        try {
            outputStream = atomicFile.startWrite();

            String json = Tools.GLOBAL_GSON.toJson(account);

            outputStream.write(
                    json.getBytes(StandardCharsets.UTF_8)
            );

            atomicFile.finishWrite(outputStream);

        } catch (IOException | RuntimeException exception) {

            if (outputStream != null) {
                atomicFile.failWrite(outputStream);
            }

            throw exception;
        }
    }

    /**
     * Loads one Bedrock account using its Xbox XUID.
     */
    public static synchronized BedrockAccount load(
            String xuid
    ) throws IOException {

        String fileName = getAccountFileName(xuid);

        File accountFile = new File(
                getAccountDirectory(),
                fileName
        );

        if (!accountFile.isFile()) {
            return null;
        }

        AtomicFile atomicFile = new AtomicFile(accountFile);

        try (FileInputStream inputStream = atomicFile.openRead()) {

            byte[] data = new byte[inputStream.available()];

            int offset = 0;

            while (offset < data.length) {
                int count = inputStream.read(
                        data,
                        offset,
                        data.length - offset
                );

                if (count == -1) {
                    break;
                }

                offset += count;
            }

            String json = new String(
                    data,
                    0,
                    offset,
                    StandardCharsets.UTF_8
            );

            BedrockAccount account =
                    BedrockAccount.fromJson(json);

            if (!"BEDROCK".equals(account.accountType)) {
                throw new IOException(
                        "Stored account has an invalid account type"
                );
            }

            if (!xuid.equals(account.xuid)) {
                throw new IOException(
                        "Stored account XUID does not match its filename"
                );
            }

            return account;

        } catch (JsonSyntaxException exception) {
            throw new IOException(
                    "Stored Bedrock account data is invalid",
                    exception
            );
        }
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
                // Skip invalid account files.
                // Never log account tokens or credentials.
            }
        }

        return accounts;
    }

    /**
     * Deletes a saved Bedrock account using its Xbox XUID.
     *
     * Does not affect Java Edition accounts.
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
     * Checks whether a Bedrock account is already saved.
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
