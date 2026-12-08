package com.pihrt.ospy.mobile;

import android.Manifest;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.List;

public abstract class OspyWidgets extends AppWidgetProvider {
    static final String INSTALLATION = "widgetInstallation";
    static final String TYPE = "widgetType";
    private static final String REFRESH = "com.pihrt.ospy.mobile.widget.REFRESH";
    private static final int PERIODIC_JOB = 0x4F535021;
    private static final int IMMEDIATE_JOB = 0x4F535022;
    static final long PERIOD_MS = 15 * 60 * 1000L;

    enum Kind {
        STATIONS(Stations.class, R.string.stations, null),
        AIR(Air.class, R.string.widget_air, WidgetData.AIR),
        TANK(Tank.class, R.string.widget_tank, WidgetData.TANK),
        SYSTEM(SystemStatus.class, R.string.widget_system, null),
        MODE(Mode.class, R.string.widget_mode, null);

        final Class<? extends OspyWidgets> provider;
        final int label;
        final String plugin;

        Kind(Class<? extends OspyWidgets> provider, int label, String plugin) {
            this.provider = provider;
            this.label = label;
            this.plugin = plugin;
        }

        String path() {
            return plugin != null ? WidgetData.pluginPath(plugin) : "/irrigation";
        }
    }

    public static final class Stations extends OspyWidgets {}
    public static final class Air extends OspyWidgets {}
    public static final class Tank extends OspyWidgets {}
    public static final class SystemStatus extends OspyWidgets {}
    public static final class Mode extends OspyWidgets {}

    record Binding(int id, Kind kind, String installation, String source) {}

    static Kind kind(Context context, int id) {
        var info = AppWidgetManager.getInstance(context).getAppWidgetInfo(id);
        if (info == null) return null;
        for (Kind kind : Kind.values()) {
            if (info.provider.equals(new ComponentName(context, kind.provider))) return kind;
        }
        return null;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("ospy_widgets", Context.MODE_PRIVATE);
    }

    static List<Binding> bindings(Context context) {
        List<Binding> bindings = new ArrayList<>();
        var manager = AppWidgetManager.getInstance(context);
        var prefs = prefs(context);
        for (Kind kind : Kind.values()) {
            for (int id : manager.getAppWidgetIds(new ComponentName(context, kind.provider))) {
                String installation = prefs.getString("installation." + id, "");
                if (!installation.isEmpty()) {
                    bindings.add(new Binding(id, kind, installation, prefs.getString("source." + id, "")));
                }
            }
        }
        return bindings;
    }

    static void bind(Context context, Binding binding) {
        int id = binding.id();
        prefs(context).edit().putString("installation." + id, binding.installation())
                .putString("source." + id, binding.source()).apply();
        render(context, binding, "", context.getString(R.string.loading), "", -1);
        schedule(context);
    }

    static boolean canReach(Context context, Installation installation) {
        return Build.VERSION.SDK_INT < 37 || !installation.isPrivateAddress() ||
                context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) ==
                        PackageManager.PERMISSION_GRANTED;
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        schedule(context);
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (REFRESH.equals(intent.getAction())) schedule(context);
    }

    @Override public void onDeleted(Context context, int[] ids) {
        var editor = prefs(context).edit();
        for (int id : ids) editor.remove("installation." + id).remove("source." + id);
        editor.apply();
        schedule(context);
    }

    static void schedule(Context context) {
        var scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        if (bindings(context).isEmpty()) {
            scheduler.cancel(PERIODIC_JOB);
            scheduler.cancel(IMMEDIATE_JOB);
            return;
        }
        var service = new ComponentName(context, WidgetRefreshJob.class);
        if (scheduler.getPendingJob(PERIODIC_JOB) == null) {
            scheduler.schedule(new JobInfo.Builder(PERIODIC_JOB, service)
                    .setPeriodic(PERIOD_MS).setPersisted(true).build());
        }
        if (scheduler.getPendingJob(IMMEDIATE_JOB) == null) {
            scheduler.schedule(new JobInfo.Builder(IMMEDIATE_JOB, service)
                    .setMinimumLatency(1).build());
        }
    }

    static void render(Context context, Binding binding, String subtitle, String body,
                       String footer, int percent) {
        var views = new RemoteViews(context.getPackageName(), R.layout.ospy_widget);
        views.setTextViewText(R.id.widget_title, context.getString(binding.kind().label));
        views.setTextViewText(R.id.widget_subtitle, subtitle);
        views.setViewVisibility(R.id.widget_subtitle, subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        views.setTextViewText(R.id.widget_body, body);
        views.setTextViewText(R.id.widget_footer, footer);
        views.setViewVisibility(R.id.widget_footer, footer.isEmpty() ? View.GONE : View.VISIBLE);
        views.setViewVisibility(R.id.widget_progress, percent < 0 ? View.GONE : View.VISIBLE);
        if (percent >= 0) views.setProgressBar(R.id.widget_progress, 100, percent, false);

        var open = new Intent(context, MainActivity.class)
                .putExtra(INSTALLATION, binding.installation()).putExtra(TYPE, binding.kind().name())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(
                context, binding.id(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        var refresh = new Intent(context, binding.kind().provider).setAction(REFRESH);
        views.setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(
                context, binding.id(), refresh, PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(context).updateAppWidget(binding.id(), views);
    }
}
