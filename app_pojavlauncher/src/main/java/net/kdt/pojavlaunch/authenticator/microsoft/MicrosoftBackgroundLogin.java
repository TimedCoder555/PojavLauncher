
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
import java.io.InputStream;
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

    private static final String AUTH_TOKEN_URL =
            "https://login.live.com/oauth20_token.srf";

    private static final String XBL_AUTH_URL =
            "https://user.auth.xboxlive.com/user/authenticate";

    private static final String XSTS_AUTH_URL =
            "https://xsts.auth.xboxlive.com/xsts/authorize";

    private static final String MC_LOGIN_URL =
            "https://api.minecraftservices.com/authentication/login_with_xbox";

    private static final String MC_PROFILE_URL =
            "https://api.minecraftservices.com/minecraft/profile";

    private static final String MC_STORE_URL =
            "https://api.minecraftservices.com/entitlements/mcstore";

    /*
     * Java Edition relying party.
     * Do not change this as part of the Bedrock login flow.
     */
    private static final String JAVA_XSTS_RELYING_PARTY =
            "rp://api.minecraftservices.com/";

    /*
     * Xbox identity relying party.
     * Used by the separate Bedrock/Xbox account flow.
     */
    private static final String XBOX_IDENTITY_RELYING_PARTY =
             "http://xboxlive.com";

    private static final Map<Long, Integer> XSTS_ERRORS;

    static {
        XSTS_ERRORS = new ArrayMap<>();

        XSTS_ERRORS.put(2148916233L, R.string.xerr_no_account);
        XSTS_ERRORS.put(2148916235L, R.string.xerr_not_available);
        XSTS_ERRORS.put(2148916236L, R.string.xerr_adult_verification);
        XSTS_ERRORS.put(2148916237L, R.string.xerr_adult_verification);
        XSTS_ERRORS.put(2148916238L, R.string.xerr_child);
    }

    private final boolean mIsRefresh;
    private final String mAuthCode;

    /*
     * Existing Java Edition fields.
     */
    public String msRefreshToken;
    public String mcName;
    public String mcToken;
    public String mcUuid;

    public boolean doesOwnGame;
    public long expiresAt;

    /*
     * Xbox/Bedrock fields.
     */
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

    // =========================================================
    // JAVA EDITION LOGIN
    // =========================================================

    public void performLogin(...) {
            @Nullable final ProgressListener progressListener,
            @Nullable final DoneListener doneListener,
            @Nullable final ErrorListener errorListener
    )
}

    // =========================================================
    // BEDROCK ACCOUNT -> JAVA EDITION LOGIN
    // =========================================================

    public void performBedrockJavaLogin(
            @NonNull final BedrockAccount bedrockAccount,
            @Nullable final ProgressListener progressListener,
            @Nullable final DoneListener doneListener,
            @Nullable final ErrorListener errorListener
    ) {

        sExecutorService.execute(() -> {

            try {

                if (!bedrockAccount.hasValidXboxIdentity()) {
                    throw new IOException(
                            "Saved Microsoft/Xbox account is incomplete."
                    );
                }

                notifyProgress(progressListener, 1);

                // Refresh Microsoft credentials.
                String microsoftAccessToken =
                        acquireAccessToken(
                                true,
                                bedrockAccount.msaRefreshToken
                        );

                notifyProgress(progressListener, 2);

                // Obtain a fresh Xbox Live token.
                String xboxLiveToken =
                        acquireXBLToken(microsoftAccessToken);

                notifyProgress(progressListener, 3);

                // Request Java Edition XSTS, not Bedrock XSTS.
                String[] javaXsts =
                        acquireXsts(xboxLiveToken);

                notifyProgress(progressListener, 4);

                // Exchange Java XSTS for Minecraft Services token.
                String minecraftToken =
                        acquireMinecraftToken(
                                javaXsts[0],
                                javaXsts[1]
                        );

                // Check entitlement endpoint and Java profile.
                fetchOwnedItems(minecraftToken);
                checkMcProfile(minecraftToken);

                if (!doesOwnGame
                        || isEmpty(mcName)
                        || isEmpty(mcUuid)
                        || mcUuid.length() != 36) {

                    throw new IOException(
                            "No valid Minecraft Java Edition "
                                    + "profile was found for this account."
                    );
                }

                // Create a normal Pojav Java account.
                MinecraftAccount javaAccount =
                        MinecraftAccount.load(mcName);

                if (javaAccount == null) {
                    javaAccount = new MinecraftAccount();
                }

                javaAccount.xuid =
                        javaXsts[2] == null ? "" : javaXsts[2];

                javaAccount.clientToken = "0";
                javaAccount.accessToken = minecraftToken;
                javaAccount.username = mcName;
                javaAccount.profileId = mcUuid;
                javaAccount.isMicrosoft = true;
                javaAccount.msaRefreshToken = msRefreshToken;
                javaAccount.expiresAt = expiresAt;

                javaAccount.updateSkinFace();
                javaAccount.save();

                // Update the saved Bedrock account's refresh token.
                bedrockAccount.msaRefreshToken = msRefreshToken;
                bedrockAccount.expiresAt = expiresAt;

                BedrockAccountStore.save(bedrockAccount);

                notifyProgress(progressListener, 5);

                if (doneListener != null) {

                    MinecraftAccount finalAccount = javaAccount;

                    Tools.runOnUiThread(
                            () -> doneListener.onLoginDone(finalAccount)
                    );
                }

            } catch (Exception exception) {

                Log.e(
                        TAG,
                        "Bedrock account Java login failed",
                        exception
                );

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

 {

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
                 * Java Edition must continue using the
                 * Minecraft Services relying party.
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

                account.xuid =
                        xsts[2] == null ? "" : xsts[2];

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

    // =========================================================
    // BEDROCK LOGIN
    // =========================================================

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

                currentStage = "Xbox identity XSTS authentication";
                BedrockAuthLogger.step(currentStage);

                /*
                 * This requests Xbox identity claims.
                 * It is not the Minecraft Java XSTS flow.
                 */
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

                if (!BedrockAccount.isValidXuid(xboxXuid)) {
                    throw new IOException(
                            "Xbox XUID is missing or invalid."
                    );
                }

                currentStage = "Validate Microsoft refresh token";
                BedrockAuthLogger.step(currentStage);

                if (isEmpty(msRefreshToken)) {
                    throw new IOException(
                            "Microsoft refresh token is missing."
                    );
                }

                BedrockAccount account = new BedrockAccount();

                account.username =
                        isEmpty(xboxGamertag)
                                ? "Xbox User"
                                : xboxGamertag;

                account.xuid = xboxXuid;
                account.msaRefreshToken = msRefreshToken;
                account.xboxAccessToken = xboxAccessToken;
                account.expiresAt = expiresAt;
                account.xboxExpiresAt = xboxExpiresAt;

                account.isXboxAuthenticated = true;

                /*
                 * Xbox authentication alone does not prove
                 * Minecraft Bedrock game ownership.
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

    // =========================================================
    // BEDROCK TOKEN REFRESH
    // =========================================================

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

                if (isEmpty(existingAccount.msaRefreshToken)) {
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

                /*
                 * acquireAccessToken preserves the old refresh
                 * token if Microsoft does not return a replacement.
                 */
                String refreshedMicrosoftRefreshToken =
                        msRefreshToken;

                if (isEmpty(refreshedMicrosoftRefreshToken)) {
                    refreshedMicrosoftRefreshToken =
                            existingAccount.msaRefreshToken;
                }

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

                if (!BedrockAccount.isValidXuid(refreshedXuid)
                        || !existingAccount.xuid.equals(refreshedXuid)) {
                    throw new IOException(
                            "Refreshed Xbox identity does not match saved account."
                    );
                }

                BedrockAccount refreshedAccount =
                        new BedrockAccount();

                refreshedAccount.username =
                        isEmpty(xsts[3])
                                ? existingAccount.username
                                : xsts[3];

                refreshedAccount.xuid = existingAccount.xuid;
                refreshedAccount.msaRefreshToken =
                        refreshedMicrosoftRefreshToken;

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

    // =========================================================
    // MICROSOFT TOKEN EXCHANGE
    // =========================================================

    public String acquireAccessToken(
            boolean isRefresh,
            String authCode
    ) throws IOException, JSONException {

        if (isEmpty(authCode)) {
            throw new IOException(
                    "Microsoft authorization value is missing."
            );
        }

        URL url = new URL(AUTH_TOKEN_URL);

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

                String accessToken =
                        response.getString("access_token");

                if (isEmpty(accessToken)) {
                    throw new IOException(
                            "Microsoft returned an empty access token."
                    );
                }

                String returnedRefreshToken =
                        response.optString("refresh_token", "");

                if (!isEmpty(returnedRefreshToken)) {

                    msRefreshToken = returnedRefreshToken;

                } else if (isRefresh) {

                    /*
                     * Some refresh responses may omit a replacement
                     * refresh token. Keep the token used for refresh.
                     */
                    msRefreshToken = authCode;

                } else {

                    throw new IOException(
                            "Microsoft did not return a refresh token."
                    );
                }

                long expiresIn =
                        response.optLong("expires_in", 3600L);

                if (expiresIn <= 0L) {
                    expiresIn = 3600L;
                }

                expiresAt =
                        System.currentTimeMillis()
                                + expiresIn * 1000L;

                return accessToken;
            }

            throw getResponseThrowable(conn);

        } finally {
            conn.disconnect();
        }
    }

    // =========================================================
    // XBOX LIVE AUTHENTICATION
    // =========================================================

    private String acquireXBLToken(
            String accessToken
    ) throws IOException, JSONException {

        if (isEmpty(accessToken)) {
            throw new IOException(
                    "Microsoft access token is missing."
            );
        }

        URL url = new URL(XBL_AUTH_URL);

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

                String token = response.getString("Token");

                if (isEmpty(token)) {
                    throw new IOException(
                            "Xbox Live returned an empty token."
                    );
                }

                xboxExpiresAt =
                        parseXboxExpiry(
                                response.optString("NotAfter", null)
                        );

                return token;
            }

            throw getResponseThrowable(conn);

        } finally {
            conn.disconnect();
        }
    }

    // =========================================================
    // XBOX TOKEN EXPIRY PARSER
    // =========================================================

    private static long parseXboxExpiry(
            @Nullable String notAfter
    ) {

        if (isEmpty(notAfter)) {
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

    // =========================================================
    // XBOX XSTS AUTHENTICATION
    // =========================================================

    /*
     * Java Edition overload.
     * Keeps the original Minecraft Services relying party.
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
     * Relying-party overload.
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

        if (isEmpty(xblToken)) {
            throw new IOException(
                    "Xbox Live token is missing."
            );
        }

        URL url = new URL(XSTS_AUTH_URL);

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

        boolean isXboxIdentity =
                XBOX_IDENTITY_RELYING_PARTY.equals(relyingParty);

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

            /*
             * Record the status once for the Bedrock identity flow.
             */
            if (isXboxIdentity) {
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

                if (isEmpty(uhs) || isEmpty(xstsToken)) {
                    throw new IOException(
                            "Xbox identity response was incomplete."
                    );
                }

                if (isXboxIdentity
                        && !BedrockAccount.isValidXuid(xuid)) {
                    throw new IOException(
                            "Xbox identity response contained an invalid XUID."
                    );
                }

                return new String[] {
                        uhs,
                        xstsToken,
                        xuid,
                        gamertag
                };
            }

            /*
             * Bedrock identity errors get extra sanitized diagnostics.
             * Java Edition follows its original error-handling path.
             */
            if (isXboxIdentity) {

                long xerr =
                        readAndLogXboxError(conn);

                if (responseCode == 401) {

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
            }

            /*
             * Original Java Edition 401 handling.
             * Do not route Java login through Bedrock diagnostics.
             */
            if (responseCode == 401) {

                String responseContents =
                        Tools.read(conn.getErrorStream());

                JSONObject response =
                        new JSONObject(responseContents);

                long xerr =
                        response.optLong("XErr", -1);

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

    // =========================================================
    // BEDROCK XSTS ERROR DIAGNOSTICS
    // =========================================================

    /*
     * Reads only the Xbox error response.
     *
     * Logs:
     * - XErr
     * - errorCode
     * - Message
     * - Whether Identity exists
     *
     * Never logs:
     * - The raw response body
     * - Identity contents
     * - Access tokens
     * - Refresh tokens
     * - XSTS tokens
     */
    private long readAndLogXboxError(
            HttpURLConnection conn
    ) {

        long xerr = -1L;

        try {

            InputStream errorStream =
                    conn.getErrorStream();

            if (errorStream == null) {

                BedrockAuthLogger.xboxError(-1L);

                BedrockAuthLogger.errorDetails(
                        null,
                        "No error response body was provided."
                );

                BedrockAuthLogger.event(
                        "IDENTITY_FIELD_PRESENT: false"
                );

                return -1L;
            }

            final String responseText;

            try (InputStream input = errorStream) {
                responseText = Tools.read(input);
            }

            if (isEmpty(responseText)) {

                BedrockAuthLogger.xboxError(-1L);

                BedrockAuthLogger.errorDetails(
                        null,
                        "Xbox error response was empty."
                );

                BedrockAuthLogger.event(
                        "IDENTITY_FIELD_PRESENT: false"
                );

                return -1L;
            }

            JSONObject response =
                    new JSONObject(responseText);

            Object xerrValue =
                    response.opt("XErr");

            if (xerrValue instanceof Number) {

                xerr = ((Number) xerrValue).longValue();

            } else if (xerrValue instanceof String) {

                try {
                    xerr = Long.parseLong((String) xerrValue);
                } catch (NumberFormatException ignored) {
                    xerr = -1L;
                }
            }

            String errorCode =
                    response.optString("errorCode", null);

            String message =
                    response.optString("Message", null);

            if (isEmpty(message)) {
                message = response.optString("message", null);
            }

            BedrockAuthLogger.xboxError(xerr);

            /*
             * BedrockAuthLogger v3.0 must be installed for this method.
             * Its safeValue() method sanitizes the supplied strings.
             */
            BedrockAuthLogger.errorDetails(
                    errorCode,
                    message
            );

            /*
             * Only record presence. Never record the Identity object.
             */
            BedrockAuthLogger.event(
                    "IDENTITY_FIELD_PRESENT: "
                            + response.has("Identity")
            );

        } catch (Exception exception) {

            /*
             * Do not log exception messages or raw response data.
             */
            BedrockAuthLogger.xboxError(-1L);

            BedrockAuthLogger.errorDetails(
                    null,
                    "Could not parse Xbox error response."
            );
        }

        return xerr;
    }

    // =========================================================
    // MINECRAFT JAVA TOKEN
    // =========================================================

    private String acquireMinecraftToken(
            String xblUhs,
            String xblXsts
    ) throws IOException, JSONException {

        if (isEmpty(xblUhs) || isEmpty(xblXsts)) {
            throw new IOException(
                    "Xbox identity token data is incomplete."
            );
        }

        URL url = new URL(MC_LOGIN_URL);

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

    // =========================================================
    // JAVA OWNERSHIP CHECK
    // =========================================================

    private void fetchOwnedItems(
            String mcAccessToken
    ) throws IOException {

        URL url = new URL(MC_STORE_URL);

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

    // =========================================================
    // JAVA PROFILE CHECK
    // =========================================================

    private void checkMcProfile(
            String mcAccessToken
    ) throws IOException, JSONException {

        URL url = new URL(MC_PROFILE_URL);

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
                        "(\\p{XDigit}{8})(\\p{XDigit}{4})"
                                + "(\\p{XDigit}{4})(\\p{XDigit}{4})"
                                + "(\\p{XDigit}+)",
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

    // =========================================================
    // PROGRESS
    // =========================================================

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

    // =========================================================
    // HTTP CONFIGURATION
    // =========================================================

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

    // =========================================================
    // FORM DATA
    // =========================================================

    private static String convertToFormData(
            String... data
    ) throws UnsupportedEncodingException {

        if (data == null || data.length % 2 != 0) {
            throw new IllegalArgumentException(
                    "Form data must contain key/value pairs."
            );
        }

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

    // =========================================================
    // HTTP RESPONSE
    // =========================================================

    private static boolean isSuccessful(
            HttpURLConnection conn
    ) throws IOException {

        int responseCode =
                conn.getResponseCode();

        return responseCode >= 200 && responseCode < 300;
    }

    private RuntimeException getResponseThrowable(
            HttpURLConnection conn
    ) throws IOException {

        int responseCode =
                conn.getResponseCode();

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

    // =========================================================
    // STRING HELPERS
    // =========================================================

    private static boolean isEmpty(
            @Nullable String value
    ) {
        return value == null || value.trim().isEmpty();
    }
}
