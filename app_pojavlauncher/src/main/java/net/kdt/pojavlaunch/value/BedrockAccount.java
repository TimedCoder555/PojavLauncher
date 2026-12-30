
package net.kdt.pojavlaunch.value;

import androidx.annotation.Keep;

import com.google.gson.Gson;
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
     * Microsoft account display name.
     */
    public String username;

    /**
     * Xbox XUID.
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
     * Kept separate from Minecraft Java access tokens.
     */
    public String xboxAccessToken;

    /**
     * Expiration time in milliseconds.
     */
    public long expiresAt;

    /**
     * Indicates that Microsoft/Xbox authentication succeeded.
     */
    public boolean isXboxAuthenticated;

    /**
     * Indicates whether Bedrock ownership has been
     * verified using a reliable ownership source.
     *
     * Defaults to false.
     */
    public boolean isBedrockOwnershipVerified;

    /**
     * Account type identifier for saved account data.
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
    }

    /**
     * Serialize this account into JSON.
     */
    public String toJson() {
        return Tools.GLOBAL_GSON.toJson(this);
    }

    /**
     * Deserialize an account from JSON.
     */
    public static BedrockAccount fromJson(String content)
            throws JsonSyntaxException {

        if (content == null || content.trim().isEmpty()) {
            throw new JsonSyntaxException("Account data is empty");
        }

        BedrockAccount account =
                Tools.GLOBAL_GSON.fromJson(content, BedrockAccount.class);

        if (account == null) {
            throw new JsonSyntaxException("Account data is invalid");
        }

        if (account.username == null) account.username = "";
        if (account.xuid == null) account.xuid = "";
        if (account.msaRefreshToken == null) account.msaRefreshToken = "";
        if (account.xboxAccessToken == null) account.xboxAccessToken = "";

        if (account.accountType == null
                || account.accountType.isEmpty()) {
            account.accountType = "BEDROCK";
        }

        return account;
    }

    /**
     * Check whether this account has a usable Xbox identity.
     */
    public boolean hasValidXboxIdentity() {
        return isXboxAuthenticated
                && !username.isEmpty()
                && !xuid.isEmpty()
                && !msaRefreshToken.isEmpty();
    }

    /**
     * Check whether Bedrock ownership is verified.
     */
    public boolean hasVerifiedBedrockOwnership() {
        return hasValidXboxIdentity()
                && isBedrockOwnershipVerified;
    }
}
