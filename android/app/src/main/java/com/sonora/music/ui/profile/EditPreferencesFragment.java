package com.sonora.music.ui.profile;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.UserModels;
import com.sonora.music.data.repository.UserRepository;
import com.sonora.music.databinding.FragmentEditPreferencesBinding;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public class EditPreferencesFragment extends Fragment {
    private FragmentEditPreferencesBinding binding;
    private UserRepository userRepo;

    private final Set<String> selectedLanguages = new LinkedHashSet<>();
    private final Set<String> selectedGenres = new LinkedHashSet<>();
    private final Map<String, UserModels.PreferredArtist> selectedArtists = new LinkedHashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentEditPreferencesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        userRepo = SonoraApp.get().getUserRepository();

        binding.btnBack.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        binding.btnSave.setOnClickListener(v -> savePreferences());

        userRepo.getPreferences(res -> onUi(() -> {
            if (res.isSuccess && res.data != null) {
                if (res.data.preferredLanguages != null) selectedLanguages.addAll(res.data.preferredLanguages);
                if (res.data.preferredGenres != null) selectedGenres.addAll(res.data.preferredGenres);
                if (res.data.preferredArtists != null) {
                    for (UserModels.PreferredArtist a : res.data.preferredArtists) {
                        String key = a.seokey != null ? a.seokey : a.name;
                        selectedArtists.put(key, a);
                    }
                }
            }
            loadOptions();
        }));
    }

    private void loadOptions() {
        userRepo.getOnboardingLanguages(res -> onUi(() -> {
            binding.chipGroupLanguages.removeAllViews();
            if (res.isSuccess && res.data != null) {
                for (UserModels.OnboardingLanguageOption opt : res.data) {
                    Chip c = makeChip(binding.chipGroupLanguages, opt.name, selectedLanguages.contains(opt.name));
                    c.setOnCheckedChangeListener((b, checked) -> {
                        if (checked) selectedLanguages.add(opt.name);
                        else selectedLanguages.remove(opt.name);
                    });
                    binding.chipGroupLanguages.addView(c);
                }
            }
        }));

        userRepo.getOnboardingGenres(res -> onUi(() -> {
            binding.chipGroupGenres.removeAllViews();
            if (res.isSuccess && res.data != null) {
                for (UserModels.OnboardingGenreOption opt : res.data) {
                    Chip c = makeChip(binding.chipGroupGenres, opt.name, selectedGenres.contains(opt.name));
                    c.setOnCheckedChangeListener((b, checked) -> {
                        if (checked) selectedGenres.add(opt.name);
                        else selectedGenres.remove(opt.name);
                    });
                    binding.chipGroupGenres.addView(c);
                }
            }
        }));

        userRepo.getOnboardingArtists(null, null, res -> onUi(() -> {
            binding.chipGroupArtists.removeAllViews();
            if (res.isSuccess && res.data != null) {
                for (UserModels.OnboardingArtistOption opt : res.data) {
                    Chip c = makeChip(binding.chipGroupArtists, opt.name, selectedArtists.containsKey(opt.seokey));
                    c.setOnCheckedChangeListener((b, checked) -> {
                        if (checked) selectedArtists.put(opt.seokey, new UserModels.PreferredArtist(opt.id, opt.seokey, opt.name));
                        else selectedArtists.remove(opt.seokey);
                    });
                    binding.chipGroupArtists.addView(c);
                }
            }
        }));
    }

    private Chip makeChip(ChipGroup parent, String label, boolean checked) {
        Chip chip = new Chip(parent.getContext());
        chip.setText(label);
        chip.setCheckable(true);
        chip.setChecked(checked);
        chip.setCheckedIconVisible(false);
        chip.setChipBackgroundColorResource(R.color.chip_bg_selector);
        chip.setTextColor(getResources().getColorStateList(R.color.chip_text_selector, requireContext().getTheme()));
        chip.setChipStrokeWidth(2f);
        chip.setChipStrokeColorResource(R.color.stroke_subtle);
        return chip;
    }

    private void savePreferences() {
        UserModels.UserPreferencesUpdateRequest req = new UserModels.UserPreferencesUpdateRequest(
                new ArrayList<>(selectedLanguages),
                new ArrayList<>(selectedArtists.values()),
                new ArrayList<>(selectedGenres)
        );
        userRepo.updatePreferences(req, res -> onUi(() -> {
            if (res.isSuccess) {
                UiUtils.showToast(getContext(), "Preferences saved");
                requireActivity().getOnBackPressedDispatcher().onBackPressed();
            } else {
                UiUtils.showToast(getContext(), res.errorMessage);
            }
        }));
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
