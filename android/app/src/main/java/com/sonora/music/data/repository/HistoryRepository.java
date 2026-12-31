package com.sonora.music.data.repository;

import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.model.CommonModels;
import com.sonora.music.data.model.HistoryModels;
import com.sonora.music.data.model.PlaybackModels;

import java.util.List;

public class HistoryRepository {
    private final RetrofitClient retrofitClient;

    public HistoryRepository(RetrofitClient retrofitClient) {
        this.retrofitClient = retrofitClient;
    }

    public void getSearchHistory(int page, int pageSize,
                                 AuthRepository.ResultListener<CommonModels.PaginatedResponse<HistoryModels.SearchHistoryItem>> listener) {
        retrofitClient.getApiService().getSearchHistory(page, pageSize)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getListeningHistory(int page, int pageSize,
                                    AuthRepository.ResultListener<CommonModels.PaginatedResponse<HistoryModels.ListeningHistoryItem>> listener) {
        retrofitClient.getApiService().getListeningHistory(page, pageSize)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getRecentlyPlayed(int page, int pageSize,
                                  AuthRepository.ResultListener<CommonModels.PaginatedResponse<HistoryModels.ListeningHistoryItem>> listener) {
        retrofitClient.getApiService().getRecentlyPlayed(page, pageSize)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getMostPlayed(int page, int pageSize,
                              AuthRepository.ResultListener<CommonModels.PaginatedResponse<HistoryModels.MostPlayedItem>> listener) {
        retrofitClient.getApiService().getMostPlayed(page, pageSize)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getContinueListening(int limit,
                                     AuthRepository.ResultListener<List<PlaybackModels.ContinueListeningItem>> listener) {
        retrofitClient.getApiService().getContinueListening(limit)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void clearSearchHistory(AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        retrofitClient.getApiService().clearSearchHistory()
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void clearListeningHistory(AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        retrofitClient.getApiService().clearListeningHistory()
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void deleteHistoryItem(String historyId,
                                  AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        retrofitClient.getApiService().deleteHistoryItem(historyId)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }
}
