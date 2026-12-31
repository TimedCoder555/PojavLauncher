package net.kdt.pojavlaunch.fragments;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.listener.ErrorListener;
import net.kdt.pojavlaunch.authenticator.listener.ProgressListener;
import net.kdt.pojavlaunch.authenticator.microsoft.MicrosoftBackgroundLogin;
import net.kdt.pojavlaunch.value.BedrockAccount;
import net.kdt.pojavlaunch.value.BedrockAccountStore;

import java.util.ArrayList;
import java.util.List;

public class BedrockAccountManagerFragment extends Fragment {
    public static final String TAG = "BEDROCK_ACCOUNT_MANAGER";

    private LinearLayout accountContainer;
    private TextView statusView;
    private String refreshingXuid;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        int padding = dp(16);

        ScrollView scrollView = new ScrollView(requireContext());
        scrollView.setFillViewport(true);

        LinearLayout page = new LinearLayout(requireContext());
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(padding, padding, padding, padding);

        TextView heading = new TextView(requireContext());
        heading.setText("Bedrock Accounts");
        heading.setTextSize(22);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(heading);

        TextView explanation = new TextView(requireContext());
        explanation.setText(
                "Saved Microsoft/Xbox identities are listed here. " +
                "They are separate from Java Edition accounts."
        );
        explanation.setTextSize(14);
        LinearLayout.LayoutParams explanationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        explanationParams.topMargin = dp(8);
        page.addView(explanation, explanationParams);

        statusView = new TextView(requireContext());
        statusView.setText("Loading saved accounts…");
        statusView.setTextSize(14);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        statusParams.topMargin = dp(16);
        page.addView(statusView, statusParams);

        accountContainer = new LinearLayout(requireContext());
        accountContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        listParams.topMargin = dp(8);
        page.addView(accountContainer, listParams);

        Button reloadButton = new Button(requireContext());
        reloadButton.setText("Reload accounts");
        reloadButton.setOnClickListener(v -> loadAccounts());
        LinearLayout.LayoutParams reloadParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        reloadParams.topMargin = dp(16);
        page.addView(reloadButton, reloadParams);

        scrollView.addView(page);
        return scrollView;
    }

    @Override
    public void onResume() {
        super.onResume();
        loadAccounts();
    }

    @Override
    public void onDestroyView() {
        accountContainer = null;
        statusView = null;
        refreshingXuid = null;
        super.onDestroyView();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void loadAccounts() {
        if (!isAdded() || accountContainer == null || statusView == null) {
            return;
        }

        statusView.setText("Loading saved accounts…");
        accountContainer.removeAllViews();

        PojavApplication.sExecutorService.execute(() -> {
            List<BedrockAccount> accounts = new ArrayList<>();
            Exception loadError = null;

            try {
                accounts = BedrockAccountStore.loadAll();
            } catch (Exception exception) {
                loadError = exception;
            }

            final List<BedrockAccount> loadedAccounts = accounts;
            final Exception error = loadError;

            Tools.runOnUiThread(() -> {
                if (!isAdded() || accountContainer == null || statusView == null) {
                    return;
                }

                if (error != null) {
                    statusView.setText("Could not load saved accounts.");
                    Toast.makeText(
                            requireContext(),
                            "Bedrock account storage could not be read.",
                            Toast.LENGTH_LONG
                    ).show();
                    return;
                }

                renderAccounts(loadedAccounts);
            });
        });
    }

    private void renderAccounts(List<BedrockAccount> accounts) {
        if (accountContainer == null || statusView == null) {
            return;
        }

        accountContainer.removeAllViews();

        if (accounts.isEmpty()) {
            statusView.setText(
                    "No saved Xbox accounts yet. Choose Bedrock Edition from the login screen to add one."
            );
            return;
        }

        statusView.setText("Saved Xbox accounts: " + accounts.size());

        for (BedrockAccount account : accounts) {
            addAccountCard(account);
        }
    }

    private void addAccountCard(BedrockAccount account) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));

        TextView username = new TextView(requireContext());
        username.setText(account.username);
        username.setTextSize(18);
        username.setTypeface(null, Typeface.BOLD);
        card.addView(username);

        TextView xuid = new TextView(requireContext());
        xuid.setText("Xbox XUID: " + account.xuid);
        xuid.setTextSize(13);
        LinearLayout.LayoutParams xuidParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        xuidParams.topMargin = dp(4);
        card.addView(xuid, xuidParams);

        TextView ownership = new TextView(requireContext());
        ownership.setText(
                account.hasVerifiedBedrockOwnership()
                        ? "Bedrock ownership verified"
                        : "Xbox-authenticated · Bedrock ownership not verified"
        );
        ownership.setTextSize(13);
        LinearLayout.LayoutParams ownershipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        ownershipParams.topMargin = dp(4);
        card.addView(ownership, ownershipParams);

        LinearLayout actions = new LinearLayout(requireContext());
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);

        Button refreshButton = new Button(requireContext());
        refreshButton.setText(
                account.xuid.equals(refreshingXuid) ? "Refreshing…" : "Refresh"
        );
        refreshButton.setEnabled(!account.xuid.equals(refreshingXuid));
        refreshButton.setOnClickListener(v -> refreshAccount(account));

        Button removeButton = new Button(requireContext());
        removeButton.setText("Remove");
        removeButton.setEnabled(!account.xuid.equals(refreshingXuid));
        removeButton.setOnClickListener(v -> confirmRemove(account));

        actions.addView(refreshButton);
        actions.addView(removeButton);

        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        actionsParams.topMargin = dp(8);
        card.addView(actions, actionsParams);

        View divider = new View(requireContext());
        divider.setBackgroundColor(0x553F3F3F);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1)
        );
        dividerParams.topMargin = dp(12);
        card.addView(divider, dividerParams);

        accountContainer.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }

    private void refreshAccount(BedrockAccount account) {
        if (!isAdded() || account == null || refreshingXuid != null) {
            return;
        }

        refreshingXuid = account.xuid;
        loadAccounts();

        MicrosoftBackgroundLogin login = new MicrosoftBackgroundLogin(
                true,
                account.msaRefreshToken
        );

        ProgressListener progressListener = step -> {
            if (isAdded() && statusView != null) {
                statusView.setText("Refreshing Xbox account… (" + step + "/5)");
            }
        };

        MicrosoftBackgroundLogin.BedrockDoneListener doneListener =
                refreshedAccount -> {
                    if (!isAdded()) {
                        return;
                    }

                    refreshingXuid = null;
                    Toast.makeText(
                            requireContext(),
                            "Xbox account refreshed.",
                            Toast.LENGTH_SHORT
                    ).show();
                    loadAccounts();
                };

        ErrorListener errorListener = error -> {
            if (!isAdded()) {
                return;
            }

            refreshingXuid = null;
            Toast.makeText(
                    requireContext(),
                    "Could not refresh this Xbox account. Please try again.",
                    Toast.LENGTH_LONG
            ).show();
            loadAccounts();
        };

        login.performBedrockRefresh(
                account,
                progressListener,
                doneListener,
                errorListener
        );
    }

    private void confirmRemove(BedrockAccount account) {
        if (!isAdded() || account == null) {
            return;
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Remove Xbox account?")
                .setMessage(
                        "Remove " + account.username +
                        " from this launcher? This only deletes the saved account from this device."
                )
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Remove", (dialog, which) -> deleteAccount(account))
                .show();
    }

    private void deleteAccount(BedrockAccount account) {
        PojavApplication.sExecutorService.execute(() -> {
            boolean deleted = false;
            try {
                deleted = BedrockAccountStore.delete(account.xuid);
            } catch (Exception ignored) {
                // Keep storage details and credentials out of UI messages.
            }

            final boolean result = deleted;
            Tools.runOnUiThread(() -> {
                if (!isAdded()) {
                    return;
                }

                Toast.makeText(
                        requireContext(),
                        result
                                ? "Xbox account removed."
                                : "Could not remove this Xbox account.",
                        Toast.LENGTH_LONG
                ).show();

                loadAccounts();
            });
        });
    }
}
