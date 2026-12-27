package com.gridnotch.app;

import android.content.Context;
import com.gridnotch.core.Store;
import com.gridnotch.core.Sync;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Weather and place search from Open-Meteo, as on Windows. Only coordinates are sent. */
final class Weather {
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    static String error = "";
    private static boolean busy;
    private static String tried = "";
    private static long triedAt;

    static String unit(Context c) { return Data.prefs(c).getString("tempUnit", "C"); }

    private static String listName(String key) { return key.equals("places") ? "clock" : "weather"; }

    /** Saved places ("places" for the clock, "weatherPlaces"), which sync with the other devices. */
    static JSONArray list(Context c, String key) {
        move(c, key);
        Store store = Data.store(c);
        JSONArray out = new JSONArray();
        for (String id : store.ids("place")) {
            JSONObject p = store.get("place", id);
            if (p == null || !p.optString("list").equals(listName(key))) continue;
            try {
                out.put(new JSONObject().put("name", p.optString("name")).put("region", p.optString("region"))
                        .put("lat", p.optDouble("lat", 0)).put("lon", p.optDouble("lon", 0)).put("tz", p.optString("zone")));
            } catch (JSONException ignored) { }
        }
        return out;
    }

    private static String id(String list, JSONObject p) {
        return Sync.placeId(list, p.optString("name"), p.optString("tz"), p.optDouble("lat", 0), p.optDouble("lon", 0));
    }

    private static void put(Context c, String list, JSONObject p) {
        try {
            Data.store(c).put("place", id(list, p), new JSONObject().put("list", list).put("name", p.optString("name"))
                    .put("zone", p.optString("tz")).put("lat", p.optDouble("lat", 0)).put("lon", p.optDouble("lon", 0))
                    .put("region", p.optString("region")));
        } catch (JSONException ignored) { }
    }

    /** Places saved by the previous version move into the synced store, once. */
    private static void move(Context c, String key) {
        String old = Data.prefs(c).getString(key, null);
        if (old == null) return;
        Data.prefs(c).edit().remove(key).apply();
        try {
            JSONArray a = new JSONArray(old);
            for (int i = 0; i < a.length(); i++) put(c, listName(key), a.getJSONObject(i));
        } catch (JSONException ignored) { }
    }

    static void save(Context c, String key, JSONArray a) {
        String list = listName(key);
        Set<String> keep = new HashSet<String>();
        for (int i = 0; i < a.length(); i++) keep.add(id(list, a.optJSONObject(i)));
        JSONArray old = list(c, key);
        for (int i = 0; i < old.length(); i++) {
            String id = id(list, old.optJSONObject(i));
            if (!keep.contains(id)) Data.store(c).remove("place", id);
        }
        for (int i = 0; i < a.length(); i++)
            if (Data.store(c).get("place", id(list, a.optJSONObject(i))) == null) put(c, list, a.optJSONObject(i));
        Data.changed(c);
    }

    static JSONArray without(JSONArray a, int index) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (i != index) out.put(a.opt(i));
        return out;
    }

    /** The shown city, or null when none is saved. */
    static JSONObject place(Context c) {
        JSONArray all = list(c, "weatherPlaces");
        int i = Data.prefs(c).getInt("weatherPlace", 0);
        return all.optJSONObject(i < all.length() ? i : 0);
    }

    /** The last forecast of the shown city, or null. */
    static JSONObject cached(Context c) {
        try {
            JSONObject o = new JSONObject(Data.prefs(c).getString("weather", ""));
            JSONObject p = place(c);
            return p != null && o.optString("key").equals(key(c, p)) ? o : null;
        } catch (JSONException e) { return null; }
    }

    private static String key(Context c, JSONObject p) { return p.optDouble("lat") + "," + p.optDouble("lon") + unit(c); }

    static void refreshIfStale(Context context) {
        final Context c = context.getApplicationContext();
        final JSONObject p = place(c);
        JSONObject old = cached(c);
        if (p == null || busy || (old != null && System.currentTimeMillis() - old.optLong("fetched") < 20 * 60000)) return;
        final String key = key(c, p), unit = unit(c);
        if (key.equals(tried) && System.currentTimeMillis() - triedAt < 60000) return;
        tried = key;
        triedAt = System.currentTimeMillis();
        busy = true;
        worker.execute(new Runnable() {
            public void run() {
                try {
                    String url = "https://api.open-meteo.com/v1/forecast?latitude=" + p.optDouble("lat") + "&longitude=" + p.optDouble("lon")
                            + "&current=temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m,relative_humidity_2m"
                            + "&hourly=temperature_2m,weather_code,is_day,precipitation_probability"
                            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                            + "&timezone=auto&forecast_days=7&temperature_unit=" + (unit.equals("F") ? "fahrenheit" : "celsius")
                            + "&wind_speed_unit=" + (unit.equals("F") ? "mph" : "kmh");
                    JSONObject o = new JSONObject(get(url)).put("key", key).put("fetched", System.currentTimeMillis());
                    Data.prefs(c).edit().putString("weather", o.toString()).apply();
                    error = "";
                } catch (Exception e) {
                    error = "Couldn't reach the weather service.";
                }
                busy = false;
                Data.notifyListeners();
            }
        });
    }

    interface Found { void found(JSONArray places); }

    /** Places matching a name: {name, region, lat, lon, tz}. */
    static void search(final String query, final Found found) {
        worker.execute(new Runnable() {
            public void run() {
                final JSONArray out = new JSONArray();
                try {
                    JSONArray r = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=5&language=en&format=json&name="
                            + URLEncoder.encode(query, "UTF-8"))).optJSONArray("results");
                    for (int i = 0; r != null && i < r.length(); i++) {
                        JSONObject x = r.getJSONObject(i);
                        String name = x.optString("name"), admin = x.optString("admin1"), country = x.optString("country");
                        String region = admin.length() > 0 && !admin.equals(name) ? admin + (country.length() > 0 ? ", " + country : "") : country;
                        out.put(new JSONObject().put("name", name).put("region", region).put("lat", x.getDouble("latitude"))
                                .put("lon", x.getDouble("longitude")).put("tz", x.optString("timezone")));
                    }
                } catch (Exception ignored) { }
                Data.main.post(new Runnable() {
                    public void run() { found.found(out); }
                });
            }
        });
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        try {
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    static String describe(int code) {
        switch (code) {
            case 0: return "Clear";
            case 1: return "Mostly clear";
            case 2: return "Partly cloudy";
            case 3: return "Overcast";
            case 45: case 48: return "Fog";
            case 51: case 53: case 55: return "Drizzle";
            case 56: case 57: return "Freezing drizzle";
            case 61: return "Light rain";
            case 63: return "Rain";
            case 65: return "Heavy rain";
            case 66: case 67: return "Freezing rain";
            case 71: return "Light snow";
            case 73: return "Snow";
            case 75: return "Heavy snow";
            case 77: return "Snow grains";
            case 80: case 81: return "Showers";
            case 82: return "Heavy showers";
            case 85: case 86: return "Snow showers";
            case 95: return "Thunderstorm";
            case 96: case 99: return "Thunderstorm, hail";
            default: return "—";
        }
    }

    static String icon(int code, boolean day) {
        if (code <= 1) return day ? "☀️" : "🌙";
        if (code == 2) return day ? "⛅" : "☁️";
        if (code == 45 || code == 48) return "🌫️";
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "🌧️";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "❄️";
        if (code >= 95) return "⛈️";
        return "☁️";
    }
}
