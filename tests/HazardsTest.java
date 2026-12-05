package io.solaris.truckernav;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class HazardsTest {
    public static void main(String[] args) throws Exception {
        NavigationRoute.Point a = p(0, 0), b = p(70, 0), c = p(130, 0), d = p(210, 0);
        String fixture = "# pa-height-v1\t2026-12-04\tfixture\n"
                + "w1\t136\tTest Underpass\t" + coord(b) + ";" + coord(c) + "\n";
        ClearanceIndex clearance = ClearanceIndex.read(new StringReader(fixture));
        NavigationRoute under = route(300, a, d);
        check(clearance.conflicts(under, 144).size() == 1, "a 12 ft box truck is blocked by 11 ft 4 in");
        check(clearance.conflicts(under, 134).size() == 1, "two-inch planning buffer");
        check(clearance.conflicts(under, 133).isEmpty(), "lower truck can pass the file check only");
        check(clearance.conflicts(route(300, d, a), 144).size() == 1, "applies in both directions");
        check(clearance.conflicts(route(300, p(100,-60), p(100,60)), 144).isEmpty(),
                "a perpendicular overpass is not confused with the tagged road");
        check(clearance.conflicts(route(300, p(0,45), p(210,45)), 144).isEmpty(),
                "a separate parallel road is not matched");
        NavigationRoute clear = route(340, p(0,45), p(210,45));
        check(RouteHazards.findBest(Arrays.asList(under, clear), clearance, 144).route == clear,
                "a mapped clearance conflict is not selected even if faster");
        check(RouteHazards.findBest(Collections.singletonList(under), clearance, 144) == null,
                "no fallback to a conflicting truck route");
        check(RouteHazards.clearanceAreas(RouteHazards.evaluate(Collections.singletonList(under), clearance, 144))
                .startsWith("bbox:"), "a matched clearance can request a detour");

        NavigationRoute bend = route(300, p(0,120), p(70,120), p(70,220), p(150,220));
        NavigationRoute smooth = route(340, p(0,120), p(150,220));
        NavigationRoute longDetour = route(700, p(0,120), p(150,220));
        check(!RouteHazards.bends(bend).isEmpty() && RouteHazards.bends(smooth).isEmpty(),
                "a sharp bend scores higher than a straight route");
        check(RouteHazards.findBest(Arrays.asList(bend,smooth), clearance, 144).route == smooth,
                "a reasonable alternative with fewer sharp bends is preferred");
        check(RouteHazards.findBest(Arrays.asList(bend,longDetour), clearance, 144).route == bend,
                "a large detour is not silently selected for a geometry estimate");
        check(!RouteHazards.bendAreas(RouteHazards.findBest(Collections.singletonList(bend), clearance, 144)).isEmpty(),
                "a concentrated bend can request an avoidance area");
        NavigationRoute gentle = route(300, p(0,120), p(60,120), p(110,140), p(150,185));
        check(RouteHazards.bends(gentle).isEmpty(), "gradual bend isn't flagged");
        try {
            ClearanceIndex.read(new StringReader("# pa-height-v1\t2026-12-04\n"));
            throw new AssertionError("Empty data treated as complete");
        } catch (IOException expected) { }
        try (java.io.Reader file = Files.newBufferedReader(Paths.get("assets/pa-height.tsv"), StandardCharsets.UTF_8)) {
            ClearanceIndex bundled = ClearanceIndex.read(file);
            check(bundled.date.matches("\\d{4}-\\d{2}-\\d{2}"), "real bundled dataset loads");
        }
        System.out.println("Passed: bundled clearances, grade-crossing discrimination, no-match blocking, and sharp-bend route selection.");
    }

    private static NavigationRoute route(long seconds, NavigationRoute.Point... points) {
        return new NavigationRoute("", Arrays.asList(points), Collections.emptyList(), true, seconds);
    }

    private static NavigationRoute.Point p(double north, double east) {
        return new NavigationRoute.Point(40 + north / NavigationRoute.METERS_PER_LAT_DEGREE,
                -78 + east / NavigationRoute.lngScale(40));
    }

    private static String coord(NavigationRoute.Point p) {
        return String.format(Locale.US, "%.7f,%.7f", p.lat, p.lng);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
