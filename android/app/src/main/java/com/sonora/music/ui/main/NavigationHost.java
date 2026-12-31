package com.sonora.music.ui.main;

public interface NavigationHost {
    void openPlaylistDetail(String playlistId, String name, String desc, String artUrl, boolean isUserPlaylist);
    void openAlbumDetail(String albumId, String title);
    void openArtistDetail(String artistId, String name);
    void openHistory();
    void openSettings();
    void openEditPreferences();
    void openFavoritesTab();
    void openProfileTab();
    void openLogin();
}
