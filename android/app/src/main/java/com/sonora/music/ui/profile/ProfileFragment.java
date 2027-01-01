package com.sonora.music.ui.profile;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.UserModels;
import com.sonora.music.data.repository.AuthRepository;
import com.sonora.music.data.repository.UserRepository;
import com.sonora.music.databinding.FragmentProfileBinding;
import com.sonora.music.ui.main.NavigationHost;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.TimeFormatter;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.List;

public class ProfileFragment extends Fragment {
    private FragmentProfileBinding binding;
    private AuthRepository authRepo;
    private UserRepository userRepo;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        authRepo = SonoraApp.get().getAuthRepository();
        userRepo = SonoraApp.get().getUserRepository();

        binding.btnSettings.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host) host.openSettings();
        });
        binding.btnOpenSettings.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host) host.openSettings();
        });
        binding.btnHistory.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host) host.openHistory();
        });
        binding.btnEditPrefs.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host) host.openEditPreferences();
        });

        renderProfile();
    }

    private void renderProfile() {
        binding.tvDisplayName.setText(UiUtils.safeText(authRepo.getDisplayName(), "Sonora Listener"));
        binding.tvEmail.setText("Saved on this device");
        ImageLoader.loadAvatar(binding.ivAvatar, authRepo.getPhotoUrl());

        userRepo.getStats(res -> onUi(() -> {
            if (res.isSuccess && res.data != null) {
                binding.tvStatPlays.setText(String.valueOf(res.data.totalPlays));
                binding.tvStatTime.setText(TimeFormatter.formatListeningTime(res.data.totalListeningSeconds));
                binding.tvStatLikes.setText(String.valueOf(res.data.favoriteSongsCount));
            }
        }));

        userRepo.getPreferences(res -> onUi(() -> {
            if (res.isSuccess && res.data != null) {
                List<String> langs = res.data.preferredLanguages;
                binding.tvLanguagesSummary.setText("Languages: " + (langs == null || langs.isEmpty() ? "Not set" : TextUtils.join(", ", langs)));
                List<String> artistNames = new ArrayList<>();
                if (res.data.preferredArtists != null) {
                    for (UserModels.PreferredArtist a : res.data.preferredArtists) artistNames.add(a.name);
                }
                binding.tvArtistsSummary.setText("Favorite artists: " + (artistNames.isEmpty() ? "Not set" : TextUtils.join(", ", artistNames)));
            }
        }));
    }

    private void onUi(Runnable r) {
        if (isAdded() && binding != null) requireActivity().runOnUiThread(() -> { if (binding != null) r.run(); });
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && binding != null) renderProfile();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
