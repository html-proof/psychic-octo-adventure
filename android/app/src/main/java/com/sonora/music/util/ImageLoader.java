package com.sonora.music.util;

import android.widget.ImageView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.sonora.music.R;

public final class ImageLoader {
    private ImageLoader() {}

    public static void loadArtwork(ImageView target, String url) {
        if (target == null) return;
        if (url == null || url.trim().isEmpty()) {
            target.setImageResource(R.drawable.ic_music_note);
            target.setBackgroundResource(R.drawable.bg_art_placeholder);
            return;
        }
        Glide.with(target.getContext())
                .load(url.trim())
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(R.drawable.bg_art_placeholder)
                .error(R.drawable.ic_music_note)
                .transition(DrawableTransitionOptions.withCrossFade(150))
                .into(target);
    }

    public static void loadAvatar(ImageView target, String url) {
        if (target == null) return;
        if (url == null || url.trim().isEmpty()) {
            target.setImageResource(R.drawable.ic_person);
            return;
        }
        Glide.with(target.getContext())
                .load(url.trim())
                .circleCrop()
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(R.drawable.ic_person)
                .error(R.drawable.ic_person)
                .into(target);
    }
}
