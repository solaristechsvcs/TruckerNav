package io.solaris.truckernav;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class HereRouteResponse {
    static NavigationRoute read(JSONObject response) throws Exception {
        return readCandidates(response).get(0);
    }

    static List<NavigationRoute> readCandidates(JSONObject response) throws Exception {
        return readCandidates(response, 0);
    }

    static List<NavigationRoute> readCandidates(JSONObject response, int stopCount) throws Exception {
        rejectRestrictions(response);
        JSONArray routes = response.optJSONArray("routes");
        if (routes == null || routes.length() == 0) throw new IOException("No truck route was returned.");
        List<NavigationRoute> candidates = new ArrayList<>();
        Exception rejected = null;
        for (int i = 0; i < routes.length(); i++) {
            try {
                candidates.add(readRoute(routes.getJSONObject(i), stopCount));
            } catch (Exception error) {
                if (rejected == null) rejected = error;
            }
        }
        if (candidates.isEmpty()) {
            if (rejected instanceof IOException) throw rejected;
            throw new IOException("HERE did not return a usable truck route.");
        }
        return candidates;
    }

    private static NavigationRoute readRoute(JSONObject route, int stopCount) throws Exception {
        rejectRestrictions(route);
        JSONArray sections = route.getJSONArray("sections");
        if (stopCount > 0 && sections.length() != stopCount + 1) {
            throw new IOException("HERE could not confirm all requested stops.");
        }
        long meters = 0, seconds = 0;
        boolean allPennsylvania = true, allTurns = true;
        List<NavigationRoute.Point> points = new ArrayList<>();
        List<NavigationRoute.Turn> turns = new ArrayList<>();
        StringBuilder directions = new StringBuilder();
        for (int i = 0; i < sections.length(); i++) {
            JSONObject section = sections.getJSONObject(i);
            rejectRestrictions(section);
            if (!"truck".equals(section.getJSONObject("transport").getString("mode"))) {
                throw new IOException("The provider did not return a truck-only route.");
            }
            JSONObject summary = section.getJSONObject("summary");
            meters += summary.getLong("length");
            seconds += summary.getLong("duration");
            List<NavigationRoute.Point> segment = FlexiblePolyline.decode(section.getString("polyline"));
            if (segment.size() < 2 || points.size() + segment.size() > 150000) {
                throw new IOException("The route geometry was incomplete or too large.");
            }
            if (!points.isEmpty() && NavigationRoute.meters(points.get(points.size() - 1), segment.get(0)) > 8) {
                allTurns = false;
            }
            allPennsylvania &= allPennsylvania(section.optJSONArray("spans"), segment.size());
            int start = points.size();
            points.addAll(segment);

            JSONArray actions = section.getJSONArray("actions");
            boolean stopArrival = false;
            if (actions.length() == 0) allTurns = false;
            for (int step = 0; step < actions.length(); step++) {
                JSONObject action = actions.getJSONObject(step);
                String instruction = action.optString("instruction").trim();
                String kind = action.optString("action");
                int offset = action.optInt("offset", -1);
                boolean intermediateArrival = i + 1 < sections.length() && "arrive".equals(kind);
                if (stopCount > 0 && intermediateArrival && offset == segment.size() - 1) {
                    kind = "stop";
                    instruction = "Arrive at stop " + (i + 1) + ".";
                    stopArrival = true;
                }
                if (!instruction.isEmpty()) directions.append("• ").append(instruction).append('\n');
                if (kind.isEmpty() || offset < 0 || offset >= segment.size() || instruction.isEmpty()) {
                    allTurns = false;
                } else if (!(i > 0 && "depart".equals(kind))
                        && (!intermediateArrival || "stop".equals(kind))) {
                    turns.add(new NavigationRoute.Turn(start + offset, kind, instruction));
                }
            }
            if (stopCount > 0 && i < stopCount && !stopArrival) {
                throw new IOException("HERE could not confirm arrival at stop " + (i + 1) + ".");
            }
        }
        if (seconds <= 0 || meters <= 0) throw new IOException("The provider returned an invalid route summary.");
        if (directions.length() == 0) throw new IOException("The provider returned no directions.");
        String preview = String.format(Locale.US,
                "%.1f mi · %d min\n\n%s\nPosted signs take priority. This is not a clearance guarantee.\n\n%s",
                meters / 1609.344, Math.round(seconds / 60.0),
                allPennsylvania ? "HERE reports this route stays in Pennsylvania."
                        : "Live test unavailable: HERE did not confirm an entirely Pennsylvania route.",
                directions);
        return new NavigationRoute(preview, points, allTurns ? turns : new ArrayList<>(), allPennsylvania, seconds);
    }

    private static boolean allPennsylvania(JSONArray spans, int pointCount) throws Exception {
        if (spans == null || spans.length() == 0) return false;
        int prior = -1;
        for (int i = 0; i < spans.length(); i++) {
            JSONObject span = spans.getJSONObject(i);
            int offset = span.optInt("offset", -1);
            if ((i == 0 && offset != 0) || offset <= prior || offset >= pointCount
                    || !"USA".equals(span.optString("countryCode")) || !"PA".equals(span.optString("stateCode"))) {
                return false;
            }
            prior = offset;
        }
        return true;
    }

    private static void rejectRestrictions(JSONObject object) throws Exception {
        JSONArray notices = object.optJSONArray("notices");
        if (notices == null) return;
        for (int index = 0; index < notices.length(); index++) {
            JSONObject notice = notices.getJSONObject(index);
            String code = notice.optString("code").toLowerCase(Locale.ROOT);
            if (!"info".equalsIgnoreCase(notice.optString("severity")) || code.contains("violat")) {
                throw new IOException("Route blocked. " + notice.optString("title", "The provider flagged a restriction."));
            }
        }
    }
}
