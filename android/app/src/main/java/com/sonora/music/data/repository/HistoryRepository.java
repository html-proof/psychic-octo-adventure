package com.sonora.music.data.repository;

import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.local.LocalUserDataStore;
import com.sonora.music.data.model.CommonModels;
import com.sonora.music.data.model.HistoryModels;
import com.sonora.music.data.model.PlaybackModels;

import java.util.ArrayList;
import java.util.List;

/**
 * On-device search history, listening history, recently played, most played,
 * and continue-listening repository backed by {@link LocalUserDataStore}.
 */
public class HistoryRepository {
    private final LocalUserDataStore localStore;

    public HistoryRepository(LocalUserDataStore localStore) {
        this.localStore = localStore;
    }

    private static <T> CommonModels.PaginatedResponse<T> paginate(List<T> all, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, pageSize);
        int from = (safePage - 1) * safeSize;
        List<T> slice;
        if (from >= all.size()) {
            slice = new ArrayList<>();
        } else {
            int to = Math.min(all.size(), from + safeSize);
            slice = new ArrayList<>(all.subList(from, to));
        }
        CommonModels.PaginatedResponse<T> resp = new CommonModels.PaginatedResponse<>();
        resp.items = slice;
        CommonModels.PaginationMeta meta = new CommonModels.PaginationMeta();
        meta.page = safePage;
        meta.pageSize = safeSize;
        meta.total = all.size();
        meta.hasNext = from + slice.size() < all.size();
        resp.pagination = meta;
        return resp;
    }

    private static CommonModels.MessageResponse okMessage(String msg) {
        CommonModels.MessageResponse resp = new CommonModels.MessageResponse();
        resp.message = msg;
        return resp;
    }

    public void recordSearch(String query, String searchType, int resultsCount) {
        localStore.recordSearch(query, searchType, resultsCount);
    }

    public void getSearchHistory(int page, int pageSize,
                                 AuthRepository.ResultListener<CommonModels.PaginatedResponse<HistoryModels.SearchHistoryItem>> listener) {
        listener.onResult(ApiResult.success(paginate(localStore.getSearchHistory(), page, pageSize)));
    }

    public void getListeningHistory(int page, int pageSize,
                                    AuthRepository.ResultListener<CommonModels.PaginatedResponse<HistoryModels.ListeningHistoryItem>> listener) {
        listener.onResult(ApiResult.success(paginate(localStore.getListeningHistory(), page, pageSize)));
    }

    public void getRecentlyPlayed(int page, int pageSize,
                                  AuthRepository.ResultListener<CommonModels.PaginatedResponse<HistoryModels.ListeningHistoryItem>> listener) {
        listener.onResult(ApiResult.success(paginate(localStore.getRecentlyPlayed(Math.max(page * pageSize, 50)), page, pageSize)));
    }

    public void getMostPlayed(int page, int pageSize,
                              AuthRepository.ResultListener<CommonModels.PaginatedResponse<HistoryModels.MostPlayedItem>> listener) {
        listener.onResult(ApiResult.success(paginate(localStore.getMostPlayed(Math.max(page * pageSize, 50)), page, pageSize)));
    }

    public void getContinueListening(int limit,
                                     AuthRepository.ResultListener<List<PlaybackModels.ContinueListeningItem>> listener) {
        listener.onResult(ApiResult.success(localStore.getContinueListening(limit)));
    }

    public void clearSearchHistory(AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        localStore.clearSearchHistory();
        listener.onResult(ApiResult.success(okMessage("Search history cleared")));
    }

    public void clearListeningHistory(AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        localStore.clearListeningHistory();
        listener.onResult(ApiResult.success(okMessage("Listening history cleared")));
    }

    public void deleteHistoryItem(String historyId,
                                  AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        if (historyId != null) {
            localStore.deleteListeningHistoryItem(historyId);
        }
        listener.onResult(ApiResult.success(okMessage("History item deleted")));
    }
}
