package com.pihrt.ospy.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.time.Instant;

final class CommunicationLog {
    enum Source { APP, WIDGET, NOTIFICATIONS, PUSH }
    enum Event {
        REFRESH_STARTED, SESSION_REJECTED, REFRESH_REJECTED, REFRESH_ACCEPTED,
        REFRESH_FAILED, TOKEN_SAVED, TOKEN_SAVE_FAILED, INSTALLATION_CHANGED,
        SIGN_IN_REQUESTED
    }

    private static final int CAPACITY = 200;
    private static final Object LOCK = new Object();
    private final SharedPreferences preferences;

    CommunicationLog(Context context) {
        preferences = context.getSharedPreferences("ospy_communication_log", Context.MODE_PRIVATE);
    }

    void add(Source source, Event event, int status, String code, String requestId) {
        try {
            String line = Instant.now() + " · " + source + " · " + event +
                    (status > 0 ? " · HTTP " + status : "") +
                    field(code) + field(requestId);
            synchronized (LOCK) {
                String history = bounded(line, preferences.getString("history", ""), CAPACITY);
                preferences.edit().putString("history", history).apply();
            }
        } catch (RuntimeException error) {
            Log.w("OSPyApi", "Unable to record communication diagnostic");
        }
    }

    private static String field(String value) {
        return value == null || !value.matches("[a-zA-Z0-9_-]{1,64}") ? "" : " · " + value;
    }

    static String bounded(String newest, String history, int capacity) {
        if (history.isEmpty()) return newest;
        int end = -1;
        for (int i = 1; i < capacity; i++) {
            end = history.indexOf('\n', end + 1);
            if (end < 0) return newest + "\n" + history;
        }
        return capacity == 1 ? newest : newest + "\n" + history.substring(0, end);
    }

    String read() {
        synchronized (LOCK) {
            return preferences.getString("history", "");
        }
    }

    void clear() {
        synchronized (LOCK) {
            preferences.edit().remove("history").apply();
        }
    }
}
