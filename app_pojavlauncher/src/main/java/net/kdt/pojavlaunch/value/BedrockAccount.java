
package net.kdt.pojavlaunch.value;

import androidx.annotation.Keep;

import com.google.gson.JsonSyntaxException;

import net.kdt.pojavlaunch.Tools;

/**
 * Represents a Microsoft/Xbox account stored separately
 * from a Minecraft Java Edition account.
 *
 * An Xbox identity is NOT a Java Edition profile.
 */
@Keep
public class BedrockAccount {

    /** Xbox gamertag or account display name. */
    public String username;

    /** Xbox User ID (XUID), not the Xbox User Hash. */
    public String xuid;

    /** Microsoft OAuth refresh token. Never log this value. */
    public String msaRefreshToken;

    /** Xbox authentication token, not a Java access token. */
    public String xboxAccessToken;

    /**
     * Microsoft OAuth access-token expiry in milliseconds.
     * Retained for compatibility with existing saved accounts.
     */
    public long expiresAt;

    /**
     * Xbox access-token expiry in milliseconds.
     * Zero means the expiry has not yet been established.
     */
    public long xboxExpiresAt;

    /** Indicates successful Microsoft/Xbox authentication. */
    public boolean isXboxAuthenticated;

    /**
     * True only when a reliable Bedrock ownership check
     * has verified ownership.
     */
    public boolean isBedrockOwnershipVerified;

    /** Account type identifier. */
    public String accountType = "BEDROCK";

    public BedrockAccount() {
        username = "";
        xuid = "";
        msaRefreshToken = "";
        xboxAccessToken = "";
        expiresAt = 0L;
        xboxExpiresAt = 0L;
        isXboxAuthenticated = false;
        isBedrockOwnershipVerified = false;
        accountType = "BEDROCK";
    }

    /** Serialize this account into JSON. */
    public String toJson() {
        return Tools.GLOBAL_GSON.toJson(this);
    }

    /** Deserialize and validate an account from JSON. */
    public static BedrockAccount fromJson(String content)
            throws JsonSyntaxException {

        if (isEmpty(content)) {
            throw new JsonSyntaxException(
                    "Bedrock account data is empty"
            );
        }

        BedrockAccount account =
                Tools.GLOBAL_GSON.fromJson(
                        content,
                        BedrockAccount.class
                );

        if (account == null) {
            throw new JsonSyntaxException(
                    "Bedrock account data is invalid"
            );
        }

        if (account.username == null) {
            account.username = "";
        }

        if (account.xuid == null) {
            account.xuid = "";
        }

        if (account.msaRefreshToken == null) {
            account.msaRefreshToken = "";
        }

        if (account.xboxAccessToken == null) {
            account.xboxAccessToken = "";
        }

        account.username = account.username.trim();
        account.xuid = account.xuid.trim();

        if (isEmpty(account.accountType)) {
            account.accountType = "BEDROCK";
        }

        if (!"BEDROCK".equals(account.accountType)) {
            throw new JsonSyntaxException(
                    "Invalid Bedrock account type"
            );
        }

        if (account.expiresAt < 0L
                || account.xboxExpiresAt < 0L) {
            throw new JsonSyntaxException(
                    "Invalid account expiration value"
            );
        }

        if (!isEmpty(account.xuid)
                && !isValidXuid(account.xuid)) {
            throw new JsonSyntaxException(
                    "Invalid Xbox XUID format"
            );
        }

        if (!account.isXboxAuthenticated) {
            account.isBedrockOwnershipVerified = false;
        }

        return account;
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** Validate the decimal format of an Xbox XUID. */
    public static boolean isValidXuid(String xuid) {
        if (isEmpty(xuid)) {
            return false;
        }

        return xuid.matches("[0-9]{1,20}");
    }

    /** Check whether this account contains a usable Xbox identity. */
    public boolean hasValidXboxIdentity() {
        return isXboxAuthenticated
                && "BEDROCK".equals(accountType)
                && !isEmpty(username)
                && isValidXuid(xuid)
                && !isEmpty(msaRefreshToken)
                && !isEmpty(xboxAccessToken);
    }

    /** Check whether Bedrock ownership has been verified. */
    public boolean hasVerifiedBedrockOwnership() {
        return hasValidXboxIdentity()
                && isBedrockOwnershipVerified;
    }
}
