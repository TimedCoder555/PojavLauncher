
package net.kdt.pojavlaunch.extra;

public class ExtraConstants {
    /* ExtraCore constant: a HashMap for converting values such as latest-snapshot or latest-release to actual game version names */
    public static final String RELEASE_TABLE = "release_table";

    /* ExtraCore constant: Serpent's back button tracking thing */
    public static final String BACK_PREFERENCE = "back_preference";

    /* ExtraCore constant: The OPENGL version that should be exposed */
    public static final String OPEN_GL_VERSION = "open_gl_version";

    /* Existing Java Microsoft authentication callback */
    public static final String MICROSOFT_LOGIN_TODO = "webview_login_done";

    /* Separate Bedrock/Xbox Microsoft authentication callback */
    public static final String BEDROCK_MICROSOFT_LOGIN_TODO =
            "bedrock_webview_login_done";

    /* ExtraCore constant: Mojang or "local" authentication to perform */
    public static final String MOJANG_LOGIN_TODO = "mojang_login_todo";

    /* ExtraCore constant: Add minecraft account procedure */
    public static final String SELECT_AUTH_METHOD = "start_login_procedure";

    /* ExtraCore constant: Selected file or folder, as a String */
    public static final String FILE_SELECTOR = "file_selector";

    /* ExtraCore constant: Need to refresh the version spinner */
    public static final String REFRESH_VERSION_SPINNER = "refresh_version";

    /* ExtraCore Constant: When we want to launch the game */
    public static final String LAUNCH_GAME = "launch_game";
}
