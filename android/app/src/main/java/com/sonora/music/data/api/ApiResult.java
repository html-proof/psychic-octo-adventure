package com.sonora.music.data.api;

public final class ApiResult<T> {
    public final T data;
    public final String errorMessage;
    public final String errorCode;
    public final int httpStatus;
    public final boolean isSuccess;

    private ApiResult(T data, String errorMessage, String errorCode, int httpStatus, boolean isSuccess) {
        this.data = data;
        this.errorMessage = errorMessage;
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
        this.isSuccess = isSuccess;
    }

    public static <T> ApiResult<T> success(T data) {
        return new ApiResult<>(data, null, null, 200, true);
    }

    public static <T> ApiResult<T> error(String message, String code, int status) {
        return new ApiResult<>(null, message, code, status, false);
    }

    public boolean isAuthError() {
        return httpStatus == 401;
    }

    public boolean isServiceUnavailable() {
        return httpStatus == 503;
    }
}
