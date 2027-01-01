package net.kdt.pojavlaunch.authenticator.microsoft;

import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Minimal diagnostic log for the separate Bedrock/Xbox authentication flow.
 * Never writes OAuth codes, access tokens, refresh tokens, XUIDs, or gamertags.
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

    public static synchronized void failure(String stage, Throwable error) {
        StringBuilder message = new StringBuilder();
        message.append("RESULT: FAILED\n");
        message.append("FAILED_STAGE: ").append(safeStage(stage)).append('\n');

        Throwable current = error;
        int depth = 0;
        while (current != null && depth < 5) {
            // Exception messages are intentionally omitted because HTTP/server
            // errors can sometimes contain sensitive response data.
            message.append("EXCEPTION_").append(depth)
                    .append(": ").append(current.getClass().getName()).append('\n');
            current = current.getCause();
            depth++;
        }
        write(message.toString(), true);
    }

    private static String safeStage(String stage) {
        if (stage == null) return "Unknown";
        return stage.replace('\n', ' ').replace('\r', ' ');
    }

    private static void write(String text, boolean append) {
        try {
            File file = getLogFile();
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return;
            }
            try (FileOutputStream output = new FileOutputStream(file, append)) {
                output.write(text.getBytes(StandardCharsets.UTF_8));
                output.flush();
            }
        } catch (Exception ignored) {
            // Diagnostics must never interrupt authentication.
        }
    }
}