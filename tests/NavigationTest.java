package io.solaris.truckernav;

import java.util.Arrays;
import java.util.List;

public final class NavigationTest {
    public static void main(String[] args) throws Exception {
        List<NavigationRoute.Point> decoded = FlexiblePolyline.decode("BFoz5xJ67i1B1B7PzIhaxL7Y");
        check(decoded.size() == 4, "HERE example length");
        check(Math.abs(decoded.get(0).lat - 50.10228) < 1e-6, "HERE example first latitude");
        check(Math.abs(decoded.get(3).lng - 8.68752) < 1e-6, "HERE example last longitude");
        try {
            FlexiblePolyline.decode("BFoz5xJ6");
            throw new AssertionError("Truncated polyline accepted");
        } catch (IllegalArgumentException expected) { }

        List<NavigationRoute.Point> points = Arrays.asList(point(0, 0), point(75, 0), point(150, 0),
                point(150, 75), point(150, 150));
        List<NavigationRoute.Turn> turns = Arrays.asList(turn(0, "depart"), turn(2, "turn"), turn(4, "arrive"));
        NavigationRoute route = new NavigationRoute("fixture", points, turns, true);
        check(route.canGuide(), "PA route can guide");
        StartFix start = StartFix.from(40.0, -78.0, 12f, 5_000, 6_000);
        check(start != null && "40.000000,-78.000000".equals(start.waypoint()), "coordinate is the HERE origin");
        check(start.nearRouteStart(route), "selected fix matches route origin");
        check(!StartFix.from(41, -78, 12f, 5_000, 6_000).nearRouteStart(route),
                "large provider snap cannot start GPS guidance");
        check(StartFix.from(40, -78, 70f, 5_000, 6_000) == null, "low quality start rejected");
        check(StartFix.from(40, -78, 12f, 5_000, 20_000) == null, "stale device reading rejected");
        check(StartFix.from(40, -78, 12f, 8_000, 6_000) == null, "future device reading rejected");
        check(start.usableForPreview(94_999) && !start.usableForPreview(95_001), "selected fix expires for preview");
        check(!new NavigationRoute("fixture", points, turns, false).canGuide(), "outside or unknown PA coverage blocked");
        StartFix parkingLot = StartFix.from(point(0, 48).lat, point(0, 48).lng, 12f, 5000, 6000);
        RouteProgress parked = new RouteProgress(route, parkingLot);
        RouteProgress.Update standby = parked.fix(point(1, 48), 8, Double.NaN, 0, 7000);
        check(standby.turn == null && standby.status.contains("GPS start confirmed")
                && standby.status.contains("mapped start"), "off-road parking confirms selected GPS but does not issue turns");
        check(parked.fix(point(2, 46), 8, 0, 8, 8000).turn == null, "no live cues while still off road");
        check(parked.fix(point(110, 0), 8, 0, 8, 18000).turn != null,
                "selected start can acquire route after reaching the mapped road");
        check(new RouteProgress(route).fix(point(110, 0), 8, 0, 8, 18000).turn == null,
                "typed start still cannot acquire the route beyond its original startup window");
        RouteProgress replay = new RouteProgress(route);
        check(replay.replayAt(0).turn.kind.equals("turn"), "replay starts without GPS");
        check(replay.replayAt(200).turn.kind.equals("arrive"), "replay advances at the turn");
        check(replay.replayAt(400).arrived, "replay ends at the destination");
        RouteProgress gps = new RouteProgress(route);
        check(gps.fix(point(150, 90), 8, 90, 10, 1000).turn == null, "cannot start mid-route");
        check(gps.fix(point(0, 0), 50, 0, 8, 2000).turn == null, "bad accuracy holds turns");
        check(gps.fix(point(0, 0), 8, 180, 10, 3000).turn == null, "opposite heading rejected");
        check(gps.fix(point(2, 0), 8, 0, 10, 4000).meters > 140, "distance to first turn");
        check(gps.fix(point(28, 0), 8, 0, 12, 6000).meters < 125, "GPS distance decreases");
        check(gps.fix(point(70, 0), 8, 0, 16, 8000).meters < 85, "continues through adjacent route points");
        check(gps.fix(point(110, 0), 8, 0, 15, 10000).meters < 45, "approaches turn");
        check(gps.fix(point(150, 4), 8, 90, 15, 13000).turn.kind.equals("turn"), "current turn is shown");
        check(gps.fix(point(150, 42), 8, 90, 16, 15000).turn.kind.equals("arrive"), "advance after turn");
        gps.fix(point(150, 80), 8, 90, 16, 17000);
        gps.fix(point(150, 118), 8, 90, 16, 19000);
        check(gps.fix(point(150, 144), 8, 90, 10, 21000).arrived, "arrival detected");

        RouteProgress missed = new RouteProgress(route);
        missed.fix(point(1, 0), 8, 0, 10, 1000);
        check(missed.fix(point(15, 90), 8, 90, 10, 2000).turn == null, "withhold directions on first off-route fix");
        missed.fix(point(22, 105), 8, 90, 10, 3000);
        check(missed.fix(point(40, 120), 8, 90, 10, 4000).stop, "persistent deviation stops");
        RouteProgress gap = new RouteProgress(route);
        gap.fix(point(0, 0), 8, 0, 10, 1000);
        check(gap.fix(point(14, 0), 8, 0, 10, 14000).stop, "stale progress cannot resume automatically");

        List<NavigationRoute.Point> overlap = Arrays.asList(point(0, 0), point(30, 0), point(30, 4),
                point(0, 4), point(0, 65));
        RouteProgress ambiguous = new RouteProgress(new NavigationRoute("overlap", overlap,
                Arrays.asList(turn(1, "turn"), turn(4, "arrive")), true));
        check(ambiguous.fix(point(4, 2), 10, Double.NaN, 0, 1000).turn == null, "ambiguous overlap holds turns");
        NavigationRoute.Point halfway = route.pointAt(37.5);
        check(NavigationRoute.meters(halfway, point(37.5, 0)) < 0.1, "moving marker interpolates on the route");
        check(route.pointAt(-2) == points.get(0) && route.pointAt(1e9) == points.get(4),
                "map marker clamps to the start and finish");
        MapViewport map = MapViewport.overview(points, 2.0);
        for (NavigationRoute.Point p : points) {
            check(map.x(p.lng, 600) > 0 && map.x(p.lng, 600) < 600, "overview contains route x");
            check(map.y(p.lat, 300) > 0 && map.y(p.lat, 300) < 300, "overview contains route y");
        }
        MapViewport near = MapViewport.near(halfway, 2.0);
        check(Math.abs(near.x(halfway.lng, 600) - 300) < 0.01
                && Math.abs(near.y(halfway.lat, 300) - 150) < 0.01, "follow camera centered on its route point");
        MapViewport street = MapViewport.fromHeaders("Lat: 40.0, Lon: -79.0", "Lat: 41.0, Lon: -78.0");
        check(Math.abs(street.x(-79, 600)) < 0.01 && Math.abs(street.y(41, 300)) < 0.01
                && Math.abs(street.x(-78, 600) - 600) < 0.01 && Math.abs(street.y(40, 300) - 300) < 0.01,
                "HERE image bounds align the route with the street image");
        try {
            MapViewport.fromHeaders(null, "Lat: 41.0, Lon: -78.0");
            throw new AssertionError("Street image without confirmed viewport accepted");
        } catch (IllegalArgumentException expected) { }
        java.net.URI uri = new java.net.URI(HereMapRequest.url(street, 600, 400, "fake&sample=key+ %"));
        check("image.maps.hereapi.com".equals(uri.getHost()), "HERE map hostname");
        check(uri.getRawPath().endsWith("/bbox:-79.00000000,40.00000000,-78.00000000,41.00000000/600x400/png"),
                "matches HERE bbox image request path");
        check("apiKey=fake%26sample%3Dkey%2B+%25".equals(uri.getRawQuery()),
                "key is escaped and no unsupported copyright parameter is sent");
        java.util.UUID ref = java.util.UUID.fromString("9e8cefcb-f635-44ef-8d32-c7a19f303f0b");
        check(!HereMapRequest.error(400, ref).contains("this key")
                && HereMapRequest.error(400, ref).contains(ref.toString()), "400 is a request error with safe reference");
        check(HereMapRequest.error(403, ref).contains("Map Image API access"), "403 distinguishes access");
        System.out.println("Passed: HERE geometry and synthetic GPS replay, including deviation and arrival.");
    }

    private static NavigationRoute.Point point(double north, double east) {
        return new NavigationRoute.Point(40 + north / NavigationRoute.METERS_PER_LAT_DEGREE,
                -78 + east / NavigationRoute.lngScale(40));
    }

    private static NavigationRoute.Turn turn(int index, String action) {
        return new NavigationRoute.Turn(index, action, action + " test");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
