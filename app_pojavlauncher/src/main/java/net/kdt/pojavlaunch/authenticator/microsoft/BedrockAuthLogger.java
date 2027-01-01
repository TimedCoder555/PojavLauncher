
package net.kdt.pojavlaunch.authenticator.microsoft;

import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class BedrockAuthLogger {

    private static final String FILE_NAME = "bedrock_auth.log";

    private static long startedAt;
    private static long stageStartedAt;
    private static String currentStage = "Unknown";

    private BedrockAuthLogger() {
    }

    public static File getLogFile() {
        return new File(Tools.DIR_DATA, FILE_NAME);
    }

    public static synchronized void begin() {
        startedAt = System.currentTimeMillis();
        stageStartedAt = startedAt;
        currentStage = "Starting";

        write("========== PBL DIAGNOSTICS ==========", false);
        event("DIAGNOSTIC_VERSION: 3.0");
        event("AUTH_STARTED");
    }

    public static synchronized void step(String stage) {
        long now = System.currentTimeMillis();

        if (!"Starting".equals(currentStage)
                && stageStartedAt > 0) {
            event("PREVIOUS_STAGE_DURATION_MS: "
                    + (now - stageStartedAt));
        }

        currentStage = safeValue(stage);
        stageStartedAt = now;

        event("STAGE: " + currentStage);
    }

    public static synchronized void event(String message) {
        write(safeValue(message), true);
    }

    public static synchronized void httpStatus(int status) {
        event("HTTP_STATUS: " + status);
    }

    public static synchronized void xboxError(long errorCode) {
        if (errorCode >= 0) {
            event("XBOX_XERR: " + errorCode);
        } else {
            event("XBOX_XERR: UNAVAILABLE");
        }
    }

    /**
     * Records selected Microsoft/Xbox error fields.
     *
     * Never pass raw response bodies or Identity fields here.
     */
    public static synchronized void errorDetails(
            String errorCode,
            String message
    ) {
        if (errorCode != null && !errorCode.trim().isEmpty()) {
            event("ERROR_CODE: " + safeValue(errorCode));
        }

        if (message != null && !message.trim().isEmpty()) {
            event("ERROR_MESSAGE: " + safeValue(message));
        }
    }

    public static synchronized void success() {
        event("RESULT: SUCCESS");
        event("TOTAL_DURATION_MS: " + getTotalDuration());
        event("========== END DIAGNOSTICS ==========");
    }

    public static synchronized void failure(
            String stage,
            Throwable error
    ) {
        currentStage = safeValue(stage);

        event("RESULT: FAILED");
        event("FAILED_STAGE: " + currentStage);
        event("TOTAL_DURATION_MS: " + getTotalDuration());

        if (stageStartedAt > 0) {
            event("FAILED_STAGE_DURATION_MS: "
                    + (System.currentTimeMillis() - stageStartedAt));
        }

        Throwable current = error;
        int depth = 0;

        while (current != null && depth < 5) {
            event("EXCEPTION_" + depth + ": "
                    + current.getClass().getName());

            StackTraceElement[] trace = current.getStackTrace();
            int limit = Math.min(trace.length, 8);

            for (int i = 0; i < limit; i++) {
                StackTraceElement frame = trace[i];

                event("TRACE_" + depth + "_" + i + ": "
                        + frame.getClassName()
                        + "." + frame.getMethodName()
                        + " (" + frame.getFileName()
                        + ":" + frame.getLineNumber() + ")");
            }

            current = current.getCause();
            depth++;
        }

        event("========== END DIAGNOSTICS ==========");
    }

    private static long getTotalDuration() {
        if (startedAt <= 0) {
            return 0L;
        }

        return System.currentTimeMillis() - startedAt;
    }

    private static String timestamp() {
        SimpleDateFormat format = new SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss.SSS",
                Locale.US
        );

        return format.format(new Date());
    }

    /**
     * Sanitizes diagnostic text before writing it.
     */
    private static String safeValue(String value) {
        if (value == null) {
            return "Unknown";
        }

        String safe = value
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replace('\t', ' ');

        // Remove control characters.
        safe = safe.replaceAll("[\\p{Cntrl}]", " ");

        // Redact bearer credentials.
        safe = safe.replaceAll(
                "(?i)Bearer\\s+\\S+",
                "Bearer [REDACTED]"
        );

        // Redact email addresses.
        safe = safe.replaceAll(
                "(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}",
                "[REDACTED_EMAIL]"
        );

        // Redact JWT-like values.
        safe = safe.replaceAll(
                "eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+",
                "[REDACTED_JWT]"
        );

        // Redact common credential assignments.
        safe = safe.replaceAll(
                "(?i)(access_token|refresh_token|id_token|"
                        + "authorization_code|client_secret|"
                        + "password|secret|token|code)"
                        + "\\s*[=:]\\s*[^\\s&,;]+",
                "$1=[REDACTED]"
        );

        // Redact long credential-like strings.
        safe = safe.replaceAll(
                "\\b[A-Za-z0-9_./+=-]{48,}\\b",
                "[REDACTED_VALUE]"
        );

        if (safe.length() > 180) {
            safe = safe.substring(0, 180);
        }

        return safe;
    }

    private static void write(String message, boolean append) {
        try {
            File file = getLogFile();
            File parent = file.getParentFile();

            if (parent != null
                    && !parent.exists()
                    && !parent.mkdirs()) {
                return;
            }

            String line = "[" + timestamp() + "] " + message + "\n";

            try (FileOutputStream output =
                         new FileOutputStream(file, append)) {
                output.write(line.getBytes(StandardCharsets.UTF_8));
                output.flush();
            }

        } catch (Exception ignored) {
            // Diagnostics must never interrupt authentication.
        }
    }
}
