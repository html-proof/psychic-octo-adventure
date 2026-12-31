package com.sonora.music;

import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.api.ApiService;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.MusicRepository;
import com.sonora.music.ui.search.SearchFragment;
import com.sonora.music.util.Constants;
import com.sonora.music.util.TimeFormatter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import retrofit2.Call;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SearchRepositoryAndIntentTest {
    private MockWebServer server;
    private MusicRepository repo;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        ApiService api = new Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(ApiService.class);
        repo = new MusicRepository(() -> api, null);
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    public void searchCacheServesNormalizedQueriesAndChipSwitchesWithoutNetwork() throws Exception {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setBody("{\"query\":\"arijit singh\",\"search_type\":\"all\",\"page\":1,\"page_size\":20,"
                        + "\"total\":3,\"has_next\":false,"
                        + "\"songs\":[{\"provider_song_id\":\"tumhiho\",\"title\":\"Tum Hi Ho\",\"artist_name\":\"Arijit Singh\"}],"
                        + "\"albums\":[{\"provider_album_id\":\"aashiqui-2\",\"title\":\"Aashiqui 2\",\"artist_name\":\"Arijit Singh\"}],"
                        + "\"artists\":[{\"provider_artist_id\":\"arijit-singh\",\"name\":\"Arijit Singh\"}]}"));

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ApiResult<MusicModels.MusicSearchResponse>> first = new AtomicReference<>();
        Call<MusicModels.MusicSearchResponse> call = repo.search("Arijit Singh", "all", 1, 20, res -> {
            first.set(res);
            latch.countDown();
        });
        assertNotNull(call);
        assertTrue(latch.await(5, TimeUnit.SECONDS));
        assertNotNull(first.get());
        assertTrue(first.get().isSuccess);
        assertEquals(1, server.getRequestCount());

        // Normalized whitespace/case hit must return null Call synchronously from cache
        AtomicReference<ApiResult<MusicModels.MusicSearchResponse>> cachedRepeat = new AtomicReference<>();
        Call<MusicModels.MusicSearchResponse> repeatCall = repo.search("  arijit   singh ", "all", 1, 20, cachedRepeat::set);
        assertNull(repeatCall);
        assertNotNull(cachedRepeat.get());
        assertTrue(cachedRepeat.get().isSuccess);
        assertEquals(1, cachedRepeat.get().data.songs.size());
        assertEquals(1, server.getRequestCount());

        // Switching chips to "artists", "albums", or "songs" slices cached "all" with 0 network calls
        AtomicReference<ApiResult<MusicModels.MusicSearchResponse>> artistsOnly = new AtomicReference<>();
        Call<MusicModels.MusicSearchResponse> artistCall = repo.search("arijit singh", "artists", 1, 20, artistsOnly::set);
        assertNull(artistCall);
        assertTrue(artistsOnly.get().isSuccess);
        assertEquals(1, artistsOnly.get().data.artists.size());
        assertEquals(0, artistsOnly.get().data.songs.size());
        assertEquals(1, server.getRequestCount());
    }

    @Test
    public void classifyTopSectionPrioritizesMatchingEntityIntent() {
        assertEquals("artists", SearchFragment.classifyTopSection(
                "Arijit Singh", "Heeriye", "Arijit Singh", "Arijit Singh (All Time Hits)"
        ));
        assertEquals("albums", SearchFragment.classifyTopSection(
                "Brahmastra", "Kumkumala", "Brahmastra Band", "Brahmastra"
        ));
        assertEquals("songs", SearchFragment.classifyTopSection(
                "Kesariya", "Kesariya", "Keshav Kesariya", "Kesariya Balam"
        ));
    }

    @Test
    public void indianRegionDefaultsAndFormattingWorkCorrectly() {
        assertEquals("IN", Constants.DEFAULT_REGION);
        assertEquals("Hindi", Constants.DEFAULT_LANGUAGE);
        assertEquals("en-IN", Constants.LOCALE_INDIA.toLanguageTag());
        assertEquals("1:05", TimeFormatter.formatDurationSeconds(65));
    }
}
