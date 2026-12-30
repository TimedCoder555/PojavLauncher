
package net.kdt.pojavlaunch.value;

import androidx.annotation.Keep;

import com.google.gson.JsonSyntaxException;

import net.kdt.pojavlaunch.Tools;

/**
 * Represents a Microsoft/Xbox account stored separately
 * from a Minecraft Java Edition account.
 *
 * An Xbox identity is NOT a Java Edition profile.
 * This class must never be used as a Java profile.
 */
@Keep
public class BedrockAccount {

    /**
     * Xbox gamertag or account display name.
     */
    public String username;

    /**
     * Xbox User ID (XUID).
     * This is not the Xbox User Hash (uhs).
     */
    public String xuid;

    /**
     * Microsoft OAuth refresh token.
     * Never log or expose this value.
     */
    public String msaRefreshToken;

    /**
     * Xbox authentication token.
     * This is not a Minecraft Java access token.
     */
    public String xboxAccessToken;

    /**
     * Expiration timestamp in milliseconds.
     *
     * Note: the current authentication implementation
     * populates this using the Microsoft OAuth response.
     * It must not be treated as a verified Xbox-token expiry.
     */
    public long expiresAt;

    /**
     * Indicates that Microsoft/Xbox authentication succeeded.
     */
    public boolean isXboxAuthenticated;

    /**
     * Indicates whether Bedrock ownership has been verified
     * using a reliable ownership source.
     *
     * Xbox authentication alone does not prove ownership.
     */
    public boolean isBedrockOwnershipVerified;

    /**
     * Account type identifier.
     */
    public String accountType = "BEDROCK";

    public BedrockAccount() {
        username = "";
        xuid = "";
        msaRefreshToken = "";
        xboxAccessToken = "";
        expiresAt = 0L;
        isXboxAuthenticated = false;
        isBedrockOwnershipVerified = false;
        accountType = "BEDROCK";
    }

    /**
     * Serialize this account into JSON.
     */
    public String toJson() {
        return Tools.GLOBAL_GSON.toJson(this);
    }

    /**
     * Deserialize and validate an account from JSON.
     */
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

        // Normalize nullable fields.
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

        /*
         * Support older account files where accountType
         * was not explicitly stored.
         */
        if (isEmpty(account.accountType)) {
            account.accountType = "BEDROCK";
        }

        if (!"BEDROCK".equals(account.accountType)) {
            throw new JsonSyntaxException(
                    "Invalid Bedrock account type"
            );
        }

        if (account.expiresAt < 0L) {
            throw new JsonSyntaxException(
                    "Invalid account expiration value"
            );
        }

        /*
         * Never silently accept a malformed XUID.
         * Xbox XUIDs are decimal identifiers.
         */
        if (!isEmpty(account.xuid)
                && !isValidXuid(account.xuid)) {

            throw new JsonSyntaxException(
                    "Invalid Xbox XUID format"
            );
        }

        /*
         * Ownership verification cannot be inferred
         * from the presence of an Xbox identity.
         */
        if (!account.isXboxAuthenticated) {
            account.isBedrockOwnershipVerified = false;
        }

        return account;
    }

    /**
     * Check whether a string is null, empty, or whitespace.
     */
    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * Validate the decimal format of an Xbox XUID.
     */
    public static boolean isValidXuid(String xuid) {
        if (isEmpty(xuid)) {
            return false;
        }

        return xuid.matches("[0-9]{1,20}");
    }

    /**
     * Check whether this account contains a usable
     * authenticated Xbox identity and credentials.
     */
    public boolean hasValidXboxIdentity() {
        return isXboxAuthenticated
                && "BEDROCK".equals(accountType)
                && !isEmpty(username)
                && isValidXuid(xuid)
                && !isEmpty(msaRefreshToken)
                && !isEmpty(xboxAccessToken);
    }

    /**
     * Check whether Bedrock ownership has been verified.
     */
    public boolean hasVerifiedBedrockOwnership() {
        return hasValidXboxIdentity()
                && isBedrockOwnershipVerified;
    }
}
