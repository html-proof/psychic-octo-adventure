package com.sonora.music.util;

import java.util.Calendar;

public final class TimeFormatter {
    private TimeFormatter() {}

    public static String formatDurationMs(long durationMs) {
        if (durationMs < 0) durationMs = 0;
        long totalSeconds = durationMs / 1000L;
        return formatDurationSeconds(totalSeconds);
    }

    public static String formatDurationSeconds(long totalSeconds) {
        if (totalSeconds < 0) totalSeconds = 0;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format(Constants.LOCALE_INDIA, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Constants.LOCALE_INDIA, "%d:%02d", minutes, seconds);
    }

    public static String formatListeningTime(double totalSeconds) {
        long sec = Math.max(0L, Math.round(totalSeconds));
        long hours = sec / 3600;
        long minutes = (sec % 3600) / 60;
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        if (minutes > 0) {
            return minutes + "m";
        }
        return sec + "s";
    }

    public static String greetingForHour(int hourOfDay) {
        if (hourOfDay >= 5 && hourOfDay < 12) return "Good morning";
        if (hourOfDay >= 12 && hourOfDay < 17) return "Good afternoon";
        if (hourOfDay >= 17 && hourOfDay < 22) return "Good evening";
        return "Good night";
    }

    public static String currentGreeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return greetingForHour(hour);
    }
}
