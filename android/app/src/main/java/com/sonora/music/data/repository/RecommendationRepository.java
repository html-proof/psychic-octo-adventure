package com.sonora.music.data.repository;

import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.model.RecommendationModels;

public class RecommendationRepository {
    private final RetrofitClient retrofitClient;

    public RecommendationRepository(RetrofitClient retrofitClient) {
        this.retrofitClient = retrofitClient;
    }

    public void getRecommendations(int limit,
                                   AuthRepository.ResultListener<RecommendationModels.RecommendationFeedResponse> listener) {
        retrofitClient.getApiService().getRecommendations(limit)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void logInteraction(String songId, String category, String interactionType) {
        if (songId == null || songId.isEmpty()) return;
        RecommendationModels.RecommendationInteractionRequest req =
                new RecommendationModels.RecommendationInteractionRequest(songId, category, interactionType);
        retrofitClient.getApiService().logRecommendationInteraction(req)
                .enqueue(new UserRepository.SimpleCallback<>(ignored -> {}));
    }
}
