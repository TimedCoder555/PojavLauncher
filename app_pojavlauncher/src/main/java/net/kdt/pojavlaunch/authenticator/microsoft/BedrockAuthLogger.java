
package net.kdt.pojavlaunch.authenticator.microsoft;

import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Safe diagnostic logger for Bedrock/Xbox authentication.
 *
 * Never logs OAuth codes, access tokens, refresh tokens,
 * XUIDs, gamertags, or raw server responses.
 */
public final class BedrockAuthLogger {

    private static final String FILE_NAME = "bedrock_auth.log";

    private BedrockAuthLogger() {
    }

    public static File getLogFile() {
        return new File(Tools.DIR_DATA, FILE_NAME);
    }

    public static synchronized void begin() {
        write("=== Bedrock authentication started ===\n", false);
    }

    public static synchronized void step(String stage) {
        write("STAGE: " + safeStage(stage) + "\n", true);
    }

    public static synchronized void success() {
        write("RESULT: SUCCESS\n", true);
    }

    /**
     * Records an HTTP status code only.
     */
    public static synchronized void httpStatus(int statusCode) {
        if (statusCode < 100 || statusCode > 599) {
            return;
        }

        write("HTTP_STATUS: " + statusCode + "\n", true);
    }

    /**
     * Records the numeric Xbox XErr code only.
     */
    public static synchronized void xboxError(long xerr) {
        if (xerr < 0) {
            return;
        }

        write("XBOX_XERR: " + xerr + "\n", true);
    }

    public static synchronized void failure(
            String stage,
            Throwable error
    ) {
        StringBuilder message = new StringBuilder();

        message.append("RESULT: FAILED\n");
        message.append("FAILED_STAGE: ")
                .append(safeStage(stage))
                .append('\n');

        Throwable current = error;
        int depth = 0;

        while (current != null && depth < 5) {
            message.append("EXCEPTION_")
                    .append(depth)
                    .append(": ")
                    .append(current.getClass().getName())
                    .append('\n');

            current = current.getCause();
            depth++;
        }

        write(message.toString(), true);
    }

    private static String safeStage(String stage) {
        if (stage == null) {
            return "Unknown";
        }

        return stage
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    private static void write(String text, boolean append) {
        try {
            File file = getLogFile();
            File parent = file.getParentFile();

            if (parent != null
                    && !parent.exists()
                    && !parent.mkdirs()) {
                return;
            }

            try (FileOutputStream output =
                         new FileOutputStream(file, append)) {

                output.write(
                        text.getBytes(StandardCharsets.UTF_8)
                );

                output.flush();
            }

        } catch (Exception ignored) {
            // Logging must never interrupt authentication.
        }
    }
}
