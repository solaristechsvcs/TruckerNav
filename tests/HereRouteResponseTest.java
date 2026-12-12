package io.solaris.truckernav;

import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;

public final class HereRouteResponseTest {
    public static void main(String[] args) throws Exception {
        check(read(section("truck", "PA")).canGuide(), "PA-only route accepted");
        check(!read(section("truck", "OH")).canGuide(), "out-of-state route not eligible");
        JSONObject missingSpan = section("truck", "PA");
        missingSpan.remove("spans");
        check(!read(missingSpan).canGuide(), "missing state spans fails closed");
        JSONObject missingFirst = section("truck", "PA");
        missingFirst.getJSONArray("spans").getJSONObject(0).put("offset", 1);
        check(!read(missingFirst).canGuide(), "incomplete span coverage fails closed");
        JSONObject missingOffset = section("truck", "PA");
        missingOffset.getJSONArray("actions").getJSONObject(1).remove("offset");
        check(!read(missingOffset).canGuide(), "missing maneuver offset fails closed");
        JSONObject crossing = section("truck", "PA");
        crossing.getJSONArray("spans").put(new JSONObject().put("countryCode", "USA")
                .put("stateCode", "NY").put("offset", 2));
        check(!read(crossing).canGuide(), "PA endpoints do not validate out-of-state spans");
        JSONObject restricted = section("truck", "PA");
        restricted.put("notices", new JSONArray().put(new JSONObject()
                .put("severity", "critical").put("code", "violatedVehicleRestriction")));
        rejects(restricted);
        JSONObject a = new JSONObject().put("sections", new JSONArray().put(restricted));
        JSONObject b = new JSONObject().put("sections", new JSONArray().put(section("truck", "PA")));
        check(HereRouteResponse.readCandidates(new JSONObject().put("routes", new JSONArray().put(a).put(b))).size() == 1,
                "restriction notices discard the affected candidate without discarding the clean alternative");
        rejects(section("car", "PA"));
        JSONObject first = section("truck", "PA").put("polyline", "BFgwk0H_37vOAoGAoGAoG");
        JSONObject second = section("truck", "PA").put("polyline", "BFgwk0Hnl7vOAoGAoGAoG");
        JSONObject multi = new JSONObject().put("routes", new JSONArray().put(
                new JSONObject().put("sections", new JSONArray().put(first).put(second))));
        NavigationRoute withStop = HereRouteResponse.readCandidates(multi, 1).get(0);
        check(withStop.canGuide(), "joined sections support guidance");
        check(withStop.preview.contains("Arrive at stop 1."), "intermediate stop shown in preview");
        check(withStop.turns.stream().anyMatch(turn -> "stop".equals(turn.kind)),
                "intermediate arrival retained as a separate kind");
        check(withStop.turns.stream().filter(turn -> "arrive".equals(turn.kind)).count() == 1,
                "only the final destination ends the trip");
        try {
            HereRouteResponse.readCandidates(multi, 2);
            throw new AssertionError("A route missing a requested stop was accepted");
        } catch (IOException expected) {
            check(expected.getMessage().contains("confirm all requested stops"), "missing stop reported");
        }
        System.out.println("Passed: HERE response fixture, state verification, and restricted-route blocking.");
    }

    private static NavigationRoute read(JSONObject section) throws Exception {
        return HereRouteResponse.read(new JSONObject().put("routes", new JSONArray().put(
                new JSONObject().put("sections", new JSONArray().put(section)))));
    }

    private static JSONObject section(String mode, String state) throws Exception {
        return new JSONObject().put("polyline", "BFoz5xJ67i1B1B7PzIhaxL7Y")
                .put("transport", new JSONObject().put("mode", mode))
                .put("summary", new JSONObject().put("length", 1000).put("duration", 120))
                .put("spans", new JSONArray().put(new JSONObject().put("offset", 0)
                        .put("stateCode", state).put("countryCode", "USA")))
                .put("actions", new JSONArray()
                        .put(new JSONObject().put("action", "depart").put("offset", 0).put("instruction", "Depart."))
                        .put(new JSONObject().put("action", "turn").put("offset", 2).put("instruction", "Turn right."))
                        .put(new JSONObject().put("action", "arrive").put("offset", 3).put("instruction", "Arrive.")));
    }

    private static void rejects(JSONObject candidate) throws Exception {
        try {
            read(candidate);
        } catch (IOException expected) { return; }
        throw new AssertionError("Expected route to be rejected");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
