package com.pihrt.ospy.mobile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class WidgetData {
    static final String AIR = "air_temp_humi";
    static final String TANK = "current_loop_tanks_monitor";

    record Reading(String id, String label, double value, double extra) {}

    private WidgetData() {}

    static String pluginPath(String plugin) {
        return "/plugins/" + plugin + "/mobile?max_points=20";
    }

    static List<Reading> readings(JSONObject data, boolean tank) {
        List<Reading> result = new ArrayList<>();
        Set<String> duplicateIds = new HashSet<>();
        JSONArray cards = data.optJSONArray("cards");
        if (cards == null) return result;
        for (int c = 0; c < cards.length(); c++) {
            JSONObject card = cards.optJSONObject(c);
            if (card == null || !(tank ? "tanks" : "temperatures")
                    .equals(card.optString("id"))) continue;
            JSONArray metrics = card.optJSONArray("metrics");
            if (metrics == null) continue;
            double humidity = Double.NaN;
            for (int i = 0; !tank && i < metrics.length(); i++) {
                JSONObject metric = metrics.optJSONObject(i);
                if (metric != null && "dht_humidity".equals(metric.optString("id"))) {
                    humidity = metric.optDouble("value");
                    if (humidity < 0 || humidity > 100) humidity = Double.NaN;
                }
            }
            for (int i = 0; i < metrics.length(); i++) {
                JSONObject item = metrics.optJSONObject(i);
                if (item == null || !(tank ? "%" : "°C").equals(item.optString("unit"))) continue;
                String label = item.optString("label");
                String id = item.optString("id");
                double extra = "dht_temperature".equals(id) ? humidity : Double.NaN;
                if (tank) {
                    // Legacy cards have adjacent percentage and volume metrics with no IDs.
                    JSONObject volume = metrics.optJSONObject(i + 1);
                    if (volume != null && "l".equals(volume.optString("unit"))) {
                        extra = volume.optDouble("value");
                    }
                    if (id.isEmpty()) id = label;
                }
                if (id.isEmpty() || label.isEmpty()) continue;
                String key = id;
                if (result.stream().anyMatch(reading -> reading.id().equals(key))) {
                    duplicateIds.add(key);
                }
                result.add(new Reading(id, label, item.optDouble("value"), extra));
            }
        }
        result.removeIf(reading -> duplicateIds.contains(reading.id()));
        return result;
    }

    static boolean valid(Reading reading, boolean tank) {
        return Double.isFinite(reading.value()) &&
                (tank ? reading.value() >= 0 && reading.value() <= 100 : reading.value() != -127);
    }
}
