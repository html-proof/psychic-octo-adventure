package com.sonora.music.ui.profile;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.sonora.music.R;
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
            if (!authRepo.isSignedIn()) {
                UiUtils.showToast(getContext(), getString(R.string.sign_in_required));
                return;
            }
            if (getActivity() instanceof NavigationHost host) host.openEditPreferences();
        });
        binding.btnSignInCta.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host) host.openLogin();
        });
        binding.btnLogout.setOnClickListener(v -> confirmLogout());

        renderProfile();
    }

    private void renderProfile() {
        boolean signedIn = authRepo.isSignedIn();
        binding.btnSignInCta.setVisibility(signedIn ? View.GONE : View.VISIBLE);
        binding.cardStats.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        binding.btnLogout.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        binding.tvPrefsLabel.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        binding.tvLanguagesSummary.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        binding.tvArtistsSummary.setVisibility(signedIn ? View.VISIBLE : View.GONE);

        if (!signedIn) {
            binding.tvDisplayName.setText("Guest Listener");
            binding.tvEmail.setText("Sign in to sync library, history & recommendations.");
            binding.ivAvatar.setImageResource(R.drawable.ic_person);
            return;
        }

        binding.tvDisplayName.setText(UiUtils.safeText(authRepo.getDisplayName(), "Sonora Listener"));
        binding.tvEmail.setText(UiUtils.safeText(authRepo.getUserEmail(), ""));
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

    private void confirmLogout() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Log out?")
                .setMessage("Your session will be revoked and local cached tokens cleared.")
                .setPositiveButton("Log out", (d, w) -> authRepo.logout(res -> onUi(() -> {
                    SonoraApp.get().getLibraryRepository().clearCache();
                    SonoraApp.get().getPlaybackController().clearQueue();
                    if (getActivity() instanceof NavigationHost host) {
                        host.openLogin();
                    }
                })))
                .setNegativeButton(R.string.cancel, null)
                .show();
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
