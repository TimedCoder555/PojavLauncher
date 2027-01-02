
package net.kdt.pojavlaunch;

import static android.content.res.Configuration.ORIENTATION_PORTRAIT;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;
import androidx.fragment.app.FragmentManager;

import com.kdt.mcgui.ProgressLayout;
import com.kdt.mcgui.mcAccountSpinner;

import net.kdt.pojavlaunch.authenticator.microsoft.MicrosoftBackgroundLogin;
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.extra.ExtraListener;
import net.kdt.pojavlaunch.fragments.MainMenuFragment;
import net.kdt.pojavlaunch.fragments.MicrosoftLoginFragment;
import net.kdt.pojavlaunch.fragments.SelectAuthFragment;
import net.kdt.pojavlaunch.lifecycle.ContextAwareDoneListener;
import net.kdt.pojavlaunch.lifecycle.ContextExecutor;
import net.kdt.pojavlaunch.modloaders.modpacks.ModloaderInstallTracker;
import net.kdt.pojavlaunch.modloaders.modpacks.imagecache.IconCacheJanitor;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;
import net.kdt.pojavlaunch.services.ProgressServiceKeeper;
import net.kdt.pojavlaunch.tasks.AsyncMinecraftDownloader;
import net.kdt.pojavlaunch.tasks.AsyncVersionList;
import net.kdt.pojavlaunch.tasks.MinecraftDownloader;
import net.kdt.pojavlaunch.utils.DateUtils;
import net.kdt.pojavlaunch.utils.NotificationUtils;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.lang.ref.WeakReference;
import java.text.ParseException;

public class LauncherActivity extends BaseActivity {

    public static final String SETTING_FRAGMENT_TAG = "SETTINGS_FRAGMENT";

    private static final String BEDROCK_PACKAGE =
            "com.mojang.minecraftpe";

    public final ActivityResultLauncher<Object> modInstallerLauncher =
            registerForActivityResult(
                    new OpenDocumentWithExtension("jar"),
                    data -> {
                        if (data != null) {
                            Tools.launchModInstaller(this, data);
                        }
                    }
            );

    private mcAccountSpinner mAccountSpinner;
    private FragmentContainerView mFragmentView;
    private ImageButton mSettingsButton;
    private ProgressLayout mProgressLayout;
    private ProgressServiceKeeper mProgressServiceKeeper;
    private ModloaderInstallTracker mInstallTracker;
    private NotificationManager mNotificationManager;

    /*
     * Allows switching between the settings and home button icons.
     */
    private final FragmentManager.FragmentLifecycleCallbacks
            mFragmentCallbackListener =
            new FragmentManager.FragmentLifecycleCallbacks() {

        @Override
        public void onFragmentResumed(
                @NonNull FragmentManager fm,
                @NonNull Fragment f
        ) {
            mSettingsButton.setImageDrawable(
                    ContextCompat.getDrawable(
                            getBaseContext(),
                            f instanceof MainMenuFragment
                                    ? R.drawable.ic_menu_settings
                                    : R.drawable.ic_menu_home
                    )
            );

            // Refresh Java and Bedrock accounts when returning home.
            if (f instanceof MainMenuFragment
                    && mAccountSpinner != null) {
                mAccountSpinner.reloadAccountsFromFiles();
            }
        }
    };

    /* Listener for returning from the settings screen. */
    private final ExtraListener<String> mBackPreferenceListener =
            (key, value) -> {
                if ("true".equals(value)) {
                    onBackPressed();
                }
                return false;
            };

    /* Listener for opening the authentication method selector. */
    private final ExtraListener<Boolean> mSelectAuthMethod =
            (key, value) -> {

        Fragment fragment = getSupportFragmentManager()
                .findFragmentById(mFragmentView.getId());

        if (!(fragment instanceof MainMenuFragment)) {
            return false;
        }

        Tools.swapFragment(
                this,
                SelectAuthFragment.class,
                SelectAuthFragment.TAG,
                null
        );

        return false;
    };

    /*
     * Separate Bedrock Microsoft authentication callback.
     * This does not use Java Edition authentication.
     */
    private final ExtraListener<Uri> mBedrockMicrosoftLoginListener =
            (key, value) -> {

        if (value == null) {
            Toast.makeText(
                    this,
                    "Bedrock login callback was empty. Please try again.",
                    Toast.LENGTH_LONG
            ).show();

            return false;
        }

        String authCode = value.getQueryParameter("code");

        if (authCode == null || authCode.trim().isEmpty()) {
            Toast.makeText(
                    this,
                    "Microsoft did not return an authorization code.",
                    Toast.LENGTH_LONG
            ).show();

            return false;
        }

        new MicrosoftBackgroundLogin(false, authCode)
                .performBedrockLogin(
                        step -> {
                            // Progress is handled by MicrosoftBackgroundLogin.
                        },
                        account -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            Toast.makeText(
                                    this,
                                    "Xbox account signed in: "
                                            + account.username
                                            + ". Bedrock ownership is not verified.",
                                    Toast.LENGTH_LONG
                            ).show();
                        },
                        error -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            Toast.makeText(
                                    this,
                                    "Bedrock login failed. Please try again.",
                                    Toast.LENGTH_LONG
                            ).show();
                        }
                );

        return false;
    };

    /* Settings button and home button click listener. */
    private final View.OnClickListener mSettingButtonListener = v -> {

        Fragment fragment = getSupportFragmentManager()
                .findFragmentById(mFragmentView.getId());

        if (fragment instanceof MainMenuFragment) {
            Tools.swapFragment(
                    this,
                    LauncherPreferenceFragment.class,
                    SETTING_FRAGMENT_TAG,
                    null
            );
        } else {
            Tools.backToMainMenu(this);
        }
    };

    /*
     * Main Play button listener.
     *
     * Bedrock accounts are handled separately.
     * Java Edition accounts continue through the original
     * Pojav MinecraftDownloader launch flow.
     */
    private final ExtraListener<Boolean> mLaunchGameListener =
            (key, value) -> {

        if (mProgressLayout.hasProcesses()) {
            Toast.makeText(
                    this,
                    R.string.tasks_ongoing,
                    Toast.LENGTH_LONG
            ).show();

            return false;
        }

        /*
         * Handle Bedrock before checking the Java profile.
         * Opening the official Bedrock app does not require
         * a Java Edition profile or version.
         */
        if (mAccountSpinner.isBedrockAccountSelected()) {
            launchOfficialBedrockApp();
            return false;
        }

        /*
         * From this point onward, the original Java Edition
         * launch validation and launch flow are preserved.
         */
        if (mAccountSpinner.getSelectedAccount() == null) {
            Toast.makeText(
                    this,
                    R.string.no_saved_accounts,
                    Toast.LENGTH_LONG
            ).show();

            ExtraCore.setValue(
                    ExtraConstants.SELECT_AUTH_METHOD,
                    true
            );

            return false;
        }

        String selectedProfile =
                LauncherPreferences.DEFAULT_PREF.getString(
                        LauncherPreferences.PREF_KEY_CURRENT_PROFILE,
                        ""
                );

        if (LauncherProfiles.mainProfileJson == null
                || !LauncherProfiles.mainProfileJson.profiles
                .containsKey(selectedProfile)) {

            Toast.makeText(
                    this,
                    R.string.error_no_version,
                    Toast.LENGTH_LONG
            ).show();

            return false;
        }

        MinecraftProfile prof =
                LauncherProfiles.mainProfileJson.profiles
                        .get(selectedProfile);

        if (prof == null
                || prof.lastVersionId == null
                || "Unknown".equals(prof.lastVersionId)) {

            Toast.makeText(
                    this,
                    R.string.error_no_version,
                    Toast.LENGTH_LONG
            ).show();

            return false;
        }

        String normalizedVersionId =
                AsyncMinecraftDownloader.normalizeVersionId(
                        prof.lastVersionId
                );

        JMinecraftVersionList.Version mcVersion =
                AsyncMinecraftDownloader.getListedVersion(
                        normalizedVersionId
                );

        // Preserve the existing demo-account version restriction.
        if (mAccountSpinner.getSelectedAccount().isDemo()) {

            boolean isOlderThan13 = true;

            if (mcVersion != null) {
                try {
                    isOlderThan13 = DateUtils.dateBefore(
                            DateUtils.parseReleaseDate(
                                    mcVersion.releaseTime
                            ),
                            2012,
                            6,
                            22
                    );
                } catch (ParseException ignored) {
                }
            }

            if (isOlderThan13) {
                Toast.makeText(
                        this,
                        R.string.toast_not_available_demo,
                        Toast.LENGTH_LONG
                ).show();

                return false;
            }
        }

        new MinecraftDownloader().start(
                this,
                mcVersion,
                normalizedVersionId,
                new ContextAwareDoneListener(
                        this,
                        normalizedVersionId
                )
        );

        return false;
    };

    /*
     * Opens the official Minecraft Bedrock Android application.
     *
     * This only opens the installed app. It does not transfer
     * PBL's saved Xbox credentials into that app.
     */
    private void launchOfficialBedrockApp() {

        Intent launchIntent =
                getPackageManager().getLaunchIntentForPackage(
                        BEDROCK_PACKAGE
                );

        if (launchIntent == null) {
            Toast.makeText(
                    this,
                    "Minecraft Bedrock is not installed. "
                            + "Install the official Minecraft app first.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        try {
            startActivity(launchIntent);
        } catch (Exception e) {
            Toast.makeText(
                    this,
                    "Could not open Minecraft Bedrock.",
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private final TaskCountListener
            mDoubleLaunchPreventionListener = taskCount -> {

        // Hide the game-start notification while tasks are running.
        if (taskCount > 0) {
            Tools.runOnUiThread(() ->
                    mNotificationManager.cancel(
                            NotificationUtils.NOTIFICATION_ID_GAME_START
                    )
            );
        }
    };

    private ActivityResultLauncher<String>
            mRequestNotificationPermissionLauncher;

    private WeakReference<Runnable>
            mRequestNotificationPermissionRunnable;

    @Override
    protected boolean shouldIgnoreNotch() {
        return getResources()
                .getConfiguration()
                .orientation == ORIENTATION_PORTRAIT;
    }

    @Override
    public boolean setFullscreen() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_pojav_launcher);

        FragmentManager fragmentManager =
                getSupportFragmentManager();

        // Create the root main menu if one does not exist.
        if (fragmentManager.getBackStackEntryCount() < 1) {
            fragmentManager.beginTransaction()
                    .setReorderingAllowed(true)
                    .addToBackStack("ROOT")
                    .add(
                            R.id.container_fragment,
                            MainMenuFragment.class,
                            null,
                            "ROOT"
                    )
                    .commit();
        }

        IconCacheJanitor.runJanitor();

        mRequestNotificationPermissionLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.RequestPermission(),
                        isAllowed -> {
                            if (!isAllowed) {
                                handleNoNotificationPermission();
                            } else {
                                Runnable runnable =
                                        Tools.getWeakReference(
                                                mRequestNotificationPermissionRunnable
                                        );

                                if (runnable != null) {
                                    runnable.run();
                                }
                            }
                        }
                );

        getWindow().setBackgroundDrawable(null);

        bindViews();
        checkNotificationPermission();

        mNotificationManager = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);

        ProgressKeeper.addTaskCountListener(
                mDoubleLaunchPreventionListener
        );

        ProgressKeeper.addTaskCountListener(
                (mProgressServiceKeeper =
                        new ProgressServiceKeeper(this))
        );

        mSettingsButton.setOnClickListener(
                mSettingButtonListener
        );

        ProgressKeeper.addTaskCountListener(mProgressLayout);

        ExtraCore.addExtraListener(
                ExtraConstants.BACK_PREFERENCE,
                mBackPreferenceListener
        );

        ExtraCore.addExtraListener(
                ExtraConstants.SELECT_AUTH_METHOD,
                mSelectAuthMethod
        );

        ExtraCore.addExtraListener(
                ExtraConstants.BEDROCK_MICROSOFT_LOGIN_TODO,
                mBedrockMicrosoftLoginListener
        );

        ExtraCore.addExtraListener(
                ExtraConstants.LAUNCH_GAME,
                mLaunchGameListener
        );

        new AsyncVersionList().getVersionList(
                versions -> ExtraCore.setValue(
                        ExtraConstants.RELEASE_TABLE,
                        versions
                ),
                false
        );

        mInstallTracker =
                new ModloaderInstallTracker(this);

        mProgressLayout.observe(
                ProgressLayout.DOWNLOAD_MINECRAFT
        );

        mProgressLayout.observe(
                ProgressLayout.UNPACK_RUNTIME
        );

        mProgressLayout.observe(
                ProgressLayout.INSTALL_MODPACK
        );

        mProgressLayout.observe(
                ProgressLayout.AUTHENTICATE_MICROSOFT
        );

        mProgressLayout.observe(
                ProgressLayout.DOWNLOAD_VERSION_LIST
        );
    }

    @Override
    protected void onResume() {
        super.onResume();

        ContextExecutor.setActivity(this);
        mInstallTracker.attach();
    }

    @Override
    protected void onPause() {
        super.onPause();

        ContextExecutor.clearActivity();
        mInstallTracker.detach();
    }

    @Override
    protected void onStart() {
        super.onStart();

        getSupportFragmentManager()
                .registerFragmentLifecycleCallbacks(
                        mFragmentCallbackListener,
                        true
                );
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        mProgressLayout.cleanUpObservers();

        ProgressKeeper.removeTaskCountListener(
                mProgressLayout
        );

        ProgressKeeper.removeTaskCountListener(
                mProgressServiceKeeper
        );

        ExtraCore.removeExtraListenerFromValue(
                ExtraConstants.BACK_PREFERENCE,
                mBackPreferenceListener
        );

        ExtraCore.removeExtraListenerFromValue(
                ExtraConstants.SELECT_AUTH_METHOD,
                mSelectAuthMethod
        );

        ExtraCore.removeExtraListenerFromValue(
                ExtraConstants.BEDROCK_MICROSOFT_LOGIN_TODO,
                mBedrockMicrosoftLoginListener
        );

        ExtraCore.removeExtraListenerFromValue(
                ExtraConstants.LAUNCH_GAME,
                mLaunchGameListener
        );

        getSupportFragmentManager()
                .unregisterFragmentLifecycleCallbacks(
                        mFragmentCallbackListener
                );
    }

    /** Custom back button implementation. */
    @Override
    public void onBackPressed() {

        MicrosoftLoginFragment fragment =
                (MicrosoftLoginFragment) getVisibleFragment(
                        MicrosoftLoginFragment.TAG
                );

        if (fragment != null && fragment.canGoBack()) {
            fragment.goBack();
            return;
        }

        if (getVisibleFragment("ROOT") != null) {
            finish();
        }

        super.onBackPressed();
    }

    @Override
    public void onAttachedToWindow() {
        LauncherPreferences.computeNotchSize(this);
    }

    @SuppressWarnings("SameParameterValue")
    private Fragment getVisibleFragment(String tag) {

        Fragment fragment =
                getSupportFragmentManager().findFragmentByTag(tag);

        if (fragment != null && fragment.isVisible()) {
            return fragment;
        }

        return null;
    }

    @SuppressWarnings("unused")
    private Fragment getVisibleFragment(int id) {

        Fragment fragment =
                getSupportFragmentManager().findFragmentById(id);

        if (fragment != null && fragment.isVisible()) {
            return fragment;
        }

        return null;
    }

    private void checkNotificationPermission() {

        if (LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK
                || checkForNotificationPermission()) {
            return;
        }

        if (ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.POST_NOTIFICATIONS
        )) {
            showNotificationPermissionReasoning();
            return;
        }

        askForNotificationPermission(null);
    }

    private void showNotificationPermissionReasoning() {

        new AlertDialog.Builder(this)
                .setTitle(
                        R.string.notification_permission_dialog_title
                )
                .setMessage(
                        R.string.notification_permission_dialog_text
                )
                .setPositiveButton(
                        android.R.string.ok,
                        (d, w) ->
                                askForNotificationPermission(null)
                )
                .setNegativeButton(
                        android.R.string.cancel,
                        (d, w) ->
                                handleNoNotificationPermission()
                )
                .show();
    }

    private void handleNoNotificationPermission() {

        LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK =
                true;

        LauncherPreferences.DEFAULT_PREF.edit()
                .putBoolean(
                        LauncherPreferences.PREF_KEY_SKIP_NOTIFICATION_CHECK,
                        true
                )
                .apply();

        Toast.makeText(
                this,
                R.string.notification_permission_toast,
                Toast.LENGTH_LONG
        ).show();
    }

    public boolean checkForNotificationPermission() {

        return Build.VERSION.SDK_INT < 33
                || ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_DENIED;
    }

    public void askForNotificationPermission(
            Runnable onSuccessRunnable
    ) {

        if (Build.VERSION.SDK_INT < 33) {
            return;
        }

        if (onSuccessRunnable != null) {
            mRequestNotificationPermissionRunnable =
                    new WeakReference<>(onSuccessRunnable);
        }

        mRequestNotificationPermissionLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS
        );
    }

    /** Bind the activity views. */
    private void bindViews() {

        mFragmentView =
                findViewById(R.id.container_fragment);

        mSettingsButton =
                findViewById(R.id.setting_button);

        mAccountSpinner =
                findViewById(R.id.account_spinner);

        mProgressLayout =
                findViewById(R.id.progress_layout);
    }
}
