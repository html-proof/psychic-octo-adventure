package com.sonora.music.data.api;

import com.sonora.music.data.model.AuthModels;
import com.sonora.music.data.model.CommonModels;
import com.sonora.music.data.model.HistoryModels;
import com.sonora.music.data.model.LibraryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.model.PlaybackModels;
import com.sonora.music.data.model.RecommendationModels;
import com.sonora.music.data.model.UserModels;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * Exact Retrofit contract matching FastAPI backend routes under /api/v1.
 */
public interface ApiService {

    // ===== Authentication (Firebase) =====
    @POST("auth/firebase")
    Call<AuthModels.FirebaseAuthResponse> authenticateFirebase(
            @Header("Authorization") String bearerToken,
            @Body AuthModels.FirebaseAuthRequest request
    );

    @GET("auth/me")
    Call<AuthModels.AuthUserSummary> getAuthMe();

    @POST("auth/logout")
    Call<AuthModels.LogoutResponse> logout();

    @DELETE("auth/account")
    Call<AuthModels.AccountDeletionResponse> deleteAccount();

    // ===== Users & Preferences =====
    @GET("users/me")
    Call<UserModels.UserProfileResponse> getUserProfile();

    @PUT("users/me")
    Call<UserModels.UserProfileResponse> updateUserProfile(@Body UserModels.UserUpdateRequest request);

    @GET("users/me/stats")
    Call<UserModels.UserStatsResponse> getUserStats();

    @GET("users/me/preferences")
    Call<UserModels.UserPreferencesResponse> getUserPreferences();

    @PUT("users/me/preferences")
    Call<UserModels.UserPreferencesResponse> updateUserPreferences(@Body UserModels.UserPreferencesUpdateRequest request);

    @DELETE("users/me")
    Call<AuthModels.AccountDeletionResponse> deleteMe();

    // ===== Onboarding =====
    @GET("onboarding/languages")
    Call<List<UserModels.OnboardingLanguageOption>> getOnboardingLanguages();

    @GET("onboarding/genres")
    Call<List<UserModels.OnboardingGenreOption>> getOnboardingGenres();

    @GET("onboarding/artists")
    Call<List<UserModels.OnboardingArtistOption>> getOnboardingArtists(
            @Query("language") String language,
            @Query("genre") String genre
    );

    @POST("onboarding/complete")
    Call<UserModels.OnboardingCompleteResponse> completeOnboarding(@Body UserModels.OnboardingCompleteRequest request);

    // ===== Music Catalog (GaanaPy) =====
    @GET("music/search")
    Call<MusicModels.MusicSearchResponse> searchMusic(
            @Query("q") String query,
            @Query("type") String type,
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @GET("music/songs/{song_id}")
    Call<MusicModels.NormalizedSong> getSong(@Path("song_id") String songId);

    @GET("music/albums/{album_id}")
    Call<MusicModels.NormalizedAlbum> getAlbum(@Path("album_id") String albumId);

    @GET("music/artists/{artist_id}")
    Call<MusicModels.NormalizedArtist> getArtist(
            @Path("artist_id") String artistId,
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @GET("music/playlists/{playlist_id}")
    Call<MusicModels.NormalizedPlaylist> getPlaylist(@Path("playlist_id") String playlistId);

    @GET("music/trending")
    Call<List<MusicModels.NormalizedSong>> getTrending(
            @Query("language") String language,
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @GET("music/new-releases")
    Call<MusicModels.NewReleasesResponse> getNewReleases(
            @Query("language") String language,
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    // ===== Playback Tracking =====
    @POST("playback/start")
    Call<PlaybackModels.PlaybackSessionResponse> startPlayback(@Body PlaybackModels.PlaybackStartRequest request);

    @POST("playback/event")
    Call<PlaybackModels.PlaybackSessionResponse> recordPlaybackEvent(@Body PlaybackModels.PlaybackEventRequest request);

    @POST("playback/progress")
    Call<PlaybackModels.PlaybackSessionResponse> updatePlaybackProgress(@Body PlaybackModels.PlaybackProgressRequest request);

    @POST("playback/complete")
    Call<PlaybackModels.PlaybackSessionResponse> completePlayback(@Body PlaybackModels.PlaybackCompleteRequest request);

    @GET("playback/continue-listening")
    Call<List<PlaybackModels.ContinueListeningItem>> getContinueListening(@Query("limit") int limit);

    @GET("playback/sessions/{playback_session_id}")
    Call<PlaybackModels.PlaybackReconstructionResponse> getPlaybackSession(@Path("playback_session_id") String sessionId);

    // ===== Search & Listening History =====
    @GET("history/search")
    Call<CommonModels.PaginatedResponse<HistoryModels.SearchHistoryItem>> getSearchHistory(
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @GET("history/listening")
    Call<CommonModels.PaginatedResponse<HistoryModels.ListeningHistoryItem>> getListeningHistory(
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @GET("history/recently-played")
    Call<CommonModels.PaginatedResponse<HistoryModels.ListeningHistoryItem>> getRecentlyPlayed(
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @GET("history/most-played")
    Call<CommonModels.PaginatedResponse<HistoryModels.MostPlayedItem>> getMostPlayed(
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @DELETE("history/search")
    Call<CommonModels.MessageResponse> clearSearchHistory();

    @DELETE("history/listening")
    Call<CommonModels.MessageResponse> clearListeningHistory();

    @DELETE("history/{history_id}")
    Call<CommonModels.MessageResponse> deleteHistoryItem(@Path("history_id") String historyId);

    // ===== User Library =====
    @POST("library/songs")
    Call<LibraryModels.SavedSongResponse> saveSong(@Body LibraryModels.SaveSongRequest request);

    @GET("library/songs")
    Call<CommonModels.PaginatedResponse<LibraryModels.SavedSongResponse>> getSavedSongs(
            @Query("favorites_only") boolean favoritesOnly,
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @DELETE("library/songs/{song_id}")
    Call<CommonModels.MessageResponse> removeSavedSong(@Path("song_id") String songId);

    @POST("library/albums")
    Call<LibraryModels.SavedAlbumResponse> saveAlbum(@Body LibraryModels.SaveAlbumRequest request);

    @GET("library/albums")
    Call<CommonModels.PaginatedResponse<LibraryModels.SavedAlbumResponse>> getSavedAlbums(
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @DELETE("library/albums/{album_row_id}")
    Call<CommonModels.MessageResponse> removeSavedAlbum(@Path("album_row_id") String albumRowId);

    @POST("library/artists")
    Call<LibraryModels.SavedArtistResponse> saveArtist(@Body LibraryModels.SaveArtistRequest request);

    @GET("library/artists")
    Call<CommonModels.PaginatedResponse<LibraryModels.SavedArtistResponse>> getSavedArtists(
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @DELETE("library/artists/{artist_row_id}")
    Call<CommonModels.MessageResponse> removeSavedArtist(@Path("artist_row_id") String artistRowId);

    @POST("library/playlists/saved")
    Call<LibraryModels.SavedPlaylistResponse> saveProviderPlaylist(@Body LibraryModels.SavePlaylistRequest request);

    @GET("library/playlists/saved")
    Call<CommonModels.PaginatedResponse<LibraryModels.SavedPlaylistResponse>> getSavedPlaylists(
            @Query("page") int page,
            @Query("page_size") int pageSize
    );

    @DELETE("library/playlists/saved/{playlist_row_id}")
    Call<CommonModels.MessageResponse> removeSavedPlaylist(@Path("playlist_row_id") String playlistRowId);

    @POST("library/playlists")
    Call<LibraryModels.UserPlaylistResponse> createUserPlaylist(@Body LibraryModels.CreateUserPlaylistRequest request);

    @GET("library/playlists")
    Call<List<LibraryModels.UserPlaylistResponse>> getUserPlaylists();

    @POST("library/playlists/{playlist_id}/songs")
    Call<LibraryModels.UserPlaylistResponse> addSongToUserPlaylist(
            @Path("playlist_id") String playlistId,
            @Body LibraryModels.AddPlaylistSongRequest request
    );

    @DELETE("library/playlists/{playlist_id}/songs/{song_id}")
    Call<CommonModels.MessageResponse> removeSongFromUserPlaylist(
            @Path("playlist_id") String playlistId,
            @Path("song_id") String songId
    );

    @DELETE("library/playlists/{playlist_id}")
    Call<CommonModels.MessageResponse> deleteUserPlaylist(@Path("playlist_id") String playlistId);

    // ===== Personalized Recommendations =====
    @GET("recommendations")
    Call<RecommendationModels.RecommendationFeedResponse> getRecommendations(@Query("limit") int limit);

    @POST("recommendations/interactions")
    Call<RecommendationModels.RecommendationInteractionResponse> logRecommendationInteraction(
            @Body RecommendationModels.RecommendationInteractionRequest request
    );
}
