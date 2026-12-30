package com.hibi;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Daily weather from Open-Meteo (free, no key). Temperatures are stored in Celsius. A day fetched after it
 * ended is final: it is never rewritten, so the journal keeps the weather of wherever you were.
 */
final class Weather {
    static final class Place {
        final String name, zone; final double lat, lon;
        Place(String name, double lat, double lon, String zone) { this.name = name; this.lat = lat; this.lon = lon; this.zone = zone; }
    }

    interface Found { void got(List<Place> places, String error); }

    private static final long FRESH_MS = 60 * 60 * 1000L, RETRY_MS = 60 * 1000L;
    private final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final Runnable changed;
    private JSONObject days;
    private long lastTry;
    private boolean busy;

    Weather(Context c, Runnable changed) {
        prefs = c.getSharedPreferences("weather", Context.MODE_PRIVATE);
        this.changed = changed;
        try { days = new JSONObject(prefs.getString("days", "{}")); }
        catch (Exception e) { days = new JSONObject(); }
    }

    /** Read the history again, after a restore has added to it. */
    void reload() {
        try { days = new JSONObject(prefs.getString("days", "{}")); }
        catch (Exception e) { Log.w("Hibi", "weather history unreadable: " + e); }
    }

    String city() { return prefs.getString("city", ""); }
    String unit() { return prefs.getString("unit", "F"); }
    void setUnit(String u) { prefs.edit().putString("unit", u).apply(); changed.run(); }

    /** The city's time zone; the tablet's until a city is chosen. */
    ZoneId zone() {
        try { return ZoneId.of(prefs.getString("zone", "")); }
        catch (Exception e) { return ZoneId.systemDefault(); }
    }

    String status() {
        if (busy) return "Updating…";
        return prefs.getString("status", city().isEmpty() ? "Choose a city to start." : "Not updated yet.");
    }

    Wx day(LocalDate d) {
        JSONObject o = days.optJSONObject(d.toString());
        if (o == null) return null;
        return new Wx(o.optInt("c"), degrees(o.optDouble("h")), degrees(o.optDouble("l")), o.optString("p"));
    }

    private int degrees(double c) { return (int) Math.round(unit().equals("F") ? c * 9 / 5 + 32 : c); }

    void setPlace(Place p) {
        prefs.edit().putString("city", p.name).putString("lat", String.valueOf(p.lat)).putString("lon", String.valueOf(p.lon))
                .putString("zone", p.zone).remove("fetched").apply();
        changed.run();
        refresh(true);
    }

    /** Fetch if the data is more than an hour old (or always, when forced). */
    void refresh(boolean force) {
        final String city = city();
        long now = System.currentTimeMillis();
        if (city.isEmpty() || busy) return;
        boolean fresh = prefs.contains("zone") && now - prefs.getLong("fetched", 0) < FRESH_MS;
        if (!force && (fresh || now - lastTry < RETRY_MS)) return;
        lastTry = now;
        busy = true;
        final String url = "https://api.open-meteo.com/v1/forecast?latitude=" + prefs.getString("lat", "0")
                + "&longitude=" + prefs.getString("lon", "0")
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&past_days=92&forecast_days=16";
        net.execute(new Runnable() { public void run() {
            JSONObject got = null;
            String zone = "";
            try {
                JSONObject reply = new JSONObject(get(url));
                got = reply.getJSONObject("daily");
                zone = reply.optString("timezone");
            }
            catch (Exception e) { Log.w("Hibi", "weather fetch failed: " + e); }
            final JSONObject daily = got;
            final String cityZone = zone;
            ui.post(new Runnable() { public void run() {
                busy = false;
                if (!city.equals(city())) { refresh(true); return; } // the city changed while fetching
                if (!cityZone.isEmpty()) prefs.edit().putString("zone", cityZone).apply();
                store(daily, city);
                changed.run();
            } });
        } });
        changed.run();
    }

    private void store(JSONObject daily, String city) {
        String when = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MMM d 'at' h:mm a", Locale.US));
        try {
            if (daily == null) throw new Exception("no data");
            JSONArray t = daily.getJSONArray("time"), c = daily.getJSONArray("weather_code"),
                    h = daily.getJSONArray("temperature_2m_max"), l = daily.getJSONArray("temperature_2m_min");
            String today = LocalDate.now().toString();
            for (int i = 0; i < t.length(); i++) {
                if (c.isNull(i) || h.isNull(i) || l.isNull(i)) continue;
                String date = t.getString(i);
                JSONObject old = days.optJSONObject(date);
                if (old != null && old.optBoolean("f")) continue;
                days.put(date, new JSONObject().put("c", c.getInt(i)).put("h", h.getDouble(i)).put("l", l.getDouble(i))
                        .put("p", city).put("f", date.compareTo(today) < 0));
            }
            prefs.edit().putString("days", days.toString()).putLong("fetched", System.currentTimeMillis())
                    .putString("status", "Updated " + when + ".").apply();
        } catch (Exception e) {
            prefs.edit().putString("status", "Could not update on " + when + ". Check Wi-Fi.").apply();
        }
    }

    /** Look up a city or postal code. "Portland, Maine" searches "Portland" and lists Maine first. */
    void search(String query, final Found cb) {
        String[] parts = query.split(",", 2);
        final String name = parts[0].trim(), hint = parts.length > 1 ? parts[1].trim().toLowerCase(Locale.US) : "";
        net.execute(new Runnable() { public void run() {
            final List<Place> found = new ArrayList<>();
            String error = null;
            try {
                JSONArray a = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=10&language=en&format=json&name="
                        + URLEncoder.encode(name, "UTF-8"))).optJSONArray("results");
                int matched = 0;
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONObject r = a.getJSONObject(i);
                    String region = r.optString("admin1"), country = r.optString("country_code");
                    String label = r.getString("name") + (region.isEmpty() ? "" : ", " + region) + (country.isEmpty() ? "" : ", " + country);
                    Place p = new Place(label, r.getDouble("latitude"), r.getDouble("longitude"), r.optString("timezone"));
                    if (!hint.isEmpty() && label.toLowerCase(Locale.US).contains(hint)) found.add(matched++, p);
                    else found.add(p);
                }
                if (found.isEmpty()) error = "No place found by that name.";
            } catch (Exception e) {
                Log.w("Hibi", "city search failed: " + e);
                error = "Could not search. Check Wi-Fi and try again.";
            }
            final String err = error;
            ui.post(new Runnable() { public void run() { cb.got(found, err); } });
        } });
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            in.close();
            return out.toString("UTF-8");
        } finally { c.disconnect(); }
    }
}
