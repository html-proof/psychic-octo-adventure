package com.sonora.music.util;

import android.content.Context;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import com.google.android.material.snackbar.Snackbar;

public final class UiUtils {
    private UiUtils() {}

    public static void showToast(Context context, String message) {
        if (context == null || message == null || message.isEmpty()) return;
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }

    public static void showSnackbar(View root, String message) {
        if (root == null || message == null || message.isEmpty()) return;
        Snackbar.make(root, message, Snackbar.LENGTH_SHORT).show();
    }

    public static void hideKeyboard(View view) {
        if (view == null) return;
        InputMethodManager imm = (InputMethodManager) view.getContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    public static String safeText(String text, String fallback) {
        return (text != null && !text.trim().isEmpty()) ? text.trim() : fallback;
    }
}
