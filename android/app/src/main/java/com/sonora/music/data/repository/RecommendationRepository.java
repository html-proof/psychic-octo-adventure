package com.sonora.music.data.repository;

import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.model.RecommendationModels;

import java.util.ArrayList;

/**
 * Local stub returning an empty personalized feed because recommendations require an authenticated
 * backend user profile. Public trending and new releases remain loaded on Home.
 */
public class RecommendationRepository {
    public void getRecommendations(int limit,
                                   AuthRepository.ResultListener<RecommendationModels.RecommendationFeedResponse> listener) {
        RecommendationModels.RecommendationFeedResponse empty = new RecommendationModels.RecommendationFeedResponse();
        empty.sections = new ArrayList<>();
        listener.onResult(ApiResult.success(empty));
    }

    public void logInteraction(String songId, String category, String interactionType) {
        // No-op without user accounts
    }
}
