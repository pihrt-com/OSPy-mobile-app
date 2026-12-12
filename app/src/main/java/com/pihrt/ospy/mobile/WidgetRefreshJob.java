package com.pihrt.ospy.mobile;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.text.format.DateFormat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class WidgetRefreshJob extends JobService {
    private record Display(String subtitle, String body, String footer, int percent) {}
    private record Request(String installation, String path) {}
    private record Result(JSONObject data, int error) {}
    private record Cached(String address, Display display, long checkedAt) {}
    private record Running(JobParameters params, Future<?> future) {}

    private static final Map<OspyWidgets.Binding, Cached> CACHE = new HashMap<>();
    private final Map<Integer, Running> jobs = new HashMap<>();
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();

    @Override public boolean onStartJob(JobParameters params) {
        int id = params.getJobId();
        Future<?> future = worker.submit(() -> {
            try {
                refresh();
            } finally {
                main.post(() -> {
                    Running running = jobs.get(id);
                    if (running != null && running.params() == params) {
                        jobs.remove(id);
                        jobFinished(params, false);
                    }
                });
            }
        });
        jobs.put(id, new Running(params, future));
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        Running job = jobs.remove(params.getJobId());
        if (job != null) job.future().cancel(true);
        return false;
    }

    @Override public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    static void hideProtectedWidgets(android.content.Context context) {
        CACHE.clear();
        for (var binding : OspyWidgets.bindings(context)) {
            OspyWidgets.render(context, binding, "", context.getString(R.string.unlock), "", -1);
        }
    }

    private void refresh() {
        if (new AppPreferences(this).appLockEnabled()) {
            main.post(() -> {
                if (new AppPreferences(this).appLockEnabled()) hideProtectedWidgets(this);
            });
            return;
        }
        var store = new InstallationStore(this);
        var responses = new HashMap<Request, Result>();
        var bindings = OspyWidgets.bindings(this);
        for (var binding : bindings) {
            if (Thread.currentThread().isInterrupted()) return;
            Installation installation;
            try {
                installation = store.latest(binding.installation());
            } catch (Exception error) {
                installation = null;
            }
            if (installation == null) {
                publish(binding, "", "", null, R.string.choose_another_installation);
                continue;
            }
            if (!OspyWidgets.canReach(this, installation)) {
                publish(binding, installation.name, "", null, R.string.local_network_permission_required);
                continue;
            }
            String path = binding.kind().path();
            Result result = responses.get(new Request(installation.id, path));
            if (result == null) {
                result = request(store, installation, path);
                responses.put(new Request(installation.id, path), result);
            }
            if (Thread.currentThread().isInterrupted()) return;
            Display display = result.data() == null ? null : display(binding, installation, result.data());
            publish(binding, installation.name, installation.baseUrl, display,
                    result.error() == 0 ? R.string.no_data : result.error());
        }
    }

    private Result request(InstallationStore store, Installation installation, String path) {
        try {
            return new Result(new ApiClient(installation, store, CommunicationLog.Source.WIDGET)
                    .requestBlocking("GET", path, null).optJSONObject("data"), 0);
        } catch (ApiClient.ApiException error) {
            return new Result(null, error.status == 401 ? R.string.reconnect
                    : error.status == 403 ? R.string.permission_denied : R.string.no_data);
        } catch (Exception error) {
            return new Result(null, R.string.offline);
        }
    }

    private void publish(OspyWidgets.Binding binding, String name, String address,
                         Display display, int error) {
        main.post(() -> {
            var bindings = OspyWidgets.bindings(this);
            CACHE.keySet().retainAll(bindings);
            if (!bindings.contains(binding)) return;
            if (new AppPreferences(this).appLockEnabled()) {
                hideProtectedWidgets(this);
                return;
            }
            if (display != null) {
                long now = System.currentTimeMillis();
                CACHE.put(binding, new Cached(address, display, now));
                OspyWidgets.render(this, binding, display.subtitle(), display.body(),
                        display.footer(), display.percent());
                return;
            }
            Cached old = CACHE.get(binding);
            String message = getString(error);
            if (!address.isEmpty() && old != null && address.equals(old.address()) &&
                    (error == R.string.offline || error == R.string.no_data)) {
                Display last = old.display();
                String age = getString(R.string.widget_stale) + " · " +
                        (last.footer().isEmpty() ? checkedAt(old.checkedAt()) : last.footer());
                String body = binding.kind() == OspyWidgets.Kind.SYSTEM ? message : last.body();
                OspyWidgets.render(this, binding, last.subtitle(), body, age, last.percent());
            } else {
                CACHE.remove(binding);
                OspyWidgets.render(this, binding, name, message, "", -1);
            }
        });
    }

    private Display display(OspyWidgets.Binding binding, Installation installation, JSONObject data) {
        String checked = checkedAt(System.currentTimeMillis());
        return switch (binding.kind()) {
            case SYSTEM -> new Display(installation.name, getString(R.string.online), checked, -1);
            case MODE -> {
                if (!data.has("scheduler_enabled") || !data.has("manual_mode")) yield null;
                String mode = flag(R.string.scheduler, data.optBoolean("scheduler_enabled")) + "\n" +
                        flag(R.string.manual_mode, data.optBoolean("manual_mode"));
                if (data.optBoolean("rain_block")) {
                    mode += "\n" + getString(R.string.rain_delay) + " · " +
                            duration(data.optLong("rain_block_seconds"));
                }
                yield new Display(installation.name, mode, checked, -1);
            }
            case STATIONS -> {
                JSONArray stations = data.optJSONArray("active_stations");
                if (stations == null) yield null;
                var lines = new ArrayList<String>();
                int count = Math.min(stations.length(), 3);
                for (int i = 0; i < count; i++) {
                    JSONObject station = stations.optJSONObject(i);
                    if (station == null) continue;
                    String line = station.optString("name", getString(R.string.stations));
                    long seconds = station.optLong("remaining_seconds", -1);
                    if (seconds >= 0) line += " · " + duration(seconds);
                    lines.add(line);
                }
                if (stations.length() > count) lines.add("+" + (stations.length() - count));
                yield new Display(installation.name, lines.isEmpty()
                        ? getString(R.string.widget_no_active) : String.join("\n", lines), checked, -1);
            }
            case AIR, TANK -> {
                JSONObject status = data.optJSONObject("status");
                if (status == null || status.isNull("updated")) yield null;
                String sample = status.optString("updated");
                String state = status.optString("status");
                if (sample.trim().isEmpty() || "error".equals(state) || "unknown".equals(state)) yield null;
                boolean tank = binding.kind() == OspyWidgets.Kind.TANK;
                WidgetData.Reading reading = WidgetData.readings(data, tank).stream()
                        .filter(item -> item.id().equals(binding.source())).findFirst().orElse(null);
                if (reading == null || !WidgetData.valid(reading, tank)) yield null;
                String value = number(reading.value()) + (tank ? " %" : " °C");
                if (Double.isFinite(reading.extra()) && reading.extra() >= 0) {
                    value += " · " + number(reading.extra()) + (tank ? " L" : " %");
                }
                if (!"ok".equals(state)) sample = getString(R.string.widget_stale) + " · " + sample;
                yield new Display(installation.name + " · " + reading.label(), value, sample,
                        tank ? (int) Math.round(reading.value()) : -1);
            }
        };
    }

    private String flag(int label, boolean enabled) {
        return getString(label) + " · " + getString(enabled ? R.string.enabled : R.string.disabled);
    }

    private String number(double value) {
        NumberFormat format = NumberFormat.getNumberInstance();
        format.setMaximumFractionDigits(1);
        return format.format(value);
    }

    private String duration(long seconds) {
        return android.text.format.DateUtils.formatElapsedTime(Math.max(0, seconds));
    }

    private String checkedAt(long time) {
        Date date = new Date(time);
        return DateFormat.getDateFormat(this).format(date) + " " + DateFormat.getTimeFormat(this).format(date);
    }
}
