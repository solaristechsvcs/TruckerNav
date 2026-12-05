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
import java.util.Locale;

final class HereRouting {
    static String preview(String start, String end, TruckProfile truck, String key) throws Exception {
        if (truck.requiresHeightPermit()) {
            throw new IOException("A permit route is required above 13 ft 6 in.");
        }

        String origin = locate(start, key);
        String destination = locate(end, key);
        Uri request = Uri.parse("https://router.hereapi.com/v8/routes").buildUpon()
                .appendQueryParameter("apiKey", key)
                .appendQueryParameter("transportMode", "truck")
                .appendQueryParameter("origin", origin)
                .appendQueryParameter("destination", destination)
                .appendQueryParameter("vehicle[height]", String.valueOf((int) Math.ceil(truck.heightInches * 2.54)))
                .appendQueryParameter("vehicle[length]", String.valueOf((int) Math.ceil(truck.lengthInches * 2.54)))
                .appendQueryParameter("vehicle[grossWeight]", String.valueOf((int) Math.ceil(truck.grossPounds * 0.45359237)))
                .appendQueryParameter("return", "summary,actions,instructions")
                .build();

        JSONObject response = fetch(request);
        rejectRestrictions(response);
        JSONArray routes = response.getJSONArray("routes");
        if (routes.length() == 0) {
            throw new IOException("No truck route was returned.");
        }

        JSONObject route = routes.getJSONObject(0);
        rejectRestrictions(route);
        JSONArray sections = route.getJSONArray("sections");
        long meters = 0;
        long seconds = 0;
        StringBuilder directions = new StringBuilder();
        for (int index = 0; index < sections.length(); index++) {
            JSONObject section = sections.getJSONObject(index);
            rejectRestrictions(section);
            if (!"truck".equals(section.getJSONObject("transport").getString("mode"))) {
                throw new IOException("The provider did not return a truck-only route.");
            }
            JSONObject summary = section.getJSONObject("summary");
            meters += summary.getLong("length");
            seconds += summary.getLong("duration");
            JSONArray actions = section.getJSONArray("actions");
            for (int step = 0; step < actions.length(); step++) {
                String instruction = actions.getJSONObject(step).optString("instruction").trim();
                if (!instruction.isEmpty()) {
                    directions.append("• ").append(instruction).append('\n');
                }
            }
        }
        if (directions.length() == 0) {
            throw new IOException("The provider returned no directions.");
        }
        return String.format(Locale.US,
                "%.1f mi · %d min\n\nPreview only. Endpoints are in Pennsylvania. "
                + "The route may cross state lines. Sharp curves and clearance coverage are not independently verified. "
                + "Follow posted restrictions.\n\n%s",
                meters / 1609.344, Math.round(seconds / 60.0), directions);
    }

    private static String locate(String address, String key) throws Exception {
        Uri request = Uri.parse("https://geocode.search.hereapi.com/v1/geocode").buildUpon()
                .appendQueryParameter("apiKey", key)
                .appendQueryParameter("q", address)
                .appendQueryParameter("in", "countryCode:USA")
                .appendQueryParameter("limit", "1")
                .build();
        JSONArray items = fetch(request).getJSONArray("items");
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

    private static void rejectRestrictions(JSONObject object) throws Exception {
        JSONArray notices = object.optJSONArray("notices");
        if (notices == null) {
            return;
        }
        for (int index = 0; index < notices.length(); index++) {
            JSONObject notice = notices.getJSONObject(index);
            String code = notice.optString("code").toLowerCase(Locale.ROOT);
            if (!"info".equalsIgnoreCase(notice.optString("severity")) || code.contains("violat")) {
                throw new IOException("Route blocked. " + notice.optString("title", "The provider flagged a restriction."));
            }
        }
    }

    private static JSONObject fetch(Uri endpoint) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint.toString()).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setInstanceFollowRedirects(false);
        try {
            int status = connection.getResponseCode();
            if (status != 200) {
                throw new IOException("Routing service returned HTTP " + status + ". Check the key and service access.");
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
