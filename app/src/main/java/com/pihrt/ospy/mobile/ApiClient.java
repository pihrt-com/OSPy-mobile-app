package com.pihrt.ospy.mobile;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

final class ApiClient {
    private static final Object REFRESH_LOCK = new Object();
    private static final Map<String, AccessSession> ACCESS_SESSIONS =
            new HashMap<>();
    private static final long TOKEN_MARGIN_MS = 30_000L;

    private static final class AccessSession {
        String token = "";
        long expiresAt = 0L;
    }

    interface Callback {
        void success(JSONObject response);
        void failure(String message);
    }

    interface DownloadCallback {
        void success(byte[] data);
        void failure(String message);
    }

    private final Installation installation;
    private final InstallationStore store;
    private final CommunicationLog.Source source;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private String pendingChallengeId = "";

    ApiClient(Installation installation, InstallationStore store) {
        this(installation, store, CommunicationLog.Source.APP);
    }

    ApiClient(Installation installation, InstallationStore store, CommunicationLog.Source source) {
        this.installation = installation;
        this.store = store;
        this.source = source;
    }

    void request(String method, String path, JSONObject body, Callback callback) {
        executor.execute(() -> {
            try {
                JSONObject response = execute(method, path, body, true);
                main.post(() -> callback.success(response));
            } catch (Exception error) {
                logRequestFailure(method, path, error);
                main.post(() -> callback.failure(message(error)));
            }
        });
    }

    private static void logRequestFailure(
            String method, String path, Exception error) {
        if (error instanceof ApiException) {
            ApiException apiError = (ApiException) error;
            Log.e(
                    "OSPyApi",
                    method + " " + path + " failed: HTTP " + apiError.status +
                            " code=" + apiError.code);
            return;
        }
        Log.e(
                "OSPyApi",
                method + " " + path + " failed: " +
                        error.getClass().getSimpleName());
    }

    void download(String path, DownloadCallback callback) {
        executor.execute(() -> {
            try {
                byte[] response = executeDownload(path, true);
                main.post(() -> callback.success(response));
            } catch (Exception error) {
                main.post(() -> callback.failure(message(error)));
            }
        });
    }

    void probe(Callback callback) {
        request("GET", "/server", null, callback);
    }

    /** Package-private synchronous request for JobService background polling. */
    JSONObject requestBlocking(String method, String path, JSONObject body)
            throws Exception {
        return execute(method, path, body, true);
    }

    void pair(String username, String password, String twoFactor, Callback callback) {
        executor.execute(() -> {
            try {
                JSONObject device = new JSONObject()
                        .put("id", installation.id)
                        .put("name", android.os.Build.MODEL)
                        .put("app_version", BuildConfig.VERSION_NAME);
                JSONObject body = new JSONObject()
                        .put("username", username)
                        .put("password", password)
                        .put("device", device);
                if (!twoFactor.trim().isEmpty()) body.put("two_factor_code", twoFactor.trim());
                if (!pendingChallengeId.isEmpty()) {
                    body.put("challenge_id", pendingChallengeId);
                }
                JSONObject envelope = executeRaw("POST", "/auth/login", body, "");
                JSONObject data = envelope.getJSONObject("data");
                pendingChallengeId = "";
                installation.id = data.getString("device_id");
                updateAccessSession(data);
                installation.username = username;
                installation.refreshToken = data.getString("refresh_token");
                JSONObject server = executeRaw("GET", "/server", null, "");
                installation.name = server.getJSONObject("data").optString(
                        "name", installation.baseUrl);
                store.upsert(installation);
                main.post(() -> callback.success(envelope));
            } catch (ApiException error) {
                if ("two_factor_required".equals(error.code) &&
                        error.details != null) {
                    pendingChallengeId = error.details.optString("challenge_id", "");
                }
                main.post(() -> callback.failure(message(error)));
            } catch (Exception error) {
                main.post(() -> callback.failure(message(error)));
            }
        });
    }

    void restoreOptions(String username, Callback callback) {
        executor.execute(() -> {
            try {
                JSONObject device = new JSONObject()
                        .put("id", installation.id)
                        .put("name", android.os.Build.MODEL)
                        .put("app_version", BuildConfig.VERSION_NAME);
                JSONObject body = new JSONObject()
                        .put("username", username)
                        .put("device", device);
                JSONObject response = executeRaw(
                        "POST", "/auth/restore/options", body, "");
                main.post(() -> callback.success(response));
            } catch (Exception error) {
                main.post(() -> callback.failure(message(error)));
            }
        });
    }

    void restore(String challengeId, String credentialJson, Callback callback) {
        executor.execute(() -> {
            try {
                JSONObject device = new JSONObject()
                        .put("id", installation.id)
                        .put("name", android.os.Build.MODEL)
                        .put("app_version", BuildConfig.VERSION_NAME);
                JSONObject body = new JSONObject()
                        .put("challenge_id", challengeId)
                        .put("credential", new JSONObject(credentialJson))
                        .put("device", device);
                JSONObject envelope = executeRaw(
                        "POST", "/auth/restore", body, "");
                JSONObject data = envelope.getJSONObject("data");
                installation.id = data.getString("device_id");
                updateAccessSession(data);
                installation.username = data.getString("username");
                installation.refreshToken = data.getString("refresh_token");
                JSONObject server = executeRaw(
                        "GET", "/server", null, data.getString("access_token"));
                installation.name = server.getJSONObject("data").optString(
                        "name", installation.baseUrl);
                store.upsert(installation);
                main.post(() -> callback.success(envelope));
            } catch (Exception error) {
                main.post(() -> callback.failure(message(error)));
            }
        });
    }

    String token() {
        synchronized (REFRESH_LOCK) {
            return accessSession().token;
        }
    }

    private JSONObject execute(String method, String path, JSONObject body,
                               boolean retry) throws Exception {
        String bearer = accessToken();
        try {
            return executeRaw(method, path, body, bearer);
        } catch (ApiException error) {
            if (retry && error.status == 401) {
                refresh(bearer);
                return executeRaw(method, path, body, accessToken());
            }
            throw error;
        }
    }

    private byte[] executeDownload(String path, boolean retry) throws Exception {
        String bearer = accessToken();
        try {
            return executeDownloadRaw(path, bearer);
        } catch (ApiException error) {
            if (retry && error.status == 401) {
                refresh(bearer);
                return executeDownloadRaw(path, accessToken());
            }
            throw error;
        }
    }

    private byte[] executeDownloadRaw(String path, String bearer) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(
                installation.baseUrl + "/api/v1" + path).openConnection();
        if (connection instanceof HttpsURLConnection &&
                installation.allowUnverifiedCertificate) {
            configureUnverifiedHttps((HttpsURLConnection) connection);
        }
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Accept", "application/zip");
        connection.setRequestProperty("Authorization", "Bearer " + bearer);
        int status = connection.getResponseCode();
        InputStream source = status >= 400
                ? connection.getErrorStream() : connection.getInputStream();
        byte[] data = readBytes(source);
        connection.disconnect();
        if (status >= 400) {
            String text = new String(data, StandardCharsets.UTF_8);
            JSONObject response = text.isEmpty() ? new JSONObject() : new JSONObject(text);
            JSONObject error = response.optJSONObject("error");
            throw new ApiException(
                    status,
                    error == null ? "" : error.optString("code"),
                    error == null ? "HTTP " + status
                            : error.optString("message", "HTTP " + status),
                    error == null ? null : error.optJSONObject("details"));
        }
        return data;
    }

    private String accessToken() throws Exception {
        synchronized (REFRESH_LOCK) {
            AccessSession session = accessSession();
            if (tokenStillUsable(
                    session.token, session.expiresAt, System.currentTimeMillis())) {
                return session.token;
            }
        }
        refresh("");
        synchronized (REFRESH_LOCK) {
            return accessSession().token;
        }
    }

    private void refresh(String rejectedToken) throws Exception {
        synchronized (REFRESH_LOCK) {
            AccessSession session = accessSession();
            if (shouldReuseAfterFailure(session.token, rejectedToken) ||
                    (rejectedToken.isEmpty() && tokenStillUsable(
                            session.token, session.expiresAt,
                            System.currentTimeMillis()))) {
                return;
            }
            // A JobService and the foreground Activity can both need a token.
            // Refresh tokens rotate, so always re-read the newest persisted
            // token after obtaining the process-wide refresh lock.
            renewSession(rejectedToken);
        }
    }

    private void renewSession(String rejectedToken) throws Exception {
        var log = store.communicationLog;
        var trace = new RefreshTrace();
        log.add(source, rejectedToken.isEmpty() ? CommunicationLog.Event.REFRESH_STARTED
                : CommunicationLog.Event.SESSION_REJECTED, 0, null, trace.id);

        Installation latest;
        try {
            latest = store.latest(installation.id);
        } catch (Exception error) {
            log.add(source, CommunicationLog.Event.REFRESH_FAILED, 0,
                    "read_" + error.getClass().getSimpleName(), trace.id);
            throw error;
        }
        if (latest == null || !latest.baseUrl.equals(installation.baseUrl)) {
            log.add(source, CommunicationLog.Event.INSTALLATION_CHANGED, 0, null, trace.id);
            throw new ApiException(401, "installation_changed", "Installation changed", null);
        }
        String previousToken = latest.refreshToken;
        JSONObject data;
        String newToken;
        try {
            JSONObject body = new JSONObject().put("refresh_token", previousToken);
            data = retryInterruptedRefresh(() -> executeRaw(
                    "POST", "/auth/refresh", body, "", trace)).getJSONObject("data");
            newToken = data.getString("refresh_token");
            log.add(source, CommunicationLog.Event.REFRESH_ACCEPTED, trace.status, null, trace.responseId);
        } catch (ApiException error) {
            String code = "invalid_refresh_token".equals(error.code) ? error.code : "api_error";
            log.add(source, CommunicationLog.Event.REFRESH_REJECTED, error.status, code, trace.responseId);
            throw error;
        } catch (Exception error) {
            log.add(source, CommunicationLog.Event.REFRESH_FAILED, trace.status,
                    error.getClass().getSimpleName(), trace.responseId);
            throw error;
        }
        try {
            store.updateRefreshToken(installation, previousToken, newToken);
        } catch (Exception error) {
            log.add(source, CommunicationLog.Event.TOKEN_SAVE_FAILED, 0,
                    error.getClass().getSimpleName(), trace.responseId);
            throw error;
        }
        log.add(source, CommunicationLog.Event.TOKEN_SAVED, 0, null, trace.responseId);
        installation.refreshToken = newToken;
        updateAccessSession(data);
    }

    interface RefreshRequest<T> {
        T execute() throws Exception;
    }

    static <T> T retryInterruptedRefresh(RefreshRequest<T> request) throws Exception {
        try {
            return request.execute();
        } catch (java.io.IOException error) {
            if (Thread.currentThread().isInterrupted() ||
                    error instanceof java.io.InterruptedIOException &&
                    !(error instanceof java.net.SocketTimeoutException)) {
                throw error;
            }
            // OSPy permits one recovery retry when the response was lost after
            // rotation. The same request id and refresh token identify this retry.
            return request.execute();
        }
    }

    private static final class RefreshTrace {
        final String id = java.util.UUID.randomUUID().toString();
        String responseId = id;
        int status;
    }

    private AccessSession accessSession() {
        String key = installation.id + "\n" + installation.baseUrl;
        AccessSession session = ACCESS_SESSIONS.get(key);
        if (session == null) {
            session = new AccessSession();
            ACCESS_SESSIONS.put(key, session);
        }
        return session;
    }

    private void updateAccessSession(JSONObject data) throws JSONException {
        synchronized (REFRESH_LOCK) {
            AccessSession session = accessSession();
            session.token = data.getString("access_token");
            long seconds = Math.max(60L, data.optLong("expires_in", 900L));
            session.expiresAt = System.currentTimeMillis() + seconds * 1000L;
        }
    }

    static boolean tokenStillUsable(String token, long expiresAt, long now) {
        return token != null && !token.isEmpty() &&
                expiresAt > now + TOKEN_MARGIN_MS;
    }

    static boolean shouldReuseAfterFailure(
            String currentToken, String rejectedToken) {
        return currentToken != null && !currentToken.isEmpty() &&
                rejectedToken != null && !rejectedToken.isEmpty() &&
                !currentToken.equals(rejectedToken);
    }

    private JSONObject executeRaw(String method, String path, JSONObject body,
                                  String bearer) throws Exception {
        return executeRaw(method, path, body, bearer, null);
    }

    private JSONObject executeRaw(String method, String path, JSONObject body,
                                  String bearer, RefreshTrace trace) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(
                installation.baseUrl + "/api/v1" + path).openConnection();
        if (connection instanceof HttpsURLConnection &&
                installation.allowUnverifiedCertificate) {
            configureUnverifiedHttps((HttpsURLConnection) connection);
        }
        connection.setRequestMethod(method);
        if (trace != null) connection.setRequestProperty("X-Request-ID", trace.id);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        if (!bearer.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + bearer);
        }
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
        }
        int status = connection.getResponseCode();
        if (trace != null) {
            trace.status = status;
            String header = connection.getHeaderField("X-Request-ID");
            if (header != null && header.matches("req-[0-9a-f]{32}")) trace.responseId = header;
        }
        InputStream source = status >= 400
                ? connection.getErrorStream() : connection.getInputStream();
        String text = read(source);
        connection.disconnect();
        JSONObject response = text.isEmpty() ? new JSONObject() : new JSONObject(text);
        if (status >= 400) {
            JSONObject error = response.optJSONObject("error");
            throw new ApiException(
                    status,
                    error == null ? "" : error.optString("code"),
                    error == null ? "HTTP " + status
                            : error.optString("message", "HTTP " + status),
                    error == null ? null : error.optJSONObject("details"));
        }
        return response;
    }

    private static void configureUnverifiedHttps(HttpsURLConnection connection)
            throws Exception {
        TrustManager[] trustManagers = new TrustManager[]{
                new X509TrustManager() {
                    @Override public X509Certificate[] getAcceptedIssuers() {
                        return new X509Certificate[0];
                    }
                    @Override public void checkClientTrusted(
                            X509Certificate[] chain, String authType) {
                    }
                    @Override public void checkServerTrusted(
                            X509Certificate[] chain, String authType) {
                    }
                }
        };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, trustManagers, new SecureRandom());
        connection.setSSLSocketFactory(context.getSocketFactory());
        connection.setHostnameVerifier((hostname, session) -> true);
    }

    private static String read(InputStream source) throws Exception {
        return new String(readBytes(source), StandardCharsets.UTF_8);
    }

    private static byte[] readBytes(InputStream source) throws Exception {
        if (source == null) return new byte[0];
        try (InputStream input = source;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) >= 0) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }

    private static String message(Exception error) {
        String value = error.getMessage();
        value = value == null || value.isEmpty()
                ? error.getClass().getSimpleName() : value;
        if (error instanceof ApiException) {
            ApiException apiError = (ApiException) error;
            String code = apiError.code;
            if (code != null && !code.isEmpty()) {
                String reason = apiError.details == null
                        ? "" : apiError.details.optString("reason", "");
                return "@api:" + code + ":" + value +
                        (reason.isEmpty() ? "" : "\n@reason:" + reason);
            }
        }
        return value;
    }

    static String errorCode(String value) {
        if (value == null || !value.startsWith("@api:")) return "";
        int separator = value.indexOf(':', 5);
        return separator < 0 ? "" : value.substring(5, separator);
    }

    static String errorMessage(String value) {
        if (value == null) return "";
        if (!value.startsWith("@api:")) return value;
        int separator = value.indexOf(':', 5);
        String message = separator < 0 ? value : value.substring(separator + 1);
        int reason = message.indexOf("\n@reason:");
        return reason < 0 ? message : message.substring(0, reason);
    }

    static String errorReason(String value) {
        if (value == null) return "";
        int reason = value.indexOf("\n@reason:");
        return reason < 0 ? "" : value.substring(reason + 9);
    }

    static final class ApiException extends Exception {
        final int status;
        final String code;
        final JSONObject details;
        ApiException(int status, String code, String message, JSONObject details) {
            super(message);
            this.status = status;
            this.code = code;
            this.details = details;
        }
    }
}
