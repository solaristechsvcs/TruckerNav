package io.solaris.truckernav;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class RouteHazards {
    private static final double WINDOW_METERS = 21;
    private static final double STEP_METERS = 6;
    private static final double BEND_DEGREES = 66;

    static Candidate findBest(List<NavigationRoute> routes, ClearanceIndex index, int height) {
        long baseline = Long.MAX_VALUE;
        List<Candidate> checked = evaluate(routes, index, height);
        for (Candidate c : checked) if (c.conflicts.isEmpty()) baseline = Math.min(baseline, c.route.seconds);
        if (baseline == Long.MAX_VALUE) return null;
        long allowance = Math.max(180, Math.round(baseline * 0.30));
        Candidate best = null;
        for (Candidate c : checked) {
            if (!c.conflicts.isEmpty() || c.route.seconds > baseline + allowance) continue;
            if (best == null || c.score() < best.score()
                    || (c.score() == best.score() && c.route.seconds < best.route.seconds)) best = c;
        }
        return best;
    }

    static List<Candidate> evaluate(List<NavigationRoute> routes, ClearanceIndex index, int height) {
        List<Candidate> checked = new ArrayList<>();
        for (NavigationRoute route : routes) {
            if (route.pennsylvania) checked.add(new Candidate(route, index.conflicts(route, height)));
        }
        return checked;
    }

    static List<Bend> bends(NavigationRoute route) {
        List<Bend> result = new ArrayList<>();
        double previous = Double.NEGATIVE_INFINITY;
        for (double at = WINDOW_METERS; at <= route.length() - WINDOW_METERS; at += STEP_METERS) {
            NavigationRoute.Point a = route.pointAt(at - WINDOW_METERS), b = route.pointAt(at),
                    c = route.pointAt(at + WINDOW_METERS);
            double xScale = NavigationRoute.lngScale(b.lat);
            double ux = (b.lng - a.lng) * xScale, uy = (b.lat - a.lat) * NavigationRoute.METERS_PER_LAT_DEGREE;
            double vx = (c.lng - b.lng) * xScale, vy = (c.lat - b.lat) * NavigationRoute.METERS_PER_LAT_DEGREE;
            if (Math.hypot(ux, uy) < 4 || Math.hypot(vx, vy) < 4) continue;
            double angle = Math.toDegrees(Math.atan2(Math.abs(ux * vy - uy * vx), ux * vx + uy * vy));
            if (angle < BEND_DEGREES) continue;
            Bend next = new Bend(angle, b);
            if (at - previous > 70) {
                result.add(next);
            } else if (angle > result.get(result.size() - 1).angle) {
                result.set(result.size() - 1, next);
            }
            previous = at;
        }
        return result;
    }

    static String clearanceAreas(List<Candidate> evaluated) {
        List<String> areas = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Candidate c : evaluated) for (ClearanceIndex.Conflict conflict : c.conflicts) {
            if (ids.add(conflict.hazard.id)) areas.add(box(conflict.location, 28));
            if (areas.size() >= 8) return String.join("|", areas);
        }
        return String.join("|", areas);
    }

    static String bendAreas(Candidate candidate) {
        List<Bend> sorted = new ArrayList<>(candidate.bends);
        sorted.sort((a,b) -> Double.compare(b.angle, a.angle));
        List<String> areas = new ArrayList<>();
        for (Bend b : sorted) {
            if (b.angle < 77 || areas.size() >= 3) break;
            areas.add(box(b.location, 22));
        }
        return String.join("|", areas);
    }

    private static String box(NavigationRoute.Point point, double radiusMeters) {
        double dLat = radiusMeters / NavigationRoute.METERS_PER_LAT_DEGREE;
        double dLng = radiusMeters / NavigationRoute.lngScale(point.lat);
        return String.format(Locale.US, "bbox:%.6f,%.6f,%.6f,%.6f",
                point.lng - dLng, point.lat - dLat, point.lng + dLng, point.lat + dLat);
    }

    static final class Candidate {
        final NavigationRoute route;
        final List<ClearanceIndex.Conflict> conflicts;
        final List<Bend> bends;
        Candidate(NavigationRoute route, List<ClearanceIndex.Conflict> conflicts) {
            this.route = route;
            this.conflicts = conflicts;
            this.bends = RouteHazards.bends(route);
        }
        int score() {
            int score = 0;
            for (Bend bend : bends) score += bend.angle >= 105 ? 3 : 1;
            return score;
        }
    }

    static final class Bend {
        final double angle;
        final NavigationRoute.Point location;
        Bend(double angle, NavigationRoute.Point location) { this.angle = angle; this.location = location; }
    }
}
