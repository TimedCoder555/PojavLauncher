
package net.kdt.pojavlaunch.fragments;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;

public class MicrosoftLoginFragment extends Fragment {
    public static final String TAG = "MICROSOFT_LOGIN_FRAGMENT";

    public static final String ARG_BEDROCK_LOGIN =
            "arg_bedrock_login";

    private WebView mWebview;

    // Tracks whether the WebView currently has its active client.
    private boolean mBlankClient = true;

    @Override
    public View onCreateView(
            LayoutInflater inflater,
            ViewGroup container,
            Bundle savedInstanceState
    ) {
        mWebview = (WebView) inflater.inflate(
                R.layout.fragment_microsoft_login,
                container,
                false
        );

        setWebViewSettings();

        if (savedInstanceState == null) {
            startNewSession();
        } else {
            restoreWebViewState(savedInstanceState);
        }

        return mWebview;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setWebViewSettings() {
        WebSettings settings = mWebview.getSettings();
        settings.setJavaScriptEnabled(true);

        mWebview.setWebViewClient(new WebViewTrackClient());
        mBlankClient = false;
    }

    private void startNewSession() {
        CookieManager.getInstance().removeAllCookies(b -> {
            if (!isAdded() || mWebview == null) return;

            mWebview.clearHistory();
            mWebview.clearCache(true);
            mWebview.clearFormData();
            mWebview.clearHistory();

            mWebview.loadUrl(
                    "https://login.live.com/oauth20_authorize.srf" +
                    "?client_id=00000000402b5328" +
                    "&response_type=code" +
                    "&scope=service%3A%3Auser.auth.xboxlive.com%3A%3AMBI_SSL" +
                    "&redirect_url=https%3A%2F%2Flogin.live.com%2Foauth20_desktop.srf"
            );
        });
    }

    private void restoreWebViewState(Bundle savedInstanceState) {
        Log.i("MSAuthFragment", "Restoring state...");

        if (mWebview.restoreState(savedInstanceState) == null) {
            Log.w(
                    "MSAuthFragment",
                    "Failed to restore state, starting afresh"
            );

            startNewSession();
        }
    }

    @Override
    public void onStart() {
        super.onStart();

        if (mBlankClient && mWebview != null) {
            mWebview.setWebViewClient(new WebViewTrackClient());
            mBlankClient = false;
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        if (mWebview != null) {
            mWebview.setWebViewClient(new WebViewClient());
            mBlankClient = true;

            super.onSaveInstanceState(outState);
            mWebview.saveState(outState);
        } else {
            super.onSaveInstanceState(outState);
        }
    }

    public boolean canGoBack() {
        return mWebview != null && mWebview.canGoBack();
    }

    public void goBack() {
        if (mWebview != null) {
            mWebview.goBack();
        }
    }

    private boolean isBedrockLogin() {
        Bundle arguments = getArguments();

        return arguments != null &&
                arguments.getBoolean(ARG_BEDROCK_LOGIN, false);
    }

    class WebViewTrackClient extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(
                WebView view,
                String url
        ) {
            if (url.startsWith("ms-xal-00000000402b5328")) {

                Uri callbackUri = Uri.parse(url);

                String callbackKey = isBedrockLogin()
                        ? ExtraConstants.BEDROCK_MICROSOFT_LOGIN_TODO
                        : ExtraConstants.MICROSOFT_LOGIN_TODO;

                ExtraCore.setValue(callbackKey, callbackUri);

                Toast.makeText(
                        view.getContext(),
                        "Login started !",
                        Toast.LENGTH_SHORT
                ).show();

                if (isAdded()) {
                    Tools.backToMainMenu(requireActivity());
                }

                return true;
            }

            // The user may cancel the Microsoft login.
            if (url.contains("res=cancel")) {
                if (isAdded()) {
                    requireActivity().onBackPressed();
                }

                return true;
            }

            return super.shouldOverrideUrlLoading(view, url);
        }

        @Override
        public void onPageStarted(
                WebView view,
                String url,
                Bitmap favicon
        ) {}

        @Override
        public void onPageFinished(
                WebView view,
                String url
        ) {}
    }
}
