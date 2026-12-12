package com.pihrt.ospy.mobile;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.List;
import java.util.Collections;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

public final class WidgetSetupActivity extends Activity {
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private int id;
    private OspyWidgets.Kind kind;
    private InstallationStore store;
    private List<Installation> installations = Collections.emptyList();
    private List<WidgetData.Reading> readings = Collections.emptyList();
    private Spinner systems;
    private Spinner sources;
    private Button save;
    private Button load;
    private TextView status;
    private String loadedInstallation = "";
    private int generation;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_CANCELED, result());
        kind = OspyWidgets.kind(this, id);
        if (kind == null) {
            finish();
            return;
        }
        var scroll = new ScrollView(this);
        var content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(20 * getResources().getDisplayMetrics().density);
        content.setPadding(inset, inset * 2, inset, inset);
        scroll.addView(content);
        setContentView(scroll);
        setTitle(kind.label);
        status = new TextView(this);
        content.addView(status);
        if (new AppPreferences(this).appLockEnabled()) {
            status.setText(R.string.unlock_subtitle);
            return;
        }
        store = new InstallationStore(this);
        try {
            installations = store.load();
        } catch (Exception error) {
            status.setText(R.string.protected_storage_error_detail);
            return;
        }
        if (installations.isEmpty()) {
            status.setText(R.string.push_status_no_installations);
            return;
        }
        status.setText(R.string.saved_ospy_systems);
        systems = new Spinner(this);
        content.addView(systems);
        options(systems, installations.stream().map(item -> item.name).collect(Collectors.toList()));
        if (kind.plugin != null) {
            load = new Button(this);
            load.setText(R.string.refresh);
            content.addView(load);
            load.setOnClickListener(v -> loadSources());
            sources = new Spinner(this);
            content.addView(sources);
            sources.setVisibility(View.GONE);
        }
        save = new Button(this);
        save.setText(R.string.save);
        content.addView(save);
        save.setEnabled(kind.plugin == null);
        save.setOnClickListener(v -> save());
        if (kind.plugin != null) {
            systems.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                                     int position, long itemId) {
                    if (!selected().id.equals(loadedInstallation)) loadSources();
                }

                @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
            });
        }
    }

    private Installation selected() {
        return installations.get(systems.getSelectedItemPosition());
    }

    private void loadSources() {
        int request = ++generation;
        Installation installation = selected();
        loadedInstallation = "";
        save.setEnabled(false);
        sources.setVisibility(View.GONE);
        if (!OspyWidgets.canReach(this, installation)) {
            status.setText(R.string.local_network_permission_required);
            return;
        }
        status.setText(R.string.loading);
        worker.execute(() -> {
            List<WidgetData.Reading> found = Collections.emptyList();
            int message = R.string.no_mobile_data;
            try {
                var data = new ApiClient(installation, store, CommunicationLog.Source.WIDGET)
                        .requestBlocking("GET", kind.path(), null).getJSONObject("data");
                found = WidgetData.readings(data, kind == OspyWidgets.Kind.TANK);
            } catch (ApiClient.ApiException error) {
                if (error.status == 401) message = R.string.reconnect;
                if (error.status == 403) message = R.string.permission_denied;
            } catch (Exception error) {
                message = R.string.connection_failed;
            }
            List<WidgetData.Reading> result = found;
            int text = message;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || request != generation) return;
                status.setText(result.isEmpty() ? text : R.string.saved_ospy_systems);
                if (result.isEmpty()) return;
                readings = result;
                loadedInstallation = installation.id;
                options(sources, readings.stream().map(WidgetData.Reading::label)
                        .collect(Collectors.toList()));
                sources.setVisibility(View.VISIBLE);
                save.setEnabled(true);
            });
        });
    }

    private void save() {
        if (new AppPreferences(this).appLockEnabled()) return;
        String installation = selected().id;
        String source = "";
        if (kind.plugin != null) {
            int position = sources.getSelectedItemPosition();
            if (!installation.equals(loadedInstallation) || position < 0) return;
            source = readings.get(position).id();
        }
        OspyWidgets.bind(this, new OspyWidgets.Binding(id, kind, installation, source));
        setResult(RESULT_OK, result());
        finish();
    }

    private Intent result() {
        return new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
    }

    private void options(Spinner spinner, List<String> labels) {
        var adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
