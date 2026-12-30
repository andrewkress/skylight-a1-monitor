package local.andy.printmonitor;

import android.content.SharedPreferences;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Weather {
    private final SharedPreferences prefs;
    private volatile String summary="";
    private long next, last;
    private boolean busy;
    private int revision;

    Weather(SharedPreferences prefs) { this.prefs=prefs; }

    static JSONArray search(String query) throws Exception {
        return fetch("https://geocoding-api.open-meteo.com/v1/search?count=5&language=en&name="
            +URLEncoder.encode(query,"UTF-8")).optJSONArray("results");
    }

    static String place(JSONObject city) {
        return city.optString("name")+", "+city.optString("admin1",city.optString("country",""))
            +" "+city.optString("country_code","");
    }

    synchronized void choose(JSONObject city) {
        revision++;
        next=last=0;
        summary="";
        SharedPreferences.Editor edit=prefs.edit().remove("place").remove("coords");
        if (city!=null) {
            String coords="latitude="+city.optDouble("latitude")+"&longitude="+city.optDouble("longitude");
            edit.putString("place",place(city)).putString("coords",coords);
        }
        edit.apply();
    }

    synchronized String current() {
        String coords=prefs.getString("coords","");
        if (coords.isEmpty()) return "";
        long now=android.os.SystemClock.elapsedRealtime();
        if (!busy && now>=next) {
            busy=true;
            int request=revision;
            next=now+900000;
            new Thread(()->{
                try {
                    JSONObject data=fetch("https://api.open-meteo.com/v1/forecast?"+coords+
                        "&current=temperature_2m,weather_code&temperature_unit=fahrenheit").getJSONObject("current");
                    String value=Math.round(data.getDouble("temperature_2m"))+"°F · "+conditions(data.getInt("weather_code"));
                    synchronized(this) {
                        if (request==revision) { summary=value; last=android.os.SystemClock.elapsedRealtime(); }
                    }
                } catch (Exception ignored) {
                    synchronized(this) { if (request==revision) next=android.os.SystemClock.elapsedRealtime()+300000; }
                } finally { synchronized(this) { busy=false; } }
            },"weather").start();
        }
        String value=last==0||now-last>3600000 ? (busy?"Updating…":"Weather unavailable") : summary;
        return prefs.getString("place","")+" · "+value;
    }

    private static String conditions(int code) {
        if (code==0) return "Clear";
        if (code<=2) return "Partly cloudy";
        if (code==3) return "Overcast";
        if (code<=48) return "Fog";
        if (code<=57) return "Drizzle";
        if (code<=67) return "Rain";
        if (code<=77) return "Snow";
        if (code<=82) return "Showers";
        if (code<=86) return "Snow showers";
        return "Thunderstorms";
    }

    private static JSONObject fetch(String address) throws Exception {
        HttpsURLConnection conn=(HttpsURLConnection)new URL(address).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        conn.setInstanceFollowRedirects(false);
        conn.setUseCaches(false);
        try {
            if (conn.getResponseCode()!=200) throw new IOException();
            try (InputStream stream=conn.getInputStream()) {
                ByteArrayOutputStream buf=new ByteArrayOutputStream();
                UpdatePolicy.copy(stream,buf,131072);
                return new JSONObject(buf.toString("UTF-8"));
            }
        } finally { conn.disconnect(); }
    }
}
