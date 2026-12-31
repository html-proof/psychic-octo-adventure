package com.sonora.music.ui.profile;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.sonora.music.BuildConfig;
import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.local.SettingsManager;
import com.sonora.music.databinding.FragmentSettingsBinding;
import com.sonora.music.ui.main.NavigationHost;
import com.sonora.music.util.Constants;
import com.sonora.music.util.UiUtils;

public class SettingsFragment extends Fragment {
    private FragmentSettingsBinding binding;
    private SettingsManager settings;

    private static final String[] QUALITY_KEYS = {
            Constants.QUALITY_VERY_HIGH,
            Constants.QUALITY_HIGH,
            Constants.QUALITY_MEDIUM,
            Constants.QUALITY_LOW
    };
    private static final String[] QUALITY_LABELS = {
            "Very High (320 kbps)",
            "High (128 kbps)",
            "Medium (64 kbps)",
            "Low (16 kbps)"
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        settings = SonoraApp.get().getSettingsManager();

        binding.btnBack.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());

        updateQualityLabel();
        binding.btnAudioQuality.setOnClickListener(v -> showQualityDialog());

        binding.switchDataSaver.setChecked(settings.isDataSaverEnabled());
        binding.switchDataSaver.setOnCheckedChangeListener((buttonView, isChecked) -> {
            settings.setDataSaverEnabled(isChecked);
            updateQualityLabel();
        });

        binding.switchAutoplay.setChecked(settings.isAutoplayEnabled());
        binding.switchAutoplay.setOnCheckedChangeListener((buttonView, isChecked) ->
                settings.setAutoplayEnabled(isChecked)
        );

        binding.tvCurrentBackendUrl.setText("API: " + settings.getApiBaseUrl());
        binding.tvRegionInfo.setText("Catalog Region: India (" + Constants.DEFAULT_REGION + ")");
        if (BuildConfig.ALLOW_DEBUG_SETTINGS) {
            binding.btnEditBackendUrl.setVisibility(View.VISIBLE);
            binding.btnEditBackendUrl.setOnClickListener(v -> showBackendUrlDialog());
        }

        binding.btnClearSearchHistory.setOnClickListener(v -> confirmClearSearch());
        binding.btnClearListeningHistory.setOnClickListener(v -> confirmClearListening());
        binding.btnPrivacyInfo.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setTitle("Privacy & Licenses")
                .setMessage("• Authentication is powered exclusively by Firebase Google Sign-In.\n"
                        + "• Session tokens are stored encrypted using Android Keystore AES/GCM.\n"
                        + "• Deleting your account permanently removes your profile, preferences, playlists, "
                        + "favorites, search history, and listening history from PostgreSQL and Firebase Auth.\n"
                        + "• Upstream GaanaPy backend component is licensed under GPL-3.0.")
                .setPositiveButton(R.string.close, null)
                .show());

        binding.btnDeleteAccount.setVisibility(SonoraApp.get().getAuthRepository().isSignedIn() ? View.VISIBLE : View.GONE);
        binding.btnDeleteAccount.setOnClickListener(v -> confirmDeleteAccount());
    }

    private void updateQualityLabel() {
        String current = settings.getAudioQuality();
        String label = "High (128 kbps)";
        for (int i = 0; i < QUALITY_KEYS.length; i++) {
            if (QUALITY_KEYS[i].equals(current)) {
                label = QUALITY_LABELS[i];
                break;
            }
        }
        binding.btnAudioQuality.setText("Streaming audio quality: " + label);
    }

    private void showQualityDialog() {
        int selected = 1;
        String cur = settings.getRawAudioQuality();
        for (int i = 0; i < QUALITY_KEYS.length; i++) {
            if (QUALITY_KEYS[i].equals(cur)) selected = i;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Streaming audio quality")
                .setSingleChoiceItems(QUALITY_LABELS, selected, (d, which) -> {
                    settings.setAudioQuality(QUALITY_KEYS[which]);
                    updateQualityLabel();
                    d.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showBackendUrlDialog() {
        EditText input = new EditText(requireContext());
        input.setText(settings.getApiBaseUrl());
        input.setTextColor(getResources().getColor(R.color.text_primary, null));
        new AlertDialog.Builder(requireContext())
                .setTitle("API Base URL")
                .setView(input)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String val = input.getText().toString().trim();
                    settings.setApiBaseUrlOverride(val);
                    SonoraApp.get().getRetrofitClient().rebuildIfNeeded();
                    binding.tvCurrentBackendUrl.setText("API: " + settings.getApiBaseUrl());
                    UiUtils.showToast(getContext(), "Backend URL updated");
                })
                .setNeutralButton("Reset", (d, w) -> {
                    settings.setApiBaseUrlOverride(null);
                    SonoraApp.get().getRetrofitClient().rebuildIfNeeded();
                    binding.tvCurrentBackendUrl.setText("API: " + settings.getApiBaseUrl());
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmClearSearch() {
        if (!SonoraApp.get().getAuthRepository().isSignedIn()) {
            UiUtils.showToast(getContext(), getString(R.string.sign_in_required));
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Clear search history?")
                .setMessage("This deletes all saved searches from your account.")
                .setPositiveButton(R.string.delete, (d, w) ->
                        SonoraApp.get().getHistoryRepository().clearSearchHistory(res -> onUi(() ->
                                UiUtils.showToast(getContext(), res.isSuccess ? "Search history cleared" : res.errorMessage)
                        )))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmClearListening() {
        if (!SonoraApp.get().getAuthRepository().isSignedIn()) {
            UiUtils.showToast(getContext(), getString(R.string.sign_in_required));
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Clear listening history?")
                .setMessage("This deletes all listening sessions from your account.")
                .setPositiveButton(R.string.delete, (d, w) ->
                        SonoraApp.get().getHistoryRepository().clearListeningHistory(res -> onUi(() ->
                                UiUtils.showToast(getContext(), res.isSuccess ? "Listening history cleared" : res.errorMessage)
                        )))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmDeleteAccount() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete account permanently?")
                .setMessage("This cannot be undone. Your account and all personal data will be deleted from PostgreSQL and Firebase Authentication.")
                .setPositiveButton("Delete Account", (d, w) ->
                        SonoraApp.get().getAuthRepository().deleteAccount(res -> onUi(() -> {
                            if (res.isSuccess) {
                                SonoraApp.get().getLibraryRepository().clearCache();
                                SonoraApp.get().getPlaybackController().clearQueue();
                                UiUtils.showToast(getContext(), "Account deleted");
                                if (getActivity() instanceof NavigationHost host) host.openLogin();
                            } else {
                                UiUtils.showToast(getContext(), res.errorMessage);
                            }
                        })))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void onUi(Runnable r) {
        if (isAdded() && binding != null) requireActivity().runOnUiThread(() -> { if (binding != null) r.run(); });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
