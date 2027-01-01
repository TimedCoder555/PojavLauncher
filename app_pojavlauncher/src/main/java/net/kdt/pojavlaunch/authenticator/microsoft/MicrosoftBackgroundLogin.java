package net.kdt.pojavlaunch.authenticator.microsoft;

import static net.kdt.pojavlaunch.PojavApplication.sExecutorService;

import android.util.ArrayMap;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.kdt.mcgui.ProgressLayout;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.listener.DoneListener;
import net.kdt.pojavlaunch.authenticator.listener.ErrorListener;
import net.kdt.pojavlaunch.authenticator.listener.ProgressListener;
import net.kdt.pojavlaunch.value.BedrockAccount;
import net.kdt.pojavlaunch.value.BedrockAccountStore;
import net.kdt.pojavlaunch.value.MinecraftAccount;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.ProtocolException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public class MicrosoftBackgroundLogin {

    private static final String TAG = "MicrosoftAuth";

    private static final String authTokenUrl =
            "https://login.live.com/oauth20_token.srf";

    private static final String xblAuthUrl =
            "https://user.auth.xboxlive.com/user/authenticate";

    private static final String xstsAuthUrl =
            "https://xsts.auth.xboxlive.com/xsts/authorize";

    private static final String mcLoginUrl =
            "https://api.minecraftservices.com/authentication/login_with_xbox";

    private static final String mcProfileUrl =
            "https://api.minecraftservices.com/minecraft/profile";

    private static final String mcStoreUrl =
            "https://api.minecraftservices.com/entitlements/mcstore";

    /*
     * Java Edition relying party.
     * Keep this unchanged for the existing Java login flow.
     */
    private static final String JAVA_XSTS_RELYING_PARTY =
            "rp://api.minecraftservices.com/";

    /*
     * Xbox identity relying party.
     * Used separately by the Bedrock account flow.
     */
    private static final String XBOX_IDENTITY_RELYING_PARTY =
            "https://xboxlive.com";

    private final boolean mIsRefresh;
    private final String mAuthCode;

    private static final Map<Long, Integer> XSTS_ERRORS;

    static {
        XSTS_ERRORS = new ArrayMap<>();

        XSTS_ERRORS.put(2148916233L, R.string.xerr_no_account);
        XSTS_ERRORS.put(2148916235L, R.string.xerr_not_available);
        XSTS_ERRORS.put(2148916236L, R.string.xerr_adult_verification);
        XSTS_ERRORS.put(2148916237L, R.string.xerr_adult_verification);
        XSTS_ERRORS.put(2148916238L, R.string.xerr_child);
    }

    public String msRefreshToken;
    public String mcName;
    public String mcToken;
    public String mcUuid;

    public boolean doesOwnGame;
    public long expiresAt;

    private String xboxAccessToken;
    private String xboxUserHash;
    private String xboxXuid;
    private String xboxGamertag;

    private long xboxExpiresAt;

    public interface BedrockDoneListener {
        void onBedrockLoginDone(@NonNull BedrockAccount account);
    }

    public MicrosoftBackgroundLogin(
            boolean isRefresh,
            String authCode
    ) {
        mIsRefresh = isRefresh;
        mAuthCode = authCode;
    }

    // ---------------------------------------------------------
    // JAVA EDITION LOGIN
    // ---------------------------------------------------------

    public void performLogin(
            @Nullable final ProgressListener progressListener,
            @Nullable final DoneListener doneListener,
            @Nullable final ErrorListener errorListener
    ) {

        sExecutorService.execute(() -> {

            try {

                notifyProgress(progressListener, 1);

                String accessToken =
                        acquireAccessToken(mIsRefresh, mAuthCode);

                notifyProgress(progressListener, 2);

                String xboxLiveToken =
                        acquireXBLToken(accessToken);

                notifyProgress(progressListener, 3);

                /*
                 * Java Edition continues using the Minecraft
                 * Services relying party.
                 */
                String[] xsts =
                        acquireXsts(xboxLiveToken);

                notifyProgress(progressListener, 4);

                String minecraftToken =
                        acquireMinecraftToken(xsts[0], xsts[1]);

                notifyProgress(progressListener, 5);

                fetchOwnedItems(minecraftToken);

                checkMcProfile(minecraftToken);

                MinecraftAccount account =
                        MinecraftAccount.load(mcName);

                if (account == null) {
                    account = new MinecraftAccount();
                }

                account.xuid = xsts[2] == null ? "" : xsts[2];

                account.clientToken = "0";
                account.accessToken = minecraftToken;
                account.username = mcName;
                account.profileId = mcUuid;
                account.isMicrosoft = true;
                account.msaRefreshToken = msRefreshToken;
                account.expiresAt = expiresAt;

                account.updateSkinFace();
                account.save();

                if (doneListener != null) {

                    MinecraftAccount finalAccount = account;

                    Tools.runOnUiThread(
                            () -> doneListener.onLoginDone(finalAccount)
                    );
                }

            } catch (Exception exception) {

                Log.e(TAG, "Java account authentication failed");

                if (errorListener != null) {
                    Tools.runOnUiThread(
                            () -> errorListener.onLoginError(exception)
                    );
                }

            } finally {

                ProgressLayout.clearProgress(
                        ProgressLayout.AUTHENTICATE_MICROSOFT
                );
            }
        });
    }

    // ---------------------------------------------------------
    // BEDROCK LOGIN
    // ---------------------------------------------------------

    public void performBedrockLogin(
            @Nullable final ProgressListener progressListener,
            @Nullable final BedrockDoneListener doneListener,
            @Nullable final ErrorListener errorListener
    ) {

        sExecutorService.execute(() -> {

            String currentStage = "Starting";

            BedrockAuthLogger.begin();

            try {

                notifyProgress(progressListener, 1);

                currentStage = "Microsoft token exchange";
                BedrockAuthLogger.step(currentStage);

                String microsoftAccessToken =
                        acquireAccessToken(mIsRefresh, mAuthCode);

                notifyProgress(progressListener, 2);

                currentStage = "Xbox Live authentication";
                BedrockAuthLogger.step(currentStage);

                xboxAccessToken =
                        acquireXBLToken(microsoftAccessToken);

                notifyProgress(progressListener, 3);

                /*
                 * Request Xbox identity claims separately.
                 * This is NOT the Minecraft Services XSTS token.
                 */
                currentStage = "Xbox identity XSTS authentication";
                BedrockAuthLogger.step(currentStage);

                String[] xsts =
                        acquireXsts(
                                xboxAccessToken,
                                XBOX_IDENTITY_RELYING_PARTY
                        );

                notifyProgress(progressListener, 4);

                xboxUserHash = xsts[0];
                xboxXuid = xsts[2];
                xboxGamertag = xsts[3];

                currentStage = "Validate Xbox XUID";
                BedrockAuthLogger.step(currentStage);

                if (xboxXuid == null || xboxXuid.trim().isEmpty()) {
                    throw new IOException(
                            "Xbox XUID is missing."
                    );
                }

                currentStage = "Validate Microsoft refresh token";
                BedrockAuthLogger.step(currentStage);

                if (msRefreshToken == null
                        || msRefreshToken.trim().isEmpty()) {
                    throw new IOException(
                            "Microsoft refresh token is missing."
                    );
                }

                BedrockAccount account = new BedrockAccount();

                account.username =
                        xboxGamertag == null || xboxGamertag.trim().isEmpty()
                                ? "Xbox User"
                                : xboxGamertag;

                account.xuid = xboxXuid;
                account.msaRefreshToken = msRefreshToken;
                account.xboxAccessToken = xboxAccessToken;
                account.expiresAt = expiresAt;
                account.xboxExpiresAt = xboxExpiresAt;

                account.isXboxAuthenticated = true;

                /*
                 * Xbox authentication does not prove
                 * Minecraft Bedrock ownership.
                 */
                account.isBedrockOwnershipVerified = false;

                account.accountType = "BEDROCK";

                notifyProgress(progressListener, 5);

                currentStage = "Save encrypted Bedrock account";
                BedrockAuthLogger.step(currentStage);

                BedrockAccountStore.save(account);

                BedrockAuthLogger.success();

                if (doneListener != null) {
                    Tools.runOnUiThread(
                            () -> doneListener.onBedrockLoginDone(account)
                    );
                }

            } catch (Exception exception) {

                BedrockAuthLogger.failure(currentStage, exception);

                Log.e(TAG, "Bedrock account authentication failed");

                if (errorListener != null) {
                    Tools.runOnUiThread(
                            () -> errorListener.onLoginError(exception)
                    );
                }

            } finally {

                ProgressLayout.clearProgress(
                        ProgressLayout.AUTHENTICATE_MICROSOFT
                );
            }
        });
    }

    // ---------------------------------------------------------
    // BEDROCK TOKEN REFRESH
    // ---------------------------------------------------------

    public void performBedrockRefresh(
            @NonNull final BedrockAccount existingAccount,
            @Nullable final ProgressListener progressListener,
            @Nullable final BedrockDoneListener doneListener,
            @Nullable final ErrorListener errorListener
    ) {

        sExecutorService.execute(() -> {

            String currentStage = "Starting Bedrock refresh";

            BedrockAuthLogger.begin();

            try {

                currentStage = "Validate saved Xbox account";
                BedrockAuthLogger.step(currentStage);

                if (!existingAccount.hasValidXboxIdentity()) {
                    throw new IOException(
                            "Saved Xbox account is incomplete."
                    );
                }

                if (existingAccount.msaRefreshToken == null
                        || existingAccount.msaRefreshToken.trim().isEmpty()) {
                    throw new IOException(
                            "Saved account has no Microsoft refresh token."
                    );
                }

                notifyProgress(progressListener, 1);

                currentStage = "Refresh Microsoft token";
                BedrockAuthLogger.step(currentStage);

                String microsoftAccessToken =
                        acquireAccessToken(
                                true,
                                existingAccount.msaRefreshToken
                        );

                notifyProgress(progressListener, 2);

                currentStage = "Refresh Xbox Live token";
                BedrockAuthLogger.step(currentStage);

                xboxAccessToken =
                        acquireXBLToken(microsoftAccessToken);

                notifyProgress(progressListener, 3);

                currentStage = "Refresh Xbox identity XSTS token";
                BedrockAuthLogger.step(currentStage);

                String[] xsts =
                        acquireXsts(
                                xboxAccessToken,
                                XBOX_IDENTITY_RELYING_PARTY
                        );

                notifyProgress(progressListener, 4);

                currentStage = "Verify saved Xbox identity";
                BedrockAuthLogger.step(currentStage);

                String refreshedXuid = xsts[2];

                if (refreshedXuid == null
                        || refreshedXuid.trim().isEmpty()
                        || !existingAccount.xuid.equals(refreshedXuid)) {
                    throw new IOException(
                            "Refreshed Xbox identity does not match saved account."
                    );
                }

                BedrockAccount refreshedAccount =
                        new BedrockAccount();

                refreshedAccount.username =
                        xsts[3] == null || xsts[3].trim().isEmpty()
                                ? existingAccount.username
                                : xsts[3];

                refreshedAccount.xuid = existingAccount.xuid;
                refreshedAccount.msaRefreshToken = msRefreshToken;
                refreshedAccount.xboxAccessToken = xboxAccessToken;
                refreshedAccount.expiresAt = expiresAt;
                refreshedAccount.xboxExpiresAt = xboxExpiresAt;

                refreshedAccount.isXboxAuthenticated = true;

                refreshedAccount.isBedrockOwnershipVerified =
                        existingAccount.isBedrockOwnershipVerified;

                refreshedAccount.accountType = "BEDROCK";

                notifyProgress(progressListener, 5);

                currentStage = "Save refreshed Bedrock account";
                BedrockAuthLogger.step(currentStage);

                BedrockAccountStore.save(refreshedAccount);

                BedrockAuthLogger.success();

                if (doneListener != null) {
                    Tools.runOnUiThread(
                            () -> doneListener.onBedrockLoginDone(
                                    refreshedAccount
                            )
                    );
                }

            } catch (Exception exception) {

                BedrockAuthLogger.failure(currentStage, exception);

                Log.e(TAG, "Bedrock account refresh failed");

                if (errorListener != null) {
                    Tools.runOnUiThread(
                            () -> errorListener.onLoginError(exception)
                    );
                }

            } finally {

                ProgressLayout.clearProgress(
                        ProgressLayout.AUTHENTICATE_MICROSOFT
                );
            }
        });
    }

    // ---------------------------------------------------------
    // MICROSOFT TOKEN EXCHANGE
    // ---------------------------------------------------------

    public String acquireAccessToken(
            boolean isRefresh,
            String authCode
    ) throws IOException, JSONException {

        URL url = new URL(authTokenUrl);

        String formData = convertToFormData(
                "client_id", "00000000402b5328",
                isRefresh ? "refresh_token" : "code", authCode,
                "grant_type",
                isRefresh ? "refresh_token" : "authorization_code",
                "redirect_url",
                "https://login.live.com/oauth20_desktop.srf",
                "scope",
                "service::user.auth.xboxlive.com::MBI_SSL"
        );

        HttpURLConnection conn =
                (HttpURLConnection) url.openConnection();

        try {

            conn.setRequestProperty(
                    "Content-Type",
                    "application/x-www-form-urlencoded"
            );

            conn.setRequestProperty("charset", "utf-8");

            conn.setRequestMethod("POST");

            conn.setUseCaches(false);
            conn.setDoInput(true);
            conn.setDoOutput(true);

            conn.connect();

            try (OutputStream output = conn.getOutputStream()) {
                output.write(
                        formData.getBytes(StandardCharsets.UTF_8)
                );
            }

            if (isSuccessful(conn)) {

                JSONObject response =
                        new JSONObject(Tools.read(conn.getInputStream()));

                msRefreshToken =
                        response.getString("refresh_token");

                long expiresIn =
                        response.optLong("expires_in", 3600L);

                expiresAt =
                        System.currentTimeMillis()
                                + expiresIn * 1000L;

                return response.getString("access_token");
            }

            throw getResponseThrowable(conn);

        } finally {
            conn.disconnect();
        }
    }

    // ---------------------------------------------------------
    // XBOX LIVE AUTHENTICATION
    // ---------------------------------------------------------

    private String acquireXBLToken(
            String accessToken
    ) throws IOException, JSONException {

        URL url = new URL(xblAuthUrl);

        JSONObject data = new JSONObject();
        JSONObject properties = new JSONObject();

        properties.put("AuthMethod", "RPS");
        properties.put("SiteName", "user.auth.xboxlive.com");
        properties.put("RpsTicket", accessToken);

        data.put("Properties", properties);
        data.put("RelyingParty", "http://auth.xboxlive.com");
        data.put("TokenType", "JWT");

        String request = data.toString();

        HttpURLConnection conn =
                (HttpURLConnection) url.openConnection();

        try {

            setCommonProperties(conn, request);

            conn.connect();

            try (OutputStream output = conn.getOutputStream()) {
                output.write(
                        request.getBytes(StandardCharsets.UTF_8)
                );
            }

            if (isSuccessful(conn)) {

                JSONObject response =
                        new JSONObject(Tools.read(conn.getInputStream()));

                xboxExpiresAt =
                        parseXboxExpiry(
                                response.optString("NotAfter", null)
                        );

                return response.getString("Token");
            }

            throw getResponseThrowable(conn);

        } finally {
            conn.disconnect();
        }
    }

    // ---------------------------------------------------------
    // XBOX TOKEN EXPIRY PARSER
    // ---------------------------------------------------------

    private static long parseXboxExpiry(
            @Nullable String notAfter
    ) {

        if (notAfter == null || notAfter.trim().isEmpty()) {
            return 0L;
        }

        try {

            String value = notAfter.trim();

            if (!value.endsWith("Z")) {
                return 0L;
            }

            int dotIndex = value.indexOf('.');
            int zIndex = value.length() - 1;

            if (dotIndex < 0) {

                value = value.substring(0, zIndex) + ".000Z";

            } else {

                String fraction =
                        value.substring(dotIndex + 1, zIndex);

                if (fraction.isEmpty()) {
                    return 0L;
                }

                for (int i = 0; i < fraction.length(); i++) {
                    if (!Character.isDigit(fraction.charAt(i))) {
                        return 0L;
                    }
                }

                if (fraction.length() > 3) {
                    fraction = fraction.substring(0, 3);
                } else {
                    while (fraction.length() < 3) {
                        fraction += "0";
                    }
                }

                value = value.substring(0, dotIndex + 1)
                        + fraction + "Z";
            }

            SimpleDateFormat format =
                    new SimpleDateFormat(
                            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                            Locale.US
                    );

            format.setLenient(false);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));

            ParsePosition position = new ParsePosition(0);
            Date parsed = format.parse(value, position);

            if (parsed == null
                    || position.getIndex() != value.length()) {
                return 0L;
            }

            long timestamp = parsed.getTime();

            return timestamp > 0L ? timestamp : 0L;

        } catch (Exception exception) {
            return 0L;
        }
    }

    // ---------------------------------------------------------
    // XBOX XSTS AUTHENTICATION
    // ---------------------------------------------------------

    /*
     * Default overload:
     * Used by Java Edition and preserves its original behavior.
     */
    private @NonNull String[] acquireXsts(
            String xblToken
    ) throws IOException, JSONException {

        return acquireXsts(
                xblToken,
                JAVA_XSTS_RELYING_PARTY
        );
    }

    /*
     * Relying-party overload:
     * Used by Bedrock to request Xbox identity claims.
     *
     * Returns:
     * [0] Xbox User Hash (uhs)
     * [1] XSTS token
     * [2] Xbox User ID (xid)
     * [3] Gamertag (gtg)
     */
    private @NonNull String[] acquireXsts(
            String xblToken,
            String relyingParty
    ) throws IOException, JSONException {

        URL url = new URL(xstsAuthUrl);

        JSONObject data = new JSONObject();
        JSONObject properties = new JSONObject();

        properties.put("SandboxId", "RETAIL");

        properties.put(
                "UserTokens",
                new JSONArray(Collections.singleton(xblToken))
        );

        data.put("Properties", properties);
        data.put("RelyingParty", relyingParty);
        data.put("TokenType", "JWT");

        String request = data.toString();

        HttpURLConnection conn =
                (HttpURLConnection) url.openConnection();

        try {

            setCommonProperties(conn, request);

            conn.setRequestProperty(
                    "x-xbl-contract-version",
                    "1"
            );

            conn.connect();

            try (OutputStream output = conn.getOutputStream()) {
                output.write(
                        request.getBytes(StandardCharsets.UTF_8)
                );
            }

            int responseCode = conn.getResponseCode();

            if (XBOX_IDENTITY_RELYING_PARTY.equals(relyingParty)) {
                BedrockAuthLogger.httpStatus(responseCode);
            }

            if (responseCode >= 200 && responseCode < 300) {

                JSONObject response =
                        new JSONObject(Tools.read(conn.getInputStream()));

                JSONObject displayClaims =
                        response.getJSONObject("DisplayClaims");

                JSONArray xui =
                        displayClaims.getJSONArray("xui");

                if (xui.length() == 0) {
                    throw new IOException(
                            "Xbox identity claims were empty."
                    );
                }

                JSONObject userClaims =
                        xui.getJSONObject(0);

                String uhs =
                        userClaims.optString("uhs", "");

                String xstsToken =
                        response.getString("Token");

                String xuid =
                        userClaims.optString("xid", "");

                String gamertag =
                        userClaims.optString("gtg", "");

                return new String[] {
                        uhs,
                        xstsToken,
                        xuid,
                        gamertag
                };
            }

            if (responseCode == 401) {

                String responseContents =
                        Tools.read(conn.getErrorStream());

                JSONObject response =
                        new JSONObject(responseContents);

                long xerr =
                        response.optLong("XErr", -1);

                BedrockAuthLogger.xboxError(xerr);

                Integer localeId =
                        XSTS_ERRORS.get(xerr);

                if (localeId != null) {

                    throw new PresentedException(
                            new RuntimeException(
                                    "Xbox authentication was rejected."
                            ),
                            localeId
                    );
                }

                throw new PresentedException(
                        new RuntimeException(
                                "Xbox authentication was rejected."
                        ),
                        R.string.xerr_unknown,
                        xerr
                );
            }

            throw getResponseThrowable(conn);

        } finally {
            conn.disconnect();
        }
    }

    // ---------------------------------------------------------
    // MINECRAFT JAVA TOKEN
    // ---------------------------------------------------------

    private String acquireMinecraftToken(
            String xblUhs,
            String xblXsts
    ) throws IOException, JSONException {

        URL url = new URL(mcLoginUrl);

        JSONObject data = new JSONObject();

        data.put(
                "identityToken",
                "XBL3.0 x=" + xblUhs + ";" + xblXsts
        );

        String request = data.toString();

        HttpURLConnection conn =
                (HttpURLConnection) url.openConnection();

        try {

            setCommonProperties(conn, request);

            conn.connect();

            try (OutputStream output = conn.getOutputStream()) {
                output.write(
                        request.getBytes(StandardCharsets.UTF_8)
                );
            }

            if (isSuccessful(conn)) {

                JSONObject response =
                        new JSONObject(Tools.read(conn.getInputStream()));

                mcToken =
                        response.getString("access_token");

                long expiresIn =
                        response.optLong("expires_in", 86400L);

                expiresAt =
                        System.currentTimeMillis()
                                + expiresIn * 1000L;

                return mcToken;
            }

            throw getResponseThrowable(conn);

        } finally {
            conn.disconnect();
        }
    }

    // ---------------------------------------------------------
    // JAVA OWNERSHIP CHECK
    // ---------------------------------------------------------

    private void fetchOwnedItems(
            String mcAccessToken
    ) throws IOException {

        URL url = new URL(mcStoreUrl);

        HttpURLConnection conn =
                (HttpURLConnection) url.openConnection();

        try {

            conn.setRequestProperty(
                    "Authorization",
                    "Bearer " + mcAccessToken
            );

            conn.setUseCaches(false);
            conn.connect();

            if (!isSuccessful(conn)) {
                throw getResponseThrowable(conn);
            }

        } finally {
            conn.disconnect();
        }
    }

    // ---------------------------------------------------------
    // JAVA PROFILE CHECK
    // ---------------------------------------------------------

    private void checkMcProfile(
            String mcAccessToken
    ) throws IOException, JSONException {

        URL url = new URL(mcProfileUrl);

        HttpURLConnection conn =
                (HttpURLConnection) url.openConnection();

        try {

            conn.setRequestProperty(
                    "Authorization",
                    "Bearer " + mcAccessToken
            );

            conn.setUseCaches(false);
            conn.connect();

            if (isSuccessful(conn)) {

                String response =
                        Tools.read(conn.getInputStream());

                JSONObject profile =
                        new JSONObject(response);

                String name =
                        profile.getString("name");

                String uuid =
                        profile.getString("id");

                String uuidDashes = uuid.replaceFirst(
                        "(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}+)",
                        "$1-$2-$3-$4-$5"
                );

                doesOwnGame = true;

                mcName = name;
                mcUuid = uuidDashes;

            } else {

                doesOwnGame = false;

                mcName = "Demo.Player";

                mcUuid =
                        "00000000-0000-0000-0000-000000000000";
            }

        } finally {
            conn.disconnect();
        }
    }

    // ---------------------------------------------------------
    // PROGRESS
    // ---------------------------------------------------------

    private void notifyProgress(
            @Nullable ProgressListener listener,
            int step
    ) {

        if (listener != null) {
            Tools.runOnUiThread(
                    () -> listener.onLoginProgress(step)
            );
        }

        ProgressLayout.setProgress(
                ProgressLayout.AUTHENTICATE_MICROSOFT,
                step * 20
        );
    }

    // ---------------------------------------------------------
    // HTTP CONFIGURATION
    // ---------------------------------------------------------

    private static void setCommonProperties(
            HttpURLConnection conn,
            String formData
    ) {

        conn.setRequestProperty(
                "Content-Type",
                "application/json"
        );

        conn.setRequestProperty(
                "Accept",
                "application/json"
        );

        conn.setRequestProperty("charset", "utf-8");

        try {

            conn.setRequestProperty(
                    "Content-Length",
                    Integer.toString(
                            formData.getBytes(StandardCharsets.UTF_8).length
                    )
            );

            conn.setRequestMethod("POST");

        } catch (ProtocolException exception) {

            Log.e(TAG, "Could not configure authentication request");
        }

        conn.setUseCaches(false);
        conn.setDoInput(true);
        conn.setDoOutput(true);
    }

    // ---------------------------------------------------------
    // FORM DATA
    // ---------------------------------------------------------

    private static String convertToFormData(
            String... data
    ) throws UnsupportedEncodingException {

        StringBuilder builder = new StringBuilder();

        for (int i = 0; i < data.length; i += 2) {

            if (builder.length() > 0) {
                builder.append("&");
            }

            builder.append(
                    URLEncoder.encode(data[i], "UTF-8")
            );

            builder.append("=");

            builder.append(
                    URLEncoder.encode(data[i + 1], "UTF-8")
            );
        }

        return builder.toString();
    }

    // ---------------------------------------------------------
    // HTTP RESPONSE
    // ---------------------------------------------------------

    private static boolean isSuccessful(
            HttpURLConnection conn
    ) throws IOException {

        int responseCode = conn.getResponseCode();

        return responseCode >= 200 && responseCode < 300;
    }

    private RuntimeException getResponseThrowable(
            HttpURLConnection conn
    ) throws IOException {

        int responseCode = conn.getResponseCode();

        Log.w(
                TAG,
                "Authentication request failed with HTTP "
                        + responseCode
        );

        if (responseCode == 429) {
            return new PresentedException(
                    R.string.microsoft_login_retry_later
            );
        }

        return new RuntimeException(
                "Authentication request failed. HTTP "
                        + responseCode
                        + ": "
                        + conn.getResponseMessage()
        );
    }
}
