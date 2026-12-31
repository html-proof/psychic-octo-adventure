package com.sonora.music.ui.onboarding;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.UserModels;
import com.sonora.music.data.repository.UserRepository;
import com.sonora.music.databinding.ActivityOnboardingBinding;
import com.sonora.music.ui.main.MainActivity;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 4-step backend-driven onboarding wizard:
 * Languages -> Favorite Artists -> Genres -> Review & Save via POST /api/v1/onboarding/complete.
 */
public class OnboardingActivity extends AppCompatActivity {
    private ActivityOnboardingBinding binding;
    private UserRepository userRepository;

    private final List<UserModels.OnboardingLanguageOption> languageOptions = new ArrayList<>();
    private final List<UserModels.OnboardingArtistOption> artistOptions = new ArrayList<>();
    private final List<UserModels.OnboardingGenreOption> genreOptions = new ArrayList<>();

    private final Set<String> selectedLanguages = new LinkedHashSet<>();
    private final Map<String, UserModels.PreferredArtist> selectedArtists = new LinkedHashMap<>();
    private final Set<String> selectedGenres = new LinkedHashSet<>();

    private boolean loadingLanguages = true;
    private boolean loadingArtists = true;
    private boolean loadingGenres = true;

    private StepAdapter stepAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOnboardingBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        userRepository = SonoraApp.get().getUserRepository();

        stepAdapter = new StepAdapter();
        binding.viewPager.setAdapter(stepAdapter);
        binding.viewPager.setUserInputEnabled(false);
        binding.viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                updateChrome(position);
                if (position == 1) {
                    loadArtistsForSelectedLanguages();
                } else if (position == 3) {
                    stepAdapter.notifyItemChanged(3);
                }
            }
        });

        binding.btnBack.setOnClickListener(v -> {
            int cur = binding.viewPager.getCurrentItem();
            if (cur > 0) binding.viewPager.setCurrentItem(cur - 1, true);
        });

        binding.btnSkip.setOnClickListener(v -> {
            int cur = binding.viewPager.getCurrentItem();
            if (cur == 0 && selectedLanguages.isEmpty() && !languageOptions.isEmpty()) {
                selectedLanguages.add(languageOptions.get(0).name);
            }
            if (cur < 3) {
                binding.viewPager.setCurrentItem(cur + 1, true);
            } else {
                saveOnboarding();
            }
        });

        binding.btnNext.setOnClickListener(v -> {
            binding.tvError.setVisibility(View.GONE);
            int cur = binding.viewPager.getCurrentItem();
            if (cur == 0 && selectedLanguages.isEmpty()) {
                binding.tvError.setText("Please select at least one language.");
                binding.tvError.setVisibility(View.VISIBLE);
                return;
            }
            if (cur < 3) {
                binding.viewPager.setCurrentItem(cur + 1, true);
            } else {
                saveOnboarding();
            }
        });

        updateChrome(0);
        fetchInitialOptions();
    }

    private void fetchInitialOptions() {
        userRepository.getOnboardingLanguages(res -> runOnUiThread(() -> {
            loadingLanguages = false;
            if (res.isSuccess && res.data != null) {
                languageOptions.clear();
                languageOptions.addAll(res.data);
            } else if (res.errorMessage != null) {
                UiUtils.showToast(this, res.errorMessage);
            }
            stepAdapter.notifyItemChanged(0);
        }));

        userRepository.getOnboardingGenres(res -> runOnUiThread(() -> {
            loadingGenres = false;
            if (res.isSuccess && res.data != null) {
                genreOptions.clear();
                genreOptions.addAll(res.data);
            }
            stepAdapter.notifyItemChanged(2);
        }));

        loadArtistsForSelectedLanguages();
    }

    private void loadArtistsForSelectedLanguages() {
        loadingArtists = true;
        stepAdapter.notifyItemChanged(1);
        String langFilter = selectedLanguages.size() == 1 ? selectedLanguages.iterator().next() : null;
        userRepository.getOnboardingArtists(langFilter, null, res -> runOnUiThread(() -> {
            loadingArtists = false;
            if (res.isSuccess && res.data != null) {
                artistOptions.clear();
                artistOptions.addAll(res.data);
            }
            stepAdapter.notifyItemChanged(1);
        }));
    }

    private void updateChrome(int position) {
        binding.tvStepIndicator.setText("Step " + (position + 1) + " of 4");
        binding.progressOnboarding.setProgress(position + 1);
        binding.btnBack.setVisibility(position == 0 ? View.INVISIBLE : View.VISIBLE);
        binding.btnSkip.setVisibility(position == 0 || position == 3 ? View.INVISIBLE : View.VISIBLE);
        binding.btnNext.setText(position == 3 ? R.string.btn_finish : R.string.btn_next);
    }

    private void saveOnboarding() {
        if (selectedLanguages.isEmpty()) {
            binding.viewPager.setCurrentItem(0, true);
            binding.tvError.setText("Please pick at least one language.");
            binding.tvError.setVisibility(View.VISIBLE);
            return;
        }
        binding.btnNext.setEnabled(false);
        binding.btnNext.setText("Saving…");

        UserModels.OnboardingCompleteRequest req = new UserModels.OnboardingCompleteRequest(
                new ArrayList<>(selectedLanguages),
                new ArrayList<>(selectedGenres),
                new ArrayList<>(selectedArtists.values())
        );

        userRepository.completeOnboarding(req, res -> runOnUiThread(() -> {
            binding.btnNext.setEnabled(true);
            binding.btnNext.setText(R.string.btn_finish);
            if (res.isSuccess) {
                startActivity(new Intent(this, MainActivity.class));
                finish();
            } else {
                binding.tvError.setText(res.errorMessage != null ? res.errorMessage : "Failed to save preferences.");
                binding.tvError.setVisibility(View.VISIBLE);
            }
        }));
    }

    private class StepAdapter extends RecyclerView.Adapter<StepVH> {
        @NonNull
        @Override
        public StepVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_onboarding_page, parent, false);
            return new StepVH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull StepVH holder, int position) {
            holder.chipGroup.removeAllViews();
            holder.reviewSummary.setVisibility(View.GONE);
            holder.chipGroup.setVisibility(View.VISIBLE);
            holder.progress.setVisibility(View.GONE);

            if (position == 0) {
                holder.title.setText(R.string.onboarding_languages_title);
                holder.subtitle.setText(R.string.onboarding_languages_sub);
                if (loadingLanguages) {
                    holder.progress.setVisibility(View.VISIBLE);
                    return;
                }
                for (UserModels.OnboardingLanguageOption opt : languageOptions) {
                    Chip chip = buildChip(holder.chipGroup, opt.name, selectedLanguages.contains(opt.name));
                    chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        if (isChecked) selectedLanguages.add(opt.name);
                        else selectedLanguages.remove(opt.name);
                    });
                    holder.chipGroup.addView(chip);
                }
            } else if (position == 1) {
                holder.title.setText(R.string.onboarding_artists_title);
                holder.subtitle.setText(R.string.onboarding_artists_sub);
                if (loadingArtists) {
                    holder.progress.setVisibility(View.VISIBLE);
                    return;
                }
                for (UserModels.OnboardingArtistOption opt : artistOptions) {
                    Chip chip = buildChip(holder.chipGroup, opt.name, selectedArtists.containsKey(opt.seokey));
                    chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        if (isChecked) {
                            selectedArtists.put(opt.seokey, new UserModels.PreferredArtist(opt.id, opt.seokey, opt.name));
                        } else {
                            selectedArtists.remove(opt.seokey);
                        }
                    });
                    holder.chipGroup.addView(chip);
                }
            } else if (position == 2) {
                holder.title.setText(R.string.onboarding_genres_title);
                holder.subtitle.setText(R.string.onboarding_genres_sub);
                if (loadingGenres) {
                    holder.progress.setVisibility(View.VISIBLE);
                    return;
                }
                for (UserModels.OnboardingGenreOption opt : genreOptions) {
                    Chip chip = buildChip(holder.chipGroup, opt.name, selectedGenres.contains(opt.name));
                    chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        if (isChecked) selectedGenres.add(opt.name);
                        else selectedGenres.remove(opt.name);
                    });
                    holder.chipGroup.addView(chip);
                }
            } else {
                holder.title.setText(R.string.onboarding_review_title);
                holder.subtitle.setText(R.string.onboarding_review_sub);
                holder.chipGroup.setVisibility(View.GONE);
                holder.reviewSummary.setVisibility(View.VISIBLE);
                List<String> artistNames = new ArrayList<>();
                for (UserModels.PreferredArtist a : selectedArtists.values()) artistNames.add(a.name);
                String summary = "Languages:\n" + (selectedLanguages.isEmpty() ? "None" : TextUtils.join(", ", selectedLanguages))
                        + "\n\nFavorite Artists:\n" + (artistNames.isEmpty() ? "Skipped" : TextUtils.join(", ", artistNames))
                        + "\n\nGenres:\n" + (selectedGenres.isEmpty() ? "Skipped" : TextUtils.join(", ", selectedGenres));
                holder.reviewSummary.setText(summary);
            }
        }

        private Chip buildChip(ChipGroup parent, String label, boolean checked) {
            Chip chip = new Chip(parent.getContext());
            chip.setText(label);
            chip.setCheckable(true);
            chip.setChecked(checked);
            chip.setCheckedIconVisible(false);
            chip.setChipBackgroundColorResource(R.color.chip_bg_selector);
            chip.setTextColor(getResources().getColorStateList(R.color.chip_text_selector, getTheme()));
            chip.setChipStrokeWidth(2f);
            chip.setChipStrokeColorResource(R.color.stroke_subtle);
            return chip;
        }

        @Override
        public int getItemCount() {
            return 4;
        }
    }

    static class StepVH extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView subtitle;
        final ProgressBar progress;
        final ChipGroup chipGroup;
        final TextView reviewSummary;

        StepVH(View v) {
            super(v);
            title = v.findViewById(R.id.tv_step_title);
            subtitle = v.findViewById(R.id.tv_step_subtitle);
            progress = v.findViewById(R.id.progress_step);
            chipGroup = v.findViewById(R.id.chip_group);
            reviewSummary = v.findViewById(R.id.tv_review_summary);
        }
    }
}
