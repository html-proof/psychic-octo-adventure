package com.sonora.music.ui.library;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.local.SettingsManager;
import com.sonora.music.data.model.LibraryModels;
import com.sonora.music.data.repository.AuthRepository;
import com.sonora.music.data.repository.LibraryRepository;
import com.sonora.music.databinding.FragmentLibraryBinding;
import com.sonora.music.ui.adapter.LibraryItemAdapter;
import com.sonora.music.ui.main.NavigationHost;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class LibraryFragment extends Fragment {
    private FragmentLibraryBinding binding;
    private LibraryRepository libraryRepo;
    private AuthRepository authRepo;
    private SettingsManager settingsManager;
    private LibraryItemAdapter adapter;

    private final List<LibraryItemAdapter.Entry> allEntries = new ArrayList<>();
    private String currentFilter = "all";
    private boolean sortByName = false;
    private boolean gridMode = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentLibraryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        SonoraApp app = SonoraApp.get();
        libraryRepo = app.getLibraryRepository();
        authRepo = app.getAuthRepository();
        settingsManager = app.getSettingsManager();
        gridMode = settingsManager.isLibraryGridMode();

        adapter = new LibraryItemAdapter(new LibraryItemAdapter.Listener() {
            @Override
            public void onEntryClick(LibraryItemAdapter.Entry e) {
                if (!(getActivity() instanceof NavigationHost host)) return;
                switch (e.type) {
                    case LibraryItemAdapter.TYPE_LIKED:
                        host.openFavoritesTab();
                        break;
                    case LibraryItemAdapter.TYPE_HISTORY:
                        host.openHistory();
                        break;
                    case LibraryItemAdapter.TYPE_USER_PLAYLIST:
                        host.openPlaylistDetail(e.id, e.title, e.description, e.artworkUrl, true);
                        break;
                    case LibraryItemAdapter.TYPE_SAVED_PLAYLIST:
                        host.openPlaylistDetail(e.id, e.title, e.description, e.artworkUrl, false);
                        break;
                    case LibraryItemAdapter.TYPE_ALBUM:
                        host.openAlbumDetail(e.id, e.title);
                        break;
                    case LibraryItemAdapter.TYPE_ARTIST:
                        host.openArtistDetail(e.id, e.title);
                        break;
                }
            }

            @Override
            public void onEntryAction(LibraryItemAdapter.Entry e) {
                confirmRemove(e);
            }
        });

        applyLayoutMode();
        binding.rvLibrary.setAdapter(adapter);

        binding.btnToggleLayout.setOnClickListener(v -> {
            gridMode = !gridMode;
            settingsManager.setLibraryGridMode(gridMode);
            applyLayoutMode();
        });

        binding.btnSort.setOnClickListener(v -> {
            sortByName = !sortByName;
            UiUtils.showToast(getContext(), sortByName ? "Sorted by name (A–Z)" : "Sorted by default order");
            renderFiltered();
        });

        binding.btnCreatePlaylist.setOnClickListener(v -> showCreatePlaylistDialog());
        binding.btnEmptyAction.setOnClickListener(v -> {
            if (!authRepo.isSignedIn() && getActivity() instanceof NavigationHost host) {
                host.openLogin();
            } else {
                showCreatePlaylistDialog();
            }
        });

        binding.chipGroupFilter.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.contains(R.id.chip_lib_playlists)) currentFilter = "playlists";
            else if (checkedIds.contains(R.id.chip_lib_albums)) currentFilter = "albums";
            else if (checkedIds.contains(R.id.chip_lib_artists)) currentFilter = "artists";
            else currentFilter = "all";
            renderFiltered();
        });

        binding.swipeRefresh.setOnRefreshListener(this::loadLibrary);
        loadLibrary();
    }

    private void applyLayoutMode() {
        adapter.setGridMode(gridMode);
        binding.rvLibrary.setLayoutManager(gridMode
                ? new GridLayoutManager(getContext(), 2)
                : new LinearLayoutManager(getContext()));
        binding.btnToggleLayout.setImageResource(gridMode ? R.drawable.ic_list : R.drawable.ic_grid);
    }

    private void loadLibrary() {
        if (!authRepo.isSignedIn()) {
            binding.swipeRefresh.setRefreshing(false);
            allEntries.clear();
            adapter.submitList(new ArrayList<>());
            binding.tvEmptyMessage.setText(R.string.sign_in_required);
            binding.btnEmptyAction.setText("Sign in");
            binding.btnEmptyAction.setVisibility(View.VISIBLE);
            binding.layoutEmpty.setVisibility(View.VISIBLE);
            return;
        }

        binding.layoutEmpty.setVisibility(View.GONE);
        allEntries.clear();
        allEntries.add(new LibraryItemAdapter.Entry(LibraryItemAdapter.TYPE_LIKED, "liked", null, "Liked Songs", "Playlist · Your favorites", null, null));
        allEntries.add(new LibraryItemAdapter.Entry(LibraryItemAdapter.TYPE_HISTORY, "history", null, "Listening History", "Recently & most played", null, null));

        libraryRepo.getUserPlaylists(res -> onUi(() -> {
            binding.swipeRefresh.setRefreshing(false);
            if (res.isSuccess && res.data != null) {
                for (LibraryModels.UserPlaylistResponse p : res.data) {
                    String art = (p.songs != null && !p.songs.isEmpty()) ? p.songs.get(0).artworkUrl : null;
                    allEntries.add(new LibraryItemAdapter.Entry(
                            LibraryItemAdapter.TYPE_USER_PLAYLIST, p.id, p.id, p.name,
                            "Playlist · " + p.songCount + " songs", art, p.description
                    ));
                }
            }
            renderFiltered();
        }));

        libraryRepo.getSavedPlaylists(1, 50, res -> onUi(() -> {
            if (res.isSuccess && res.data != null && res.data.items != null) {
                for (LibraryModels.SavedPlaylistResponse p : res.data.items) {
                    allEntries.add(new LibraryItemAdapter.Entry(
                            LibraryItemAdapter.TYPE_SAVED_PLAYLIST, p.providerPlaylistId, p.id, p.title,
                            "Saved playlist", p.artworkUrl, null
                    ));
                }
                renderFiltered();
            }
        }));

        libraryRepo.getSavedAlbums(1, 50, res -> onUi(() -> {
            if (res.isSuccess && res.data != null && res.data.items != null) {
                for (LibraryModels.SavedAlbumResponse a : res.data.items) {
                    allEntries.add(new LibraryItemAdapter.Entry(
                            LibraryItemAdapter.TYPE_ALBUM, a.providerAlbumId, a.id, a.title,
                            "Album · " + UiUtils.safeText(a.artistName, ""), a.artworkUrl, null
                    ));
                }
                renderFiltered();
            }
        }));

        libraryRepo.getSavedArtists(1, 50, res -> onUi(() -> {
            if (res.isSuccess && res.data != null && res.data.items != null) {
                for (LibraryModels.SavedArtistResponse a : res.data.items) {
                    allEntries.add(new LibraryItemAdapter.Entry(
                            LibraryItemAdapter.TYPE_ARTIST, a.providerArtistId, a.id, a.name,
                            "Artist", a.artworkUrl, null
                    ));
                }
                renderFiltered();
            }
        }));
    }

    private void renderFiltered() {
        List<LibraryItemAdapter.Entry> filtered = new ArrayList<>();
        for (LibraryItemAdapter.Entry e : allEntries) {
            if ("all".equals(currentFilter)) filtered.add(e);
            else if ("playlists".equals(currentFilter)
                    && (LibraryItemAdapter.TYPE_LIKED.equals(e.type)
                    || LibraryItemAdapter.TYPE_USER_PLAYLIST.equals(e.type)
                    || LibraryItemAdapter.TYPE_SAVED_PLAYLIST.equals(e.type))) {
                filtered.add(e);
            } else if ("albums".equals(currentFilter) && LibraryItemAdapter.TYPE_ALBUM.equals(e.type)) {
                filtered.add(e);
            } else if ("artists".equals(currentFilter) && LibraryItemAdapter.TYPE_ARTIST.equals(e.type)) {
                filtered.add(e);
            }
        }
        if (sortByName) {
            filtered.sort(Comparator.comparing(e -> e.title != null ? e.title.toLowerCase() : ""));
        }
        adapter.submitList(filtered);
        if (filtered.isEmpty()) {
            binding.tvEmptyMessage.setText("Nothing in this section yet.");
            binding.btnEmptyAction.setText(R.string.create_playlist);
            binding.btnEmptyAction.setVisibility("playlists".equals(currentFilter) ? View.VISIBLE : View.GONE);
            binding.layoutEmpty.setVisibility(View.VISIBLE);
        } else {
            binding.layoutEmpty.setVisibility(View.GONE);
        }
    }

    private void showCreatePlaylistDialog() {
        if (!authRepo.isSignedIn()) {
            UiUtils.showToast(getContext(), getString(R.string.sign_in_required));
            return;
        }
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText etName = new EditText(requireContext());
        etName.setHint("Playlist name");
        etName.setTextColor(getResources().getColor(R.color.text_primary, null));
        container.addView(etName);

        EditText etDesc = new EditText(requireContext());
        etDesc.setHint("Description (optional)");
        etDesc.setTextColor(getResources().getColor(R.color.text_primary, null));
        container.addView(etDesc);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.create_playlist)
                .setView(container)
                .setPositiveButton("Create", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        UiUtils.showToast(getContext(), "Playlist name is required.");
                        return;
                    }
                    String desc = etDesc.getText().toString().trim();
                    libraryRepo.createUserPlaylist(name, desc.isEmpty() ? null : desc, false, res -> onUi(() -> {
                        if (res.isSuccess) {
                            UiUtils.showToast(getContext(), "Playlist created");
                            loadLibrary();
                        } else {
                            UiUtils.showToast(getContext(), res.errorMessage);
                        }
                    }));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmRemove(LibraryItemAdapter.Entry e) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Remove \"" + e.title + "\"?")
                .setMessage("This will remove it from your library.")
                .setPositiveButton(R.string.delete, (d, w) -> {
                    if (LibraryItemAdapter.TYPE_USER_PLAYLIST.equals(e.type)) {
                        libraryRepo.deleteUserPlaylist(e.id, res -> onUi(this::loadLibrary));
                    } else if (LibraryItemAdapter.TYPE_SAVED_PLAYLIST.equals(e.type)) {
                        libraryRepo.removeSavedPlaylist(e.rowId, res -> onUi(this::loadLibrary));
                    } else if (LibraryItemAdapter.TYPE_ALBUM.equals(e.type)) {
                        libraryRepo.removeSavedAlbum(e.rowId, res -> onUi(this::loadLibrary));
                    } else if (LibraryItemAdapter.TYPE_ARTIST.equals(e.type)) {
                        libraryRepo.removeSavedArtist(e.rowId, res -> onUi(this::loadLibrary));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void onUi(Runnable r) {
        if (isAdded() && binding != null) {
            requireActivity().runOnUiThread(() -> {
                if (binding != null) r.run();
            });
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && binding != null) loadLibrary();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
