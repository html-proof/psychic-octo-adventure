package com.sonora.music.ui.player;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.SeekBar;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.media3.common.Player;

import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.LibraryRepository;
import com.sonora.music.databinding.ActivityPlayerBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.main.MainActivity;
import com.sonora.music.util.Constants;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.TimeFormatter;
import com.sonora.music.util.UiUtils;

public class PlayerActivity extends AppCompatActivity {
    private ActivityPlayerBinding binding;
    private PlaybackController playbackController;
    private LibraryRepository libraryRepo;
    private boolean userSeeking = false;
    private MusicModels.NormalizedSong currentSong;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPlayerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        playbackController = SonoraApp.get().getPlaybackController();
        libraryRepo = SonoraApp.get().getLibraryRepository();

        binding.tvSongTitle.setSelected(true);
        binding.btnClose.setOnClickListener(v -> finish());
        binding.btnPlayPause.setOnClickListener(v -> playbackController.togglePlayPause());
        binding.btnNext.setOnClickListener(v -> playbackController.next());
        binding.btnPrevious.setOnClickListener(v -> playbackController.previous());
        binding.btnShuffle.setOnClickListener(v -> playbackController.toggleShuffle());
        binding.btnRepeat.setOnClickListener(v -> playbackController.cycleRepeatMode());

        binding.btnQueue.setOnClickListener(v ->
                new QueueBottomSheetFragment().show(getSupportFragmentManager(), "queue_sheet")
        );
        binding.btnLyrics.setOnClickListener(v ->
                new LyricsBottomSheetFragment().show(getSupportFragmentManager(), "lyrics_sheet")
        );
        binding.btnMore.setOnClickListener(v -> {
            if (currentSong != null) {
                SongOptionsBottomSheet.newInstance(currentSong).show(getSupportFragmentManager(), "song_opts");
            }
        });

        binding.btnFavorite.setOnClickListener(v -> {
            if (currentSong == null) return;
            if (!SonoraApp.get().getAuthRepository().isSignedIn()) {
                UiUtils.showToast(this, getString(R.string.sign_in_required));
                return;
            }
            libraryRepo.toggleFavorite(currentSong, res -> runOnUiThread(() -> {
                if (res.isSuccess) {
                    updateFavoriteIcon();
                    UiUtils.showToast(this, Boolean.TRUE.equals(res.data) ? "Added to Liked Songs" : "Removed from Liked Songs");
                } else {
                    UiUtils.showToast(this, res.errorMessage);
                }
            }));
        });

        binding.tvSongArtist.setOnClickListener(v -> {
            if (currentSong == null) return;
            String artistId = currentSong.getFirstArtistSeokey();
            if (artistId != null) {
                Intent i = new Intent(this, MainActivity.class);
                i.putExtra(Constants.EXTRA_OPEN_ARTIST_ID, artistId);
                i.putExtra(Constants.EXTRA_OPEN_ARTIST_NAME, currentSong.artistName);
                startActivity(i);
                finish();
            }
        });

        binding.tvPlayerAlbum.setOnClickListener(v -> {
            if (currentSong == null) return;
            String albumId = currentSong.getResolvedAlbumSeokey();
            if (albumId != null) {
                Intent i = new Intent(this, MainActivity.class);
                i.putExtra(Constants.EXTRA_OPEN_ALBUM_ID, albumId);
                i.putExtra(Constants.EXTRA_OPEN_ALBUM_TITLE, currentSong.albumName);
                startActivity(i);
                finish();
            }
        });

        binding.toggleMediaMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.btn_mode_video) {
                if (currentSong != null && currentSong.getVideoStreamUrl() != null) {
                    binding.cardArtwork.setVisibility(View.GONE);
                    binding.videoPlayerView.setVisibility(View.VISIBLE);
                    binding.videoPlayerView.setPlayer(playbackController.getMediaController());
                } else {
                    UiUtils.showToast(this, getString(R.string.video_unavailable));
                    group.check(R.id.btn_mode_audio);
                }
            } else {
                binding.videoPlayerView.setPlayer(null);
                binding.videoPlayerView.setVisibility(View.GONE);
                binding.cardArtwork.setVisibility(View.VISIBLE);
            }
        });

        binding.seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    Long dur = playbackController.getDurationMs().getValue();
                    if (dur != null && dur > 0) {
                        long targetMs = (dur * progress) / 1000L;
                        binding.tvCurrentTime.setText(TimeFormatter.formatDurationMs(targetMs));
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                userSeeking = false;
                Long dur = playbackController.getDurationMs().getValue();
                if (dur != null && dur > 0) {
                    playbackController.seekTo((dur * seekBar.getProgress()) / 1000L);
                }
            }
        });

        observePlayback();
    }

    private void observePlayback() {
        playbackController.getCurrentSong().observe(this, song -> {
            currentSong = song;
            if (song == null) return;
            binding.tvSongTitle.setText(UiUtils.safeText(song.title, "Untitled"));
            binding.tvSongArtist.setText(UiUtils.safeText(song.artistName, "Unknown Artist"));
            binding.tvPlayerAlbum.setText(UiUtils.safeText(song.albumName, "Sonora"));
            ImageLoader.loadArtwork(binding.ivArtwork, song.getBestArtworkUrl());
            updateFavoriteIcon();

            boolean hasVideo = song.getVideoStreamUrl() != null;
            binding.toggleMediaMode.setVisibility(hasVideo ? View.VISIBLE : View.GONE);
            if (!hasVideo) {
                binding.videoPlayerView.setPlayer(null);
                binding.videoPlayerView.setVisibility(View.GONE);
                binding.cardArtwork.setVisibility(View.VISIBLE);
            }
        });

        playbackController.getIsPlaying().observe(this, playing ->
                binding.btnPlayPause.setImageResource(Boolean.TRUE.equals(playing) ? R.drawable.ic_pause : R.drawable.ic_play)
        );

        playbackController.getIsBuffering().observe(this, buffering ->
                binding.progressBuffering.setVisibility(Boolean.TRUE.equals(buffering) ? View.VISIBLE : View.GONE)
        );

        playbackController.getResolvingStream().observe(this, resolving ->
                binding.progressBuffering.setVisibility(Boolean.TRUE.equals(resolving) ? View.VISIBLE : View.GONE)
        );

        playbackController.getPositionMs().observe(this, pos -> {
            if (!userSeeking && pos != null) {
                binding.tvCurrentTime.setText(TimeFormatter.formatDurationMs(pos));
                updateSeekProgress();
            }
        });

        playbackController.getDurationMs().observe(this, dur -> {
            if (dur != null && dur > 0) {
                binding.tvTotalTime.setText(TimeFormatter.formatDurationMs(dur));
            } else {
                binding.tvTotalTime.setText("0:00");
            }
            updateSeekProgress();
        });

        playbackController.getShuffleEnabled().observe(this, enabled ->
                binding.btnShuffle.setColorFilter(ContextCompat.getColor(
                        this,
                        Boolean.TRUE.equals(enabled) ? R.color.sonora_green : R.color.text_secondary
                ))
        );

        playbackController.getRepeatMode().observe(this, mode -> {
            if (mode == null) return;
            if (mode == Player.REPEAT_MODE_ONE) {
                binding.btnRepeat.setImageResource(R.drawable.ic_repeat_one);
                binding.btnRepeat.setColorFilter(ContextCompat.getColor(this, R.color.sonora_green));
            } else if (mode == Player.REPEAT_MODE_ALL) {
                binding.btnRepeat.setImageResource(R.drawable.ic_repeat);
                binding.btnRepeat.setColorFilter(ContextCompat.getColor(this, R.color.sonora_green));
            } else {
                binding.btnRepeat.setImageResource(R.drawable.ic_repeat);
                binding.btnRepeat.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary));
            }
        });

        playbackController.getPlaybackError().observe(this, err -> {
            if (err != null && !err.isEmpty()) {
                binding.tvPlaybackError.setText(err);
                binding.tvPlaybackError.setVisibility(View.VISIBLE);
            } else {
                binding.tvPlaybackError.setVisibility(View.GONE);
            }
        });

        libraryRepo.getFavoriteSongKeys().observe(this, keys -> updateFavoriteIcon());
    }

    private void updateSeekProgress() {
        if (userSeeking) return;
        Long pos = playbackController.getPositionMs().getValue();
        Long dur = playbackController.getDurationMs().getValue();
        if (pos == null || dur == null || dur <= 0) {
            binding.seekBar.setProgress(0);
            return;
        }
        int progress = (int) Math.min(1000L, Math.max(0L, (pos * 1000L) / dur));
        binding.seekBar.setProgress(progress);
    }

    private void updateFavoriteIcon() {
        boolean fav = libraryRepo.isFavorite(currentSong);
        binding.btnFavorite.setImageResource(fav ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);
        binding.btnFavorite.setColorFilter(ContextCompat.getColor(
                this,
                fav ? R.color.sonora_green : R.color.text_primary
        ));
    }

    @Override
    protected void onDestroy() {
        if (binding != null) {
            binding.videoPlayerView.setPlayer(null);
        }
        super.onDestroy();
    }
}
