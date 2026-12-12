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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

final class HereRouting {
    static NavigationRoute preview(String start, StartFix gpsStart, List<String> stops, String end, TruckProfile truck, String key, ClearanceIndex clearance) throws Exception {
        if (truck.requiresHeightPermit()) {
            throw new IOException("A permit route is required above 13 ft 6 in.");
        }

        String origin = gpsStart == null ? locate(start, key, "Start address lookup") : verifyGpsStart(gpsStart, key);
        List<String> via = new ArrayList<>();
        for (int i = 0; i < stops.size(); i++) {
            via.add(locate(stops.get(i), key, "Stop " + (i + 1) + " address lookup"));
        }
        String destination = locate(end, key, "Destination address lookup");
        List<NavigationRoute> routes = calculate(origin, destination, via, truck, key, "");
        List<RouteHazards.Candidate> evaluated = RouteHazards.evaluate(routes, clearance, truck.heightInches);
        if (evaluated.isEmpty()) throw new IOException("HERE could not confirm a truck route entirely within Pennsylvania.");
        RouteHazards.Candidate chosen = RouteHazards.findBest(routes, clearance, truck.heightInches);
        boolean detour = false;
        if (chosen == null) {
            String areas = RouteHazards.clearanceAreas(evaluated);
            ClearanceIndex.Conflict first = evaluated.get(0).conflicts.get(0);
            if (!areas.isEmpty()) {
                chosen = tryDetour(origin, destination, via, truck, key, clearance, areas);
                detour = chosen != null;
            }
            if (chosen == null) {
                throw new IOException("Route blocked by a mapped clearance: " + first.hazard.display()
                        + ". No checked detour was found. Verify posted limits before planning another route.");
            }
        } else if (chosen.score() > 0) {
            String areas = RouteHazards.bendAreas(chosen);
            if (!areas.isEmpty()) {
                RouteHazards.Candidate smoother = tryDetour(origin, destination, via, truck, key, clearance, areas);
                long allowance = Math.max(180, Math.round(chosen.route.seconds * 0.30));
                if (smoother != null && smoother.score() < chosen.score()
                        && smoother.route.seconds <= chosen.route.seconds + allowance) {
                    chosen = smoother;
                    detour = true;
                }
            }
        }

        NavigationRoute route = chosen.route;
        String safety = "Clearance check: no match to a low or close clearance in the bundled "
                + "OpenStreetMap data (" + clearance.date + "). Coverage is incomplete."
                + "\n" + (chosen.bends.isEmpty() ? "No sharp bends flagged by the geometry check."
                        : "Potential sharp bends or turns remaining: " + chosen.bends.size() + ".")
                + (detour ? " A checked detour was selected." : "")
                + " Curves are estimates, not proof a truck can make a turn."
                + "\n© OpenStreetMap contributors (ODbL).";
        int split = route.preview.indexOf("\n\n");
        String preview = split < 0 ? safety + "\n\n" + route.preview
                : route.preview.substring(0, split) + "\n\n" + safety + route.preview.substring(split);
        if (gpsStart != null && !gpsStart.nearRouteStart(route)) {
            return new NavigationRoute(preview + "\n\nGPS test unavailable: the route starts too far "
                    + "from the captured location. Try refreshing the GPS start or entering a nearby street address.",
                    route.points, Collections.emptyList(), route.pennsylvania, route.seconds);
        }
        return new NavigationRoute(preview, route.points, route.turns, route.pennsylvania, route.seconds);
    }

    private static RouteHazards.Candidate tryDetour(String origin, String destination, List<String> via, TruckProfile truck, String key,
                                                    ClearanceIndex clearance, String areas) {
        try {
            return RouteHazards.findBest(calculate(origin, destination, via, truck, key, areas),
                    clearance, truck.heightInches);
        } catch (Exception ignored) {
            // A navigation preview is never based on a failed or unchecked detour.
            return null;
        }
    }

    private static List<NavigationRoute> calculate(String origin, String destination, List<String> via, TruckProfile truck,
                                                   String key, String areas) throws Exception {
        Uri.Builder request = Uri.parse("https://router.hereapi.com/v8/routes").buildUpon()
                .appendQueryParameter("apiKey", key)
                .appendQueryParameter("transportMode", "truck")
                .appendQueryParameter("origin", origin)
                .appendQueryParameter("destination", destination);
        for (String stop : via) request.appendQueryParameter("via", stop);
        for (Map.Entry<String, String> parameter : HereTruckParameters.forPreview(truck).entrySet()) {
            request.appendQueryParameter(parameter.getKey(), parameter.getValue());
        }
        if (!areas.isEmpty()) request.appendQueryParameter("avoid[areas]", areas);
        return HereRouteResponse.readCandidates(fetch(request.build(), "Truck route calculation"), via.size());
    }

    private static String verifyGpsStart(StartFix fix, String key) throws Exception {
        String waypoint = fix.waypoint();
        Uri request = Uri.parse("https://revgeocode.search.hereapi.com/v1/revgeocode").buildUpon()
                .appendQueryParameter("apiKey", key)
                .appendQueryParameter("at", waypoint)
                .appendQueryParameter("limit", "1")
                .build();
        JSONArray items = fetch(request, "GPS start location lookup").optJSONArray("items");
        JSONObject item = items == null ? null : items.optJSONObject(0);
        JSONObject address = item == null ? null : item.optJSONObject("address");
        if (address == null || !"USA".equals(address.optString("countryCode"))
                || !"PA".equals(address.optString("stateCode"))) {
            throw new IOException("HERE could not confirm that your GPS start is in Pennsylvania. "
                    + "Try a Pennsylvania street address.");
        }
        // Use the GPS coordinates rather than the returned address pin.
        return waypoint;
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
            throw new IOException(stage + ": address not found. Enter a street address, city, and PA ZIP code.");
        }
        JSONObject place = items.getJSONObject(0);
        if (!"PA".equals(place.getJSONObject("address").optString("stateCode"))) {
            throw new IOException(stage + ": the address must resolve to Pennsylvania.");
        }
        if (!"houseNumber".equals(place.optString("resultType"))) {
            throw new IOException(stage + ": enter a complete street address.");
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
                    if (output.size() + count > 6_000_000) {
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
