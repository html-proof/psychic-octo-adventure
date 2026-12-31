package com.sonora.music.data.api;

import com.google.gson.Gson;
import com.sonora.music.data.model.CommonModels;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

import okhttp3.ResponseBody;
import retrofit2.Response;

public final class ApiErrorParser {
    private static final Gson GSON = new Gson();

    private ApiErrorParser() {}

    public static <T> ApiResult<T> fromResponse(Response<?> response) {
        int code = response.code();
        String errCode = "http_" + code;
        String message = defaultMessageForStatus(code);
        try (ResponseBody body = response.errorBody()) {
            if (body != null) {
                String raw = body.string();
                if (!raw.isEmpty()) {
                    CommonModels.ApiErrorEnvelope envelope = GSON.fromJson(raw, CommonModels.ApiErrorEnvelope.class);
                    if (envelope != null && envelope.error != null) {
                        if (envelope.error.code != null && !envelope.error.code.isEmpty()) {
                            errCode = envelope.error.code;
                        }
                        if (envelope.error.message != null && !envelope.error.message.isEmpty()) {
                            message = envelope.error.message;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return ApiResult.error(message, errCode, code);
    }

    public static <T> ApiResult<T> fromThrowable(Throwable t) {
        if (t instanceof SocketTimeoutException) {
            return ApiResult.error("Request timed out. Please check your connection and try again.", "timeout", -1);
        }
        if (t instanceof UnknownHostException || t instanceof ConnectException) {
            return ApiResult.error("Unable to reach the music server. Verify your network and API URL.", "network_unreachable", -1);
        }
        if (t instanceof IOException) {
            return ApiResult.error("Network error occurred. Please try again.", "network_error", -1);
        }
        return ApiResult.error(
                t.getMessage() != null ? t.getMessage() : "An unexpected error occurred.",
                "unexpected_error",
                -1
        );
    }

    private static String defaultMessageForStatus(int code) {
        if (code == 401) return "Your session expired. Please sign in again.";
        if (code == 403) return "You do not have permission to perform this action.";
        if (code == 404) return "Requested item was not found.";
        if (code == 422) return "Invalid request parameters.";
        if (code == 502 || code == 504) return "Music provider is temporarily unavailable.";
        if (code == 503) return "Backend service is temporarily unavailable.";
        return "Request failed (HTTP " + code + ").";
    }
}
