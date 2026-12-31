package com.sonora.music;

import com.sonora.music.data.model.MusicModels;
import com.sonora.music.playback.StreamUrlSelector;
import com.sonora.music.util.Constants;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StreamUrlSelectorTest {

    @Test
    public void selectsPreferredQualityAndFallsBack() {
        MusicModels.StreamUrls urls = new MusicModels.StreamUrls();
        urls.lowQuality = "https://cdn.example.com/16.mp4";
        urls.mediumQuality = "https://cdn.example.com/64.mp4";
        urls.highQuality = "https://cdn.example.com/128.mp4";
        urls.veryHighQuality = "https://cdn.example.com/320.mp4";

        assertEquals("https://cdn.example.com/320.mp4", StreamUrlSelector.selectAudioUrl(urls, Constants.QUALITY_VERY_HIGH));
        assertEquals("https://cdn.example.com/128.mp4", StreamUrlSelector.selectAudioUrl(urls, Constants.QUALITY_HIGH));
        assertEquals("https://cdn.example.com/64.mp4", StreamUrlSelector.selectAudioUrl(urls, Constants.QUALITY_MEDIUM));
        assertEquals("https://cdn.example.com/16.mp4", StreamUrlSelector.selectAudioUrl(urls, Constants.QUALITY_LOW));

        urls.veryHighQuality = null;
        assertEquals("https://cdn.example.com/128.mp4", StreamUrlSelector.selectAudioUrl(urls, Constants.QUALITY_VERY_HIGH));
    }

    @Test
    public void returnsNullWhenNoValidStreams() {
        MusicModels.StreamUrls empty = new MusicModels.StreamUrls();
        assertNull(StreamUrlSelector.selectAudioUrl(empty, Constants.QUALITY_HIGH));
        assertNull(StreamUrlSelector.selectAudioUrl(null, Constants.QUALITY_HIGH));
        empty.mediumQuality = "not-a-url";
        assertNull(StreamUrlSelector.selectAudioUrl(empty, Constants.QUALITY_HIGH));
    }

    @Test
    public void detectsMimeTypes() {
        assertEquals("application/x-mpegURL", StreamUrlSelector.resolveMimeType("https://cdn.example.com/master.m3u8?token=abc"));
        assertEquals("audio/mpeg", StreamUrlSelector.resolveMimeType("https://cdn.example.com/song.mp3"));
        assertEquals("audio/mp4", StreamUrlSelector.resolveMimeType("https://cdn.example.com/song.mp4"));
        assertNull(StreamUrlSelector.resolveMimeType("https://cdn.example.com/stream"));
    }

    @Test
    public void validatesHttpUrls() {
        assertTrue(StreamUrlSelector.isValidHttpUrl("https://a.com/x.mp3"));
        assertTrue(StreamUrlSelector.isValidHttpUrl("http://10.0.2.2:8001/a.wav"));
        assertFalse(StreamUrlSelector.isValidHttpUrl("file:///etc/passwd"));
        assertFalse(StreamUrlSelector.isValidHttpUrl(""));
    }
}
