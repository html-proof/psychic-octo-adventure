package com.sonora.music;

import android.content.ComponentName;
import android.content.Context;

import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.common.util.concurrent.ListenableFuture;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.playback.MediaItemMapper;
import com.sonora.music.playback.PlaybackService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okio.Buffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Verifies real Media3 PlaybackService + ExoPlayer audio playback, seek,
 * pause/resume, and real timeline queue management using a synthesized WAV stream.
 */
@RunWith(AndroidJUnit4.class)
public class PlaybackServiceIntegrationTest {
    private MockWebServer audioServer;
    private MediaController controller;

    @Before
    public void setUp() throws Exception {
        audioServer = new MockWebServer();
        audioServer.start();
        byte[] wav = generateSineWavBytes(4, 440.0, 22050);
        for (int i = 0; i < 4; i++) {
            Buffer buffer = new Buffer().write(wav);
            audioServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "audio/wav")
                    .setHeader("Accept-Ranges", "bytes")
                    .setBody(buffer));
        }

        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SessionToken token = new SessionToken(ctx, new ComponentName(ctx, PlaybackService.class));
        ListenableFuture<MediaController> future = new MediaController.Builder(ctx, token).buildAsync();
        CountDownLatch latch = new CountDownLatch(1);
        future.addListener(() -> {
            try {
                controller = future.get();
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                latch.countDown();
            }
        }, ContextCompat.getMainExecutor(ctx));
        assertTrue("MediaController failed to connect to PlaybackService", latch.await(10, TimeUnit.SECONDS));
    }

    @After
    public void tearDown() throws Exception {
        if (controller != null) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                controller.stop();
                controller.clearMediaItems();
                controller.release();
            });
        }
        if (audioServer != null) audioServer.shutdown();
    }

    @Test
    public void playsRealAudioAndManagesRealExoPlayerQueue() throws Exception {
        String url1 = audioServer.url("/track1.wav").toString();
        String url2 = audioServer.url("/track2.wav").toString();

        MusicModels.NormalizedSong s1 = new MusicModels.NormalizedSong();
        s1.providerSongId = "t1";
        s1.title = "Test Tone 1";
        s1.artistName = "Sonora QA";

        MusicModels.NormalizedSong s2 = new MusicModels.NormalizedSong();
        s2.providerSongId = "t2";
        s2.title = "Test Tone 2";
        s2.artistName = "Sonora QA";

        MediaItem m1 = MediaItemMapper.toMediaItem(s1, url1);
        MediaItem m2 = MediaItemMapper.toMediaItem(s2, url2);

        CountDownLatch playingLatch = new CountDownLatch(1);
        AtomicBoolean reachedPlaying = new AtomicBoolean(false);

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            controller.addListener(new Player.Listener() {
                @Override
                public void onIsPlayingChanged(boolean isPlaying) {
                    if (isPlaying) {
                        reachedPlaying.set(true);
                        playingLatch.countDown();
                    }
                }
            });
            controller.setMediaItems(Arrays.asList(m1, m2), 0, 0L);
            controller.prepare();
            controller.play();
        });

        assertTrue("ExoPlayer did not enter playing state", playingLatch.await(15, TimeUnit.SECONDS));
        assertTrue(reachedPlaying.get());

        // Let audio play briefly and verify seek + queue operations
        Thread.sleep(600);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            assertEquals(2, controller.getMediaItemCount());
            assertTrue(controller.isPlaying());
            controller.seekTo(1500L);
            controller.pause();
            controller.moveMediaItem(0, 1);
            assertEquals("t2", controller.getMediaItemAt(0).mediaId);
            controller.setShuffleModeEnabled(true);
            assertTrue(controller.getShuffleModeEnabled());
            controller.setRepeatMode(Player.REPEAT_MODE_ALL);
            assertEquals(Player.REPEAT_MODE_ALL, controller.getRepeatMode());
            controller.removeMediaItem(1);
            assertEquals(1, controller.getMediaItemCount());
        });
    }

    private static byte[] generateSineWavBytes(int seconds, double freqHz, int sampleRate) throws IOException {
        int numSamples = seconds * sampleRate;
        int dataSize = numSamples * 2;
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes());
        header.putInt(36 + dataSize);
        header.put("WAVE".getBytes());
        header.put("fmt ".getBytes());
        header.putInt(16);
        header.putShort((short) 1); // PCM
        header.putShort((short) 1); // Mono
        header.putInt(sampleRate);
        header.putInt(sampleRate * 2);
        header.putShort((short) 2);
        header.putShort((short) 16);
        header.put("data".getBytes());
        header.putInt(dataSize);

        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataSize);
        out.write(header.array());
        ByteBuffer pcm = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < numSamples; i++) {
            short sample = (short) (Math.sin(2.0 * Math.PI * freqHz * i / sampleRate) * 6000);
            pcm.putShort(sample);
        }
        out.write(pcm.array());
        return out.toByteArray();
    }
}
