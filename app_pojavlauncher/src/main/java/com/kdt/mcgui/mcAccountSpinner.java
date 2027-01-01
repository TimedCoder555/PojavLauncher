
package com.kdt.mcgui;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.AttributeSet;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.AppCompatSpinner;
import androidx.core.content.res.ResourcesCompat;

import net.kdt.pojavlaunch.PojavProfile;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.listener.DoneListener;
import net.kdt.pojavlaunch.authenticator.listener.ErrorListener;
import net.kdt.pojavlaunch.authenticator.listener.ProgressListener;
import net.kdt.pojavlaunch.authenticator.microsoft.PresentedException;
import net.kdt.pojavlaunch.authenticator.microsoft.MicrosoftBackgroundLogin;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.extra.ExtraListener;
import net.kdt.pojavlaunch.value.MinecraftAccount;
import net.kdt.pojavlaunch.value.BedrockAccount;
import net.kdt.pojavlaunch.value.BedrockAccountStore;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import fr.spse.extended_view.ExtendedTextView;

public class mcAccountSpinner extends AppCompatSpinner
        implements AdapterView.OnItemSelectedListener {

    private static final String TAG = "McAccountSpinner";

    private static final String BEDROCK_SUFFIX = "  · Bedrock";

    public mcAccountSpinner(@NonNull Context context) {
        this(context, null);
    }

    public mcAccountSpinner(
            @NonNull Context context,
            @Nullable AttributeSet attrs
    ) {
        super(context, attrs);
        init();
    }

    private final List<String> mAccountList = new ArrayList<>(2);

    private final HashMap<String, BedrockAccount> mBedrockAccountMap =
            new HashMap<>();

    private MinecraftAccount mSelectecAccount = null;

    private BedrockAccount mSelectedBedrockAccount = null;

    private BitmapDrawable mHeadDrawable;

    private ObjectAnimator mLoginBarAnimator;

    private float mLoginBarWidth = -1;

    private final Paint mLoginBarPaint = new Paint();

    private static final int MAX_LOGIN_STEP = 5;

    private int mLoginStep = 0;

    private final ProgressListener mProgressListener = step -> {
        mLoginStep = step;

        if (mLoginBarAnimator != null) {
            mLoginBarAnimator.cancel();
            mLoginBarAnimator.setFloatValues(
                    mLoginBarWidth,
                    getWidth() / MAX_LOGIN_STEP * mLoginStep
            );
        } else {
            mLoginBarAnimator = ObjectAnimator.ofFloat(
                    this,
                    "LoginBarWidth",
                    mLoginBarWidth,
                    getWidth() / MAX_LOGIN_STEP * mLoginStep
            );
        }

        mLoginBarAnimator.start();
    };

    private final DoneListener mDoneListener = account -> {
        Toast.makeText(
                getContext(),
                R.string.main_login_done,
                Toast.LENGTH_SHORT
        ).show();

        for (String accountName : mAccountList) {
            if (accountName.equals(account.username)) {
                reloadAccounts(true, 0);
                return;
            }
        }

        mSelectecAccount = account;
        mSelectedBedrockAccount = null;

        reloadAccounts(true, 0);
    };

    private final ErrorListener mErrorListener = errorMessage -> {
        mLoginBarPaint.setColor(Color.RED);

        Context context = getContext();

        if (errorMessage instanceof PresentedException) {
            PresentedException exception =
                    (PresentedException) errorMessage;

            Throwable cause = exception.getCause();

            if (cause == null) {
                Tools.dialog(
                        context,
                        context.getString(R.string.global_error),
                        exception.toString(context)
                );
            } else {
                Tools.showError(
                        context,
                        exception.toString(context),
                        exception.getCause()
                );
            }
        } else {
            Tools.showError(context, errorMessage);
        }

        invalidate();
    };

    private final ExtraListener<Uri> mMicrosoftLoginListener =
            (key, value) -> {

        mLoginBarPaint.setColor(
                getResources().getColor(R.color.minebutton_color)
        );

        new MicrosoftBackgroundLogin(
                false,
                value.getQueryParameter("code")
        ).performLogin(
                mProgressListener,
                mDoneListener,
                mErrorListener
        );

        return false;
    };

    private final ExtraListener<String[]> mMojangLoginListener =
            (key, value) -> {

        if (value[1].isEmpty()) {
            MinecraftAccount account = new MinecraftAccount();
            account.username = value[0];

            try {
                account.save();
            } catch (IOException exception) {
                Log.e(TAG, "Failed to save Java account", exception);
            }

            mDoneListener.onLoginDone(account);
        }

        return false;
    };

    @SuppressLint("ClickableViewAccessibility")
    private void init() {
        setBackgroundColor(
                getResources().getColor(R.color.background_status_bar)
        );

        mLoginBarPaint.setColor(
                getResources().getColor(R.color.minebutton_color)
        );

        mLoginBarPaint.setStrokeWidth(
                getResources().getDimensionPixelOffset(R.dimen._2sdp)
        );

        reloadAccounts(true, 0);

        setOnItemSelectedListener(this);

        ExtraCore.addExtraListener(
                ExtraConstants.MOJANG_LOGIN_TODO,
                mMojangLoginListener
        );

        ExtraCore.addExtraListener(
                ExtraConstants.MICROSOFT_LOGIN_TODO,
                mMicrosoftLoginListener
        );
    }

    @Override
    public final void onItemSelected(
            AdapterView<?> parent,
            View view,
            int position,
            long id
    ) {
        if (position == 0) {
            mSelectedBedrockAccount = null;

            if (mAccountList.size() > 1) {
                ExtraCore.setValue(
                        ExtraConstants.SELECT_AUTH_METHOD,
                        true
                );
            }

            return;
        }

        pickAccount(position);

        if (mSelectecAccount != null) {
            performLogin(mSelectecAccount);
        }
    }

    @Override
    public final void onNothingSelected(AdapterView<?> parent) {
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (mLoginBarWidth == -1) {
            mLoginBarWidth = getWidth();
        }

        float bottom =
                getHeight() - mLoginBarPaint.getStrokeWidth() / 2;

        canvas.drawLine(
                0,
                bottom,
                mLoginBarWidth,
                bottom,
                mLoginBarPaint
        );
    }

    public void removeCurrentAccount() {
        removeAccount(getSelectedItemPosition());
    }

    private void removeAccount(int position) {
        if (position <= 0 || position >= mAccountList.size()) {
            return;
        }

        String accountName = mAccountList.get(position);

        BedrockAccount bedrockAccount =
                mBedrockAccountMap.get(accountName);

        if (bedrockAccount != null) {
            removeBedrockAccount(bedrockAccount);
            return;
        }

        File accountFile = new File(
                Tools.DIR_ACCOUNT_NEW,
                accountName + ".json"
        );

        if (accountFile.exists() && !accountFile.delete()) {
            Toast.makeText(
                    getContext(),
                    "Could not remove Java account.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (mSelectecAccount != null
                && accountName.equals(mSelectecAccount.username)) {
            mSelectecAccount = null;
        }

        reloadAccounts(true, 0);
    }

    private void removeBedrockAccount(BedrockAccount account) {
        if (account == null) {
            return;
        }

        new AlertDialog.Builder(getContext())
                .setTitle("Remove Bedrock account?")
                .setMessage(
                        "Remove " + account.username
                                + " from this launcher?"
                )
                .setNegativeButton(
                        android.R.string.cancel,
                        null
                )
                .setPositiveButton(
                        R.string.global_delete,
                        (dialog, which) -> {
                            try {
                                boolean deleted =
                                        BedrockAccountStore.delete(account.xuid);

                                if (!deleted) {
                                    Toast.makeText(
                                            getContext(),
                                            "Account was not found.",
                                            Toast.LENGTH_SHORT
                                    ).show();
                                }

                                if (mSelectedBedrockAccount != null
                                        && account.xuid.equals(
                                                mSelectedBedrockAccount.xuid
                                        )) {
                                    mSelectedBedrockAccount = null;
                                }

                                reloadAccounts(true, 0);

                            } catch (Exception exception) {
                                Log.e(
                                        TAG,
                                        "Failed to remove Bedrock account",
                                        exception
                                );

                                Toast.makeText(
                                        getContext(),
                                        "Could not remove Bedrock account.",
                                        Toast.LENGTH_LONG
                                ).show();
                            }
                        }
                )
                .show();
    }

    @Keep
    public void setLoginBarWidth(float value) {
        mLoginBarWidth = value;
        invalidate();
    }

    public boolean isAccountOnline() {
        return mSelectecAccount != null
                && mSelectecAccount.accessToken != null
                && !mSelectecAccount.accessToken.equals("0");
    }

    public MinecraftAccount getSelectedAccount() {
        return mSelectecAccount;
    }

    public BedrockAccount getSelectedBedrockAccount() {
        return mSelectedBedrockAccount;
    }

    public boolean isBedrockAccountSelected() {
        return mSelectedBedrockAccount != null;
    }

    public int getLoginState() {
        return mLoginStep;
    }

    public boolean isLoginDone() {
        return mLoginStep >= MAX_LOGIN_STEP;
    }

    public void reloadAccountsFromFiles() {
        reloadAccounts(true, 0);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setNoAccountBehavior() {
        if (mAccountList.size() != 1) {
            setOnTouchListener(null);
            return;
        }

        setOnTouchListener((view, event) -> {
            if (event.getAction() != MotionEvent.ACTION_UP) {
                return false;
            }

            ExtraCore.setValue(
                    ExtraConstants.SELECT_AUTH_METHOD,
                    true
            );

            return true;
        });
    }

    private void reloadAccounts(
            boolean fromFiles,
            int overridePosition
    ) {
        String previousBedrockXuid =
                mSelectedBedrockAccount == null
                        ? null
                        : mSelectedBedrockAccount.xuid;

        String previousJavaUsername =
                mSelectecAccount == null
                        ? null
                        : mSelectecAccount.username;

        if (fromFiles) {
            mAccountList.clear();
            mBedrockAccountMap.clear();

            mAccountList.add(
                    getContext().getString(R.string.main_add_account)
            );

            File accountFolder = new File(Tools.DIR_ACCOUNT_NEW);

            String[] javaFiles = accountFolder.list();

            if (javaFiles != null) {
                for (String fileName : javaFiles) {
                    if (fileName.endsWith(".json")) {
                        mAccountList.add(
                                fileName.substring(
                                        0,
                                        fileName.length() - 5
                                )
                        );
                    }
                }
            }

            try {
                List<BedrockAccount> bedrockAccounts =
                        BedrockAccountStore.loadAll();

                for (BedrockAccount account : bedrockAccounts) {
                    if (account == null
                            || account.xuid == null
                            || account.username == null) {
                        continue;
                    }

                    String displayName =
                            account.username + BEDROCK_SUFFIX;

                    mBedrockAccountMap.put(
                            displayName,
                            account
                    );

                    if (!mAccountList.contains(displayName)) {
                        mAccountList.add(displayName);
                    }
                }

            } catch (Exception exception) {
                Log.e(
                        TAG,
                        "Could not load Bedrock accounts",
                        exception
                );
            }
        }

        String[] accountArray =
                mAccountList.toArray(new String[0]);

        AccountAdapter accountAdapter = new AccountAdapter(
                getContext(),
                R.layout.item_minecraft_account,
                accountArray
        );

        accountAdapter.setDropDownViewResource(
                R.layout.item_minecraft_account
        );

        setAdapter(accountAdapter);

        int selectedPosition = overridePosition;

        if (selectedPosition == 0) {
            selectedPosition = -1;

            if (previousBedrockXuid != null) {
                for (int i = 1; i < mAccountList.size(); i++) {
                    BedrockAccount account =
                            mBedrockAccountMap.get(mAccountList.get(i));

                    if (account != null
                            && previousBedrockXuid.equals(account.xuid)) {
                        selectedPosition = i;
                        break;
                    }
                }
            }

            if (selectedPosition == -1 && previousJavaUsername != null) {
                selectedPosition =
                        mAccountList.indexOf(previousJavaUsername);
            }
        }

        pickAccount(selectedPosition);

        if (mSelectecAccount != null) {
            performLogin(mSelectecAccount);
        }

        setNoAccountBehavior();
    }

    private void performLogin(MinecraftAccount minecraftAccount) {
        if (minecraftAccount == null || minecraftAccount.isLocal()) {
            return;
        }

        mLoginBarPaint.setColor(
                getResources().getColor(R.color.minebutton_color)
        );

        if (minecraftAccount.isMicrosoft) {
            if (System.currentTimeMillis() > minecraftAccount.expiresAt) {
                new MicrosoftBackgroundLogin(
                        true,
                        minecraftAccount.msaRefreshToken
                ).performLogin(
                        mProgressListener,
                        mDoneListener,
                        mErrorListener
                );
            }
        }
    }

    private void pickAccount(int position) {
        if (position > 0 && position < mAccountList.size()) {
            String selectedName = mAccountList.get(position);

            BedrockAccount bedrockAccount =
                    mBedrockAccountMap.get(selectedName);

            if (bedrockAccount != null) {
                mSelectedBedrockAccount = bedrockAccount;
                mSelectecAccount = null;

                setSelection(position);
                setImageFromSelectedAccount();

                return;
            }

            mSelectedBedrockAccount = null;

            PojavProfile.setCurrentProfile(
                    getContext(),
                    selectedName
            );

            MinecraftAccount selectedAccount =
                    PojavProfile.getCurrentProfileContent(
                            getContext(),
                            selectedName
                    );

            if (selectedAccount == null) {
                reloadAccounts(true, 0);
                setSelection(0);
                return;
            }

            mSelectecAccount = selectedAccount;
            setSelection(position);

        } else {
            mSelectedBedrockAccount = null;

            MinecraftAccount selectedAccount =
                    PojavProfile.getCurrentProfileContent(
                            getContext(),
                            null
                    );

            mSelectecAccount = selectedAccount;

            int spinnerPosition = selectedAccount == null
                    ? (mAccountList.size() <= 1 ? 0 : 1)
                    : mAccountList.indexOf(selectedAccount.username);

            if (spinnerPosition < 0) {
                spinnerPosition = 0;
            }

            if (spinnerPosition > 0
                    && mBedrockAccountMap.containsKey(
                            mAccountList.get(spinnerPosition)
                    )) {
                spinnerPosition = 0;
            }

            setSelection(spinnerPosition, false);
        }

        setImageFromSelectedAccount();
    }

    @Deprecated
    private void setImageFromSelectedAccount() {
        BitmapDrawable oldBitmapDrawable = mHeadDrawable;

        if (mSelectecAccount != null) {
            View layout = getSelectedView();

            if (layout != null) {
                ExtendedTextView view =
                        layout.findViewById(R.id.account_item);

                Bitmap bitmap = mSelectecAccount.getSkinFace();

                if (bitmap != null) {
                    mHeadDrawable = new BitmapDrawable(
                            getResources(),
                            bitmap
                    );

                    view.setCompoundDrawables(
                            mHeadDrawable,
                            null,
                            null,
                            null
                    );
                } else {
                    view.setCompoundDrawables(
                            null,
                            null,
                            null,
                            null
                    );
                }

                view.postProcessDrawables();
            }
        } else {
            View layout = getSelectedView();

            if (layout != null) {
                ExtendedTextView view =
                        layout.findViewById(R.id.account_item);

                view.setCompoundDrawables(
                        null,
                        null,
                        null,
                        null
                );

                view.postProcessDrawables();
            }

            mHeadDrawable = null;
        }

        if (oldBitmapDrawable != null
                && oldBitmapDrawable != mHeadDrawable) {
            oldBitmapDrawable.getBitmap().recycle();
        }
    }

    private class AccountAdapter extends ArrayAdapter<String> {

        private final HashMap<String, Drawable> mImageCache =
                new HashMap<>();

        AccountAdapter(
                @NonNull Context context,
                int resource,
                @NonNull String[] objects
        ) {
            super(context, resource, objects);
        }

        @NonNull
        @Override
        public View getDropDownView(
                int position,
                @Nullable View convertView,
                @NonNull ViewGroup parent
        ) {
            if (convertView == null) {
                convertView = LayoutInflater.from(parent.getContext())
                        .inflate(
                                R.layout.item_minecraft_account,
                                parent,
                                false
                        );
            }

            ExtendedTextView textView =
                    convertView.findViewById(R.id.account_item);

            ImageView deleteButton =
                    convertView.findViewById(
                            R.id.delete_account_button
                    );

            String item = getItem(position);

            textView.setText(item);

            if (position == 0) {
                textView.setCompoundDrawables(
                        ResourcesCompat.getDrawable(
                                parent.getResources(),
                                R.drawable.ic_add,
                                null
                        ),
                        null,
                        null,
                        null
                );

                deleteButton.setVisibility(View.GONE);

            } else {
                boolean isBedrock =
                        mBedrockAccountMap.containsKey(item);

                if (isBedrock) {
                    textView.setCompoundDrawables(
                            null,
                            null,
                            null,
                            null
                    );
                } else {
                    Drawable accountHead = mImageCache.get(item);

                    if (accountHead == null) {
                        Bitmap skin =
                                MinecraftAccount.getSkinFace(item);

                        if (skin != null) {
                            accountHead = new BitmapDrawable(
                                    parent.getResources(),
                                    skin
                            );

                            mImageCache.put(item, accountHead);
                        }
                    }

                    textView.setCompoundDrawables(
                            accountHead,
                            null,
                            null,
                            null
                    );
                }

                deleteButton.setVisibility(View.VISIBLE);

                deleteButton.setOnClickListener(
                        view -> showDeleteDialog(
                                getContext(),
                                position
                        )
                );
            }

            return convertView;
        }

        @NonNull
        @Override
        public View getView(
                int position,
                @Nullable View convertView,
                @NonNull ViewGroup parent
        ) {
            View view = getDropDownView(
                    position,
                    convertView,
                    parent
            );

            view.findViewById(
                    R.id.delete_account_button
            ).setVisibility(View.GONE);

            return view;
        }

        private void showDeleteDialog(
                Context context,
                int position
        ) {
            String item = getItem(position);

            boolean isBedrock =
                    item != null
                            && mBedrockAccountMap.containsKey(item);

            new AlertDialog.Builder(context)
                    .setMessage(
                            isBedrock
                                    ? "Remove this Bedrock account from this device?"
                                    : context.getString(
                                            R.string.warning_remove_account
                                    )
                    )
                    .setPositiveButton(
                            android.R.string.cancel,
                            null
                    )
                    .setNeutralButton(
                            R.string.global_delete,
                            (dialog, which) -> removeAccount(position)
                    )
                    .show();
        }
    }
}
