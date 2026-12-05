package io.solaris.truckernav;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

final class HereRouting {
    static NavigationRoute preview(String start, String end, TruckProfile truck, String key) throws Exception {
        if (truck.requiresHeightPermit()) {
            throw new IOException("A permit route is required above 13 ft 6 in.");
        }

        String origin = locate(start, key, "Start address lookup");
        String destination = locate(end, key, "Destination address lookup");
        Uri.Builder request = Uri.parse("https://router.hereapi.com/v8/routes").buildUpon()
                .appendQueryParameter("apiKey", key)
                .appendQueryParameter("transportMode", "truck")
                .appendQueryParameter("origin", origin)
                .appendQueryParameter("destination", destination);
        for (Map.Entry<String, String> parameter : HereTruckParameters.forPreview(truck).entrySet()) {
            request.appendQueryParameter(parameter.getKey(), parameter.getValue());
        }

        return HereRouteResponse.read(fetch(request.build(), "Truck route calculation"));
    }

    private static String locate(String address, String key, String stage) throws Exception {
        Uri request = Uri.parse("https://geocode.search.hereapi.com/v1/geocode").buildUpon()
                .appendQueryParameter("apiKey", key)
                .appendQueryParameter("q", address)
                .appendQueryParameter("in", "countryCode:USA")
                .appendQueryParameter("limit", "1")
                .build();
        JSONArray items = fetch(request, stage).getJSONArray("items");
        if (items.length() == 0) {
            throw new IOException("Address not found. Enter a street address, city, and PA ZIP code.");
        }
        JSONObject place = items.getJSONObject(0);
        if (!"PA".equals(place.getJSONObject("address").optString("stateCode"))) {
            throw new IOException("Both addresses must resolve to Pennsylvania.");
        }
        if (!"houseNumber".equals(place.optString("resultType"))) {
            throw new IOException("Enter a complete street address for both stops.");
        }
        JSONObject point = place.getJSONObject("position");
        return point.getDouble("lat") + "," + point.getDouble("lng");
    }

    private static JSONObject fetch(Uri endpoint, String stage) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint.toString()).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json");
        try {
            int status = connection.getResponseCode();
            if (status != 200) {
                throw new IOException(HereHttpStatus.message(stage, status,
                        connection.getHeaderField("X-Correlation-Id")));
            }
            try (InputStream stream = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (output.size() + count > 2_000_000) {
                        throw new IOException("The route response was too large. Try a shorter trip.");
                    }
                    output.write(buffer, 0, count);
                }
                return new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }
}
