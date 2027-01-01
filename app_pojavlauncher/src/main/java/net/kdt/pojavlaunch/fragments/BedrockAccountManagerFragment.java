package net.kdt.pojavlaunch.fragments;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

    private static final int COLOR_BACKGROUND = Color.rgb(24, 24, 24);
    private static final int COLOR_CARD = Color.rgb(36, 36, 36);
    private static final int COLOR_PRIMARY = Color.WHITE;
    private static final int COLOR_SECONDARY = Color.rgb(185, 185, 185);
    private static final int COLOR_ACCENT = Color.rgb(87, 204, 51);
    private static final int COLOR_DIVIDER = Color.rgb(65, 65, 65);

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
        scrollView.setBackgroundColor(COLOR_BACKGROUND);
        scrollView.setClipToPadding(false);

        LinearLayout page = new LinearLayout(requireContext());
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(padding, padding, padding, padding);
        page.setBackgroundColor(COLOR_BACKGROUND);

        TextView heading = new TextView(requireContext());
        heading.setText("Bedrock Accounts");
        heading.setTextSize(24);
        heading.setTextColor(COLOR_PRIMARY);
        heading.setTypeface(null, Typeface.BOLD);
        page.addView(heading);

        TextView explanation = new TextView(requireContext());
        explanation.setText(
                "Your saved Microsoft/Xbox identities appear here. " +
                "They are separate from Java Edition accounts."
        );
        explanation.setTextSize(14);
        explanation.setTextColor(COLOR_SECONDARY);

        LinearLayout.LayoutParams explanationParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        explanationParams.topMargin = dp(8);
        page.addView(explanation, explanationParams);

        statusView = new TextView(requireContext());
        statusView.setText("Loading saved accounts...");
        statusView.setTextSize(14);
        statusView.setTextColor(COLOR_ACCENT);
        statusView.setPadding(0, dp(16), 0, dp(8));

        page.addView(statusView);

        accountContainer = new LinearLayout(requireContext());
        accountContainer.setOrientation(LinearLayout.VERTICAL);

        page.addView(
                accountContainer,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                )
        );

        Button reloadButton = new Button(requireContext());
        reloadButton.setText("Reload accounts");
        reloadButton.setAllCaps(false);
        reloadButton.setTextColor(COLOR_PRIMARY);
        reloadButton.setBackgroundTintList(
                ColorStateList.valueOf(Color.rgb(75, 75, 75))
        );
        reloadButton.setOnClickListener(v -> loadAccounts());

        LinearLayout.LayoutParams reloadParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(52)
                );
        reloadParams.topMargin = dp(18);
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
        return (int) (
                value * getResources().getDisplayMetrics().density + 0.5f
        );
    }

    private GradientDrawable roundedBackground(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private void loadAccounts() {
        if (!isAdded() || accountContainer == null || statusView == null) {
            return;
        }

        statusView.setText("Loading saved accounts...");
        accountContainer.removeAllViews();

        PojavApplication.sExecutorService.execute(() -> {
            List<BedrockAccount> accounts = new ArrayList<>();
            Exception loadError = null;

            try {
                List<BedrockAccount> stored = BedrockAccountStore.loadAll();
                if (stored != null) {
                    accounts = stored;
                }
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

        if (accounts == null || accounts.isEmpty()) {
            statusView.setText("No saved Xbox accounts yet.");
            addEmptyState();
            return;
        }

        statusView.setText("Saved Xbox accounts: " + accounts.size());

        for (BedrockAccount account : accounts) {
            if (account != null) {
                addAccountCard(account);
            }
        }
    }

    private void addEmptyState() {
        TextView empty = new TextView(requireContext());
        empty.setText(
                "No accounts found.\n\n" +
                "Choose Bedrock Edition from the login screen to add an Xbox account."
        );
        empty.setTextSize(14);
        empty.setTextColor(COLOR_SECONDARY);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(20), dp(28), dp(20), dp(28));
        empty.setBackground(roundedBackground(COLOR_CARD, 12));

        accountContainer.addView(
                empty,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                )
        );
    }

    private void addAccountCard(BedrockAccount account) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(12));
        card.setBackground(roundedBackground(COLOR_CARD, 12));

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        cardParams.topMargin = dp(8);
        cardParams.bottomMargin = dp(8);

        TextView username = new TextView(requireContext());
        username.setText(
                account.username == null || account.username.trim().isEmpty()
                        ? "Xbox Account"
                        : account.username
        );
        username.setTextSize(19);
        username.setTextColor(COLOR_PRIMARY);
        username.setTypeface(null, Typeface.BOLD);
        card.addView(username);

        TextView xuid = new TextView(requireContext());
        xuid.setText("Xbox XUID: " + safeText(account.xuid));
        xuid.setTextSize(13);
        xuid.setTextColor(COLOR_SECONDARY);

        LinearLayout.LayoutParams xuidParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        xuidParams.topMargin = dp(6);
        card.addView(xuid, xuidParams);

        TextView ownership = new TextView(requireContext());
        ownership.setText(
                account.hasVerifiedBedrockOwnership()
                        ? "Bedrock ownership verified"
                        : "Xbox-authenticated · Bedrock ownership not verified"
        );
        ownership.setTextSize(13);
        ownership.setTextColor(
                account.hasVerifiedBedrockOwnership()
                        ? COLOR_ACCENT
                        : COLOR_SECONDARY
        );

        LinearLayout.LayoutParams ownershipParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
        ownershipParams.topMargin = dp(6);
        card.addView(ownership, ownershipParams);

        View divider = new View(requireContext());
        divider.setBackgroundColor(COLOR_DIVIDER);

        LinearLayout.LayoutParams dividerParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(1)
                );
        dividerParams.topMargin = dp(12);
        dividerParams.bottomMargin = dp(8);
        card.addView(divider, dividerParams);

        LinearLayout actions = new LinearLayout(requireContext());
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setWeightSum(2);

        Button refreshButton = new Button(requireContext());
        refreshButton.setText(
                isRefreshing(account) ? "Refreshing..." : "Refresh"
        );
        refreshButton.setAllCaps(false);
        refreshButton.setTextSize(13);
        refreshButton.setTextColor(COLOR_PRIMARY);
        refreshButton.setBackgroundTintList(
                ColorStateList.valueOf(Color.rgb(75, 75, 75))
        );
        refreshButton.setEnabled(!isRefreshing(account));
        refreshButton.setOnClickListener(v -> refreshAccount(account));

        Button removeButton = new Button(requireContext());
        removeButton.setText("Remove");
        removeButton.setAllCaps(false);
        removeButton.setTextSize(13);
        removeButton.setTextColor(COLOR_PRIMARY);
        removeButton.setBackgroundTintList(
                ColorStateList.valueOf(Color.rgb(110, 55, 55))
        );
        removeButton.setEnabled(!isRefreshing(account));
        removeButton.setOnClickListener(v -> confirmRemove(account));

        LinearLayout.LayoutParams actionButtonParams =
                new LinearLayout.LayoutParams(
                        0,
                        dp(48),
                        1
                );

        LinearLayout.LayoutParams firstButtonParams =
                new LinearLayout.LayoutParams(
                        actionButtonParams
                );
        firstButtonParams.rightMargin = dp(6);

        LinearLayout.LayoutParams secondButtonParams =
                new LinearLayout.LayoutParams(
                        actionButtonParams
                );
        secondButtonParams.leftMargin = dp(6);

        actions.addView(refreshButton, firstButtonParams);
        actions.addView(removeButton, secondButtonParams);

        card.addView(actions);
        accountContainer.addView(card, cardParams);
    }

    private boolean isRefreshing(BedrockAccount account) {
        return account != null
                && account.xuid != null
                && account.xuid.equals(refreshingXuid);
    }

    private String safeText(String value) {
        return value == null || value.trim().isEmpty()
                ? "Unavailable"
                : value;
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

        ProgressListener progressListener = step ->
                Tools.runOnUiThread(() -> {
                    if (isAdded() && statusView != null) {
                        statusView.setText(
                                "Refreshing Xbox account... (" + step + "/5)"
                        );
                    }
                });

        MicrosoftBackgroundLogin.BedrockDoneListener doneListener =
                refreshedAccount -> Tools.runOnUiThread(() -> {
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
                });

        ErrorListener errorListener = error ->
                Tools.runOnUiThread(() -> {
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
                });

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
                        "Remove " + safeText(account.username) +
                        " from this launcher? This only deletes the saved account from this device."
                )
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(
                        "Remove",
                        (dialog, which) -> deleteAccount(account)
                )
                .show();
    }

    private void deleteAccount(BedrockAccount account) {
        PojavApplication.sExecutorService.execute(() -> {
            boolean deleted = false;

            try {
                deleted = BedrockAccountStore.delete(account.xuid);
            } catch (Exception ignored) {
                // Do not expose storage details or credentials.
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