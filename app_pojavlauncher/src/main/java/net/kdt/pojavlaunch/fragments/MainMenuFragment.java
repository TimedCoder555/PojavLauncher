package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.openPath;

import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.CustomControlsActivity;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.microsoft.BedrockAuthLogger;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private static final int MAX_LOG_COPY_SIZE = 2 * 1024 * 1024;

    private mcVersionSpinner mVersionSpinner;

    public MainMenuFragment() {
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Button mNewsButton = view.findViewById(R.id.news_button);
        Button mDiscordButton = view.findViewById(R.id.discord_button);
        Button mCustomControlButton = view.findViewById(R.id.custom_control_button);
        Button mInstallJarButton = view.findViewById(R.id.install_jar_button);
        Button mShareLogsButton = view.findViewById(R.id.share_logs_button);
        Button mOpenDirectoryButton = view.findViewById(R.id.open_files_button);
        Button mBedrockAccountsButton = view.findViewById(R.id.bedrock_accounts_button);

        ImageButton mEditProfileButton = view.findViewById(R.id.edit_profile_button);
        Button mPlayButton = view.findViewById(R.id.play_button);
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);

        mNewsButton.setOnClickListener(v -> Tools.openURL(requireActivity(), Tools.URL_HOME));
        mDiscordButton.setOnClickListener(v -> Tools.openURL(requireActivity(), getString(R.string.discord_invite)));
        mCustomControlButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        mInstallJarButton.setOnClickListener(v -> runInstallerWithConfirmation(false));
        mInstallJarButton.setOnLongClickListener(v -> {
            runInstallerWithConfirmation(true);
            return true;
        });

        mEditProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));
        mPlayButton.setOnClickListener(v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true));

        // Tap: share the Bedrock diagnostic log when available.
        mShareLogsButton.setOnClickListener(v -> {
            File bedrockLog = BedrockAuthLogger.getLogFile();
            if (bedrockLog.isFile()) {
                openPath(requireContext(), bedrockLog, true);
            } else {
                File gameLog = new File(Tools.DIR_GAME_HOME, "latestlog.txt");
                if (gameLog.isFile()) {
                    openPath(requireContext(), gameLog, true);
                } else {
                    Toast.makeText(requireContext(), "No log file exists yet. Try Bedrock login first.", Toast.LENGTH_LONG).show();
                }
            }
        });

        // Long press: copy the Bedrock diagnostic log to clipboard.
        mShareLogsButton.setOnLongClickListener(v -> {
            copyLogToClipboard();
            return true;
        });

        mOpenDirectoryButton.setOnClickListener(v -> {
            Tools.switchDemo(Tools.isDemoProfile(v.getContext()));
            if (Tools.isDemoProfile(v.getContext())) {
                Toast.makeText(v.getContext(), R.string.toast_not_available_demo, Toast.LENGTH_LONG).show();
                return;
            }
            openPath(v.getContext(), getCurrentProfileDirectory(), false);
        });

        mBedrockAccountsButton.setOnClickListener(v ->
                Tools.swapFragment(
                        requireActivity(),
                        BedrockAccountManagerFragment.class,
                        BedrockAccountManagerFragment.TAG,
                        null
                )
        );

        mNewsButton.setOnLongClickListener(v -> {
            Tools.swapFragment(requireActivity(), GamepadMapperFragment.class, GamepadMapperFragment.TAG, null);
            return true;
        });
    }

    private void copyLogToClipboard() {
        File logFile = BedrockAuthLogger.getLogFile();

        if (!logFile.isFile()) {
            Toast.makeText(requireContext(), "No Bedrock diagnostic log yet. Try Bedrock login first.", Toast.LENGTH_LONG).show();
            return;
        }

        try (FileInputStream input = new FileInputStream(logFile);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            byte[] buffer = new byte[8192];
            int total = 0;
            int count;

            while (total < MAX_LOG_COPY_SIZE
                    && (count = input.read(
                            buffer,
                            0,
                            Math.min(buffer.length, MAX_LOG_COPY_SIZE - total)
                    )) != -1) {
                output.write(buffer, 0, count);
                total += count;
            }

            String logText = new String(output.toByteArray(), StandardCharsets.UTF_8);

            ClipboardManager clipboard = (ClipboardManager)
                    requireContext().getSystemService(Context.CLIPBOARD_SERVICE);

            if (clipboard == null) {
                Toast.makeText(requireContext(), "Clipboard unavailable.", Toast.LENGTH_LONG).show();
                return;
            }

            clipboard.setPrimaryClip(
                    ClipData.newPlainText("PojavLauncher Bedrock authentication log", logText)
            );

            String message = logFile.length() > MAX_LOG_COPY_SIZE
                    ? "Bedrock log copied (first 2 MB)."
                    : "Bedrock log copied! Paste it into ChatGPT.";

            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();

        } catch (IOException exception) {
            Toast.makeText(requireContext(), "Could not read Bedrock log.", Toast.LENGTH_LONG).show();
        }
    }

    private File getCurrentProfileDirectory() {
        String currentProfile = LauncherPreferences.DEFAULT_PREF.getString(
                LauncherPreferences.PREF_KEY_CURRENT_PROFILE,
                null
        );

        if (!Tools.isValidString(currentProfile)) {
            return new File(Tools.DIR_GAME_NEW);
        }

        LauncherProfiles.load();
        MinecraftProfile profileObject =
                LauncherProfiles.mainProfileJson.profiles.get(currentProfile);

        if (profileObject == null) {
            return new File(Tools.DIR_GAME_NEW);
        }

        return Tools.getGameDirPath(profileObject);
    }

    @Override
    public void onResume() {
        super.onResume();
        mVersionSpinner.reloadProfiles();
    }

    private void runInstallerWithConfirmation(boolean isCustomArgs) {
        if (Tools.isLocalProfile(requireContext()) || Tools.isDemoProfile(requireContext())) {
            Toast.makeText(requireContext(), R.string.toast_not_available_demo, Toast.LENGTH_LONG).show();
            return;
        }

        if (ProgressKeeper.getTaskCount() == 0) {
            Tools.installMod(requireActivity(), isCustomArgs);
        } else {
            Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
        }
    }
}
