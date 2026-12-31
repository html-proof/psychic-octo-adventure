package com.sonora.music;

import com.sonora.music.data.model.CommonModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.LyricsRepository;
import com.sonora.music.util.TimeFormatter;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TimeFormatterAndLyricsTest {

    @Test
    public void formatsDurationsCorrectly() {
        assertEquals("0:00", TimeFormatter.formatDurationMs(-100));
        assertEquals("2:35", TimeFormatter.formatDurationSeconds(155));
        assertEquals("1:02:03", TimeFormatter.formatDurationSeconds(3723));
        assertEquals("2h 5m", TimeFormatter.formatListeningTime(7500));
        assertEquals("4m", TimeFormatter.formatListeningTime(240));
        assertEquals("12s", TimeFormatter.formatListeningTime(12));
    }

    @Test
    public void computesGreetingByHour() {
        assertEquals("Good morning", TimeFormatter.greetingForHour(8));
        assertEquals("Good afternoon", TimeFormatter.greetingForHour(14));
        assertEquals("Good evening", TimeFormatter.greetingForHour(19));
        assertEquals("Good night", TimeFormatter.greetingForHour(23));
    }

    @Test
    public void findsActiveSynchronizedLyricLine() {
        List<CommonModels.LyricLine> lines = Arrays.asList(
                new CommonModels.LyricLine(0, "Line 1"),
                new CommonModels.LyricLine(5000, "Line 2"),
                new CommonModels.LyricLine(12000, "Line 3")
        );
        assertEquals(0, LyricsRepository.findActiveLineIndex(lines, 1000));
        assertEquals(1, LyricsRepository.findActiveLineIndex(lines, 5000));
        assertEquals(1, LyricsRepository.findActiveLineIndex(lines, 11999));
        assertEquals(2, LyricsRepository.findActiveLineIndex(lines, 20000));
    }

    @Test
    public void lyricsRepositoryReportsUnavailableHonestly() {
        LyricsRepository repo = new LyricsRepository();
        MusicModels.NormalizedSong song = new MusicModels.NormalizedSong();
        song.title = "Test Track";
        AtomicReference<CommonModels.LyricsResult> ref = new AtomicReference<>();
        repo.fetchLyrics(song, ref::set);
        assertFalse(ref.get().available);
        assertFalse(ref.get().synchronizedLyrics);
        assertTrue(ref.get().message.contains("Test Track"));
    }
}
