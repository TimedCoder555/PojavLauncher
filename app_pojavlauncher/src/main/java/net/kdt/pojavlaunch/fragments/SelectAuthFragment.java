
package net.kdt.pojavlaunch.fragments;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;

public class SelectAuthFragment extends Fragment {
    public static final String TAG = "AUTH_SELECT_FRAGMENT";

    public SelectAuthFragment() {
        super(R.layout.fragment_select_auth_method);
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState
    ) {
        super.onViewCreated(view, savedInstanceState);

        Button mMicrosoftButton =
                view.findViewById(R.id.button_microsoft_authentication);

        Button mBedrockButton =
                view.findViewById(R.id.button_bedrock_authentication);

        Button mLocalButton =
                view.findViewById(R.id.button_local_authentication);

        // Existing Java Edition login route.
        mMicrosoftButton.setOnClickListener(v ->
                Tools.swapFragment(
                        requireActivity(),
                        MicrosoftLoginFragment.class,
                        MicrosoftLoginFragment.TAG,
                        null
                )
        );

        // Separate Bedrock Edition login route.
        mBedrockButton.setOnClickListener(v -> {
            Bundle arguments = new Bundle();

            arguments.putBoolean(
                    MicrosoftLoginFragment.ARG_BEDROCK_LOGIN,
                    true
            );

            Tools.swapFragment(
                    requireActivity(),
                    MicrosoftLoginFragment.class,
                    MicrosoftLoginFragment.TAG,
                    arguments
            );
        });

        // Existing local account login route.
        mLocalButton.setOnClickListener(v ->
                Tools.swapFragment(
                        requireActivity(),
                        LocalLoginFragment.class,
                        LocalLoginFragment.TAG,
                        null
                )
        );
    }
}
