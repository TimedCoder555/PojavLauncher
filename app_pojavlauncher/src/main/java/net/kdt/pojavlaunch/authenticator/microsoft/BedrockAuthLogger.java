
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

    // Starts a new diagnostic session.
    public static synchronized void begin() {

        startedAt = System.currentTimeMillis();
        stageStartedAt = startedAt;
        currentStage = "Starting";

        write(
                "========== PBL DIAGNOSTICS ==========\n",
                false
        );

        event("AUTH_STARTED");
        event("DIAGNOSTIC_VERSION: 2.0");
    }

    // Records the current authentication stage.
    public static synchronized void step(String stage) {

        long now = System.currentTimeMillis();

        if (!"Starting".equals(currentStage)
                && stageStartedAt > 0) {

            event(
                    "PREVIOUS_STAGE_DURATION_MS: "
                            + (now - stageStartedAt)
            );
        }

        currentStage = safeValue(stage);
        stageStartedAt = now;

        event("STAGE: " + currentStage);
    }

    // Records a safe diagnostic event.
    public static synchronized void event(String message) {
        write(safeValue(message), true);
    }

    // Records HTTP response status only.
    public static synchronized void httpStatus(int status) {
        event("HTTP_STATUS: " + status);
    }

    // Records Xbox error code only.
    public static synchronized void xboxError(long errorCode) {

        if (errorCode >= 0) {
            event("XBOX_XERR: " + errorCode);
        } else {
            event("XBOX_XERR: UNAVAILABLE");
        }
    }

    // Records successful authentication.
    public static synchronized void success() {

        event("RESULT: SUCCESS");

        event(
                "TOTAL_DURATION_MS: "
                        + getTotalDuration()
        );

        event("========== END DIAGNOSTICS ==========");
    }

    // Records failure without exception messages or response bodies.
    public static synchronized void failure(
            String stage,
            Throwable error
    ) {

        currentStage = safeValue(stage);

        event("RESULT: FAILED");
        event("FAILED_STAGE: " + currentStage);

        event(
                "TOTAL_DURATION_MS: "
                        + getTotalDuration()
        );

        if (stageStartedAt > 0) {
            event(
                    "FAILED_STAGE_DURATION_MS: "
                            + (System.currentTimeMillis()
                            - stageStartedAt)
            );
        }

        Throwable current = error;

        int depth = 0;

        while (current != null && depth < 5) {

            event(
                    "EXCEPTION_"
                            + depth
                            + ": "
                            + current.getClass().getName()
            );

            // Record code locations, never exception messages.
            StackTraceElement[] trace =
                    current.getStackTrace();

            int limit = Math.min(trace.length, 8);

            for (int i = 0; i < limit; i++) {

                StackTraceElement frame = trace[i];

                event(
                        "TRACE_"
                                + depth
                                + "_"
                                + i
                                + ": "
                                + frame.getClassName()
                                + "."
                                + frame.getMethodName()
                                + " ("
                                + frame.getFileName()
                                + ":"
                                + frame.getLineNumber()
                                + ")"
                );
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

        SimpleDateFormat format =
                new SimpleDateFormat(
                        "yyyy-MM-dd HH:mm:ss.SSS",
                        Locale.US
                );

        return format.format(new Date());
    }

    private static String safeValue(String value) {

        if (value == null) {
            return "Unknown";
        }

        String safe = value
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replace('\t', ' ');

        if (safe.length() > 180) {
            safe = safe.substring(0, 180);
        }

        return safe;
    }

    private static void write(
            String message,
            boolean append
    ) {

        try {

            File file = getLogFile();

            File parent = file.getParentFile();

            if (parent != null
                    && !parent.exists()
                    && !parent.mkdirs()) {
                return;
            }

            String line =
                    "["
                            + timestamp()
                            + "] "
                            + message
                            + "\n";

            try (FileOutputStream output =
                         new FileOutputStream(file, append)) {

                output.write(
                        line.getBytes(StandardCharsets.UTF_8)
                );

                output.flush();
            }

        } catch (Exception ignored) {

            // Diagnostics must never interrupt authentication.
        }
    }
}
