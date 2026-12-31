package com.sonora.music;

import com.sonora.music.data.api.ApiErrorParser;
import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.api.ApiService;
import com.sonora.music.data.model.AuthModels;
import com.sonora.music.data.model.MusicModels;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ApiServiceContractTest {
    private MockWebServer server;
    private ApiService api;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        api = new Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(ApiService.class);
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    public void parsesTrendingSongsFromBackendSchema() throws Exception {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setBody("[{\"id\":\"52d8f77e-bad6-444b-b576-a21f569cc9b1\",\"provider\":\"gaana\","
                        + "\"provider_song_id\":\"demo-song\",\"title\":\"Demo Song\","
                        + "\"artist_name\":\"Artist One\",\"duration_seconds\":155,"
                        + "\"artwork_url\":\"https://img.example.com/l.jpg\","
                        + "\"stream_urls\":{\"medium_quality\":\"https://stream.example.com/64.mp4\"}}]"));

        Response<List<MusicModels.NormalizedSong>> resp = api.getTrending("Hindi", 1, 20).execute();
        RecordedRequest req = server.takeRequest();
        assertEquals("/api/v1/music/trending?language=Hindi&page=1&page_size=20", req.getPath());
        assertTrue(resp.isSuccessful());
        assertNotNull(resp.body());
        assertEquals(1, resp.body().size());
        MusicModels.NormalizedSong s = resp.body().get(0);
        assertEquals("52d8f77e-bad6-444b-b576-a21f569cc9b1", s.id);
        assertEquals("Demo Song", s.title);
        assertEquals("https://stream.example.com/64.mp4", s.streamUrls.mediumQuality);
    }

    @Test
    public void parsesFirebaseErrorEnvelope503() throws Exception {
        server.enqueue(new MockResponse()
                .setResponseCode(503)
                .setBody("{\"error\":{\"code\":\"firebase_not_configured\","
                        + "\"message\":\"Firebase credentials are not configured.\"}}"));

        Response<AuthModels.FirebaseAuthResponse> resp = api.authenticateFirebase(
                "Bearer fake-token",
                new AuthModels.FirebaseAuthRequest("fake-token")
        ).execute();

        RecordedRequest req = server.takeRequest();
        assertEquals("POST", req.getMethod());
        assertEquals("/api/v1/auth/firebase", req.getPath());
        assertEquals("Bearer fake-token", req.getHeader("Authorization"));

        ApiResult<AuthModels.FirebaseAuthResponse> parsed = ApiErrorParser.fromResponse(resp);
        assertFalse(parsed.isSuccess);
        assertTrue(parsed.isServiceUnavailable());
        assertEquals("firebase_not_configured", parsed.errorCode);
        assertEquals("Firebase credentials are not configured.", parsed.errorMessage);
    }
}
