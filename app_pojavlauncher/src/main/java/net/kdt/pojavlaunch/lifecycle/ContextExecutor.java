
package net.kdt.pojavlaunch.lifecycle;

import android.app.Activity;
import android.app.Application;

import net.kdt.pojavlaunch.Tools;

import java.lang.ref.WeakReference;

public class ContextExecutor {
    private static WeakReference<Application> sApplication;
    private static WeakReference<Activity> sActivity;

    /**
     * Schedules a ContextExecutorTask to be executed.
     */
    public static void execute(ContextExecutorTask contextExecutorTask) {
        Tools.runOnUiThread(() ->
                executeOnUiThread(contextExecutorTask)
        );
    }

    private static void executeOnUiThread(
            ContextExecutorTask contextExecutorTask
    ) {
        Activity activity = Tools.getWeakReference(sActivity);

        if (activity != null) {
            contextExecutorTask.executeWithActivity(activity);
            return;
        }

        Application application = getApplication();

        if (application != null) {
            contextExecutorTask.executeWithApplication(application);
        } else {
            throw new RuntimeException(
                    "ContextExecutor.execute() called before Application.onCreate!"
            );
        }
    }

    /**
     * Returns the application context owner.
     * Safe to use when an Activity is not available.
     */
    public static Application getApplication() {
        return Tools.getWeakReference(sApplication);
    }

    /**
     * Set the Activity used for executing tasks.
     */
    public static void setActivity(Activity activity) {
        sActivity = new WeakReference<>(activity);
    }

    /**
     * Clear the previously set Activity.
     */
    public static void clearActivity() {
        if (sActivity != null) {
            sActivity.clear();
        }
    }

    /**
     * Set the Application fallback.
     */
    public static void setApplication(Application application) {
        sApplication = new WeakReference<>(application);
    }

    /**
     * Clear the Application fallback.
     */
    public static void clearApplication() {
        if (sApplication != null) {
            sApplication.clear();
        }
    }
}
